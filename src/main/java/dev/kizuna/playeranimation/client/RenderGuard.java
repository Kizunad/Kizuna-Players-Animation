package dev.kizuna.playeranimation.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;

/**
 * PA 接进原版渲染的入口的总兜底（用户 12-15：「这种动画报错不应该崩溃啊」）。
 *
 * <p>正式包里，入口内抛出的 RuntimeException 被接住：这个实体这一帧退回原版姿态和原版渲染，
 * 同一类错误（异常类型 + 抛出位置）只带栈警告一次，连续出错的实体不会每帧刷日志。
 * 开发和测试环境（与 PlayerPlayback 越线程守卫同一个开关）照旧抛，好让测试当场抓到。
 *
 * <p>状态一致性：兜底只包「取样」和「提交」两段。取样段只往新建的渲染状态上挂帧数据，
 * 抛出时 {@code setData} 还没执行，状态上没有半截帧，提交阶段的各 mixin 读到 null 就走原版；
 * 播放器内部列表的每个写操作（scrub、stop、play）都是先校验后改、单步完成的，中途抛出只是后面的步骤
 * 没做，下一帧按当刻原版状态重新取样补上。提交段由调用方传入 PoseStack，抛出时弹回进入前的层数。
 */
public final class RenderGuard {
    /** 抛出后这么久内，第一人称手臂入口认为身体这趟已退回原版，放原版手臂出来。 */
    private static final long FALLBACK_WINDOW_NANOS = 200_000_000L;
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static final Map<Integer, Long> FAILED_AT = new ConcurrentHashMap<>();
    private static volatile Boolean strictOverride;
    private static volatile Supplier<RuntimeException> faultForTest;

    private RenderGuard() { }

    /** 开发和测试抛，正式包兜住。 */
    public static boolean strict() {
        Boolean override = strictOverride;
        if (override != null) {
            return override;
        }
        return FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    /** 只给测试用：true/false 强制开发或正式行为，null 恢复按运行环境判断。 */
    public static void strictOverride(Boolean strict) {
        strictOverride = strict;
    }

    /** 取样段：抛出时返回 fallback（null 即这一帧用原版）。 */
    public static <T> T sample(String entry, int entityId, Supplier<T> body, T fallback) {
        try {
            Supplier<RuntimeException> fault = faultForTest;
            if (fault != null) {
                // 测试在真实取样入口里注入一次故障，代替「下一个没想到的越界」。
                throw fault.get();
            }
            return body.get();
        } catch (RuntimeException failure) {
            handle(entry, entityId, failure);
            return fallback;
        }
    }

    /** 提交段：抛出时把 PoseStack 弹回进入时的层数，返回 false 表示这一帧交还原版。 */
    public static boolean submit(String entry, int entityId, PoseStack stack, Supplier<Boolean> body) {
        PoseStack.Pose entered = stack.last();
        try {
            return body.get();
        } catch (RuntimeException failure) {
            // PoseStack 按层复用 Pose 对象，进入时那一层的对象就是要回到的位置。
            while (stack.last() != entered && !stack.isEmpty()) {
                stack.popPose();
            }
            handle(entry, entityId, failure);
            return false;
        }
    }

    /** 这个实体刚刚（这一帧或上一帧）退回过原版。 */
    public static boolean fellBackRecently(int entityId) {
        Long at = FAILED_AT.get(entityId);
        return at != null && System.nanoTime() - at < FALLBACK_WINDOW_NANOS;
    }

    static void forget(int entityId) {
        FAILED_AT.remove(entityId);
    }

    private static void handle(String entry, int entityId, RuntimeException failure) {
        if (strict()) {
            throw failure;
        }
        FAILED_AT.put(entityId, System.nanoTime());
        StackTraceElement[] trace = failure.getStackTrace();
        String where = trace.length > 0 ? trace[0].toString() : "?";
        if (WARNED.add(failure.getClass().getName() + "@" + where)) {
            PlayerAnimationClient.LOG.warn("动画渲染入口 {} 出错，实体 {} 这一帧退回原版姿态；同类错误（{} @ {}）只提示这一次",
                    entry, entityId, failure.getClass().getSimpleName(), where, failure);
        }
    }

    /** 只给测试用：已经警告过的错误类数目。 */
    static int warnedKinds() {
        return WARNED.size();
    }

    /** 只给测试用：取样入口每次都抛这个异常；null 撤掉。 */
    static void faultForTest(Supplier<RuntimeException> fault) {
        faultForTest = fault;
    }

    static void resetForTest() {
        WARNED.clear();
        FAILED_AT.clear();
    }
}
