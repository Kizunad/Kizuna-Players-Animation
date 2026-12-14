package dev.kizuna.playeranimation.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 第一人称吃喝时手持物不能贴到镜头上盖住画面；数据来自进测试前逐帧取样的 {@link EatViewProbe}。 */
final class EatViewClientTest {
    // 原版第一人称吃喝（修后实测，作业 1214-100954-aw）最多盖住 19.3%（副手面包，含碎屑粒子），
    // 主手面包 15.0%、药水 10.5%；全身通道把面包送到嘴边时 70%–87%（作业 1214-100954-rw）。
    private static final double MAX_COVERAGE = 0.25;
    // 低于它说明这一趟手和物品根本没画出来，修法不能是什么都不画。
    private static final double MIN_COVERAGE = 0.005;
    // 一口要 32 刻。无头客户端出帧慢、一次补十刻，集成服务器先吃完，客户端看到的使用刻数常停在二十出头就重开；
    // 取到半口以上即可：挡屏版本第 8 刻起食物已经贴脸。
    private static final int MIN_USED_TICKS = 16;

    @BeforeAll
    static void writeTable() throws IOException {
        // 逐帧比例落盘，便于对照前后对比片定阈值。
        String table = EatViewProbe.RESULTS.entrySet().stream()
                .flatMap(entry -> entry.getValue().samples().stream()
                        .map(sample -> "%s\t%d\t%d\t%.4f".formatted(entry.getKey().id, sample.frame(),
                                sample.usedTicks(), sample.coverage())))
                .collect(Collectors.joining("\n", "case\tframe\tused_ticks\tcoverage\n", "\n"));
        Files.writeString(Path.of("eatview-coverage.tsv"), table);
    }

    @ParameterizedTest
    @EnumSource(EatViewProbe.Case.class)
    void firstPersonEatingAndDrinkingMustNotCoverTheScreen(EatViewProbe.Case current) {
        EatViewProbe.Result result = EatViewProbe.RESULTS.get(current);
        assertNotNull(result, "没有取到 " + current.id + " 的帧");
        assertTrue(result.released(), current.id + " 没有进入使用状态，取样不成立");
        assertTrue(result.maxUsedTicks() >= MIN_USED_TICKS,
                current.id + " 只取到使用第 " + result.maxUsedTicks() + " 刻");
        double max = result.maxCoverage();
        assertTrue(max <= MAX_COVERAGE, "%s 手持物最多盖住画面 %.1f%%，上限 %.0f%%".formatted(
                current.id, max * 100, MAX_COVERAGE * 100));
        assertTrue(max >= MIN_COVERAGE, "%s 手和物品几乎没画出来（%.2f%%）".formatted(current.id, max * 100));
        assertFalse(result.vanillaHandsAfter(), current.id + " 吃喝完后仍停在原版手臂绘制");
    }
}
