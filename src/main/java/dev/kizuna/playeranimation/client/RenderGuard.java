package dev.kizuna.playeranimation.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import dev.kizuna.playeranimation.animation.AnimationPlayer;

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
 *
 * <p>提交段和绘制段（装备、拖影、手持物、蒙皮顶点）出错时，这一帧的取样已经挂上，同一帧里只能把出错的那一件交还原版。
 * 这类错误不随玩家操作变化（网格和骨架对不上之类），下一帧照样会抛；若像取样段那样只退 200ms，
 * 画面会每 200ms 在 PA 和原版之间跳一帧。所以提交段出错的实体「黏」在原版上，直到它卸载或资源重载，
 * 取样入口见到黏住的实体直接不挂帧，整只实体按原版画，不闪。
 */
public final class RenderGuard {
    /** 抛出后这么久内，第一人称手臂入口认为身体这趟已退回原版，放原版手臂出来。 */
    private static final long FALLBACK_WINDOW_NANOS = 200_000_000L;
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static final Map<Integer, Long> FAILED_AT = new ConcurrentHashMap<>();
    private static final Set<Integer> STUCK = ConcurrentHashMap.newKeySet();
    private static volatile Supplier<RuntimeException> faultForTest;
    private static volatile Supplier<RuntimeException> submitFaultForTest;
    /** 提交段故障只注入到这个入口；null 表示所有 submitFrame 入口。 */
    private static volatile String submitFaultEntry;
    /** 提交段故障只注入到这个实体；null 表示所有实体。 */
    private static volatile Integer submitFaultEntity;
    /** 只给测试用：注入的提交段故障实际打到的「入口#实体」。 */
    private static final Set<String> FAULTED = ConcurrentHashMap.newKeySet();

    private RenderGuard() { }

    /** 开发和测试抛，正式包兜住；与 AnimationPlayer 的越界处理同一个开关。 */
    public static boolean strict() {
        return AnimationPlayer.strict();
    }

    /** 只给测试用：true/false 强制开发或正式行为，null 恢复按运行环境判断。 */
    public static void strictOverride(Boolean strict) {
        AnimationPlayer.strictOverride(strict);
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
        return submit(entry, entityId, stack, false, body);
    }

    /**
     * 实体提交段和绘制段（取样已挂上帧之后）：同 {@link #submit}，另外出错的实体黏在原版上，
     * 下一帧起取样入口不再挂帧，见类说明。
     */
    public static boolean submitFrame(String entry, int entityId, PoseStack stack, Supplier<Boolean> body) {
        return submit(entry, entityId, stack, true, body);
    }

    private static boolean submit(String entry, int entityId, PoseStack stack, boolean sticky,
                                  Supplier<Boolean> body) {
        PoseStack.Pose entered = stack.last();
        try {
            Supplier<RuntimeException> fault = submitFaultForTest;
            if (sticky && fault != null && (submitFaultEntry == null || submitFaultEntry.equals(entry))
                    && (submitFaultEntity == null || submitFaultEntity == entityId)) {
                // 测试在真实提交入口里注入故障，代替「网格和骨架对不上」这类确定性错误。
                FAULTED.add(entry + "#" + entityId);
                throw fault.get();
            }
            return body.get();
        } catch (RuntimeException failure) {
            unwind(stack, entered);
            handle(entry, entityId, failure);
            if (sticky) {
                STUCK.add(entityId);
            }
            return false;
        }
    }

    /**
     * 附加画面（别的模组跟着手持物画的特效、风痕样式）：抛出时只丢掉这一样，实体照常按 PA 画，不记退回原版。
     * stack 可以是 null（取样时没有）；开发和测试照旧抛。
     */
    static void aside(String entry, PoseStack stack, Runnable body) {
        PoseStack.Pose entered = stack == null ? null : stack.last();
        try {
            body.run();
        } catch (RuntimeException failure) {
            if (stack != null) {
                unwind(stack, entered);
            }
            if (strict()) {
                throw failure;
            }
            String where = where(failure);
            if (firstOfKind(failure, where)) {
                PlayerAnimationClient.LOG.warn("附加画面 {} 出错，这一样不画，身体和物品照常；同类错误（{} @ {}）只提示这一次",
                        entry, failure.getClass().getSimpleName(), where, failure);
            }
        }
    }

