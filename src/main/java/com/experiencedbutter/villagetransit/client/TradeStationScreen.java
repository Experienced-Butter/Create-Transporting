package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.economy.Coins;
import com.experiencedbutter.villagetransit.economy.TradeStationMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/** Trade station: coin slots, deposit/withdraw switch, output coin dropdown and the player inventory. */
public class TradeStationScreen extends AbstractContainerScreen<TradeStationMenu> {

    private static final int PANEL = 0xFF2B2B2B;
    private static final int BORDER = 0xFFC9A227;
    private static final int HEADER = 0xFF3A3A3A;
    private static final int TEXT = 0xFFE8E8E8;
    private static final int SUBTLE = 0xFF9A9A9A;
    private static final int GOLD = 0xFFF2C641;
    private static final int BAD = 0xFFE05C5C;
    private static final int GOOD = 0xFF2FD27A;

    private static final int BUTTON_X = 8;
    private static final int BUTTON_Y = 56;
    private static final int BUTTON_W = 84;
    private static final int BUTTON_H = 14;
    private static final int POWER_X = 96;
    private static final int POWER_Y = 59;

    private static final int DROPDOWN_X = 8;
    private static final int DROPDOWN_Y = 74;
    private static final int DROPDOWN_W = 160;
    private static final int DROPDOWN_H = 14;
    private static final int OPTION_H = 13;

    private static final Component WITHDRAW = Component.translatable("gui.create_village_transit.trade.mode.withdraw");
    private static final Component DEPOSIT = Component.translatable("gui.create_village_transit.trade.mode.deposit");
    private static final Component POWERED = Component.translatable("gui.create_village_transit.trade.powered");
    private static final Component UNPOWERED = Component.translatable("gui.create_village_transit.trade.unpowered");

    private record CoinDisplay(ItemStack icon, String name, Component output) {}

    private final CoinDisplay[] coins = new CoinDisplay[Coins.ALL.size()];
    private Language coinLanguage;
    private long displayedBalance;
    private Locale balanceLocale;
    private Component balanceLabel;
    private boolean dropdownOpen;

    public TradeStationScreen(TradeStationMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 188;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelY = 1000;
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

        for (int i = 0; i < TradeStationMenu.COIN_SLOTS; i++) {
            slotBackground(graphics, x + 8 + i * 20, y + 34);
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                slotBackground(graphics, x + 8 + col * 18, y + 102 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            slotBackground(graphics, x + 8 + col * 18, y + 160);
        }

        // Mode toggle button
        graphics.fill(x + BUTTON_X, y + BUTTON_Y, x + BUTTON_X + BUTTON_W, y + BUTTON_Y + BUTTON_H, 0xFF4A5D3A);
        graphics.fill(x + BUTTON_X, y + BUTTON_Y, x + BUTTON_X + BUTTON_W, y + BUTTON_Y + 1, BORDER);
        graphics.fill(x + BUTTON_X, y + BUTTON_Y + BUTTON_H - 1, x + BUTTON_X + BUTTON_W, y + BUTTON_Y + BUTTON_H, BORDER);

        // Output coin dropdown box
        graphics.fill(x + DROPDOWN_X, y + DROPDOWN_Y, x + DROPDOWN_X + DROPDOWN_W,
                y + DROPDOWN_Y + DROPDOWN_H, dropdownOpen ? 0xFF3A3A5A : 0xFF2A2A2A);
        graphics.fill(x + DROPDOWN_X, y + DROPDOWN_Y, x + DROPDOWN_X + DROPDOWN_W, y + DROPDOWN_Y + 1, BORDER);
        graphics.fill(x + DROPDOWN_X, y + DROPDOWN_Y + DROPDOWN_H - 1, x + DROPDOWN_X + DROPDOWN_W,
                y + DROPDOWN_Y + DROPDOWN_H, BORDER);
        graphics.fill(x + DROPDOWN_X, y + DROPDOWN_Y, x + DROPDOWN_X + 1, y + DROPDOWN_Y + DROPDOWN_H, BORDER);
        graphics.fill(x + DROPDOWN_X + DROPDOWN_W - 1, y + DROPDOWN_Y, x + DROPDOWN_X + DROPDOWN_W,
                y + DROPDOWN_Y + DROPDOWN_H, BORDER);
    }

    private void slotBackground(GuiGraphics graphics, int x, int y) {
        graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xFF8A8A8A);
        graphics.fill(x, y, x + 16, y + 16, 0xFF1E1E1E);
    }

    private Component balanceLabel(long balance) {
        Locale locale = Locale.getDefault(Locale.Category.FORMAT);
        if (balance != displayedBalance || !locale.equals(balanceLocale)) {
            String amount = String.format(locale, "%d.%d", balance / 10, Math.abs(balance % 10));
            balanceLabel = Component.translatable("gui.create_village_transit.trade.balance", amount);
            displayedBalance = balance;
            balanceLocale = locale;
        }
        return balanceLabel;
    }

    private CoinDisplay[] coinDisplays() {
        // The dropdown draws plain strings, so rebuild those and the output arguments on language reload.
        Language language = Language.getInstance();
        if (language != coinLanguage) {
            for (int i = 0; i < coins.length; i++) {
                ItemStack stack = new ItemStack(Coins.ALL.get(i).get());
                String name = Component.translatable(stack.getItem().getDescriptionId()).getString();
                coins[i] = new CoinDisplay(stack, name, Component.translatable("gui.create_village_transit.trade.output", name));
            }
            coinLanguage = language;
        }
        return coins;
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, TEXT, false);

