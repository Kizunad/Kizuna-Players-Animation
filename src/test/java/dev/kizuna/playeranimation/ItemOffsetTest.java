package dev.kizuna.playeranimation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.playeranimation.animation.AnimationClip;
import dev.kizuna.playeranimation.animation.AnimationEntry;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.animation.ItemRotation;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Pose;
import dev.kizuna.playeranimation.model.Rig;
import dev.kizuna.playeranimation.model.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 索引字段 item_offset：按剪辑时间平移持物手挂点（docs/asset-contract.md「索引条目」）。 */
class ItemOffsetTest {
    private static final String KEY = "animation.kizuna_players_animation.player.test";
    private static final float TOLERANCE = 0.0001f;
    /** 水桶那样：起势里挂点往下挪 9 像素，收势前挪回。 */
    private static final String HANG = ",\"item_offset\":[[0,[0,0,0]],[0.2,[1,-9,2]],[0.6,[1,-9,2]],[0.8,[0,0,0]]]";
    private static final String TURN = ",\"item_rotation\":[[0,[0,0,0]],[0.2,[40,10,-20]]]";

    private static AnimationClip clip(String bone) {
        JsonObject document = JsonParser.parseString("{\"format_version\":\"1.8.0\",\"animations\":{\"" + KEY
                + "\":{\"animation_length\":1,\"bones\":{\"" + bone + "\":{\"rotation\":[-10,0,0]}}}}}")
                .getAsJsonObject();
        return AnimationClip.parse(document, KEY, error -> { throw new AssertionError(error); });
    }

    private static AnimationEntry entry(String id, String hand, String extra, AnimationClip clip) {
        JsonObject raw = JsonParser.parseString("{\"id\":\"" + id + "\",\"file\":\"animations/" + id
                + ".animation.json\",\"mask\":\"full\",\"priority\":24,\"blend_in\":0,"
                + "\"blend_out\":0.2,\"hand\":\"" + hand + "\",\"fpv\":false" + extra + "}").getAsJsonObject();
        return AnimationEntry.parse(raw, clip);
    }

    private static void assertPosition(Vec3 expected, Pose actual) {
        assertEquals(expected.x(), actual.position().x(), TOLERANCE);
        assertEquals(expected.y(), actual.position().y(), TOLERANCE);
        assertEquals(expected.z(), actual.position().z(), TOLERANCE);
    }

    private static Pose[] sample(AnimationEntry entry, boolean leftHanded, double time) {
        AnimationPlayer player = new AnimationPlayer();
        player.play(entry, 0, leftHanded);
        return player.sample(Rig.zeroPose(), time, false /* firstPerson */);
    }

    @Test
    void keysEaseWithSmoothstepAndHoldBothEnds() {
        ItemRotation offset = entry("water_bucket_hold", "main", HANG, clip("r_forearm")).itemOffset();
        assertEquals(new Vec3(0, 0, 0), offset.sample(0));
        // 0.05 s 是第一段的四分之一：smoothstep(0.25) = 0.15625。
        assertEquals(-9 * 0.15625f, offset.sample(0.05f).y(), TOLERANCE);
        assertEquals(new Vec3(1, -9, 2), offset.sample(0.4f));
        assertEquals(new Vec3(0, 0, 0), offset.sample(1));
    }

    @Test
    void mainHandMovesTheRightSocketAndMirrorsForLeftHanders() {
        // 和骨骼位移关键帧同一约定：Blockbench (x, y, z) 右手按 (−x, y, z)，左撇子镜像到左手按 (x, y, z)。
        AnimationEntry hold = entry("water_bucket_hold", "main", HANG, clip("r_forearm"));
        Pose[] right = sample(hold, false, 0.4);
        assertPosition(new Vec3(-1, -9, 2), right[BoneId.R_ITEM.ordinal()]);
        assertPosition(Rig.zeroPose()[BoneId.L_ITEM.ordinal()].position(), right[BoneId.L_ITEM.ordinal()]);
        Pose[] left = sample(hold, true, 0.4);
        assertPosition(new Vec3(1, -9, 2), left[BoneId.L_ITEM.ordinal()]);
        assertPosition(Rig.zeroPose()[BoneId.R_ITEM.ordinal()].position(), left[BoneId.R_ITEM.ordinal()]);
        Pose[] off = sample(entry("water_bucket_hold_off", "off", HANG, clip("l_forearm")), false, 0.4);
        assertPosition(new Vec3(-1, -9, 2), off[BoneId.L_ITEM.ordinal()]);
    }

    @Test
    void indexWithoutTheFieldKeepsTheOldSocketPosition() {
        // 旧索引没有 item_offset：挂点位置照旧取下层（零姿态），item_rotation 照旧只转不挪。
        AnimationEntry turn = entry("herb_knife_cut", "main", TURN, clip("r_forearm"));
        assertNull(turn.itemOffset());
        Pose socket = sample(turn, false, 0.4)[BoneId.R_ITEM.ordinal()];
        assertPosition(Rig.zeroPose()[BoneId.R_ITEM.ordinal()].position(), socket);
        assertEquals(-40, socket.rotation().x(), TOLERANCE);
        AnimationEntry plain = entry("plain", "main", "", clip("r_forearm"));
        assertNull(plain.itemOffset());
        assertPosition(Rig.zeroPose()[BoneId.R_ITEM.ordinal()].position(),
                sample(plain, false, 0.4)[BoneId.R_ITEM.ordinal()]);
    }

    @Test
    void malformedTracksAndUnboundHandsAreRejected() {
        for (String bad : new String[]{
                ",\"item_offset\":[]",
                ",\"item_offset\":{}",
                ",\"item_offset\":[[0,-9]]",
                ",\"item_offset\":[[0,[0,-9]]]",
                ",\"item_offset\":[[0.5,[0,0,0]],[0.5,[0,-9,0]]]",
                ",\"item_offset\":[[1.5,[0,0,0]]]",
                ",\"item_offset\":[[0,[\"0\",-9,0]]]"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> entry("water_bucket_hold", "main", bad, clip("r_forearm")), bad);
        }
        for (String hand : new String[]{"both", "none"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> entry("water_bucket_hold", hand, HANG, clip("r_forearm")), hand);
        }
    }
}