    private static void unwind(PoseStack stack, PoseStack.Pose entered) {
        // PoseStack 按层复用 Pose 对象，进入时那一层的对象就是要回到的位置。
        while (stack.last() != entered && !stack.isEmpty()) {
            stack.popPose();
        }
    }

    private static String where(RuntimeException failure) {
        StackTraceElement[] trace = failure.getStackTrace();
        return trace.length > 0 ? trace[0].toString() : "?";
    }

    private static boolean firstOfKind(RuntimeException failure, String where) {
        return WARNED.add(failure.getClass().getName() + "@" + where);
    }

    /**
     * 提交段各 mixin 取帧用：状态上挂着帧、但实体这一帧里已经黏到原版（前一个入口刚出错）时返回 null，
     * 后面的入口和绘制都按原版走，同一帧里不再半 PA 半原版地往下画。
     */
    public static EntityFrame liveFrame(Object state) {
        EntityFrame frame = EntityFrame.of(state);
        return frame != null && STUCK.contains(frame.entityId()) ? null : frame;
    }

    /** 提交段出过错的实体，卸载或资源重载前一直按原版画。 */
    public static boolean stuckToVanilla(int entityId) {
        return STUCK.contains(entityId);
    }

    /** 资源重载后网格和骨架都重建了，给黏住的实体重新试 PA 的机会。 */
    public static void releaseStuck() {
        STUCK.clear();
    }

    /** 这个实体刚刚（这一帧或上一帧）退回过原版，或者已黏在原版上。 */
    public static boolean fellBackRecently(int entityId) {
        if (STUCK.contains(entityId)) {
            return true;
        }
        Long at = FAILED_AT.get(entityId);
        return at != null && System.nanoTime() - at < FALLBACK_WINDOW_NANOS;
    }

    static void forget(int entityId) {
        FAILED_AT.remove(entityId);
        STUCK.remove(entityId);
    }

    private static void handle(String entry, int entityId, RuntimeException failure) {
        if (strict()) {
            throw failure;
        }
        FAILED_AT.put(entityId, System.nanoTime());
        String where = where(failure);
        if (firstOfKind(failure, where)) {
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

    /** 只给测试用：实体提交段（submitFrame）每次都抛这个异常；null 撤掉。 */
    static void submitFaultForTest(Supplier<RuntimeException> fault) {
        submitFaultForTest(null, fault);
    }

    /** 只给测试用：只在名为 entry 的提交入口抛（null 即所有入口）；fault 为 null 撤掉。 */
    static void submitFaultForTest(String entry, Supplier<RuntimeException> fault) {
        submitFaultForTest(entry, null, fault);
    }

    /** 只给测试用：只在名为 entry 的提交入口、只对这个实体抛（null 即不限）；fault 为 null 撤掉。 */
    static void submitFaultForTest(String entry, Integer entityId, Supplier<RuntimeException> fault) {
        submitFaultEntry = entry;
        submitFaultEntity = entityId;
        submitFaultForTest = fault;
    }

    /** 只给测试用：上次 resetForTest（或 forget）之后，这个实体有没有退回过原版。 */
    static boolean fellBackSinceReset(int entityId) {
        // 按事件判，不看隔了多久：机器忙时一帧就能拖过 fellBackRecently 的 200ms 窗口。
        return STUCK.contains(entityId) || FAILED_AT.containsKey(entityId);
    }

    /** 只给测试用：注入故障打到过的「入口#实体」。 */
    static Set<String> faultedForTest() {
        return Set.copyOf(FAULTED);
    }

    static void resetForTest() {
        FAULTED.clear();
        WARNED.clear();
        FAILED_AT.clear();
        STUCK.clear();
    }
}
