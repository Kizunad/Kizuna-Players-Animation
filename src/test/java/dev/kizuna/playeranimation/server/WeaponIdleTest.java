package dev.kizuna.playeranimation.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WeaponIdleTest {
    private static final Path INDEX =
            Path.of("src/main/resources/assets/kizuna_players_animation/player_anim_index.json");

    @Test
    void everyDeliveredClipFallsIntoAClass() throws Exception {
        List<String> ids = new ArrayList<>();
        for (var entry : JsonParser.parseString(Files.readString(INDEX)).getAsJsonObject().getAsJsonArray("animations")) {
            ids.add(entry.getAsJsonObject().get("id").getAsString());
        }
        var classes = WeaponIdle.byClass(ids);
        long clips = ids.stream().filter(id -> id.startsWith("weaponidle_")).count();
        assertEquals(clips, classes.values().stream().mapToInt(List::size).sum());
        assertTrue(classes.get("sword").contains("weaponidle_sword_toss"));
        assertTrue(classes.get("saber").contains("weaponidle_saber_spin"));
        assertTrue(classes.get("spirit").contains("weaponidle_spirit_orbit"));
        // 每类兵器都有得挑，拿哪一类都不会站着没动作。
        for (String kind : List.of("sword", "saber", "dagger", "heavy", "pole", "bow")) {
            assertTrue(classes.get(kind).size() >= 3, kind);
        }
    }

    @Test
    void misnamedClipIsReported() {
        assertThrows(IllegalStateException.class, () -> WeaponIdle.byClass(List.of("weaponidle_swrod_toss")));
    }
}
