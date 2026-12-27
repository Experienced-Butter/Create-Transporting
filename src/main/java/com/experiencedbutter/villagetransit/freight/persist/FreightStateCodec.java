package com.experiencedbutter.villagetransit.freight.persist;

import com.experiencedbutter.villagetransit.freight.AddressRegistry;
import com.experiencedbutter.villagetransit.freight.CarrierRef;
import com.experiencedbutter.villagetransit.freight.FreightOrder;
import com.experiencedbutter.villagetransit.freight.FreightPackage;
import com.experiencedbutter.villagetransit.freight.FreightSettings;
import com.experiencedbutter.villagetransit.freight.NameRegistry;
import com.experiencedbutter.villagetransit.freight.OrderLine;
import com.experiencedbutter.villagetransit.freight.OrderPaymentMode;
import com.experiencedbutter.villagetransit.freight.OrderStatus;
import com.experiencedbutter.villagetransit.freight.TradeEntityRef;
import com.experiencedbutter.villagetransit.freight.TradeOrganization;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java, versioned Gson codec for the v0.4 freight core objects
 * ({@link NameRegistry}, {@link AddressRegistry}, {@link FreightOrder},
 * {@link FreightPackage}, {@link TradeOrganization}).
 *
 * <p>Design notes:</p>
 * <ul>
 *   <li>Every document is a JSON object with a top-level
 *       {@code schemaVersion} equal to {@link FreightPersistence#SCHEMA_VERSION}.</li>
 *   <li>Serialization goes through explicit DTO classes with boxed primitives and
 *       string enum names. No records are handed to Gson's reflective adapter, so
 *       behaviour does not depend on record support or platform defaults.</li>
 *   <li>Deserialization validates the root/schema first, then delegates to the
 *       domain {@code restore} methods so all domain invariants still apply.</li>
 *   <li>Malformed JSON, a wrong root type, a missing/unsupported schema version,
 *       missing required fields or invalid enum names all raise
 *       {@link IllegalArgumentException} with a descriptive message.</li>
 *   <li>Absent optional fields fall back to documented defaults:
 *       {@code shippedAtMillis}, {@code inTransitAtMillis}, {@code firstCarrier},
 *       {@code lockedOrganizationId} become {@code null};
 *       {@code weightSnapshotBasisPoints} becomes empty;
 *       {@code autoAcceptRules} becomes disabled; {@code dissolved} becomes false;
 *       a missing {@code entries}/{@code bindings} array is an empty registry.</li>
 * </ul>
 *
 * <p>Thread-safe: the codec is stateless apart from a shared immutable Gson instance.</p>
 */
public final class FreightStateCodec {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static final String TYPE_NAME_REGISTRY = "NameRegistry";
    private static final String TYPE_ADDRESS_REGISTRY = "AddressRegistry";
    private static final String TYPE_ORDER = "FreightOrder";
    private static final String TYPE_PACKAGE = "FreightPackage";
    private static final String TYPE_ORGANIZATION = "TradeOrganization";

    private FreightStateCodec() {
    }

    // ------------------------------------------------------------------ NameRegistry

    public static String toJson(NameRegistry registry) {
        if (registry == null) {
            throw new IllegalArgumentException("registry must not be null");
        }
        Map<String, NameRegistry.Entry> snapshot = registry.snapshot();
        NameRegistryDto dto = new NameRegistryDto();
        dto.schemaVersion = FreightPersistence.SCHEMA_VERSION;
        dto.entries = new ArrayList<>(snapshot.size());
        for (NameRegistry.Entry entry : snapshot.values()) {
            NameEntryDto e = new NameEntryDto();
            e.displayName = entry.displayName();
            e.normalized = entry.normalized();
            e.kind = entry.kind().name();
            e.ownerId = entry.ownerId();
            e.active = entry.active();
            e.cooldownUntilMillis = entry.cooldownUntilMillis();
            e.updatedAtMillis = entry.updatedAtMillis();
            dto.entries.add(e);
        }
        return GSON.toJson(dto);
    }

    public static NameRegistry fromJsonNameRegistry(String json) {
        JsonObject root = parseRoot(json, TYPE_NAME_REGISTRY);
        NameRegistryDto dto = readDto(root, NameRegistryDto.class, TYPE_NAME_REGISTRY);
        List<NameRegistry.Entry> entries = dto.entries == null ? new ArrayList<>()
                : new ArrayList<>(dto.entries.size());
        if (dto.entries != null) {
            for (NameEntryDto e : dto.entries) {
                if (e == null) {
                    throw new IllegalArgumentException(TYPE_NAME_REGISTRY + " JSON contains a null entry");
                }
                String displayName = required(e.displayName, "entries[].displayName", TYPE_NAME_REGISTRY);
                String normalized = required(e.normalized, "entries[].normalized", TYPE_NAME_REGISTRY);
                NameRegistry.Kind kind = parseEnum(NameRegistry.Kind.class, e.kind, "entries[].kind",
                        TYPE_NAME_REGISTRY);
                String ownerId = required(e.ownerId, "entries[].ownerId", TYPE_NAME_REGISTRY);
                boolean active = required(e.active, "entries[].active", TYPE_NAME_REGISTRY);
                long cooldownUntilMillis = e.cooldownUntilMillis == null ? 0L : e.cooldownUntilMillis;
                long updatedAtMillis = e.updatedAtMillis == null ? 0L : e.updatedAtMillis;
                entries.add(new NameRegistry.Entry(displayName, normalized, kind, ownerId, active,
                        cooldownUntilMillis, updatedAtMillis));
            }
        }
        return NameRegistry.restoreEntries(entries);
    }

    // ------------------------------------------------------------------ AddressRegistry

    public static String toJson(AddressRegistry registry) {
        if (registry == null) {
            throw new IllegalArgumentException("registry must not be null");
        }
        List<AddressRegistry.Binding> snapshot = registry.snapshot();
        AddressRegistryDto dto = new AddressRegistryDto();
        dto.schemaVersion = FreightPersistence.SCHEMA_VERSION;
        dto.bindings = new ArrayList<>(snapshot.size());
        for (AddressRegistry.Binding binding : snapshot) {
            AddressBindingDto b = new AddressBindingDto();
            b.fullAddress = binding.fullAddress();
            b.market = binding.market();
            b.suffix = binding.suffix();
            b.owner = toDto(binding.owner());
            b.mode = binding.mode().name();
            b.stationId = binding.stationId();
            b.state = binding.state().name();
            b.quarantineUntilMillis = binding.quarantineUntilMillis();
            b.updatedAtMillis = binding.updatedAtMillis();
            dto.bindings.add(b);
        }
        return GSON.toJson(dto);
    }

    public static AddressRegistry fromJsonAddressRegistry(String json) {
        JsonObject root = parseRoot(json, TYPE_ADDRESS_REGISTRY);
        AddressRegistryDto dto = readDto(root, AddressRegistryDto.class, TYPE_ADDRESS_REGISTRY);
        List<AddressRegistry.Binding> bindings = dto.bindings == null ? new ArrayList<>()
                : new ArrayList<>(dto.bindings.size());
        if (dto.bindings != null) {
            for (AddressBindingDto b : dto.bindings) {
                if (b == null) {
                    throw new IllegalArgumentException(TYPE_ADDRESS_REGISTRY + " JSON contains a null binding");
                }
                String fullAddress = required(b.fullAddress, "bindings[].fullAddress", TYPE_ADDRESS_REGISTRY);
                String market = required(b.market, "bindings[].market", TYPE_ADDRESS_REGISTRY);
                String suffix = required(b.suffix, "bindings[].suffix", TYPE_ADDRESS_REGISTRY);
                TradeEntityRef owner = fromDto(b.owner, "bindings[].owner", TYPE_ADDRESS_REGISTRY);
                AddressRegistry.Mode mode = parseEnum(AddressRegistry.Mode.class, b.mode, "bindings[].mode",
                        TYPE_ADDRESS_REGISTRY);
                String stationId = required(b.stationId, "bindings[].stationId", TYPE_ADDRESS_REGISTRY);
                AddressRegistry.State state = parseEnum(AddressRegistry.State.class, b.state, "bindings[].state",
                        TYPE_ADDRESS_REGISTRY);
                long quarantineUntilMillis = b.quarantineUntilMillis == null ? 0L : b.quarantineUntilMillis;
                long updatedAtMillis = b.updatedAtMillis == null ? 0L : b.updatedAtMillis;
                bindings.add(new AddressRegistry.Binding(fullAddress, market, suffix, owner, mode, stationId,
                        state, quarantineUntilMillis, updatedAtMillis));
            }
        }
        return AddressRegistry.restoreBindings(bindings);
    }

    // ------------------------------------------------------------------ FreightOrder

    public static String toJson(FreightOrder order) {
        if (order == null) {
            throw new IllegalArgumentException("order must not be null");
        }
        FreightOrderDto dto = new FreightOrderDto();
        dto.schemaVersion = FreightPersistence.SCHEMA_VERSION;
        dto.id = order.id();
        dto.buyer = toDto(order.buyer());
        dto.seller = order.seller().map(FreightStateCodec::toDto).orElse(null);
        dto.paymentMode = order.paymentMode().name();
        List<OrderLine> orderLines = order.lines();
        dto.lines = new ArrayList<>(orderLines.size());
        for (OrderLine line : orderLines) {
            OrderLineDto l = new OrderLineDto();
            l.itemId = line.itemId();
            l.required = line.required();
            l.delivered = line.delivered();
            dto.lines.add(l);
        }
        dto.deliveryAddresses = new ArrayList<>(order.deliveryAddresses());
        dto.tenderMarkets = new ArrayList<>(order.tenderMarkets());
        dto.goodsTotal = order.goodsTotal();
        dto.freightFee = order.freightFee();
        dto.createdAtMillis = order.createdAtMillis();
        dto.status = order.status().name();
        dto.lockedOrganizationId = order.lockedOrganizationId().orElse(null);
        dto.weightSnapshotBasisPoints = new LinkedHashMap<>(order.weightSnapshotBasisPoints());
        dto.shippedAtMillis = order.shippedAtMillis().orElse(null);
        return GSON.toJson(dto);
    }

    /**
     * Restores an order without enforcing the current {@code orderMaxLines} setting
     * (line count is validated for structural consistency only).
     */
    public static FreightOrder fromJsonOrder(String json) {
        return readOrder(json, null);
    }

    /**
     * Restores an order and validates its line count against
     * {@code settings.orderMaxLines()}.
     */
    public static FreightOrder fromJsonOrder(String json, FreightSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("settings must not be null");
        }
        return readOrder(json, settings);
    }

    private static FreightOrder readOrder(String json, FreightSettings settings) {
        JsonObject root = parseRoot(json, TYPE_ORDER);
        FreightOrderDto dto = readDto(root, FreightOrderDto.class, TYPE_ORDER);
        String id = required(dto.id, "id", TYPE_ORDER);
        TradeEntityRef buyer = fromDto(dto.buyer, "buyer", TYPE_ORDER);
        TradeEntityRef seller = dto.seller == null ? null : fromDto(dto.seller, "seller", TYPE_ORDER);
        OrderPaymentMode paymentMode = parseEnum(OrderPaymentMode.class, dto.paymentMode, "paymentMode", TYPE_ORDER);
        if (dto.lines == null) {
            throw new IllegalArgumentException(TYPE_ORDER + " JSON is missing required field 'lines'");
        }
        List<OrderLine> lines = new ArrayList<>(dto.lines.size());
        for (OrderLineDto l : dto.lines) {
            if (l == null) {
                throw new IllegalArgumentException(TYPE_ORDER + " JSON field 'lines' must not contain null entries");
            }
            String itemId = required(l.itemId, "lines[].itemId", TYPE_ORDER);
            int requiredQuantity = required(l.required, "lines[].required", TYPE_ORDER);
            int delivered = l.delivered == null ? 0 : l.delivered;
            lines.add(new OrderLine(itemId, requiredQuantity, delivered));
        }
        if (dto.deliveryAddresses == null) {
            throw new IllegalArgumentException(TYPE_ORDER + " JSON is missing required field 'deliveryAddresses'");
        }
        LinkedHashSet<String> deliveryAddresses = toStringSet(dto.deliveryAddresses, "deliveryAddresses", TYPE_ORDER,
                true);
        if (deliveryAddresses.isEmpty()) {
            throw new IllegalArgumentException(TYPE_ORDER + " JSON field 'deliveryAddresses' must not be empty");
        }
        LinkedHashSet<String> tenderMarkets = toStringSet(dto.tenderMarkets, "tenderMarkets", TYPE_ORDER, false);
        long goodsTotal = required(dto.goodsTotal, "goodsTotal", TYPE_ORDER);
        long freightFee = required(dto.freightFee, "freightFee", TYPE_ORDER);
        long createdAtMillis = required(dto.createdAtMillis, "createdAtMillis", TYPE_ORDER);
        OrderStatus status = parseEnum(OrderStatus.class, dto.status, "status", TYPE_ORDER);
        Map<String, Integer> weights = dto.weightSnapshotBasisPoints == null
                ? Map.of()
                : dto.weightSnapshotBasisPoints;
        if (settings == null) {
            return FreightOrder.restore(id, buyer, seller, lines, deliveryAddresses, tenderMarkets, goodsTotal,
                    freightFee, paymentMode, createdAtMillis, status, dto.lockedOrganizationId, weights,
                    dto.shippedAtMillis);
        }
        return FreightOrder.restore(id, buyer, seller, lines, deliveryAddresses, tenderMarkets, goodsTotal,
                freightFee, paymentMode, createdAtMillis, status, dto.lockedOrganizationId, weights,
                dto.shippedAtMillis, settings);
    }

    // ------------------------------------------------------------------ FreightPackage

    public static String toJson(FreightPackage pkg) {
        if (pkg == null) {
            throw new IllegalArgumentException("package must not be null");
        }
        FreightPackageDto dto = new FreightPackageDto();
        dto.schemaVersion = FreightPersistence.SCHEMA_VERSION;
        dto.packageId = pkg.packageId();
        dto.orderId = pkg.orderId();
        dto.targetAddress = pkg.targetAddress();
        dto.virtual = pkg.virtual();
        dto.contents = new LinkedHashMap<>(pkg.contents());
        dto.createdAtMillis = pkg.createdAtMillis();
        dto.state = pkg.state().name();
        dto.inTransitAtMillis = pkg.inTransitAtMillis().orElse(null);
        dto.expiresAtMillis = pkg.expiresAtMillis();
        dto.firstCarrier = pkg.firstCarrier().map(FreightStateCodec::toDto).orElse(null);
        return GSON.toJson(dto);
    }

    public static FreightPackage fromJsonPackage(String json) {
        JsonObject root = parseRoot(json, TYPE_PACKAGE);
        FreightPackageDto dto = readDto(root, FreightPackageDto.class, TYPE_PACKAGE);
        String packageId = required(dto.packageId, "packageId", TYPE_PACKAGE);
        String orderId = required(dto.orderId, "orderId", TYPE_PACKAGE);
        String targetAddress = required(dto.targetAddress, "targetAddress", TYPE_PACKAGE);
        boolean virtual = required(dto.virtual, "virtual", TYPE_PACKAGE);
        long createdAtMillis = required(dto.createdAtMillis, "createdAtMillis", TYPE_PACKAGE);
        FreightPackage.State state = parseEnum(FreightPackage.State.class, dto.state, "state", TYPE_PACKAGE);
        Map<String, Integer> contents;
        if (dto.contents == null) {
            if (!virtual) {
                throw new IllegalArgumentException(TYPE_PACKAGE + " JSON is missing required field 'contents'");
            }
            contents = Map.of();
        } else {
            contents = dto.contents;
        }
        long expiresAtMillis = dto.expiresAtMillis == null ? 0L : dto.expiresAtMillis;
        CarrierRef firstCarrier = carrierFromDto(dto.firstCarrier);
        return FreightPackage.restore(packageId, orderId, targetAddress, virtual, contents, createdAtMillis,
                state, dto.inTransitAtMillis, expiresAtMillis, firstCarrier);
    }

    // ------------------------------------------------------------------ TradeOrganization

    public static String toJson(TradeOrganization organization) {
        if (organization == null) {
            throw new IllegalArgumentException("organization must not be null");
        }
        TradeOrganization.AutoAcceptRules rules = organization.autoAcceptRules();
        TradeOrganizationDto dto = new TradeOrganizationDto();
        dto.schemaVersion = FreightPersistence.SCHEMA_VERSION;
        dto.id = organization.id();
        dto.name = organization.name();
        dto.leaderId = organization.leaderId();
        dto.members = new ArrayList<>(organization.members());
        dto.weightsBasisPoints = new LinkedHashMap<>(organization.weightsBasisPoints());
        AutoAcceptRulesDto rulesDto = new AutoAcceptRulesDto();
        rulesDto.enabled = rules.enabled();
        rulesDto.minUnitPrice = rules.minUnitPrice();
        rulesDto.minTotalReward = rules.minTotalReward();
        rulesDto.allowedMarkets = new ArrayList<>(rules.allowedMarkets());
        rulesDto.allowedCategories = new ArrayList<>(rules.allowedCategories());
        dto.autoAcceptRules = rulesDto;
        dto.dissolved = organization.isDissolved();
        return GSON.toJson(dto);
    }

    public static TradeOrganization fromJsonOrganization(String json) {
        JsonObject root = parseRoot(json, TYPE_ORGANIZATION);
        TradeOrganizationDto dto = readDto(root, TradeOrganizationDto.class, TYPE_ORGANIZATION);
        String id = required(dto.id, "id", TYPE_ORGANIZATION);
        String name = required(dto.name, "name", TYPE_ORGANIZATION);
        String leaderId = required(dto.leaderId, "leaderId", TYPE_ORGANIZATION);
        if (dto.members == null) {
            throw new IllegalArgumentException(TYPE_ORGANIZATION + " JSON is missing required field 'members'");
        }
        List<String> members = new ArrayList<>(dto.members.size());
        for (String member : dto.members) {
            if (member == null || member.isBlank()) {
                throw new IllegalArgumentException(
                        TYPE_ORGANIZATION + " JSON field 'members' must not contain blank ids");
            }
            members.add(member);
        }
        if (dto.weightsBasisPoints == null) {
            throw new IllegalArgumentException(
                    TYPE_ORGANIZATION + " JSON is missing required field 'weightsBasisPoints'");
        }
        TradeOrganization.AutoAcceptRules rules;
        if (dto.autoAcceptRules == null) {
            rules = TradeOrganization.AutoAcceptRules.disabled();
        } else {
            AutoAcceptRulesDto r = dto.autoAcceptRules;
            rules = new TradeOrganization.AutoAcceptRules(
                    Boolean.TRUE.equals(r.enabled),
                    r.minUnitPrice == null ? 0L : r.minUnitPrice,
                    r.minTotalReward == null ? 0L : r.minTotalReward,
                    toStringSet(r.allowedMarkets, "autoAcceptRules.allowedMarkets", TYPE_ORGANIZATION, false),
                    toStringSet(r.allowedCategories, "autoAcceptRules.allowedCategories", TYPE_ORGANIZATION, false));
        }
        boolean dissolved = Boolean.TRUE.equals(dto.dissolved);
        return TradeOrganization.restore(id, name, leaderId, members, dto.weightsBasisPoints, rules, dissolved);
    }

    // ------------------------------------------------------------------ shared helpers

    private static JsonObject parseRoot(String json, String type) {
        if (json == null) {
            throw new IllegalArgumentException(type + " JSON must not be null");
        }
        final JsonElement element;
        try {
            element = JsonParser.parseString(json);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("invalid JSON for " + type + ": " + e.getMessage(), e);
        }
        if (element == null || !element.isJsonObject()) {
            throw new IllegalArgumentException(type + " JSON root must be an object");
        }
        JsonObject root = element.getAsJsonObject();
        requireSupportedSchema(root, type);
        return root;
    }

    private static void requireSupportedSchema(JsonObject root, String type) {
        JsonElement versionElement = root.get(FreightPersistence.FIELD_SCHEMA_VERSION);
        if (versionElement == null || versionElement.isJsonNull()) {
            throw new IllegalArgumentException(
                    type + " JSON is missing required field '" + FreightPersistence.FIELD_SCHEMA_VERSION + "'");
        }
        if (!versionElement.isJsonPrimitive() || !versionElement.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(
                    type + " JSON field '" + FreightPersistence.FIELD_SCHEMA_VERSION + "' must be an integer");
        }
        String raw = versionElement.getAsString();
        if (!isIntegerLiteral(raw)) {
            throw new IllegalArgumentException(
                    type + " JSON field '" + FreightPersistence.FIELD_SCHEMA_VERSION + "' must be an integer: " + raw);
        }
        final int version;
        try {
            version = Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    type + " JSON field '" + FreightPersistence.FIELD_SCHEMA_VERSION + "' is out of range: " + raw, e);
        }
        if (version != FreightPersistence.SCHEMA_VERSION) {
            throw new IllegalArgumentException("unsupported schemaVersion " + version + " in " + type
                    + " JSON (supported: " + FreightPersistence.SCHEMA_VERSION + ")");
        }
    }

    /**
     * Checks the exact ASCII integer syntax accepted by the former {@code -?\\d+}
     * regular expression without compiling a pattern for every loaded document.
     */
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

    private static <T> T readDto(JsonObject root, Class<T> dtoType, String type) {
        try {
            T dto = GSON.fromJson(root, dtoType);
            if (dto == null) {
                throw new IllegalArgumentException(type + " JSON did not contain an object");
            }
            return dto;
        } catch (JsonParseException | NumberFormatException e) {
            throw new IllegalArgumentException("invalid " + type + " JSON: " + e.getMessage(), e);
        }
    }

    private static <T> T required(T value, String field, String type) {
        if (value == null) {
            throw new IllegalArgumentException(type + " JSON is missing required field '" + field + "'");
        }
        return value;
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String raw, String field, String type) {
        if (raw == null) {
            throw new IllegalArgumentException(type + " JSON is missing required field '" + field + "'");
        }
        try {
            return Enum.valueOf(enumType, raw);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid " + field + " '" + raw + "' in " + type + " JSON", e);
        }
    }

    private static LinkedHashSet<String> toStringSet(List<String> values, String field, String type,
                                                     boolean required) {
        if (values == null) {
            if (required) {
                throw new IllegalArgumentException(type + " JSON is missing required field '" + field + "'");
            }
            return new LinkedHashSet<>();
        }
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String value : values) {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(
                        type + " JSON field '" + field + "' must not contain blank entries");
            }
            set.add(value);
        }
        return set;
    }

    private static TradeEntityRefDto toDto(TradeEntityRef ref) {
        TradeEntityRefDto dto = new TradeEntityRefDto();
        dto.kind = ref.kind().name();
        dto.id = ref.id();
        return dto;
    }

    private static TradeEntityRef fromDto(TradeEntityRefDto dto, String field, String type) {
        if (dto == null) {
            throw new IllegalArgumentException(type + " JSON is missing required field '" + field + "'");
        }
        TradeEntityRef.Kind kind = parseEnum(TradeEntityRef.Kind.class, dto.kind, field + ".kind", type);
        String id = required(dto.id, field + ".id", type);
        return new TradeEntityRef(kind, id);
    }

    private static CarrierRefDto toDto(CarrierRef ref) {
        CarrierRefDto dto = new CarrierRefDto();
        dto.kind = ref.kind().name();
        dto.actorId = ref.actorId();
        dto.structureOwnerId = ref.structureOwnerId();
        dto.driverId = ref.driverId();
        return dto;
    }

    private static CarrierRef carrierFromDto(CarrierRefDto dto) {
        if (dto == null) {
            return null;
        }
        CarrierRef.Kind kind = parseEnum(CarrierRef.Kind.class, dto.kind, "firstCarrier.kind", TYPE_PACKAGE);
        String actorId = required(dto.actorId, "firstCarrier.actorId", TYPE_PACKAGE);
        return new CarrierRef(kind, actorId, dto.structureOwnerId, dto.driverId);
    }

    // ------------------------------------------------------------------ DTOs

    private static final class NameRegistryDto {
        Integer schemaVersion;
        List<NameEntryDto> entries;
    }

    private static final class NameEntryDto {
        String displayName;
        String normalized;
        String kind;
        String ownerId;
        Boolean active;
        Long cooldownUntilMillis;
        Long updatedAtMillis;
    }

    private static final class AddressRegistryDto {
        Integer schemaVersion;
        List<AddressBindingDto> bindings;
    }

    private static final class AddressBindingDto {
        String fullAddress;
        String market;
        String suffix;
        TradeEntityRefDto owner;
        String mode;
        String stationId;
        String state;
        Long quarantineUntilMillis;
        Long updatedAtMillis;
    }

    private static final class TradeEntityRefDto {
        String kind;
        String id;
    }

    private static final class FreightOrderDto {
        Integer schemaVersion;
        String id;
        TradeEntityRefDto buyer;
        TradeEntityRefDto seller;
        String paymentMode;
        List<OrderLineDto> lines;
        List<String> deliveryAddresses;
        List<String> tenderMarkets;
        Long goodsTotal;
        Long freightFee;
        Long createdAtMillis;
        String status;
        String lockedOrganizationId;
        Map<String, Integer> weightSnapshotBasisPoints;
        Long shippedAtMillis;
    }

    private static final class OrderLineDto {
        String itemId;
        Integer required;
        Integer delivered;
    }

    private static final class FreightPackageDto {
        Integer schemaVersion;
        String packageId;
        String orderId;
        String targetAddress;
        Boolean virtual;
        Map<String, Integer> contents;
        Long createdAtMillis;
        String state;
        Long inTransitAtMillis;
        Long expiresAtMillis;
        CarrierRefDto firstCarrier;
    }

    private static final class CarrierRefDto {
        String kind;
        String actorId;
        String structureOwnerId;
        String driverId;
    }

    private static final class TradeOrganizationDto {
        Integer schemaVersion;
        String id;
        String name;
        String leaderId;
        List<String> members;
        Map<String, Integer> weightsBasisPoints;
        AutoAcceptRulesDto autoAcceptRules;
        Boolean dissolved;
    }

    private static final class AutoAcceptRulesDto {
        Boolean enabled;
        Long minUnitPrice;
        Long minTotalReward;
        List<String> allowedMarkets;
        List<String> allowedCategories;
    }
}
