package com.experiencedbutter.villagetransit.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Server -> client: trade station GUI state (bindings + selectable markets/orgs + order lines). */
public record MarketStationDataPayload(BlockPos pos, String marketId, String marketName,
                                       String orgId, String orgName,
                                       String marketsList, String orgsList, String ordersList,
                                       String configsList, boolean refreshOnly)
        implements CustomPacketPayload {

    public static final Type<MarketStationDataPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "market_station_data"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MarketStationDataPayload> STREAM_CODEC =
            StreamCodec.of((buf, p) -> {
                BlockPos.STREAM_CODEC.encode(buf, p.pos());
                buf.writeUtf(p.marketId(), 256);
                buf.writeUtf(p.marketName(), 256);
                buf.writeUtf(p.orgId(), 256);
                buf.writeUtf(p.orgName(), 256);
                buf.writeUtf(p.marketsList(), 32767);
                buf.writeUtf(p.orgsList(), 32767);
                buf.writeUtf(p.ordersList(), 32767);
                buf.writeUtf(p.configsList(), 32767);
                buf.writeBoolean(p.refreshOnly());
            }, buf -> new MarketStationDataPayload(BlockPos.STREAM_CODEC.decode(buf),
                    buf.readUtf(256), buf.readUtf(256), buf.readUtf(256), buf.readUtf(256),
                    buf.readUtf(32767), buf.readUtf(32767), buf.readUtf(32767), buf.readUtf(32767),
                    buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static final String GZ_PREFIX = "GZ:";
    private static final int MAX_ORDERS_PAYLOAD = 32000;
    // Use the same byte budget on both ends, independent of the GZIP compression ratio.
    static final int MAX_ORDERS_BYTES = 1 << 20;
    private static final int COMPRESSED_CACHE_LIMIT = 8;
    private static final Map<String, String> COMPRESSED_ORDERS_CACHE =
            new LinkedHashMap<>(COMPRESSED_CACHE_LIMIT, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > COMPRESSED_CACHE_LIMIT;
                }
            };
    private static final Map<String, String> DECOMPRESSED_ORDERS_CACHE =
            new LinkedHashMap<>(COMPRESSED_CACHE_LIMIT, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > COMPRESSED_CACHE_LIMIT;
                }
            };

    /** Orders text as sent by the server, transparently decompressing the large-list form. */
    public String ordersText() {
        if (ordersList == null) return "";
        if (!ordersList.startsWith(GZ_PREFIX)) return ordersList;
        if (ordersList.length() > 32767) return "";
        synchronized (DECOMPRESSED_ORDERS_CACHE) {
            String cached = DECOMPRESSED_ORDERS_CACHE.get(ordersList);
            if (cached != null) {
                return cached;
            }
        }
        try {
            byte[] compressed = Base64.getDecoder().decode(ordersList.substring(GZ_PREFIX.length()));
            try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
                byte[] bytes = gz.readNBytes(MAX_ORDERS_BYTES + 1);
                if (bytes.length > MAX_ORDERS_BYTES) return "";
                String decoded = new String(bytes, StandardCharsets.UTF_8);
                synchronized (DECOMPRESSED_ORDERS_CACHE) {
                    DECOMPRESSED_ORDERS_CACHE.put(ordersList, decoded);
                }
                return decoded;
            }
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * Network strings are capped at 32767 UTF-16 units by Minecraft's custom payload codec.
     * Compress large order lists (and, only if still too large, trim trailing low-priority rows)
     * so opening a busy market station can never kick the client.
     */
    public MarketStationDataPayload withCompressedOrders() {
        if (ordersList == null) {
            return new MarketStationDataPayload(pos, marketId, marketName, orgId, orgName,
                    marketsList, orgsList, "", configsList, refreshOnly);
        }
        if (ordersList.length() <= 28000) return this;
        String plain = ordersList;
        // Bound the line index and temporary UTF-8 buffer even before measuring exact bytes.
        if (plain.length() > MAX_ORDERS_BYTES) {
            int end = plain.lastIndexOf('\n', MAX_ORDERS_BYTES);
            plain = end < 0 ? "" : plain.substring(0, end);
        }
        String encoded = cachedEncodeOrders(plain);
        if (encoded != null && encoded.length() <= MAX_ORDERS_PAYLOAD) {
            return new MarketStationDataPayload(pos, marketId, marketName, orgId, orgName,
                    marketsList, orgsList, encoded, configsList, refreshOnly);
        }
        int[] lineEnds = lineEnds(plain);
        int lo = 0;
        int hi = lineEnds.length - 1;
        String best = cachedEncodeOrders("");
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            String enc = cachedEncodeOrders(plain.substring(0, lineEnds[mid]));
            if (enc != null && enc.length() <= MAX_ORDERS_PAYLOAD) {
                best = enc;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return new MarketStationDataPayload(pos, marketId, marketName, orgId, orgName,
                marketsList, orgsList, best == null ? "" : best, configsList, refreshOnly);
    }

    /** Marks this payload as a live refresh: clients must only update an already-open screen. */
    public MarketStationDataPayload withRefreshOnly() {
        return new MarketStationDataPayload(pos, marketId, marketName, orgId, orgName,
                marketsList, orgsList, ordersList, configsList, true);
    }

    /**
     * Refresh packets for nearby players carry the same order text. Reuse the bounded
     * compression result instead of allocating a GZIP/Base64 buffer once per player.
     */
    private static String cachedEncodeOrders(String plain) {
        synchronized (COMPRESSED_ORDERS_CACHE) {
            String cached = COMPRESSED_ORDERS_CACHE.get(plain);
            if (cached != null) {
                return cached;
            }
        }
        String encoded = encodeOrders(plain);
        if (encoded == null) {
            return null;
        }
        synchronized (COMPRESSED_ORDERS_CACHE) {
            COMPRESSED_ORDERS_CACHE.put(plain, encoded);
        }
        return encoded;
    }

    private static String encodeOrders(String plain) {
        try {
            byte[] bytes = plain.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_ORDERS_BYTES) return null;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(bos)) {
                gz.write(bytes);
            }
            return GZ_PREFIX + Base64.getEncoder().encodeToString(bos.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    private static int[] lineEnds(String text) {
        int lineCount = 1;
        for (int i = text.indexOf('\n'); i >= 0; i = text.indexOf('\n', i + 1)) {
            lineCount++;
        }
        int[] ends = new int[lineCount + 1];
        int line = 1;
        for (int i = text.indexOf('\n'); i >= 0; i = text.indexOf('\n', i + 1)) {
            ends[line++] = i;
        }
        ends[lineCount] = text.length();
        return ends;
    }
}
