package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.data.VillageStationState;
import com.experiencedbutter.villagetransit.network.StationActionPayload;
import com.experiencedbutter.villagetransit.network.StationDataPayload;
import com.experiencedbutter.villagetransit.passenger.PassengerData;
import com.experiencedbutter.villagetransit.passenger.PassengerPurpose;
import com.experiencedbutter.villagetransit.passenger.Travellers;
import com.experiencedbutter.villagetransit.registry.ModDataComponents;
import com.experiencedbutter.villagetransit.village.VillageStationMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Create-flavoured station panel: village numbers on the left, the traveller list on the right and
 * a manual survey button at the bottom. All numbers come from the server.
 */
public class VillageStationScreen extends AbstractContainerScreen<VillageStationMenu> {

    private static final int PANEL = 0xFF2B2B2B;
    private static final int BORDER = 0xFFC9A227;
    private static final int HEADER = 0xFF3A3A3A;
    private static final int TEXT = 0xFFE8E8E8;
    private static final int SUBTLE = 0xFF9A9A9A;
    private static final int GOOD = 0xFF2FD27A;
    private static final int WARN = 0xFFE0B76A;
    private static final int BAD = 0xFFE05C5C;

    private static final int ROW_HEIGHT = 18;
    private int scroll;
    private static final int ROWS = 6;
    private static final int LIST_X = 104;
    private static final int LIST_Y = 28;
    private static final int BUTTON_X = 8;
    private static final int BUTTON_Y = 144;
    private static final int BUTTON_W = 76;
    private static final int BUTTON_H = 14;

    private static final VillageStationState[] STATES = VillageStationState.values();
    private static final Component LOADING = Component.translatable("gui.create_village_transit.loading");
    private static final Component REFRESH = Component.translatable("gui.create_village_transit.refresh");
    private static final Component REFRESHING = Component.translatable("gui.create_village_transit.refreshing");

    private record StationLine(Component text, int color) {}
    private record PassengerLabel(PassengerPurpose purposeKey, int patienceKey,
                                  Component purpose, String patience, int patienceColor) {}

    private final List<StationLine> summary = new ArrayList<>(10);
    private final PassengerLabel[] rowLabels = new PassengerLabel[ROWS];
    private StationDataPayload summarySource;
    private int summaryPassengerCount;
    private String overflowLabel;

    private int ticks;
    private int refreshCooldown;

    public VillageStationScreen(VillageStationMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 192;
        this.imageHeight = 166;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelY = 1000;
    }

