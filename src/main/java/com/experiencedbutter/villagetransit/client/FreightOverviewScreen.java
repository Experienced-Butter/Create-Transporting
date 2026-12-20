package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.network.FreightConsoleActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** Freight console: read-only overview plus market/organization operations (permission level 2). */
public class FreightOverviewScreen extends Screen {

    private final List<String> lines;
    private EditBox aBox;
    private EditBox bBox;

    public FreightOverviewScreen(String text) {
        super(Component.translatable("gui.create_village_transit.freight_overview.title"));
        this.lines = text == null || text.isBlank() ? List.of() : List.of(text.split("\\n"));
    }

    @Override
    protected void init() {
        super.init();
        int baseY = this.height - 130;
        aBox = new EditBox(this.font, 24, baseY, 130, 16,
                Component.translatable("gui.create_village_transit.freight_overview.a"));
        aBox.setMaxLength(64);
        aBox.setHint(Component.translatable("gui.create_village_transit.freight_overview.a_hint"));
        addRenderableWidget(aBox);
        bBox = new EditBox(this.font, 162, baseY, 130, 16,
                Component.translatable("gui.create_village_transit.freight_overview.b"));
        bBox.setMaxLength(64);
        bBox.setHint(Component.translatable("gui.create_village_transit.freight_overview.b_hint"));
        addRenderableWidget(bBox);
        String[][] buttons = {
                {"market_create", "market_create"},
                {"market_delete", "market_delete"},
                {"org_create", "org_create"},
                {"join", "join"},
                {"leave", "leave"},
                {"refresh", "refresh"},
                {"order_accept", "order_accept"},
                {"order_cancel", "order_cancel"},
                {"order_pack", "order_pack"},
                {"package_settle", "package_settle"},
                {"order_create", "order_create"}
        };
        for (int i = 0; i < buttons.length; i++) {
            final String op = buttons[i][1];
            int row = i / 4;
            int col = i % 4;
            addRenderableWidget(Button.builder(
                            Component.translatable("gui.create_village_transit.freight_overview." + buttons[i][0]),
                            b -> sendAction(op))
                    .bounds(24 + col * 110, baseY + 22 + row * 20, 104, 16).build());
        }
    }

    private void sendAction(String op) {
        String a = aBox == null ? "" : aBox.getValue().trim();
        String b = bBox == null ? "" : bBox.getValue().trim();
        PacketDistributor.sendToServer(new FreightConsoleActionPayload(op, a, b));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Screen.render renders the blurred background and widgets; draw our text AFTER it so the
        // background pass does not blur the title/lines/hint draw earlier.
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        int y = 28;
        int lineLimit = this.height - 140;
        for (String line : lines) {
            graphics.drawString(this.font, line, 24, y, 0xFFE8E8E8, false);
            y += 12;
            if (y > lineLimit) {
                graphics.drawString(this.font, "...", 24, y, 0xFF9A9A9A, false);
                break;
            }
        }
        graphics.drawCenteredString(this.font, Component.translatable("gui.create_village_transit.freight_overview.close_hint"),
                this.width / 2, this.height - 14, 0xFF9A9A9A);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // No vanilla blur / dark mask for the freight console.
    }
}
