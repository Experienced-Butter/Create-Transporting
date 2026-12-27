package com.experiencedbutter.villagetransit.freight.box;

import com.experiencedbutter.villagetransit.freight.service.FreightWorldData;
import com.experiencedbutter.villagetransit.network.ReceivingBoxDataPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** Server side of the receiving box GUI: sends market list + current binding. */
public final class ReceivingBoxService {
    private ReceivingBoxService() {
    }

    public static void sendData(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof ReceivingBoxBlockEntity be)) return;
        FreightWorldData wd = FreightWorldData.get(level.getServer());
        StringBuilder markets = new StringBuilder();
        wd.state().markets().values().forEach(m -> markets.append(m.id()).append('|').append(m.name()).append('\n'));
        String currentMarket = be.selectedMarketName().isBlank() ? be.marketName() : be.selectedMarketName();
        StringBuilder overflow = new StringBuilder();
        wd.overflowFor(be.fullAddress()).forEach((itemId, count) -> overflow.append(itemId).append('|').append(count).append('\n'));
        PacketDistributor.sendToPlayer(player, new ReceivingBoxDataPayload(pos, markets.toString(),
                currentMarket, be.suffix(), be.fullAddress(), overflow.toString()));
    }
}