    @Override
    public void containerTick() {
        super.containerTick();
        ticks++;
        if (refreshCooldown > 0) {
            refreshCooldown--;
        }
        if (ticks == 1 || ticks % 20 == 0) {
            PacketDistributor.sendToServer(new StationActionPayload(menu.pos(), StationActionPayload.Action.REQUEST));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        List<Component> tooltip = passengerTooltip(mouseX, mouseY);
        if (tooltip != null) {
            graphics.renderTooltip(this.font, tooltip, java.util.Optional.empty(),
                    mouseX - this.leftPos, mouseY - this.topPos);
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, PANEL);
        graphics.fill(x, y, x + imageWidth, y + 18, HEADER);
        graphics.fill(x, y, x + imageWidth, y + 1, BORDER);
        graphics.fill(x, y + imageHeight - 1, x + imageWidth, y + imageHeight, BORDER);
        graphics.fill(x, y, x + 1, y + imageHeight, BORDER);
        graphics.fill(x + imageWidth - 1, y, x + imageWidth, y + imageHeight, BORDER);
        graphics.fill(LIST_X - 4, y + 22, LIST_X - 3, y + imageHeight - 24, 0xFF4A4A4A);

        StationDataPayload data = ClientStationCache.get(menu.pos());
        int buttonColor = isRefreshEnabled(data) ? 0xFF4A5D3A : 0xFF3A3A3A;
        graphics.fill(x + BUTTON_X, y + BUTTON_Y, x + BUTTON_X + BUTTON_W, y + BUTTON_Y + BUTTON_H, buttonColor);
        graphics.fill(x + BUTTON_X, y + BUTTON_Y, x + BUTTON_X + BUTTON_W, y + BUTTON_Y + 1, BORDER);
        graphics.fill(x + BUTTON_X, y + BUTTON_Y + BUTTON_H - 1, x + BUTTON_X + BUTTON_W, y + BUTTON_Y + BUTTON_H, BORDER);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, TEXT, false);

        StationDataPayload data = ClientStationCache.get(menu.pos());
        if (data == null) {
            summarySource = null;
            graphics.drawString(this.font, LOADING, 8, 30, SUBTLE, false);
            return;
        }

        List<ItemStack> passengers = data.passengers();
        int count = passengers.size();
        if (summarySource != data || summaryPassengerCount != count) {
            rebuildSummary(data, count);
        }
        for (int i = 0; i < summary.size(); i++) {
            StationLine line = summary.get(i);
            graphics.drawString(this.font, line.text(), 8, 24 + i * 12, line.color(), false);
        }

        int maxScroll = Math.max(0, count - ROWS);
        this.scroll = net.minecraft.util.Mth.clamp(this.scroll, 0, maxScroll);
        int visible = Math.min(ROWS, count - this.scroll);
        for (int i = 0; i < visible; i++) {
            ItemStack stack = passengers.get(i + this.scroll);
            PassengerData passenger = stack.get(ModDataComponents.PASSENGER.get());
            int rowY = LIST_Y + i * ROW_HEIGHT;
            graphics.renderItem(stack, LIST_X, rowY);
            if (passenger != null) {
                PassengerLabel label = passengerLabel(i, passenger);
                graphics.drawString(this.font, label.purpose(), LIST_X + 20, rowY + 4, TEXT, false);
                graphics.drawString(this.font, label.patience(), LIST_X + 74, rowY + 4, label.patienceColor(), false);
            }
        }
        if (count > ROWS) {
            graphics.drawString(this.font, overflowLabel, LIST_X + 20,
                    LIST_Y + ROWS * ROW_HEIGHT, SUBTLE, false);
        }

        Component buttonLabel = data.refreshInFlight() ? REFRESHING : REFRESH;
        graphics.drawString(this.font, buttonLabel, BUTTON_X + 6, BUTTON_Y + 3,
                isRefreshEnabled(data) ? TEXT : SUBTLE, false);
    }

    private void rebuildSummary(StationDataPayload data, int count) {
        summary.clear();
        VillageStationState state = STATES[Math.floorMod(data.state(), STATES.length)];
        int stateColor = switch (state) {
            case ACTIVE -> GOOD;
            case INVALID -> BAD;
            case STALE, UNBOUND -> WARN;
        };
        summary.add(new StationLine(Component.translatable("gui.create_village_transit.state",
                Component.translatable("state.create_village_transit." + state.name().toLowerCase(java.util.Locale.ROOT))),
                stateColor));
        // Only explain failures: an active station keeps working from its last census even when a
        // later survey could not run, so a stale reason there would just be noise.
        if (state != VillageStationState.ACTIVE && !data.reason().isEmpty()) {
            summary.add(new StationLine(reasonText(data.reason()), WARN));
        }
        summary.add(new StationLine(Component.translatable("gui.create_village_transit.villagers",
                data.villagers(), data.employed()), TEXT));
        summary.add(new StationLine(Component.translatable("gui.create_village_transit.pois",
                data.workstations(), data.beds()), TEXT));
        summary.add(new StationLine(Component.translatable("gui.create_village_transit.travellers",
                count, data.capacity()), TEXT));
        summary.add(new StationLine(Component.literal("订单: " + data.activeVillageOrders() + "/32"),
                data.activeVillageOrders() >= 32 ? BAD : TEXT));
        summary.add(new StationLine(Component.literal("待发包裹: " + data.pendingVillagePackages()), TEXT));
        if (data.secondsToUpdate() > 0) {
            summary.add(new StationLine(Component.translatable("gui.create_village_transit.next_arrival",
                    data.secondsToUpdate()), SUBTLE));
        }
        if (data.hourlyCap() > 0) {
            summary.add(new StationLine(Component.translatable("gui.create_village_transit.payout",
                    data.payoutWindowSum(), data.hourlyCap()), data.payoutWindowSum() >= data.hourlyCap() ? BAD : SUBTLE));
        }
        if (data.refreshInFlight()) {
            summary.add(new StationLine(REFRESHING, WARN));
        } else {
            summary.add(new StationLine(Component.translatable("gui.create_village_transit.next",
                    data.secondsToCensus()), SUBTLE));
        }
        overflowLabel = count > ROWS ? "+" + (count - ROWS) : null;
        summarySource = data;
        summaryPassengerCount = count;
    }

