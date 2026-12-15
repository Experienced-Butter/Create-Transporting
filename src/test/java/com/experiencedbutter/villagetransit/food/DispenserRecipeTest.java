package com.experiencedbutter.villagetransit.food;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Data-driven verification of the dispenser/shelf crafting, dye-recolour and washing recipes and lang keys. */
class DispenserRecipeTest {

    private static final Path DATA = Path.of("src/main/resources/data/create_village_transit");
    private static final Path LANG = Path.of("src/main/resources/assets/create_village_transit/lang");
    private static final List<String> COLORS = List.of("white", "orange", "magenta", "light_blue", "yellow",
            "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");

    private static JsonObject read(Path path) throws Exception {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    private static boolean ingredientsContain(JsonObject recipe, String key, String value) {
        for (JsonElement element : recipe.getAsJsonArray("ingredients")) {
            JsonObject ingredient = element.getAsJsonObject();
            if (ingredient.has(key) && value.equals(ingredient.get(key).getAsString())) {
                return true;
            }
        }
        return false;
    }

    @Test
    void baseRecipesUseColouredPostboxAndBread() throws Exception {
        assertEquals(16, COLORS.size());
        for (String color : COLORS) {
            JsonObject recipe = read(DATA.resolve("recipe/" + color + "_food_dispenser.json"));
            assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString(), color);
            assertTrue(ingredientsContain(recipe, "item", "create:" + color + "_postbox"), color);
            assertTrue(ingredientsContain(recipe, "item", "minecraft:bread"), color);
            assertEquals("create_village_transit:" + color + "_food_dispenser",
                    recipe.getAsJsonObject("result").get("id").getAsString(), color);
        }
    }

    @Test
    void itemTagListsAllSixteenDispensers() throws Exception {
        JsonObject tag = read(DATA.resolve("tags/item/food_dispensers.json"));
        assertFalse(tag.get("replace").getAsBoolean());
        JsonArray values = tag.getAsJsonArray("values");
        assertEquals(16, values.size());
        for (String color : COLORS) {
            boolean found = false;
            for (JsonElement value : values) {
                if (("create_village_transit:" + color + "_food_dispenser").equals(value.getAsString())) {
                    found = true;
                }
            }
            assertTrue(found, color);
        }
    }

    @Test
    void dyeRecolourRecipesExistForAllColours() throws Exception {
        int count = 0;
        for (String color : COLORS) {
            Path path = DATA.resolve("recipe/" + color
                    + "_food_dispenser_from_other_food_dispenser.json");
            assertTrue(Files.exists(path), color);
            JsonObject recipe = read(path);
            assertEquals("minecraft:crafting_shapeless", recipe.get("type").getAsString(), color);
            assertTrue(ingredientsContain(recipe, "tag", "c:dyes/" + color), color);
            assertTrue(ingredientsContain(recipe, "tag", "create_village_transit:food_dispensers"), color);
            assertEquals("create_village_transit:" + color + "_food_dispenser",
                    recipe.getAsJsonObject("result").get("id").getAsString(), color);
            count++;
        }
        assertEquals(16, count);
    }

    @Test
    void createSplashingRecipesWashColoursBackToWhite() throws Exception {
        int count = 0;
        for (String color : COLORS) {
            Path path = DATA.resolve("recipe/splashing/" + color + "_food_dispenser.json");
            if (color.equals("white")) {
                assertFalse(Files.exists(path), "white must not have a washing recipe");
                continue;
            }
            assertTrue(Files.exists(path), color);
            JsonObject recipe = read(path);
            assertEquals("create:splashing", recipe.get("type").getAsString(), color);
            assertTrue(ingredientsContain(recipe, "item", "create_village_transit:" + color + "_food_dispenser"),
                    color);
            JsonArray results = recipe.getAsJsonArray("results");
            assertEquals(1, results.size(), color);
            assertEquals("create_village_transit:white_food_dispenser",
                    results.get(0).getAsJsonObject().get("id").getAsString(), color);
            count++;
        }
        assertEquals(15, count);
    }

    @Test
    void targetingHudAndAddressKeysAreLocalised() throws Exception {
        List<String> keys = List.of(
                "gui.create_village_transit.dispenser_target_station",
                "gui.create_village_transit.dispenser_target_connector",
                "gui.create_village_transit.dispenser_target_none",
                "message.create_village_transit.dispenser_target_valid",
                "message.create_village_transit.dispenser_target_too_far",
                "message.create_village_transit.dispenser_target_invalid",
                "message.create_village_transit.dispenser_target_none");
        for (String lang : List.of("zh_cn.json", "en_us.json")) {
            JsonObject json = read(LANG.resolve(lang));
            for (String key : keys) {
                assertTrue(json.has(key), lang + " missing " + key);
                assertFalse(json.get(key).getAsString().isBlank(), lang + " blank " + key);
            }
        }
    }
}