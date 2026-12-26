package dev.kizuna.playeranimation.client;

import dev.kizuna.playeranimation.client.HeldItemEffectsProbe.Phase;
import dev.kizuna.playeranimation.client.HeldItemEffectsProbe.Seen;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 手持物附加画面、兵器风痕样式：给了就照给的画，没给照旧，出错只丢这一样。 */
final class HeldItemEffectsClientTest {
    /** 通用风痕的宽：刃根 (0.2, 0.03) 到刃尖 (0.84, -0.07)。 */
    private static final float PLAIN_WIDTH = (float) Math.hypot(0.64, 0.1);
    private static final float LONG_WIDTH = 1.5f;
    private static final float TOLERANCE = 0.01f;

    @Test
    void weaponsWithoutStyleKeepTheOldTrail() {
        assertTrails(Phase.PLAIN, null, PLAIN_WIDTH);
    }

    @Test
    void styledWeaponUsesItsOwnEdges() {
        assertTrails(Phase.STYLED, HeldItemEffectsProbe.LONG, LONG_WIDTH);
    }

    @Test
    void forkedWeaponDrawsOneTrailPerStyle() {
        var styles = seen(Phase.TWIN).ribbons.stream().map(SwingTrails.Ribbon::style).collect(Collectors.toSet());
        assertEquals(Set.of(HeldItemEffectsProbe.LONG, HeldItemEffectsProbe.SHORT), styles);
    }

    @Test
    void onlyStylesForEveryoneIgnoreTheDrawRule() {
        assertTrue(seen(Phase.HIDDEN).ribbons.isEmpty(), "不该画的人画了风痕");
        assertTrails(Phase.HIDDEN_EVERYONE, HeldItemEffectsProbe.LONG_EVERYONE, LONG_WIDTH);
    }

    @Test
    void trailColorRunsFromHeadToTail() {
        assertEquals(0xFF0000, SwingTrails.color(HeldItemEffectsProbe.LONG, 0));
        assertEquals(0x800080, SwingTrails.color(HeldItemEffectsProbe.LONG, 0.5f));
        assertEquals(0x0000FF, SwingTrails.color(HeldItemEffectsProbe.LONG, 1));
    }

    @Test
    void brokenStyleFallsBackToThePlainTrail() {
        assertTrails(Phase.STYLE_FAULT, null, PLAIN_WIDTH);
        assertStillAnimated(Phase.STYLE_FAULT);
    }

    @Test
    void brokenEffectLeavesTheBodyOnPa() {
        assertTrue(seen(Phase.SOURCE_FAULT).submitted.getOrDefault(HeldItemEffects.View.BODY, 0) > 0, "故障没打到");
        assertStillAnimated(Phase.SOURCE_FAULT);
    }

    @Test
    void effectsAreSubmittedInEveryView() {
        assertOnlyView(Phase.BODY, HeldItemEffects.View.BODY);
        assertOnlyView(Phase.FIRST_BODY, HeldItemEffects.View.FIRST_PERSON_BODY);
        assertOnlyView(Phase.FIRST_HANDS, HeldItemEffects.View.FIRST_PERSON_HANDS);
    }

    private static void assertOnlyView(Phase phase, HeldItemEffects.View view) {
        Seen seen = seen(phase);
        assertTrue(seen.submitted.getOrDefault(view, 0) > 0, phase + " 没有提交：" + seen.submitted);
        // 换镜头那一刻可能还有上一帧的，别的画面不许成片出现。
        int others = seen.submitted.values().stream().mapToInt(Integer::intValue).sum() - seen.submitted.get(view);
        assertTrue(others <= 2, phase + " 混进了别的画面：" + seen.submitted);
        assertTrue(seen.finiteMounts, phase + " 的挂点矩阵不是有限数");
    }

    private static void assertTrails(Phase phase, SwingTrails.Style style, float width) {
        Seen seen = seen(phase);
        assertFalse(seen.ribbons.isEmpty(), phase + " 没有兵器风痕");
        for (SwingTrails.Ribbon ribbon : seen.ribbons) {
            if (style == null) {
                assertNull(ribbon.style(), phase + " 不该有样式");
            } else {
                assertSame(style, ribbon.style(), phase + " 的样式不对");
            }
            assertEquals(width, HeldItemEffectsProbe.width(ribbon), TOLERANCE, phase + " 的带子宽不对");
        }
    }

    private static void assertStillAnimated(Phase phase) {
        assertEquals(0, seen(phase).framesWithoutPa, phase + " 时玩家丢了 PA 帧");
        assertFalse(seen(phase).fellBack, phase + " 时玩家退回了原版");
    }

    private static Seen seen(Phase phase) {
        Seen seen = HeldItemEffectsProbe.SEEN.get(phase);
        assertTrue(seen != null, phase + " 没有取样");
        return seen;
    }
}
