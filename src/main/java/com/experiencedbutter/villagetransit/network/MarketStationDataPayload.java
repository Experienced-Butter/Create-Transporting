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
    private static final int COMPRESSED_CACHE_LIMIT = 8;
    private static final Map<String, String> COMPRESSED_ORDERS_CACHE =
            new LinkedHashMap<>(COMPRESSED_CACHE_LIMIT, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > COMPRESSED_CACHE_LIMIT;
                }
            };

    /** Orders text as sent by the server, transparently decompressing the large-list form. */
    public String ordersText() {
        if (ordersList == null || !ordersList.startsWith(GZ_PREFIX)) return ordersList == null ? "" : ordersList;
        try {
            byte[] compressed = Base64.getDecoder().decode(ordersList.substring(GZ_PREFIX.length()));
            try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
                return new String(gz.readAllBytes(), StandardCharsets.UTF_8);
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
        String plain = ordersList == null ? "" : ordersList;
        if (plain.length() <= 28000) return this;
        String encoded = cachedEncodeOrders(plain);
        if (encoded != null && encoded.length() <= MAX_ORDERS_PAYLOAD) {
            return new MarketStationDataPayload(pos, marketId, marketName, orgId, orgName,
                    marketsList, orgsList, encoded, configsList, refreshOnly);
        }
        String[] lines = plain.split("\\n", -1);
        int lo = 0;
        int hi = lines.length;
        String best = cachedEncodeOrders("");
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            StringBuilder candidate = new StringBuilder();
            for (int i = 0; i < mid; i++) {
                if (i > 0) candidate.append('\n');
                candidate.append(lines[i]);
            }
            String enc = cachedEncodeOrders(candidate.toString());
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
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(bos)) {
                gz.write(plain.getBytes(StandardCharsets.UTF_8));
            }
            return GZ_PREFIX + Base64.getEncoder().encodeToString(bos.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }
}
