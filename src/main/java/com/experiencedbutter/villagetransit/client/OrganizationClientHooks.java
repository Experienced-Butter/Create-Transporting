package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.network.OrgDataPayload;
import net.minecraft.client.Minecraft;

public final class OrganizationClientHooks {
    private OrganizationClientHooks() {
    }

    public static void open(OrgDataPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof OrganizationScreen screen) {
            screen.update(payload);
        } else {
            mc.setScreen(new OrganizationScreen(payload));
        }
    }
}
