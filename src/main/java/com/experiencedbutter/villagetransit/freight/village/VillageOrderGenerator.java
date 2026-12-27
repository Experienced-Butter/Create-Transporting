package com.experiencedbutter.villagetransit.freight.village;

import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * Deterministic village order generator (v0.4-RULES 5.1–5.4).
 *
 * <h2>Inputs</h2>
 * <ul>
 *   <li>a {@link VillageEconomicProfile} (census snapshot; works while the
 *       village is unloaded), plus optional peer profiles for village-to-village
 *       matching;</li>
 *   <li>a {@link FreightSettings} (caps and limits);</li>
 *   <li>a {@link FreightCatalog} (known items, tiers/categories, price caps);</li>
 *   <li>a {@link java.util.Random} seed (same seed + same inputs => identical output);</li>
 *   <li>optional order cap ({@code maxOrders}).</li>
 * </ul>
 *
 * <h2>What is generated</h2>
 * <ul>
 *   <li>{@link OrderKind#VILLAGE_PURCHASE} (村庄采购): the village buys goods a
 *       template demands; seller is {@code null} (OPEN demand waiting for an
 *       organization). Buyer = the village, delivery addresses = its receiving
 *       box address(es) from the {@link VillageAddressResolver}, tender markets =
 *       its joined markets. Priced at {@link PricingSide#VILLAGE_BUYS}.</li>
 *   <li>{@link OrderKind#VILLAGE_SUPPLY} (村庄供货): the village sells goods a
 *       template offers; buyer is {@code null} (a buying organization is
 *       attached when posted). Seller = the village, delivery addresses empty
 *       (the buying organization supplies its own), tender markets = its joined
 *       markets. Priced at {@link PricingSide#VILLAGE_SELLS}.</li>
 *   <li>{@link OrderKind#VILLAGE_TO_VILLAGE} (村庄→村庄): generated from a pair
 *       of active villages sharing at least one market; items the origin
 *       village offers (supply pools) that the destination village demands
 *       (demand pools after removing what the destination itself sells).
 *       Buyer = destination village, delivery addresses = destination
 *       addresses, tender markets = shared markets. Priced at
 *       {@link PricingSide#VILLAGE_SELLS} (the origin village charges).</li>
 * </ul>
 *
 * <h2>Population, professions, biomes</h2>
 * <ul>
 *   <li><b>Population</b> never changes unit prices. It changes the number of
 *       orders ({@code 2 + population / 12 + distinctEmployedProfessions},
 *       capped by {@code maxOrders}) and the per-line batch size (quantity range
 *       scaled by {@code 1 + min(population, 100) / 100}, i.e. 1.0x..2.0x).
 *       {@link #recommendedQueueDepth} gives the suggested village-to-village
 *       backlog for a population, capped by the queue limit.</li>
 *   <li><b>Professions</b> choose what is bought/sold and weight pool selection
 *       by headcount (capped): {@code profession:<id>:supply|demand}.</li>
 *   <li><b>Biome</b> contributes one regional supply pool and one regional
 *       demand pool ({@code biome:<category>:supply|demand}).</li>
 *   <li><b>Generic daily demand</b> ({@code generic:daily_demand}) applies to
 *       every village, so NONE / UNEMPLOYED / NITWIT villagers still create
 *       food/fuel demand through their population.</li>
 * </ul>
 *
 * <h2>Safety rules</h2>
 * <ul>
 *   <li>Unknown items (not in the catalog) are filtered out of every pool.</li>
 *   <li>Supply is generated first; every item actually sold by a generated
 *       supply order is removed from all demand pools, so the same village never
 *       buys and sells the same item at the same time.</li>
 *   <li>Every line stays within {@code maxUnitPrice}; quantities are trimmed so
 *       the whole order stays within {@code maxOrderValue}
 *       ({@code goodsTotal == sum(lineTotal) <= maxOrderValue}).</li>
 *   <li>At most {@code min(3, settings.orderMaxLines())} lines per order.</li>
 *   <li>Inactive profiles (no residents, no valid receiving box, no joined
 *       market) generate nothing.</li>
 *   <li>The generator never locks an organization: purchase drafts are OPEN
 *       {@code villageDemand}s, supply drafts need the buying organization at
 *       conversion time, village-to-village drafts are already LOCKED virtual
 *       waybills (see {@link GeneratedOrder#toFreightOrder}).</li>
 * </ul>
 *
 * <h2>Selection strategy (coverage + reproducibility)</h2>
 * <p>Template pools are drawn from a shuffled weighted bag (each pool is used
 * once per cycle before any pool repeats), and items inside a pool are drawn
 * from a shuffled bag of the pool's distinct entries. Every pool's entries are
 * therefore covered evenly, while the seed still decides the order and which
 * items pair up in a multi-line order. Quantity rolls also use the same
 * {@link Random}.</p>
 *
 * <p>Freight fee: if a {@link FreightFareCalculator} and a route distance /
 * fatigue are configured, every generated order carries the calculator's
 * per-order fare for that route (otherwise 0). Distances between arbitrary
 * village pairs are not known to the pure domain layer, so the caller supplies
 * the route inputs; per-order fare never depends on the number of lines or
 * packages.</p>
 */
public final class VillageOrderGenerator {

    /** Default cap of orders returned by one {@link #generate(VillageEconomicProfile, long)} call. */
    public static final int DEFAULT_MAX_ORDERS = 24;
    /** Hard cap of lines per generated order (further limited by {@code settings.orderMaxLines()}). */
    public static final int MAX_LINES_PER_ORDER = 3;
    /** Base number of orders for any active village. */
    public static final int BASE_ORDERS = 2;
    /** Extra orders per this many residents. */
    public static final int POPULATION_PER_EXTRA_ORDER = 12;
    /** Cap of extra orders granted by distinct employed professions. */
    public static final int MAX_PROFESSION_ORDER_BONUS = 4;
    /** Population batch scaling stops at this factor. */
    public static final double MAX_BATCH_SCALE = 2.0d;
    /** Maximum village-to-village orders generated per village pair. */
    public static final int MAX_V2V_ORDERS_PER_PAIR = 4;
    /** Cap of the selection weight a single pool can get (headcount * template weight). */
    public static final int POOL_WEIGHT_CAP = 20;

    private final FreightSettings settings;
    private final FreightCatalog catalog;
    private final OrderTemplateProvider templates;
    private final VillageAddressResolver addresses;
    private final FreightFareCalculator fareCalculator;
    private final double routeDistance;
    private final double routeFatigue;
    private final long createdAtMillis;

    private VillageOrderGenerator(Builder builder) {
        this.settings = builder.settings;
        this.catalog = Objects.requireNonNull(builder.catalog, "catalog");
        this.templates = Objects.requireNonNull(builder.templates, "templates");
        this.addresses = Objects.requireNonNull(builder.addresses, "addresses");
        this.fareCalculator = builder.fareCalculator;
        this.routeDistance = builder.routeDistance;
        this.routeFatigue = builder.routeFatigue;
        this.createdAtMillis = builder.createdAtMillis;
    }

    /**
     * Generator with default templates, placeholder addresses and no freight
     * fare (freight fee 0). Use {@link #builder} to customise.
     */
    public VillageOrderGenerator(FreightSettings settings, FreightCatalog catalog) {
        this(builder(settings, catalog));
    }

    public static Builder builder(FreightSettings settings, FreightCatalog catalog) {
        return new Builder(settings, catalog);
    }

    public FreightSettings settings() {
        return settings;
    }

    public FreightCatalog catalog() {
        return catalog;
    }

    // ------------------------------------------------------------------ public generation API

    /** Generates purchase + supply drafts for one village with the default order cap. */
    public List<GeneratedOrder> generate(VillageEconomicProfile profile, long seed) {
        return generate(profile, seed, DEFAULT_MAX_ORDERS);
    }

    /**
     * Generates village purchase + village supply drafts for one village.
     *
     * @param profile   census profile (must be {@link VillageEconomicProfile#isActive() active})
     * @param seed      random seed; same inputs + same seed give identical output
     * @param maxOrders hard upper bound of returned orders ({@code <= 0} yields an empty list)
     */
    public List<GeneratedOrder> generate(VillageEconomicProfile profile, long seed, int maxOrders) {
        Objects.requireNonNull(profile, "profile");
        if (maxOrders <= 0 || !profile.isActive()) {
            return List.of();
        }
        Random random = new Random(seed);
        long fare = currentOrderFare();

        List<Pool> supplyPools = buildPools(templates.supplyTemplates(profile), profile,
                OrderKind.VILLAGE_SUPPLY, catalog);
        List<Pool> demandPoolsUnfiltered = buildPools(templates.demandTemplates(profile), profile,
                OrderKind.VILLAGE_PURCHASE, catalog);
        if (supplyPools.isEmpty() && demandPoolsUnfiltered.isEmpty()) {
            return List.of();
        }

        int target = targetOrderCount(profile, maxOrders);
        int supplyWanted;
        int demandWanted;
        if (supplyPools.isEmpty()) {
            supplyWanted = 0;
            demandWanted = target;
        } else if (demandPoolsUnfiltered.isEmpty()) {
            supplyWanted = target;
            demandWanted = 0;
        } else {
            supplyWanted = Math.max(1, target / 2);
            demandWanted = Math.max(0, target - supplyWanted);
        }

        List<GeneratedOrder> result = new ArrayList<>();
        int[] counter = {0};
        Set<String> soldItems = new HashSet<>();

        List<GeneratedOrder> supplyOrders = generateSingleVillageSide(OrderKind.VILLAGE_SUPPLY, supplyPools,
                supplyWanted, profile, random, fare, counter, soldItems);
        result.addAll(supplyOrders);

        // Supply wins: an item the village actually sells is never bought at the same time.
        List<Pool> demandPools = filterDemandPools(demandPoolsUnfiltered, soldItems);
        result.addAll(generateSingleVillageSide(OrderKind.VILLAGE_PURCHASE, demandPools, demandWanted, profile,
                random, fare, counter, null));
        return List.copyOf(result);
    }

    /**
     * Generates the single-village orders plus village-to-village orders where
     * this village is the origin (seller) and one of {@code peers} is the
     * destination (buyer). All orders count against {@code maxOrders}; up to a
     * small reserve is kept for village-to-village orders when peers are given.
     */
    public List<GeneratedOrder> generate(VillageEconomicProfile profile, List<VillageEconomicProfile> peers,
                                         long seed, int maxOrders) {
        Objects.requireNonNull(profile, "profile");
        if (maxOrders <= 0 || !profile.isActive()) {
            return List.of();
        }
        List<VillageEconomicProfile> candidates = new ArrayList<>();
        if (peers != null) {
            for (VillageEconomicProfile peer : peers) {
                if (peer != null && !peer.villageId().equals(profile.villageId()) && peer.isActive()) {
                    candidates.add(peer);
                }
            }
        }
        if (candidates.isEmpty()) {
            return generate(profile, seed, maxOrders);
        }
        int reserve = Math.min(maxOrders / 2, 2);
        int singleCap = Math.max(1, maxOrders - reserve);
        List<GeneratedOrder> result = new ArrayList<>(generate(profile, seed, singleCap));
        int remaining = maxOrders - result.size();
        for (int i = 0; i < candidates.size() && remaining > 0; i++) {
            VillageEconomicProfile peer = candidates.get(i);
            long pairSeed = seed * 31L + (i + 1L) * 1_000_003L + peer.villageId().hashCode();
            List<GeneratedOrder> v2v = generateVillageToVillage(profile, peer, pairSeed, remaining);
            result.addAll(v2v);
            remaining -= v2v.size();
        }
        return List.copyOf(result);
    }

    /**
     * Generates one village-to-village order batch from {@code seller} to
     * {@code buyer}. Both villages must be active, distinct and share at least
     * one joined market. Items are the intersection of the seller's supply
     * pools (catalog-valid) and the buyer's demand pools after removing what the
     * buyer itself sells. Returns an empty list when anything is missing.
     *
     * @param seed      random seed for this pair
     * @param maxOrders hard upper bound of returned orders
     */
    public List<GeneratedOrder> generateVillageToVillage(VillageEconomicProfile seller, VillageEconomicProfile buyer,
                                                         long seed, int maxOrders) {
        Objects.requireNonNull(seller, "seller");
        Objects.requireNonNull(buyer, "buyer");
        if (maxOrders <= 0 || !seller.isActive() || !buyer.isActive()) {
            return List.of();
        }
        if (seller.villageId().equals(buyer.villageId())) {
            return List.of();
        }
        Set<String> sharedMarkets = seller.sharedMarkets(buyer);
        if (sharedMarkets.isEmpty()) {
            return List.of();
        }
        Set<String> buyerAddresses = addresses.deliveryAddresses(buyer);
        if (buyerAddresses == null || buyerAddresses.isEmpty()) {
            return List.of();
        }

        // What the buyer itself sells is never something it buys.
        List<Pool> buyerSupplyPools = buildPools(templates.supplyTemplates(buyer), buyer,
                OrderKind.VILLAGE_SUPPLY, catalog);
        Set<String> buyerSold = new HashSet<>();
        for (Pool pool : buyerSupplyPools) {
            for (TemplateEntry entry : pool.entries()) {
                buyerSold.add(entry.itemId());
            }
        }
        List<Pool> buyerDemandPools = filterDemandPools(buildPools(templates.demandTemplates(buyer), buyer,
                OrderKind.VILLAGE_PURCHASE, catalog), buyerSold);
        Set<String> wantedByBuyer = new HashSet<>();
        for (Pool pool : buyerDemandPools) {
            for (TemplateEntry entry : pool.entries()) {
                wantedByBuyer.add(entry.itemId());
            }
        }
        if (wantedByBuyer.isEmpty()) {
            return List.of();
        }

        // Seller supply pools restricted to items the buyer wants.
        List<Pool> sellerPools = buildPools(templates.supplyTemplates(seller), seller,
                OrderKind.VILLAGE_SUPPLY, catalog);
        List<Pool> matched = new ArrayList<>();
        for (Pool pool : sellerPools) {
            List<TemplateEntry> filtered = new ArrayList<>();
            for (TemplateEntry entry : pool.entries()) {
                if (wantedByBuyer.contains(entry.itemId())) {
                    filtered.add(entry);
                }
            }
            if (!filtered.isEmpty()) {
                matched.add(new Pool(pool.template(), pool.weight(), List.copyOf(filtered)));
            }
        }
        if (matched.isEmpty()) {
            return List.of();
        }

        Random random = new Random(seed);
        long fare = currentOrderFare();
        int pairTarget = Math.min(maxOrders, Math.min(MAX_V2V_ORDERS_PER_PAIR,
                1 + Math.min(seller.population(), buyer.population()) / 24));
        PoolBag poolBag = new PoolBag(matched, random);
        Map<String, EntryBag> entryBags = new HashMap<>();
        List<GeneratedOrder> out = new ArrayList<>();
        int attempts = 0;
        int maxAttempts = pairTarget * 4 + 8;
        PricingSide side = PricingSide.VILLAGE_SELLS;
        TradeEntityRef buyerRef = buyer.villageRef();
        TradeEntityRef sellerRef = seller.villageRef();
        while (out.size() < pairTarget && attempts < maxAttempts) {
            attempts++;
            Pool pool = poolBag.next();
            EntryBag bag = entryBags.computeIfAbsent(pool.template().id(),
                    key -> new EntryBag(pool.entries(), random));
            List<GeneratedLine> lines = pickLines(pool, bag, seller.population(), side, random);
            if (lines.isEmpty()) {
                continue;
            }
            long goodsTotal = sumLines(lines);
            String draftId = "draft-" + seller.villageId() + "-v2v-" + buyer.villageId() + "-" + out.size();
            String templateId = "v2v:" + pool.template().id();
            VillageProfession profession = pool.template().profession() == null
                    ? VillageProfession.NONE
                    : pool.template().profession();
            out.add(new GeneratedOrder(draftId, OrderKind.VILLAGE_TO_VILLAGE, templateId, profession,
                    buyerRef, sellerRef, lines, goodsTotal, fare, buyerAddresses, sharedMarkets, createdAtMillis));
        }
        return List.copyOf(out);
    }

    // ------------------------------------------------------------------ policies (static helpers)

    /**
     * Target number of single-village orders: {@code 2 + population / 12 +
     * min(4, distinctEmployedProfessions)}, clamped to {@code maxOrders}.
     * Inactive profiles or {@code maxOrders <= 0} yield 0.
     */
    public static int targetOrderCount(VillageEconomicProfile profile, int maxOrders) {
        Objects.requireNonNull(profile, "profile");
        if (maxOrders <= 0 || !profile.isActive()) {
            return 0;
        }
        int professionBonus = Math.min(MAX_PROFESSION_ORDER_BONUS, profile.distinctEmployedProfessions());
        long raw = (long) BASE_ORDERS + (long) (profile.population() / POPULATION_PER_EXTRA_ORDER) + professionBonus;
        return (int) Math.min((long) maxOrders, raw);
    }

    /**
     * Batch quantity scale derived from population: {@code 1.0} up to
     * {@code 2.0} (reached at 100 residents). Never affects unit prices.
     */
    public static double batchScale(int population) {
        if (population <= 0) {
            return 1.0d;
        }
        double ratio = Math.min(population, 100) / 100.0d;
        return 1.0d + ratio * (MAX_BATCH_SCALE - 1.0d);
    }

    /**
     * Suggested village-to-village backlog for a village: {@code 8 + population / 2},
     * capped by {@code settings.villageOutboundQueueLimit()} (and 0 when the
     * profile is inactive). This is the queue depth the village wants to keep
     * pending; it never exceeds the configured queue capacity.
     */
    public static int recommendedQueueDepth(VillageEconomicProfile profile, FreightSettings settings) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(settings, "settings");
        int cap = settings.villageOutboundQueueLimit();
        if (cap <= 0 || !profile.isActive()) {
            return 0;
        }
        long wanted = 8L + (long) (profile.population() / 2);
        return (int) Math.min((long) cap, wanted);
    }

    // ------------------------------------------------------------------ internals

    private long currentOrderFare() {
        if (fareCalculator == null) {
            return 0L;
        }
        return fareCalculator.orderFare(routeDistance, routeFatigue);
    }

    private List<GeneratedOrder> generateSingleVillageSide(OrderKind kind, List<Pool> pools, int wanted,
                                                           VillageEconomicProfile profile, Random random,
                                                           long fare, int[] counter, Set<String> generatedItems) {
        List<GeneratedOrder> out = new ArrayList<>();
        if (wanted <= 0 || pools.isEmpty()) {
            return out;
        }
        PricingSide side = kind == OrderKind.VILLAGE_SUPPLY
                ? PricingSide.VILLAGE_SELLS
                : PricingSide.VILLAGE_BUYS;
        PoolBag poolBag = new PoolBag(pools, random);
        Map<String, EntryBag> entryBags = new HashMap<>();
        int attempts = 0;
        int maxAttempts = wanted * 4 + 8;
        while (out.size() < wanted && attempts < maxAttempts) {
            attempts++;
            Pool pool = poolBag.next();
            EntryBag bag = entryBags.computeIfAbsent(pool.template().id(),
                    key -> new EntryBag(pool.entries(), random));
            List<GeneratedLine> lines = pickLines(pool, bag, profile.population(), side, random);
            if (lines.isEmpty()) {
                continue;
            }
            TradeEntityRef buyer;
            TradeEntityRef seller;
            Set<String> deliveryAddresses;
            if (kind == OrderKind.VILLAGE_PURCHASE) {
                Set<String> resolved = addresses.deliveryAddresses(profile);
                if (resolved == null || resolved.isEmpty()) {
                    continue; // nowhere to deliver a purchase without a receiving-box address
                }
                buyer = profile.villageRef();
                seller = null;
                deliveryAddresses = resolved;
            } else {
                buyer = null;
                seller = profile.villageRef();
                deliveryAddresses = Set.of();
            }
            long goodsTotal = sumLines(lines);
            String draftId = "draft-" + profile.villageId() + "-" + (counter[0]++);
            VillageProfession profession = pool.template().profession() == null
                    ? VillageProfession.NONE
                    : pool.template().profession();
            out.add(new GeneratedOrder(draftId, kind, pool.template().id(), profession, buyer, seller, lines,
                    goodsTotal, fare, deliveryAddresses, profile.joinedMarkets(), createdAtMillis));
            if (generatedItems != null) {
                for (GeneratedLine line : lines) {
                    generatedItems.add(line.itemId());
                }
            }
        }
        return out;
    }

    /**
     * Picks up to {@code min(3, settings.orderMaxLines(), pool size)} distinct
     * lines from the pool's shuffled bag, scaling quantities by population and
     * trimming them so the order total stays within {@code maxOrderValue}.
     */
    private List<GeneratedLine> pickLines(Pool pool, EntryBag bag, int population, PricingSide side,
                                          Random random) {
        int maxLines = Math.min(MAX_LINES_PER_ORDER, settings.orderMaxLines());
        int lineTarget = Math.min(maxLines, pool.entries().size());
        if (lineTarget <= 0) {
            return List.of();
        }
        long maxOrderValue = settings.maxOrderValue();
        if (maxOrderValue <= 0L) {
            return List.of();
        }
        List<GeneratedLine> lines = new ArrayList<>(lineTarget);
        Set<String> usedItems = new HashSet<>();
        long total = 0L;
        int draws = 0;
        int maxDraws = pool.entries().size() * 2 + 2;
        while (lines.size() < lineTarget && draws < maxDraws) {
            draws++;
            TemplateEntry entry = bag.next();
            if (!usedItems.add(entry.itemId())) {
                continue;
            }
            Optional<ItemValueSpec> spec = catalog.spec(entry.itemId());
            if (spec.isEmpty()) {
                continue;
            }
            long unitPrice = catalog.pricing().unitPrice(spec.get(), side);
            if (unitPrice <= 0L) {
                continue;
            }
            long budget = maxOrderValue - total;
            if (budget < unitPrice) {
                continue;
            }
            long affordable = budget / unitPrice;
            int rolled = rollQuantity(entry, population, random);
            int quantity = (int) Math.min((long) rolled, affordable);
            if (quantity <= 0) {
                continue;
            }
            long lineTotal = Math.multiplyExact(unitPrice, (long) quantity);
            lines.add(new GeneratedLine(entry.itemId(), quantity, unitPrice, lineTotal));
            total += lineTotal;
        }
        return lines;
    }

    private static int rollQuantity(TemplateEntry entry, int population, Random random) {
        double scale = batchScale(population);
        int min = Math.max(1, (int) Math.round(entry.minQuantity() * scale));
        int max = Math.max(min, (int) Math.round(entry.maxQuantity() * scale));
        if (min == max) {
            return min;
        }
        return min + random.nextInt(max - min + 1);
    }

    private static long sumLines(List<GeneratedLine> lines) {
        long sum = 0L;
        for (GeneratedLine line : lines) {
            sum = Math.addExact(sum, line.lineTotal());
        }
        return sum;
    }

    private static List<Pool> buildPools(List<TradeTemplate> source, VillageEconomicProfile profile,
                                         OrderKind expectedKind, FreightCatalog catalog) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        List<Pool> pools = new ArrayList<>();
        for (TradeTemplate template : source) {
            if (template == null || template.kind() != expectedKind) {
                continue;
            }
            if (!isApplicable(template, profile)) {
                continue;
            }
            List<TemplateEntry> entries = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (TemplateEntry entry : template.entries()) {
                if (catalog.contains(entry.itemId()) && seen.add(entry.itemId())) {
                    entries.add(entry);
                }
            }
            if (entries.isEmpty()) {
                continue;
            }
            pools.add(new Pool(template, poolWeight(template, profile), List.copyOf(entries)));
        }
        return pools;
    }

    private static boolean isApplicable(TradeTemplate template, VillageEconomicProfile profile) {
        if (template.profession() != null && profile.count(template.profession()) <= 0) {
            return false;
        }
        if (template.biome() != null && profile.biome() != template.biome()) {
            return false;
        }
        return true;
    }

    private static int poolWeight(TradeTemplate template, VillageEconomicProfile profile) {
        int factor = 1;
        if (template.profession() != null) {
            factor = Math.max(1, Math.min(POOL_WEIGHT_CAP, profile.count(template.profession())));
        }
        int weight = (int) Math.min((long) POOL_WEIGHT_CAP, (long) template.weight() * factor);
        return Math.max(1, weight);
    }

    private static List<Pool> filterDemandPools(List<Pool> pools, Set<String> excludedItems) {
        if (pools.isEmpty()) {
            return List.of();
        }
        if (excludedItems.isEmpty()) {
            // These private pool lists are only iterated by callers; avoid a copy when nothing is excluded.
            return pools;
        }
        List<Pool> filteredPools = new ArrayList<>();
        for (Pool pool : pools) {
            List<TemplateEntry> kept = new ArrayList<>();
            for (TemplateEntry entry : pool.entries()) {
                if (!excludedItems.contains(entry.itemId())) {
                    kept.add(entry);
                }
            }
            if (!kept.isEmpty()) {
                filteredPools.add(new Pool(pool.template(), pool.weight(), List.copyOf(kept)));
            }
        }
        return filteredPools;
    }

    private record Pool(TradeTemplate template, int weight, List<TemplateEntry> entries) {
    }

    /** Weighted bag of pools: every pool is drawn once per cycle before any pool repeats. */
    private static final class PoolBag {
        private final List<Pool> pools;
        private final Random random;
        private final List<Pool> bag = new ArrayList<>();

        private PoolBag(List<Pool> pools, Random random) {
            this.pools = pools;
            this.random = random;
        }

        private Pool next() {
            if (bag.isEmpty()) {
                for (Pool pool : pools) {
                    for (int i = 0; i < pool.weight(); i++) {
                        bag.add(pool);
                    }
                }
                Collections.shuffle(bag, random);
            }
            return bag.remove(bag.size() - 1);
        }
    }

    /** Shuffled bag of distinct template entries; refills (reshuffles) only when exhausted. */
    private static final class EntryBag {
        private final List<TemplateEntry> entries;
        private final Random random;
        private final Deque<TemplateEntry> bag = new ArrayDeque<>();
        private final List<TemplateEntry> cycle;

        private EntryBag(List<TemplateEntry> entries, Random random) {
            this.entries = entries;
            this.random = random;
            this.cycle = new ArrayList<>(entries);
        }

        private TemplateEntry next() {
            if (bag.isEmpty()) {
                cycle.clear();
                cycle.addAll(entries);
                Collections.shuffle(cycle, random);
                bag.addAll(cycle);
            }
            return bag.pollFirst();
        }
    }

    /** Builder for {@link VillageOrderGenerator}. */
    public static final class Builder {
        private final FreightSettings settings;
        private FreightCatalog catalog;
        private OrderTemplateProvider templates = DefaultOrderTemplates.INSTANCE;
        private VillageAddressResolver addresses = VillageAddressResolver.placeholders();
        private FreightFareCalculator fareCalculator;
        private double routeDistance;
        private double routeFatigue;
        private long createdAtMillis;

        private Builder(FreightSettings settings, FreightCatalog catalog) {
            this.settings = Objects.requireNonNull(settings, "settings");
            this.catalog = Objects.requireNonNull(catalog, "catalog");
        }

        /** Template provider (default {@link DefaultOrderTemplates#INSTANCE}). */
        public Builder templates(OrderTemplateProvider templates) {
            this.templates = Objects.requireNonNull(templates, "templates");
            return this;
        }

        /** Address resolver for village delivery addresses (default placeholders). */
        public Builder addresses(VillageAddressResolver addresses) {
            this.addresses = Objects.requireNonNull(addresses, "addresses");
            return this;
        }

        /**
         * Enables per-order freight fares via {@code calculator} for a route of
         * {@code distance} blocks with repeated-route {@code fatigue}. Passing a
         * {@code null} calculator disables fares (fee 0).
         */
        public Builder fares(FreightFareCalculator calculator, double distance, double fatigue) {
            this.fareCalculator = calculator;
            this.routeDistance = distance;
            this.routeFatigue = fatigue;
            return this;
        }

        /** Timestamp stamped on generated drafts (default 0). */
        public Builder createdAt(long createdAtMillis) {
            this.createdAtMillis = createdAtMillis;
            return this;
        }

        public VillageOrderGenerator build() {
            Objects.requireNonNull(catalog, "catalog");
            return new VillageOrderGenerator(this);
        }
    }
}
