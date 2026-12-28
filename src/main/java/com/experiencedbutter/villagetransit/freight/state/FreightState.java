package com.experiencedbutter.villagetransit.freight.state;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightPackage;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.NameRegistry;
import com.experiencedbutter.villagetransit.freight.TradeOrganization;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Aggregate state of the v0.4 freight domain: the shared {@link NameRegistry}
 * and {@link AddressRegistry} plus markets, trade organizations, orders and
 * packages.
 *
 * <p>All collections keep insertion order. Read accessors return unmodifiable
 * snapshots (or unmodifiable sets) so callers cannot bypass validation. Every
 * mutation validates references before touching any map, so a rejected call
 * leaves the state unchanged.</p>
 *
 * <p>Name uniqueness and the global 24h cooldown are owned solely by
 * {@link NameRegistry}; a {@link Market} never maintains its own name registry.
 * Address binding/quarantine is delegated to {@link AddressRegistry}. The
 * organization &lt;-&gt; market relation is stored on {@link Market#memberOrganizationIds()}
 * and the reverse lookups are derived from it, so both directions are always
 * consistent.</p>
 *
 * <p>Not thread-safe; the owning service is expected to confine mutations to
 * the server main thread.</p>
 */
public final class FreightState {

    private static final String MARKET_ID_PREFIX = "market-";

    private final NameRegistry names;
    private final AddressRegistry addresses;
    private final LinkedHashMap<String, Market> markets = new LinkedHashMap<>();
    private final LinkedHashMap<String, TradeOrganization> organizations = new LinkedHashMap<>();
    private final LinkedHashMap<String, FreightOrder> orders = new LinkedHashMap<>();
    // Cache only the insertion-ordered structure. Order objects remain live, and a structural
    // change drops this reference rather than mutating any previously returned snapshot.
    private Map<String, FreightOrder> orderSnapshot;
    private final LinkedHashMap<String, FreightPackage> packages = new LinkedHashMap<>();
    private long nextMarketSequence = 1L;

    public FreightState() {
        this(new NameRegistry(), new AddressRegistry());
    }

    /**
     * Wraps existing registries (used when restoring persisted state or by
     * callers that already own a {@link NameRegistry}/{@link AddressRegistry}).
     */
    public FreightState(NameRegistry names, AddressRegistry addresses) {
        this.names = Objects.requireNonNull(names, "names");
        this.addresses = Objects.requireNonNull(addresses, "addresses");
    }

    // ------------------------------------------------------------------ registries

    public NameRegistry names() {
        return names;
    }

    /** Shared address registry; bind/suspend/resume/remove/rename are delegated to it. */
    public AddressRegistry addresses() {
        return addresses;
    }

    // ------------------------------------------------------------------ markets

    /**
     * Creates a market owned by {@code ownerPlayerId}. The name is normalized
     * and reserved in the global {@link NameRegistry} as {@link NameRegistry.Kind#MARKET};
     * failure reasons mirror the registry: {@code invalid_name},
     * {@code invalid_request}, {@code name_in_use} (mapped from {@code in_use})
     * and {@code cooldown}.
     */
    public MarketResult createMarket(String ownerPlayerId, String rawName, long nowMillis, FreightSettings settings) {
        Objects.requireNonNull(settings, "settings");
        if (ownerPlayerId == null || ownerPlayerId.isBlank() || nowMillis < 0L) {
            return MarketResult.rejected("invalid_request", 0L);
        }
        final String normalized;
        try {
            normalized = NameRegistry.normalize(rawName);
        } catch (IllegalArgumentException e) {
            return MarketResult.rejected("invalid_name", 0L);
        }
        if (nameHeldByState(normalized)) {
            return MarketResult.rejected("name_in_use", Long.MAX_VALUE);
        }
        NameRegistry.Result reservation = names.reserve(NameRegistry.Kind.MARKET, rawName, ownerPlayerId,
                nowMillis, settings);
        if (!reservation.accepted()) {
            return MarketResult.rejected(reserveFailureReason(reservation.reason()), reservation.availableAtMillis());
        }
        Market market = new Market(nextMarketId(), reservation.displayName(), ownerPlayerId.trim(), nowMillis);
        markets.put(market.id(), market);
        return MarketResult.ok(market);
    }

    /**
     * Deletes a market on behalf of its owner. The market name is released into
     * the global cooldown, every address of the market is quarantined, all
     * organization memberships disappear with the market, and orders/packages
     * are left untouched. Only the owner may delete; the server/operator can
     * use {@link #forceDeleteMarket(String, long, FreightSettings)}.
     */
    public StateResult deleteMarket(String marketId, String requesterId, long nowMillis, FreightSettings settings) {
        Objects.requireNonNull(settings, "settings");
        Market market = lookupMarket(marketId);
        if (market == null) {
            return StateResult.rejected("not_found");
        }
        if (requesterId == null || !market.isOwner(requesterId)) {
            return StateResult.rejected("not_owner");
        }
        return deleteMarketInternal(market, nowMillis, settings);
    }

    /** Server/operator deletion that skips the owner check; same cleanup as {@link #deleteMarket}. */
    public StateResult forceDeleteMarket(String marketId, long nowMillis, FreightSettings settings) {
        Objects.requireNonNull(settings, "settings");
        Market market = lookupMarket(marketId);
        if (market == null) {
            return StateResult.rejected("not_found");
        }
        return deleteMarketInternal(market, nowMillis, settings);
    }

    private StateResult deleteMarketInternal(Market market, long nowMillis, FreightSettings settings) {
        if (nowMillis < 0L) {
            return StateResult.rejected("invalid_request");
        }
        NameRegistry.Result released = names.release(NameRegistry.Kind.MARKET, market.name(),
                market.ownerPlayerId(), nowMillis, settings);
        if (!released.accepted() && !"not_found".equals(released.reason())) {
            return StateResult.rejected(released.reason());
        }
        addresses.removeMarket(market.name(), nowMillis, settings);
        markets.remove(market.id());
        return StateResult.ok();
    }

    public Optional<Market> market(String marketId) {
        return Optional.ofNullable(lookupMarket(marketId));
    }

    /** Looks a market up by any spelling of its name (normalized before comparison). */
    public Optional<Market> marketByName(String rawName) {
        if (rawName == null) {
            return Optional.empty();
        }
        final String normalized;
        try {
            normalized = NameRegistry.normalize(rawName);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        for (Market market : markets.values()) {
            if (market.normalizedName().equals(normalized)) {
                return Optional.of(market);
            }
        }
        return Optional.empty();
    }

    /** Read-only snapshot of all markets keyed by internal market id, in insertion order. */
    public Map<String, Market> markets() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(markets));
    }

    // ------------------------------------------------------------------ market membership

    /**
     * Adds an existing, non-dissolved organization to an existing market.
     * Returns false when either side is missing or the organization is already a member.
     */
    public boolean joinMarketAsOrganization(String marketId, String organizationId) {
        Market market = lookupMarket(marketId);
        TradeOrganization organization = lookupOrganization(organizationId);
        if (market == null || organization == null || organization.isDissolved()) {
            return false;
        }
        return market.joinOrganization(organization.id());
    }

    /** Removes an organization from an existing market; false when either side or the membership is missing. */
    public boolean leaveMarketAsOrganization(String marketId, String organizationId) {
        Market market = lookupMarket(marketId);
        TradeOrganization organization = lookupOrganization(organizationId);
        if (market == null || organization == null) {
            return false;
        }
        return market.leaveOrganization(organization.id());
    }

    /**
     * Lets a village join an existing market. Villages are identified by a
     * non-blank id only; no {@code Village} object is required.
     */
    public boolean joinMarketAsVillage(String marketId, String villageId) {
        Market market = lookupMarket(marketId);
        if (market == null || villageId == null || villageId.isBlank()) {
            return false;
        }
        return market.joinVillage(villageId.trim());
    }

    /** Removes a village from an existing market; false when the market is missing or it was not a member. */
    public boolean leaveMarketAsVillage(String marketId, String villageId) {
        Market market = lookupMarket(marketId);
        if (market == null || villageId == null || villageId.isBlank()) {
            return false;
        }
        return market.leaveVillage(villageId.trim());
    }

    /**
     * Rebuilds every market's village/organization membership from the address registry:
     * only receiving-box addresses in ACTIVE or SUSPENDED state count. QUARANTINE / removed
     * addresses (and legacy command-only memberships) do not.
     */
    /** Active (OPEN/LOCKED/PARTIAL) orders where the village is buyer or seller. */
    public int activeOrderCountForVillage(String villageId) {
        if (villageId == null || villageId.isBlank()) return 0;
        int count = 0;
        for (FreightOrder order : orders.values()) {
            if (!order.isActive()) {
                continue;
            }
            if (isVillageToVillage(order)) continue;
            boolean buyer = order.buyer().isVillage() && villageId.equals(order.buyer().id());
            boolean seller = order.seller().filter(com.experiencedbutter.villagetransit.freight.TradeEntityRef::isVillage)
                    .map(s -> villageId.equals(s.id())).orElse(false);
            if (buyer || seller) count++;
        }
        return count;
    }

    /** Active village-to-village orders where the village is buyer or seller (separate 32-slot bucket). */
    public int activeV2vOrderCountForVillage(String villageId) {
        if (villageId == null || villageId.isBlank()) return 0;
        int count = 0;
        for (FreightOrder order : orders.values()) {
            if (!order.isActive()) {
                continue;
            }
            if (!isVillageToVillage(order)) continue;
            boolean buyer = villageId.equals(order.buyer().id());
            boolean seller = order.seller().map(s -> villageId.equals(s.id())).orElse(false);
            if (buyer || seller) count++;
        }
        return count;
    }

    public static boolean isVillageToVillage(com.experiencedbutter.villagetransit.freight.FreightOrder order) {
        return order.buyer().isVillage()
                && order.seller().filter(com.experiencedbutter.villagetransit.freight.TradeEntityRef::isVillage).isPresent();
    }

    public int syncMarketMembershipsFromAddresses() {
        Map<String, LinkedHashSet<String>> orgsByMarket = new LinkedHashMap<>();
        Map<String, LinkedHashSet<String>> villagesByMarket = new LinkedHashMap<>();
        Map<String, String> marketIdByKey = new LinkedHashMap<>();
        for (Market m : markets.values()) {
            marketIdByKey.put(m.id(), m.id());
            marketIdByKey.put(m.normalizedName(), m.id());
        }
        for (AddressRegistry.Binding b : addresses.snapshot()) {
            if (b.state() != AddressRegistry.State.ACTIVE && b.state() != AddressRegistry.State.SUSPENDED) {
                continue;
            }
            String marketId = marketIdByKey.get(b.market());
            if (marketId == null) {
                continue;
            }
            com.experiencedbutter.villagetransit.freight.TradeEntityRef owner = b.owner();
            if (b.mode() == AddressRegistry.Mode.VILLAGE && owner.isVillage()) {
                villagesByMarket.computeIfAbsent(marketId, k -> new LinkedHashSet<>()).add(owner.id());
            } else if (b.mode() == AddressRegistry.Mode.ORGANIZATION && owner.isOrganization()) {
                orgsByMarket.computeIfAbsent(marketId, k -> new LinkedHashSet<>()).add(owner.id());
            }
        }
        int changed = 0;
        for (Market market : markets.values()) {
            Set<String> desiredOrgs = orgsByMarket.get(market.id());
            if (desiredOrgs == null) {
                desiredOrgs = Set.of();
            }
            Set<String> existingOrgs = market.memberOrganizationIds();
            if (!desiredOrgs.containsAll(existingOrgs)) {
                for (String existing : new java.util.ArrayList<>(existingOrgs)) {
                    if (!desiredOrgs.contains(existing) && market.leaveOrganization(existing)) changed++;
                }
            }
            for (String orgId : desiredOrgs) {
                TradeOrganization org = organizations.get(orgId);
                if (org != null && !org.isDissolved() && market.joinOrganization(orgId)) changed++;
            }
            Set<String> desiredVillages = villagesByMarket.get(market.id());
            if (desiredVillages == null) {
                desiredVillages = Set.of();
            }
            Set<String> existingVillages = market.joinedVillageIds();
            if (!desiredVillages.containsAll(existingVillages)) {
                for (String existing : new java.util.ArrayList<>(existingVillages)) {
                    if (!desiredVillages.contains(existing) && market.leaveVillage(existing)) changed++;
                }
            }
            for (String villageId : desiredVillages) {
                if (market.joinVillage(villageId)) changed++;
            }
        }
        return changed;
    }

    /** Market ids the organization belongs to, in market insertion order. */
    public Set<String> marketsOfOrganization(String organizationId) {
        if (organizationId == null || organizationId.isBlank()) {
            return Set.of();
        }
        String id = organizationId.trim();
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (Market market : markets.values()) {
            if (market.hasOrganization(id)) {
                result.add(market.id());
            }
        }
        return Collections.unmodifiableSet(result);
    }

    /** Market ids the village joined, in market insertion order. */
    public Set<String> marketsOfVillage(String villageId) {
        if (villageId == null || villageId.isBlank()) {
            return Set.of();
        }
        String id = villageId.trim();
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (Market market : markets.values()) {
            if (market.hasVillage(id)) {
                result.add(market.id());
            }
        }
        return Collections.unmodifiableSet(result);
    }

    // ------------------------------------------------------------------ organizations

    /**
     * Creates a trade organization led by {@code leaderPlayerId}. The name is
     * reserved in the global {@link NameRegistry} as
     * {@link NameRegistry.Kind#ORGANIZATION}. Duplicate ids are rejected before
     * the name is touched.
     */
    public OrganizationResult createOrganization(String organizationId, String name, String leaderPlayerId,
                                                 long nowMillis, FreightSettings settings) {
        Objects.requireNonNull(settings, "settings");
        if (organizationId == null || organizationId.isBlank()) {
            return OrganizationResult.rejected("invalid_id", 0L);
        }
        if (leaderPlayerId == null || leaderPlayerId.isBlank() || nowMillis < 0L) {
            return OrganizationResult.rejected("invalid_request", 0L);
        }
        String id = organizationId.trim();
        if (organizations.containsKey(id)) {
            return OrganizationResult.rejected("duplicate_id", 0L);
        }
        final String normalized;
        try {
            normalized = NameRegistry.normalize(name);
        } catch (IllegalArgumentException e) {
            return OrganizationResult.rejected("invalid_name", 0L);
        }
        if (nameHeldByState(normalized)) {
            return OrganizationResult.rejected("name_in_use", Long.MAX_VALUE);
        }
        NameRegistry.Result reservation = names.reserve(NameRegistry.Kind.ORGANIZATION, name, leaderPlayerId,
                nowMillis, settings);
        if (!reservation.accepted()) {
            return OrganizationResult.rejected(reserveFailureReason(reservation.reason()),
                    reservation.availableAtMillis());
        }
        TradeOrganization organization = new TradeOrganization(id, reservation.displayName(),
                leaderPlayerId.trim());
        organizations.put(id, organization);
        return OrganizationResult.ok(organization);
    }

    /**
     * Dissolves an organization on behalf of its leader: the name enters the
     * global cooldown, the organization is removed from every market, and the
     * organization itself is removed. Orders and packages are never touched.
     */
    public StateResult dissolveOrganization(String organizationId, String requesterId, long nowMillis,
                                            FreightSettings settings) {
        Objects.requireNonNull(settings, "settings");
        TradeOrganization organization = lookupOrganization(organizationId);
        if (organization == null) {
            return StateResult.rejected("not_found");
        }
        if (requesterId == null || !organization.leaderId().equals(requesterId.trim())) {
            return StateResult.rejected("not_owner");
        }
        return dissolveOrganizationInternal(organization, nowMillis, settings);
    }

    /** Server/operator dissolution that skips the leader check; same cleanup as {@link #dissolveOrganization}. */
    public StateResult forceDissolveOrganization(String organizationId, long nowMillis, FreightSettings settings) {
        Objects.requireNonNull(settings, "settings");
        TradeOrganization organization = lookupOrganization(organizationId);
        if (organization == null) {
            return StateResult.rejected("not_found");
        }
        return dissolveOrganizationInternal(organization, nowMillis, settings);
    }

    private StateResult dissolveOrganizationInternal(TradeOrganization organization, long nowMillis,
                                                     FreightSettings settings) {
        if (nowMillis < 0L) {
            return StateResult.rejected("invalid_request");
        }
        NameRegistry.Result released = names.release(NameRegistry.Kind.ORGANIZATION, organization.name(),
                organization.leaderId(), nowMillis, settings);
        if (!released.accepted() && !"not_found".equals(released.reason())) {
            return StateResult.rejected(released.reason());
        }
        for (Market market : markets.values()) {
            market.leaveOrganization(organization.id());
        }
        organizations.remove(organization.id());
        return StateResult.ok();
    }

    public Optional<TradeOrganization> organization(String organizationId) {
        return Optional.ofNullable(lookupOrganization(organizationId));
    }

    /** Read-only snapshot of all organizations keyed by organization id, in insertion order. */
    public Map<String, TradeOrganization> organizations() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(organizations));
    }

    /**
     * Imports an organization (used by persistence restore and tests). Rejects
     * null, dissolved organizations, duplicate ids and names already used by
     * another organization or market. Does not reserve a name in
     * {@link NameRegistry} (use {@link #createOrganization} for live creation).
     */
    public StateResult putOrganization(TradeOrganization organization) {
        if (organization == null) {
            return StateResult.rejected("invalid_organization");
        }
        if (organization.isDissolved()) {
            return StateResult.rejected("organization_dissolved");
        }
        String id = organization.id();
        if (organizations.containsKey(id)) {
            return StateResult.rejected("duplicate_id");
        }
        String normalized = normalizedOrNull(organization.name());
        if (normalized == null) {
            return StateResult.rejected("invalid_name");
        }
        if (nameHeldByState(normalized)) {
            return StateResult.rejected("name_in_use");
        }
        organizations.put(id, organization);
        return StateResult.ok();
    }

    // ------------------------------------------------------------------ orders & packages

    /**
     * Stores an order. Returns false (without replacing the existing order)
     * when an order with the same id is already present.
     */
    public boolean putOrder(FreightOrder order) {
        Objects.requireNonNull(order, "order");
        if (orders.putIfAbsent(order.id(), order) != null) return false;
        orderSnapshot = null;
        return true;
    }

    public Optional<FreightOrder> order(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(orders.get(orderId.trim()));
    }

    /** Removes an order by id; packages bound to it are kept untouched. */
    public boolean removeOrder(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return false;
        }
        if (orders.remove(orderId.trim()) == null) return false;
        orderSnapshot = null;
        return true;
    }

    /** Read-only snapshot of all orders keyed by order id, in insertion order. */
    public Map<String, FreightOrder> orders() {
        if (orderSnapshot == null) orderSnapshot = new LinkedHashMap<>(orders);
        return Collections.unmodifiableMap(orderSnapshot);
    }

    /**
     * Stores a package. Returns false (without replacing the existing package)
     * when a package with the same id is already present.
     */
    public boolean putPackage(FreightPackage pkg) {
        Objects.requireNonNull(pkg, "package");
        return packages.putIfAbsent(pkg.packageId(), pkg) == null;
    }

    public Optional<FreightPackage> packageById(String packageId) {
        if (packageId == null || packageId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(packages.get(packageId.trim()));
    }

    /** Removes a package by id; the bound order is kept untouched. */
    public boolean removePackage(String packageId) {
        if (packageId == null || packageId.isBlank()) {
            return false;
        }
        return packages.remove(packageId.trim()) != null;
    }

    /** Read-only snapshot of all packages keyed by package id, in insertion order. */
    public Map<String, FreightPackage> packages() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(packages));
    }

    // ------------------------------------------------------------------ internals

    private Market lookupMarket(String marketId) {
        if (marketId == null || marketId.isBlank()) {
            return null;
        }
        return markets.get(marketId.trim());
    }

    private TradeOrganization lookupOrganization(String organizationId) {
        if (organizationId == null || organizationId.isBlank()) {
            return null;
        }
        return organizations.get(organizationId.trim());
    }

    /** True when a market or organization already holds the given normalized name in this state. */
    private boolean nameHeldByState(String normalized) {
        for (Market market : markets.values()) {
            if (market.normalizedName().equals(normalized)) {
                return true;
            }
        }
        for (TradeOrganization organization : organizations.values()) {
            if (normalized.equals(normalizedOrNull(organization.name()))) {
                return true;
            }
        }
        return false;
    }

    private String nextMarketId() {
        String id;
        do {
            id = MARKET_ID_PREFIX + nextMarketSequence++;
        } while (markets.containsKey(id));
        return id;
    }

    private void observeMarketId(String id) {
        if (id == null || !id.startsWith(MARKET_ID_PREFIX)) {
            return;
        }
        String suffix = id.substring(MARKET_ID_PREFIX.length());
        if (suffix.isEmpty() || !suffix.matches("[0-9]+")) {
            return;
        }
        try {
            long value = Long.parseLong(suffix);
            if (value >= nextMarketSequence && value < Long.MAX_VALUE) {
                nextMarketSequence = value + 1L;
            }
        } catch (NumberFormatException ignored) {
            // Numeric suffix too large to track; generated ids simply remain independent.
        }
    }

    private static String reserveFailureReason(String registryReason) {
        return "in_use".equals(registryReason) ? "name_in_use" : registryReason;
    }

    private static String normalizedOrNull(String rawName) {
        try {
            return NameRegistry.normalize(rawName);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Imports a market (used by persistence restore and tests). Rejects null,
     * duplicate ids, names already used by another market or organization, and
     * member organizations that do not exist in this state. Does not reserve a
     * name in {@link NameRegistry} (use {@link #createMarket} for live creation).
     */
    public StateResult putMarket(Market market) {
        if (market == null) {
            return StateResult.rejected("invalid_market");
        }
        if (markets.containsKey(market.id())) {
            return StateResult.rejected("duplicate_id");
        }
        if (nameHeldByState(market.normalizedName())) {
            return StateResult.rejected("name_in_use");
        }
        for (String organizationId : market.memberOrganizationIds()) {
            if (!organizations.containsKey(organizationId)) {
                return StateResult.rejected("unknown_organization");
            }
        }
        markets.put(market.id(), market);
        observeMarketId(market.id());
        return StateResult.ok();
    }
}
