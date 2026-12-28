package com.experiencedbutter.villagetransit.freight.state;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightPackage;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.NameRegistry;
import com.experiencedbutter.villagetransit.freight.TradeOrganization;
import com.experiencedbutter.villagetransit.freight.persist.FreightPersistence;
import com.experiencedbutter.villagetransit.freight.persist.FreightStateCodec;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Pure-Java, versioned JSON persistence for the whole {@link FreightState}
 * aggregate. Single objects (names, addresses, organizations, orders, packages)
 * are delegated to {@link FreightStateCodec}, so every embedded document keeps
 * its own {@code schemaVersion} and full domain validation.
 *
 * <p>Top-level document shape:</p>
 * <pre>{@code
 * {
 *   "schemaVersion": 1,
 *   "names":         { "schemaVersion": 1, "entries":  [ ... ] },
 *   "addresses":     { "schemaVersion": 1, "bindings": [ ... ] },
 *   "markets":       [ { "id", "name", "ownerPlayerId", "createdAtMillis",
 *                        "memberOrganizationIds", "joinedVillageIds" } ],
 *   "organizations": [ { "schemaVersion": 1, "id", "name", "leaderId", ... } ],
 *   "orders":        [ { "schemaVersion": 1, "id", ... } ],
 *   "packages":      [ { "schemaVersion": 1, "packageId", ... } ]
 * }
 * }</pre>
 *
 * <p>Insertion order is preserved for every list and for the membership
 * collections. The organization &lt;-&gt; market reverse relation is not stored
 * separately; it is rebuilt from {@code markets[].memberOrganizationIds}.</p>
 *
 * <p>Defaults for absent optional data:</p>
 * <ul>
 *   <li>missing/null {@code names} or {@code addresses} become empty registries;</li>
 *   <li>missing/null {@code markets}, {@code organizations}, {@code orders} or
 *       {@code packages} become empty lists;</li>
 *   <li>missing/null {@code memberOrganizationIds} or {@code joinedVillageIds}
 *       become empty sets.</li>
 * </ul>
 *
 * <p>Every structural or referential problem raises
 * {@link IllegalArgumentException} with a descriptive message: malformed JSON,
 * a non-object root, a missing/non-integral/unsupported top-level
 * {@code schemaVersion}, invalid embedded documents, missing required market
 * fields, duplicate market/organization/order/package ids, duplicate names,
 * membership in an unknown organization, or a market/organization name that
 * contradicts an existing {@link NameRegistry} entry (for example an active
 * entry owned by someone else or a still-cooling name).</p>
 *
 * <p>The returned {@link FreightState} uses the supplied {@link FreightSettings}
 * to validate restored orders ({@code orderMaxLines}); a null settings argument
 * is rejected.</p>
 */
public final class FreightStatePersistence {

    /** Schema version written at the top level of every {@link FreightState} document. */
    public static final int SCHEMA_VERSION = FreightPersistence.SCHEMA_VERSION;

    private static final String TYPE = "FreightState";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private FreightStatePersistence() {
    }

    // ------------------------------------------------------------------ write

    public static String toJson(FreightState state) {
        if (state == null) {
            throw new IllegalArgumentException("state must not be null");
        }
        FreightStateDto dto = new FreightStateDto();
        dto.schemaVersion = SCHEMA_VERSION;
        dto.names = JsonParser.parseString(FreightStateCodec.toJson(state.names()));
        dto.addresses = JsonParser.parseString(FreightStateCodec.toJson(state.addresses()));
        Map<String, Market> markets = state.markets();
        dto.markets = new ArrayList<>(markets.size());
        for (Market market : markets.values()) {
            MarketDto m = new MarketDto();
            m.id = market.id();
            m.name = market.name();
            m.ownerPlayerId = market.ownerPlayerId();
            m.createdAtMillis = market.createdAtMillis();
            m.memberOrganizationIds = new ArrayList<>(market.memberOrganizationIds());
            m.joinedVillageIds = new ArrayList<>(market.joinedVillageIds());
            dto.markets.add(m);
        }
        Map<String, TradeOrganization> organizations = state.organizations();
        dto.organizations = new ArrayList<>(organizations.size());
        for (TradeOrganization organization : organizations.values()) {
            dto.organizations.add(JsonParser.parseString(FreightStateCodec.toJson(organization)));
        }
        Map<String, FreightOrder> orders = state.orders();
        dto.orders = new ArrayList<>(orders.size());
        for (FreightOrder order : orders.values()) {
            dto.orders.add(JsonParser.parseString(FreightStateCodec.toJson(order)));
        }
        Map<String, FreightPackage> packages = state.packages();
        dto.packages = new ArrayList<>(packages.size());
        for (FreightPackage pkg : packages.values()) {
            dto.packages.add(JsonParser.parseString(FreightStateCodec.toJson(pkg)));
        }
        return GSON.toJson(dto);
    }

