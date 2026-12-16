package com.experiencedbutter.villagetransit.economy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Data checks for the coin-breaking recipes (one higher coin -> ten lower coins, shapeless). */
class CoinRecipeTest {

    private static final Path RECIPES = Path.of("src/main/resources/data/create_village_transit/recipe");
    private static final String[][] PAIRS = {
            {"iron_coin", "copper_coin"},
            {"gold_coin", "iron_coin"},
            {"amethyst_coin", "gold_coin"},
            {"diamond_coin", "amethyst_coin"},
            {"emerald_coin", "diamond_coin"},
            {"netherite_coin", "emerald_coin"},
    };

    @Test
    void higherCoinsBreakIntoTenLowerCoins() throws Exception {
        for (String[] pair : PAIRS) {
            String high = pair[0];
            String low = pair[1];
            Path path = RECIPES.resolve(low + "_from_" + high + ".json");
            assertTrue(Files.exists(path), "missing recipe " + path);
            JsonObject recipe = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString());
            var ingredients = recipe.getAsJsonArray("ingredients");
            assertEquals(1, ingredients.size(), path.toString());
            assertEquals("create_village_transit:" + high,
                    ingredients.get(0).getAsJsonObject().get("item").getAsString());
            JsonObject result = recipe.getAsJsonObject("result");
            assertEquals("create_village_transit:" + low, result.get("id").getAsString());
            assertEquals(10, result.get("count").getAsInt());
            assertFalse(Files.exists(RECIPES.resolve(high + "_from_" + low + ".json")),
                    "lower coin must not craft into a higher coin");
        }
    }
}