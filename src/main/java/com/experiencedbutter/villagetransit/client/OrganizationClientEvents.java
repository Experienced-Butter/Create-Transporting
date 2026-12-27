package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.CreateVillageTransit;
import com.experiencedbutter.villagetransit.network.OrgActionPayload;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Adds the "组织" button to the vanilla survival inventory screen. */
@EventBusSubscriber(modid = CreateVillageTransit.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.GAME)
public final class OrganizationClientEvents {
    private static final Component ORGANIZATION_LABEL = Component.literal("组织");

    private OrganizationClientEvents() {
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof InventoryScreen inv) {
            event.addListener(Button.builder(ORGANIZATION_LABEL, b ->
                            PacketDistributor.sendToServer(new OrgActionPayload("open", "", "", true)))
                    .bounds(inv.getGuiLeft() - 58, inv.getGuiTop() + 8, 54, 18).build());
        }
    }
}
