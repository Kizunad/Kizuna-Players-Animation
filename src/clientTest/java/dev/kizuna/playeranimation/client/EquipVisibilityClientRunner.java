package dev.kizuna.playeranimation.client;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;

public final class EquipVisibilityClientRunner implements ClientModInitializer {
    private boolean finished;
    private final GuardReviewRecording recording = GuardReviewRecording.requested();
    private final FamilyReviewRecording family = FamilyReviewRecording.requested();
    private final ShieldRecording shield = ShieldRecording.requested();
    private final WeaponIdleRecording weaponIdle = WeaponIdleRecording.requested();
    private final ClipListRecording clips = ClipListRecording.requested();
    private final StanceDuoRecording duo = StanceDuoRecording.requested();
    private final StanceReviewRecording stances = new StanceReviewRecording();
    private final EatViewProbe eatView = new EatViewProbe();
    private final SpearClickProbe spearClicks = new SpearClickProbe();
    private final SwingCoverProbe swingCover = new SwingCoverProbe();
    private final HeldItemEffectsProbe heldEffects = new HeldItemEffectsProbe();
    private final RenderGuardProbe renderGuard = new RenderGuardProbe();
    private final MobRenderGuardProbe mobRenderGuard = new MobRenderGuardProbe();

    @Override
    public void onInitializeClient() {
        // 进入真实集成世界后在客户端主线程执行测试，结束后正常关闭客户端和服务器。
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (finished || client.level == null || client.player == null) {
                return;
            }
            if (duo != null) {
                // 起两个客户端互看架势，只录这一样，报告自己写。
                duo.tick(client);
                return;
            }
            if (recording != null && !recording.tick(client)) {
                return;
            }
            if (family != null && !family.tick(client)) {
                return;
            }
            if (shield != null && !shield.tick(client)) {
                return;
            }
            if (weaponIdle != null && !weaponIdle.tick(client)) {
                return;
            }
            if (clips != null && !clips.tick(client)) {
                return;
            }
            // 战斗架势走真实发包切六种，边走边核对摆的是选的那一种；设了帧目录才存图。
            if (!stances.tick(client)) {
                return;
            }
            // 拿矛连点要真实逐帧渲染：戳刺进度越界会在渲染线程直接崩。
            if (!spearClicks.tick(client)) {
                return;
            }
            // 式命中时的原版挥手：走真实发包逐刻取样，再在测试里断言。
            if (!swingCover.tick(client)) {
                return;
            }
            // 手持物附加画面和兵器风痕样式：逐段换登记和镜头取样。
            if (!heldEffects.tick(client)) {
                return;
            }
            // 总兜底实拍：注入取样故障后玩家仍在画面上。
            if (!renderGuard.tick(client)) {
                return;
            }
            // 生物提交段兜底实拍：覆盖层、发光层、盔甲、图层判断各注入一次故障。
            if (!mobRenderGuard.tick(client)) {
                return;
            }
            // 吃喝挡屏要真实逐帧渲染，先取样，再在测试里断言。
            if (!eatView.tick(client)) {
                return;
            }
            finished = true;
            runTests();
            client.stop();
        });
    }

    private static void runTests() {
        // 显式发现回归类，空测试集和中止的测试不能被当作成功。
        var request = LauncherDiscoveryRequestBuilder.request()
                .selectors(DiscoverySelectors.selectClass(EquipVisibilityClientTest.class),
                        DiscoverySelectors.selectClass(EntityPlaybackClientTest.class),
                        DiscoverySelectors.selectClass(MobModelVariantsClientTest.class),
                        DiscoverySelectors.selectClass(PlaybackClockClientTest.class),
                        DiscoverySelectors.selectClass(WayfarerItemModelsClientTest.class),
                        DiscoverySelectors.selectClass(SpearClientTest.class),
                        DiscoverySelectors.selectClass(SwingCoverClientTest.class),
                        DiscoverySelectors.selectClass(HeldItemEffectsClientTest.class),
                        DiscoverySelectors.selectClass(RenderGuardClientTest.class),
                        DiscoverySelectors.selectClass(LateSwingClientTest.class),
                        DiscoverySelectors.selectClass(ItemStatePropertyClientTest.class),
                        DiscoverySelectors.selectClass(EatViewClientTest.class),
                        // 断线越线程的压力复现可能把共享播放表改坏，排在最后，不连累别的测试。
                        DiscoverySelectors.selectClass(DisconnectThreadClientTest.class))
                .build();
        var listener = new SummaryGeneratingListener();
        LauncherFactory.create().execute(request, listener);
        var summary = listener.getSummary();
        var console = new PrintWriter(System.out, true /* autoFlush */);
        summary.printTo(console);
        summary.printFailuresTo(console);
        Path report = Path.of(System.getProperty("kpa.clientTest.report"));
        try (var writer = new PrintWriter(Files.newBufferedWriter(report))) {
            boolean success = summary.getTestsFoundCount() > 0
                    && summary.getTestsSucceededCount() == summary.getTestsFoundCount()
                    && summary.getTotalFailureCount() == 0;
            writer.println("success=" + success);
            summary.printTo(writer);
            summary.printFailuresTo(writer);
        } catch (IOException failure) {
            throw new IllegalStateException("无法写入客户端测试报告", failure);
        }
    }
}