    private PassengerLabel passengerLabel(int row, PassengerData passenger) {
        // Fresh snapshots can replace equivalent records. Only purpose and patience affect this row's text and style.
        PassengerLabel label = rowLabels[row];
        if (label == null || label.purposeKey() != passenger.purpose() || label.patienceKey() != passenger.patience()) {
            boolean ultra = passenger.isUltra();
            Component purpose = Component.translatable(passenger.purpose().getDescriptionId())
                    .withStyle(ultra ? ChatFormatting.AQUA : ChatFormatting.WHITE);
            label = new PassengerLabel(passenger.purpose(), passenger.patience(), purpose,
                    String.valueOf(passenger.patience()), ultra ? 0xFF55FFFF : SUBTLE);
            rowLabels[row] = label;
        }
        return label;
    }

    private static Component reasonText(String reason) {
        return switch (reason) {
            case "area_not_loaded", "not_in_village_structure", "not_enough_village_pois" ->
                    Component.translatable("reason.create_village_transit." + reason);
            default -> Component.literal(reason);
        };
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            this.scroll -= (int) Math.signum(scrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private boolean isRefreshEnabled(StationDataPayload data) {
        return data != null && !data.refreshInFlight() && refreshCooldown == 0;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        StationDataPayload data = ClientStationCache.get(menu.pos());
        double localX = mouseX - this.leftPos;
        double localY = mouseY - this.topPos;
        if (button == 0
                && localX >= BUTTON_X && localX < BUTTON_X + BUTTON_W
                && localY >= BUTTON_Y && localY < BUTTON_Y + BUTTON_H
                && isRefreshEnabled(data)) {
            PacketDistributor.sendToServer(new StationActionPayload(menu.pos(), StationActionPayload.Action.REFRESH));
            refreshCooldown = 20;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private List<Component> passengerTooltip(int mouseX, int mouseY) {
        int localX = mouseX - this.leftPos;
        int localY = mouseY - this.topPos;
        if (localX < LIST_X || localX > LIST_X + 88) {
            return null;
        }
        int row = (localY - LIST_Y) / ROW_HEIGHT;
        if (row < 0 || row >= ROWS || localY < LIST_Y) {
            return null;
        }
        StationDataPayload data = ClientStationCache.get(menu.pos());
        if (data == null) {
            return null;
        }
        List<ItemStack> passengers = data.passengers();
        int index = row + this.scroll;
        if (index >= passengers.size()) {
            return null;
        }
        PassengerData passenger = passengers.get(index).get(ModDataComponents.PASSENGER.get());
        if (passenger == null) {
            return null;
        }
        List<Component> lines = new ArrayList<>(4);
        lines.add(Component.translatable(passenger.purpose().getDescriptionId()).withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("item.create_village_transit.passenger.patience", passenger.patience())
                .withStyle(ChatFormatting.GRAY));
        String origin = Travellers.originText(passenger);
        if (!origin.isEmpty()) {
            lines.add(Component.translatable("item.create_village_transit.passenger.origin", origin)
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        lines.add(Component.translatable("gui.create_village_transit.hint." + passenger.purpose().getSerializedName())
                .withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        // handled in render()
    }
}
