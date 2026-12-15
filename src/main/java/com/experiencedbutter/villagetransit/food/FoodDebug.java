package com.experiencedbutter.villagetransit.food;

import com.experiencedbutter.villagetransit.config.VTConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

/** Debug formatting for the /cvtransit foodscore command. */
public final class FoodDebug {

    private FoodDebug() {
    }

    public static String describe(ItemStack stack, MinecraftServer server) {
        if (stack == null || stack.isEmpty()) {
            return "foodscore: hold a food item in the main hand";
        }
        FoodProfile profile = FoodRegistry.profile(stack);
        if (profile == null) {
            return "foodscore: " + net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getKey(stack.getItem()) + " is not a supported food";
        }
        double complexity = FoodComplexity.complexityOf(stack, server);
        boolean alcohol = FoodQuality.isAlcohol(stack);
        int tier = alcohol ? FoodQuality.qualityTier(stack) : 1;
        CateringBalance.Settings cfg = VTConfig.cateringSettings();
        CateringBalance.MealInput input = new CateringBalance.MealInput(profile.nutrition(),
                profile.saturation(), profile.effects(), complexity, tier, alcohol);
        CateringBalance.Breakdown b = CateringBalance.evaluate(input, cfg, VTConfig.cateringEffectOverrides());
        return String.format(
                "foodscore: %s | nutrition=%d saturation=%.1f fill=%.1f fillValue=%.1f effects=%.1f (%d) "
                        + "complexity=%.2f x%.2f alcohol=%s qualityTier=%d x%.2f raw=%.1f value=%d",
                profile.itemId(), profile.nutrition(), profile.saturation(), b.fill(), b.fillValue(),
                b.effectValue(), profile.effects().size(), complexity, b.complexityMultiplier(),
                alcohol, tier, b.qualityMultiplier(), b.rawTotal(), b.finalValue());
    }
}