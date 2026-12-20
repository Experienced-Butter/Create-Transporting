package com.experiencedbutter.villagetransit.client;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/** JEI integration: drag an item from JEI onto the trade station order item slot. */
@JeiPlugin
public class JeiIntegration implements IModPlugin {

    private static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath("create_village_transit", "jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGhostIngredientHandler(MarketStationScreen.class,
                new IGhostIngredientHandler<MarketStationScreen>() {
                    @Override
                    public <I> List<Target<I>> getTargetsTyped(MarketStationScreen gui,
                                                               ITypedIngredient<I> ingredient,
                                                               boolean doStart) {
                        if (!gui.isOrderTab()) {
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
                                return gui.ghostSlotArea();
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
