package com.experiencedbutter.villagetransit.train;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure rules + localisation checks for the "Disembark Passengers" schedule action and lamp action. */
class DisembarkTest {

    @Test
    void forcedDisembarkAlwaysWantsEveryoneOff() {
        assertTrue(DisembarkRules.wantsOff(true, false, false));
        assertTrue(DisembarkRules.wantsOff(true, true, false));
        assertFalse(DisembarkRules.wantsOff(false, false, false));
        assertTrue(DisembarkRules.wantsOff(false, true, false));
        assertTrue(DisembarkRules.wantsOff(false, false, true));
    }

    @Test
    void scheduleAndLampKeysAreLocalised() throws Exception {
        List<String> keys = List.of(
                "create_village_transit.schedule.instruction.disembark_passengers",
                "schedule.create_village_transit.disembark_passengers",
                "schedule.create_village_transit.disembark_passengers.tooltip",
                "gui.create_village_transit.lamp.disembark",
                "message.create_village_transit.lamp_unload_done",
                "message.create_village_transit.lamp_unload_empty",
                "message.create_village_transit.lamp_unload_no_connector",
                "message.create_village_transit.lamp_unload_no_village",
                "message.create_village_transit.lamp_unload_not_docked",
                "message.create_village_transit.lamp_unload_paused");
        for (String lang : List.of("zh_cn.json", "en_us.json")) {
            Path path = Path.of("src/main/resources/assets/create_village_transit/lang/" + lang);
            JsonObject json = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            for (String key : keys) {
                assertTrue(json.has(key), lang + " missing " + key);
                assertFalse(json.get(key).getAsString().isBlank(), lang + " blank " + key);
            }
        }
    }
}