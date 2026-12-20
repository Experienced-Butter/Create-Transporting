package com.experiencedbutter.villagetransit.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: organization management operations. */
public record OrgActionPayload(String op, String orgId, String value, boolean allowCreate) implements CustomPacketPayload {
    public static final Type<OrgActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "org_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OrgActionPayload> STREAM_CODEC =
            StreamCodec.of((buf, p) -> {
                buf.writeUtf(p.op(), 64);
                buf.writeUtf(p.orgId(), 256);
                buf.writeUtf(p.value(), 512);
                buf.writeBoolean(p.allowCreate());
            }, buf -> new OrgActionPayload(buf.readUtf(64), buf.readUtf(256), buf.readUtf(512), buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