        long balance = menu.balance();
        graphics.drawString(this.font, balanceLabel(balance), 8, 20, balance < 0 ? BAD : GOLD, false);

        Component mode = menu.withdrawMode() ? WITHDRAW : DEPOSIT;
        graphics.drawString(this.font, mode, BUTTON_X + 6, BUTTON_Y + 3, TEXT, false);

        boolean powered = menu.powered();
        graphics.drawString(this.font, powered ? POWERED : UNPOWERED, POWER_X, POWER_Y, powered ? GOOD : SUBTLE, false);

        CoinDisplay coin = coinDisplays()[menu.outputCoin()];
        renderCoinIcon(graphics, coin.icon(), DROPDOWN_X + 4.0F, DROPDOWN_Y + 1.0F);
        graphics.drawString(this.font, coin.output(), DROPDOWN_X + 22, DROPDOWN_Y + 3, TEXT, false);
        // small downward arrow on the right
        int ax = DROPDOWN_X + DROPDOWN_W - 12;
        int ay = DROPDOWN_Y + 5;
        for (int i = 0; i < 4; i++) {
            graphics.fill(ax + i, ay + i, DROPDOWN_X + DROPDOWN_W - 4 - i, ay + i + 1, TEXT);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (dropdownOpen) {
            renderDropdownList(graphics, mouseX, mouseY);
        }
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        // While the dropdown is open it covers the player inventory; suppress hovered-slot tooltips behind it.
        if (!dropdownOpen) {
            super.renderTooltip(graphics, mouseX, mouseY);
        }
    }

    private void renderDropdownList(GuiGraphics graphics, int mouseX, int mouseY) {
        // Slot item icons are drawn at a higher GUI z than plain fills/text. Lift the whole popup above them
        // (and above the container tooltip layer) so the inventory cannot show through the open list.
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 600.0F);
        int x = this.leftPos + DROPDOWN_X;
        int y = this.topPos + DROPDOWN_Y + DROPDOWN_H;
        CoinDisplay[] options = coinDisplays();
        int count = options.length;
        int height = count * OPTION_H + 2;
        graphics.fill(x, y, x + DROPDOWN_W, y + height, 0xFF1E1E1E);
        graphics.fill(x, y, x + DROPDOWN_W, y + 1, BORDER);
        graphics.fill(x, y + height - 1, x + DROPDOWN_W, y + height, BORDER);
        graphics.fill(x, y, x + 1, y + height, BORDER);
        graphics.fill(x + DROPDOWN_W - 1, y, x + DROPDOWN_W, y + height, BORDER);
        int selected = menu.outputCoin();
        for (int row = 0; row < count; row++) {
            int index = count - 1 - row;
            int rowY = y + 1 + row * OPTION_H;
            boolean hover = mouseX >= x + 1 && mouseX <= x + DROPDOWN_W - 1
                    && mouseY >= rowY && mouseY < rowY + OPTION_H;
            if (hover) {
                graphics.fill(x + 1, rowY, x + DROPDOWN_W - 1, rowY + OPTION_H, 0xFF3A4A5A);
            } else if (index == selected) {
                graphics.fill(x + 1, rowY, x + DROPDOWN_W - 1, rowY + OPTION_H, 0xFF2F3A2F);
            }
            CoinDisplay coin = options[index];
            renderCoinIcon(graphics, coin.icon(), x + 5.0F, rowY + 0.5F);
            graphics.drawString(this.font, coin.name(), x + 22, rowY + 2, index == selected ? GOLD : TEXT, false);
        }
        graphics.pose().popPose();
    }

    /** Renders a coin icon at 75% scale so it fits cleanly inside the 14px dropdown and 13px option rows. */
    private void renderCoinIcon(GuiGraphics graphics, ItemStack stack, float x, float y) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(0.75F, 0.75F, 1.0F);
        graphics.renderItem(stack, 0, 0);
        graphics.pose().popPose();
    }
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double localX = mouseX - this.leftPos;
        double localY = mouseY - this.topPos;
        if (dropdownOpen) {
            int listTop = DROPDOWN_Y + DROPDOWN_H + 1;
            int count = Coins.ALL.size();
            int listBottom = listTop + count * OPTION_H;
            if (button == 0 && localX >= DROPDOWN_X && localX <= DROPDOWN_X + DROPDOWN_W
                    && localY >= listTop && localY < listBottom) {
                int row = (int) ((localY - listTop) / OPTION_H);
                int index = count - 1 - row;
                if (index >= 0 && index < count && this.minecraft != null && this.minecraft.gameMode != null) {
                    this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId,
                            TradeStationMenu.BUTTON_SELECT_COIN_BASE + index);
                }
                dropdownOpen = false;
                return true;
            }
            dropdownOpen = false;
            return true;
        }
        if (button == 0 && localX >= DROPDOWN_X && localX < DROPDOWN_X + DROPDOWN_W
                && localY >= DROPDOWN_Y && localY < DROPDOWN_Y + DROPDOWN_H) {
            dropdownOpen = true;
            return true;
        }
        if (button == 0 && localX >= BUTTON_X && localX < BUTTON_X + BUTTON_W
                && localY >= BUTTON_Y && localY < BUTTON_Y + BUTTON_H) {
            if (this.minecraft != null && this.minecraft.gameMode != null) {
                this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId,
                        TradeStationMenu.BUTTON_TOGGLE_MODE);
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
