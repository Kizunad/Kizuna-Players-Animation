package dev.kizuna.playeranimation.animation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Rig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * AnimationPlayer 自带的越界处理（orch 12-15 14:00）：不靠客户端入口另装，
 * 开发和测试里抛，正式包（专用服务器同样）夹住照播、只警告一次。
 */
final class OutOfRangeDefaultTest {
    @AfterEach
    void restore() {
        AnimationPlayer.strictOverride(null);
        AnimationPlayer.outOfRangeProgress(AnimationPlayer.DEFAULT_OUT_OF_RANGE);
    }

    @Test
    void unitTestsWithoutFabricLoaderCountAsDevelopment() {
        // 没有加载器的纯单测当开发环境：越界当场抛。
        assertTrue(AnimationPlayer.strict());
        assertThrows(IllegalArgumentException.class, () -> new AnimationPlayer().scrub(entry(), 0, 1.0761f, false));
    }

    @Test
    void releaseClampsAndWarnsOnlyOnce() {
        AnimationPlayer.strictOverride(false);
        assertFalse(AnimationPlayer.outOfRangeWarned());
        AnimationPlayer player = new AnimationPlayer();
        player.scrub(entry(), 0, 1.0761f, false);
        assertTrue(AnimationPlayer.outOfRangeWarned());
        assertEquals(100, angle(player, 1), 0.00001);
        // 后面再越界照样夹住，不再抛也不再警告（标记不会被复位）。
        player.scrub(entry(), 1, Float.NaN, false);
        player.scrub(entry(), 2, -3f, false);
        assertTrue(AnimationPlayer.outOfRangeWarned());
    }

    @Test
    void developmentOverrideStillThrows() {
        AnimationPlayer.strictOverride(true);
        assertThrows(IllegalArgumentException.class, () -> new AnimationPlayer().scrub(entry(), 0, Float.NaN, false));
    }

    private static double angle(AnimationPlayer player, double time) {
        return player.sample(Rig.zeroPose(), time, false /* firstPerson */)
                [BoneId.R_FOREARM.ordinal()].rotation().x();
    }

    private static AnimationEntry entry() {
        var document = JsonParser.parseString("""
                {"format_version":"1.8.0","animations":{"test":{"animation_length":1,"bones":{"r_forearm":{
                  "rotation":{"0":[0,0,0],"1":[-100,0,0]}}}}}}
                """).getAsJsonObject();
        AnimationClip clip = AnimationClip.parse(document, "test", message -> { throw new AssertionError(message); });
        var metadata = JsonParser.parseString("""
                {"id":"range_default","file":"animations/test.animation.json","mask":"r_arm",
                 "priority":0,"blend_in":0,"blend_out":0.1,"hand":"none","fpv":false}
                """).getAsJsonObject();
        return AnimationEntry.parse(metadata, clip);
    }
}
