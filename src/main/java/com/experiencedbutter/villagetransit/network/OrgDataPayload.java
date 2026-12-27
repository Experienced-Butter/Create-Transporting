package com.experiencedbutter.villagetransit.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server -> client: organizations the player belongs to (one line per org). */
public record OrgDataPayload(String orgsText, String focusOrgId, boolean allowCreate) implements CustomPacketPayload {
    public static final Type<OrgDataPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("create_village_transit", "org_data"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OrgDataPayload> STREAM_CODEC =
            StreamCodec.of((buf, p) -> {
                buf.writeUtf(p.orgsText(), 32767);
                buf.writeUtf(p.focusOrgId(), 256);
                buf.writeBoolean(p.allowCreate());
            }, buf -> new OrgDataPayload(buf.readUtf(32767), buf.readUtf(256), buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