    // ------------------------------------------------------------------ read

    public static FreightState fromJson(String json, FreightSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("settings must not be null");
        }
        JsonObject root = parseRoot(json);
        validateMarketNumericFields(root);
        final FreightStateDto dto;
        try {
            dto = GSON.fromJson(root, FreightStateDto.class);
        } catch (JsonParseException | NumberFormatException e) {
            throw new IllegalArgumentException("invalid " + TYPE + " JSON: " + e.getMessage(), e);
        }
        if (dto == null) {
            throw new IllegalArgumentException(TYPE + " JSON did not contain an object");
        }

        NameRegistry names = readNameRegistry(dto.names);
        AddressRegistry addresses = readAddressRegistry(dto.addresses);
        FreightState state = new FreightState(names, addresses);

        readOrganizations(dto.organizations, state);
        readMarkets(dto.markets, state);
        readOrders(dto.orders, settings, state);
        readPackages(dto.packages, state);
        validateNameRegistryAgreement(state);
        return state;
    }

    /**
     * Gson reports a malformed numeric value without the JSON path, so validate the
     * market timestamp type first and keep the error actionable (path + field name).
     */
    private static void validateMarketNumericFields(JsonObject root) {
        JsonElement markets = root.get("markets");
        if (markets == null || markets.isJsonNull()) {
            return;
        }
        if (!markets.isJsonArray()) {
            return; // the DTO pass reports the structural error
        }
        JsonArray marketArray = markets.getAsJsonArray();
        for (int i = 0; i < marketArray.size(); i++) {
            JsonElement element = marketArray.get(i);
            if (element == null || !element.isJsonObject()) {
                continue;
            }
            JsonObject market = element.getAsJsonObject();
            JsonElement value = market.get("createdAtMillis");
            if (value == null) {
                continue;
            }
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                throw new IllegalArgumentException("invalid " + TYPE + " JSON markets[" + i
                        + "].createdAtMillis must be a number");
            }
        }
    }

    private static NameRegistry readNameRegistry(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return new NameRegistry();
        }
        try {
            return FreightStateCodec.fromJsonNameRegistry(GSON.toJson(element));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid " + TYPE + " JSON field 'names': " + e.getMessage(), e);
        }
    }

    private static AddressRegistry readAddressRegistry(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return new AddressRegistry();
        }
        try {
            return FreightStateCodec.fromJsonAddressRegistry(GSON.toJson(element));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid " + TYPE + " JSON field 'addresses': " + e.getMessage(), e);
        }
    }

    private static void readOrganizations(List<JsonElement> elements, FreightState state) {
        if (elements == null) {
            return;
        }
        for (int i = 0; i < elements.size(); i++) {
            JsonElement element = elements.get(i);
            if (element == null || element.isJsonNull() || !element.isJsonObject()) {
                throw new IllegalArgumentException(TYPE + " JSON organizations[" + i + "] must be an object");
            }
            TradeOrganization organization;
            try {
                organization = FreightStateCodec.fromJsonOrganization(GSON.toJson(element));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("invalid organization at organizations[" + i + "]: "
                        + e.getMessage(), e);
            }
            StateResult result = state.putOrganization(organization);
            if (!result.success()) {
                throw new IllegalArgumentException(TYPE + " JSON organizations[" + i + "] rejected ("
                        + result.reason() + "): " + organization.id());
            }
        }
    }

    private static void readMarkets(List<MarketDto> elements, FreightState state) {
        if (elements == null) {
            return;
        }
        for (int i = 0; i < elements.size(); i++) {
            MarketDto m = elements.get(i);
            String path = "markets[" + i + "]";
            if (m == null) {
                throw new IllegalArgumentException(TYPE + " JSON " + path + " must be an object");
            }
            String id = requiredString(m.id, path + ".id");
            String name = requiredString(m.name, path + ".name");
            String ownerPlayerId = requiredString(m.ownerPlayerId, path + ".ownerPlayerId");
            long createdAtMillis = requiredLong(m.createdAtMillis, path + ".createdAtMillis");
            LinkedHashSet<String> organizationIds = optionalStringSet(m.memberOrganizationIds,
                    path + ".memberOrganizationIds");
            LinkedHashSet<String> villageIds = optionalStringSet(m.joinedVillageIds, path + ".joinedVillageIds");
            Market market;
            try {
                market = Market.restore(id, name, ownerPlayerId, createdAtMillis, organizationIds, villageIds);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("invalid market at " + path + ": " + e.getMessage(), e);
            }
            StateResult result = state.putMarket(market);
            if (!result.success()) {
                throw new IllegalArgumentException(TYPE + " JSON " + path + " rejected (" + result.reason()
                        + "): " + market.id());
            }
        }
    }

    private static void readOrders(List<JsonElement> elements, FreightSettings settings, FreightState state) {
        if (elements == null) {
            return;
        }
        for (int i = 0; i < elements.size(); i++) {
            JsonElement element = elements.get(i);
            if (element == null || element.isJsonNull() || !element.isJsonObject()) {
                throw new IllegalArgumentException(TYPE + " JSON orders[" + i + "] must be an object");
            }
            FreightOrder order;
            try {
                order = FreightStateCodec.fromJsonOrder(GSON.toJson(element), settings);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("invalid order at orders[" + i + "]: " + e.getMessage(), e);
            }
            if (!state.putOrder(order)) {
                throw new IllegalArgumentException(TYPE + " JSON contains duplicate order id: " + order.id());
            }
        }
    }

    private static void readPackages(List<JsonElement> elements, FreightState state) {
        if (elements == null) {
            return;
        }
        for (int i = 0; i < elements.size(); i++) {
            JsonElement element = elements.get(i);
            if (element == null || element.isJsonNull() || !element.isJsonObject()) {
                throw new IllegalArgumentException(TYPE + " JSON packages[" + i + "] must be an object");
            }
            FreightPackage pkg;
            try {
                pkg = FreightStateCodec.fromJsonPackage(GSON.toJson(element));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("invalid package at packages[" + i + "]: " + e.getMessage(), e);
            }
            if (!state.putPackage(pkg)) {
                throw new IllegalArgumentException(TYPE + " JSON contains duplicate package id: " + pkg.packageId());
            }
        }
    }

    /**
     * If the restored name registry already contains an entry for a market or
     * organization name, that entry must agree with the live object: active,
     * matching kind and same owner. Absent entries are tolerated because
     * {@link FreightState#putMarket}/{@link FreightState#putOrganization} can
     * import objects without reserving names.
     */
    private static void validateNameRegistryAgreement(FreightState state) {
        NameRegistry names = state.names();
        for (Market market : state.markets().values()) {
            Optional<NameRegistry.Entry> entry = names.find(market.name());
            if (entry.isPresent()) {
                NameRegistry.Entry e = entry.get();
                if (!e.active() || e.kind() != NameRegistry.Kind.MARKET
                        || !e.ownerId().equals(market.ownerPlayerId())) {
                    throw new IllegalArgumentException(TYPE + " JSON market " + market.id()
                            + " conflicts with name registry entry for '" + e.normalized() + "'");
                }
            }
        }
        for (TradeOrganization organization : state.organizations().values()) {
            Optional<NameRegistry.Entry> entry = names.find(organization.name());
            if (entry.isPresent()) {
                NameRegistry.Entry e = entry.get();
                if (!e.active() || e.kind() != NameRegistry.Kind.ORGANIZATION
                        || !e.ownerId().equals(organization.leaderId())) {
                    throw new IllegalArgumentException(TYPE + " JSON organization " + organization.id()
                            + " conflicts with name registry entry for '" + e.normalized() + "'");
                }
            }
        }
    }

    // ------------------------------------------------------------------ validation helpers

    private static JsonObject parseRoot(String json) {
        if (json == null) {
            throw new IllegalArgumentException(TYPE + " JSON must not be null");
        }
        final JsonElement element;
        try {
            element = JsonParser.parseString(json);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("invalid JSON for " + TYPE + ": " + e.getMessage(), e);
        }
        if (element == null || !element.isJsonObject()) {
            throw new IllegalArgumentException(TYPE + " JSON root must be an object");
        }
        JsonObject root = element.getAsJsonObject();
        requireSupportedSchema(root);
        return root;
    }

    private static void requireSupportedSchema(JsonObject root) {
        JsonElement versionElement = root.get(FreightPersistence.FIELD_SCHEMA_VERSION);
        if (versionElement == null || versionElement.isJsonNull()) {
            throw new IllegalArgumentException(TYPE + " JSON is missing required field '"
                    + FreightPersistence.FIELD_SCHEMA_VERSION + "'");
        }
        if (!versionElement.isJsonPrimitive() || !versionElement.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(TYPE + " JSON field '"
                    + FreightPersistence.FIELD_SCHEMA_VERSION + "' must be an integer");
        }
        String raw = versionElement.getAsString();
        if (!isIntegerLiteral(raw)) {
            throw new IllegalArgumentException(TYPE + " JSON field '"
                    + FreightPersistence.FIELD_SCHEMA_VERSION + "' must be an integer: " + raw);
        }
        final int version;
        try {
            version = Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(TYPE + " JSON field '"
                    + FreightPersistence.FIELD_SCHEMA_VERSION + "' is out of range: " + raw, e);
        }
        if (version != SCHEMA_VERSION) {
            throw new IllegalArgumentException("unsupported schemaVersion " + version + " in " + TYPE
                    + " JSON (supported: " + SCHEMA_VERSION + ")");
        }
    }

    /** Checks the exact ASCII integer syntax without compiling a regex per document. */
    private static boolean isIntegerLiteral(String value) {
        int length = value.length();
        if (length == 0) {
            return false;
        }
        int start = value.charAt(0) == '-' ? 1 : 0;
        if (start == length) {
            return false;
        }
        for (int i = start; i < length; i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static String requiredString(String value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(TYPE + " JSON is missing required field '" + field + "'");
        }
        if (value.isBlank()) {
            throw new IllegalArgumentException(TYPE + " JSON field '" + field + "' must not be blank");
        }
        return value;
    }

    private static long requiredLong(Long value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(TYPE + " JSON is missing required field '" + field + "'");
        }
        return value;
    }

    private static LinkedHashSet<String> optionalStringSet(List<String> values, String field) {
        if (values == null) {
            return new LinkedHashSet<>();
        }
        LinkedHashSet<String> set = new LinkedHashSet<>(values.size());
        for (String value : values) {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(TYPE + " JSON field '" + field
                        + "' must not contain blank entries");
            }
            String trimmed = value.trim();
            if (!set.add(trimmed)) {
                throw new IllegalArgumentException(TYPE + " JSON field '" + field
                        + "' contains duplicate entry: " + trimmed);
            }
        }
        return set;
    }

    // ------------------------------------------------------------------ DTOs

    private static final class FreightStateDto {
        Integer schemaVersion;
        JsonElement names;
        JsonElement addresses;
        List<MarketDto> markets;
        List<JsonElement> organizations;
        List<JsonElement> orders;
        List<JsonElement> packages;
    }

    private static final class MarketDto {
        String id;
        String name;
        String ownerPlayerId;
        Long createdAtMillis;
        List<String> memberOrganizationIds;
        List<String> joinedVillageIds;
    }
}
