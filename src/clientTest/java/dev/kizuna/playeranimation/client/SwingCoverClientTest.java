package dev.kizuna.playeranimation.client;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 式命中时的原版挥手不能在式的剪辑淡出时露出来；没有剪辑的普攻照旧有挥砍。 */
final class SwingCoverClientTest {
    @Test
    void techniqueStrikeNeverShowsTheGenericSwing() {
        for (var take : SwingCoverProbe.TAKES) {
            var samples = samples(take);
            assertTrue(seen(samples, take.clip(), 0, SwingCoverProbe.STOP_TICK), take + " 的剪辑没播出来");
            assertFalse(seen(samples, take.swing(), 0, SwingCoverProbe.PLAIN_SWING_TICK),
                    take + " 露出了通用挥砍：" + samples);
        }
    }

    @Test
    void plainSwingAfterwardsIsStillDrawn() {
        for (var take : SwingCoverProbe.TAKES) {
            var samples = samples(take);
            assertTrue(seen(samples, take.swing(), SwingCoverProbe.PLAIN_SWING_TICK, Integer.MAX_VALUE),
                    take + " 之后的普攻没有挥砍：" + samples);
        }
    }

    private static List<SwingCoverProbe.Sample> samples(SwingCoverProbe.Take take) {
        // 取样没跑、或一直卡到漏看，都不能当成没露出来。
        var samples = SwingCoverProbe.SAMPLES.get(take);
        assertTrue(samples != null, take + " 没有取满样（机器太忙时客户端会漏看，见日志 swing-cover-probe）");
        return samples;
    }

    /** 服务端走到 [from, to] 之间时，客户端有没有在播这个动作。 */
    private static boolean seen(List<SwingCoverProbe.Sample> samples, String clip, int from, int to) {
        // 时间线数字是「下一个要做的刻」：等于 PLAIN_SWING_TICK 时普攻还没挥，仍算在式这一段。
        return samples.stream().anyMatch(sample -> sample.serverTick() >= from && sample.serverTick() <= to
                && sample.playing().contains(clip));
    }
}
