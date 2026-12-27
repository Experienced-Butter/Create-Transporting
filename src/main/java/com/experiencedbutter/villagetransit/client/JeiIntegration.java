package com.experiencedbutter.villagetransit.client;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.gui.handlers.IGuiProperties;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/** JEI integration: drag an item from JEI onto the trade station order item slot. */
@JeiPlugin
public class JeiIntegration implements IModPlugin {

    private static final java.util.concurrent.atomic.AtomicBoolean PROPS_LOGGED =
            new java.util.concurrent.atomic.AtomicBoolean();

    private static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath("create_village_transit", "jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        com.experiencedbutter.villagetransit.CreateVillageTransit.LOGGER.info(
                "[jei] registering MarketStationScreen gui + ghost handlers");
        registration.addGuiScreenHandler(MarketStationScreen.class, gui -> new IGuiProperties() {
            @Override public Class<? extends net.minecraft.client.gui.screens.Screen> screenClass() { return MarketStationScreen.class; }
            // JEI can query this during screen opening before MarketStationScreen.init() fills
            // its width/height/left/top fields; derive everything from the live window instead.
            @Override public int guiLeft() { return 4; }
            @Override public int guiTop() {
                return Math.max(4, (net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledHeight()
                        - gui.guiHeight()) / 2);
            }
            @Override public int guiXSize() { return gui.guiWidth(); }
            @Override public int guiYSize() { return gui.guiHeight(); }
            @Override public int screenWidth() {
                return net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledWidth();
            }
            @Override public int screenHeight() {
                return net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledHeight();
            }
        });
        registration.addGhostIngredientHandler(MarketStationScreen.class,
                new IGhostIngredientHandler<MarketStationScreen>() {
                    @Override
                    public <I> List<Target<I>> getTargetsTyped(MarketStationScreen gui,
                                                               ITypedIngredient<I> ingredient,
                                                               boolean doStart) {
                        boolean order = gui.isOrderTab();
                        boolean configItem = gui.isEditingConfigItem();
                        if (!order && !configItem) {
                            return List.of();
                        }
                        Optional<ItemStack> stackOpt = ingredient.getItemStack();
                        if (stackOpt.isEmpty() || stackOpt.get().isEmpty()) {
                            return List.of();
                        }
                        ItemStack stack = stackOpt.get();
                        return List.of(new Target<I>() {
                            @Override
                            public Rect2i getArea() {
                                return order ? gui.ghostSlotArea() : gui.configGhostSlotArea();
                            }

                            @Override
                            public void accept(I value) {
                                gui.acceptJeiStack(stack);
                            }
                        });
                    }

                    @Override
                    public void onComplete() {
                    }
                });
    }
}
