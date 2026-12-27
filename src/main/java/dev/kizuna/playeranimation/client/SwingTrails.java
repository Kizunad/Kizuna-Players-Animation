package dev.kizuna.playeranimation.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.kizuna.playeranimation.animation.AnimationPlayer;
import dev.kizuna.playeranimation.animation.SwingWindow;
import dev.kizuna.playeranimation.model.BoneId;
import dev.kizuna.playeranimation.model.Rig;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 挥击的风痕和破风声。剪辑在索引 swings 里标了哪个部位在哪段时间挥过去：这段时间里每帧记下这个部位的两端，
 * 连成一条淡出的带子画出来；起挥那一刻在本机放一声破风。玩家和生物走同一条路，全在客户端，不发包。
 *
 * <p>位置记在实体自己的坐标里，带子跟着人走。兵器的带子按手里那件的模型量（{@link WeaponSpan}）：
 * 能割能刺的从刃根到刃尖、外缘最亮；钝器和软兵是一道中间亮、四边都淡掉的弧光。拳脚只记手、脚尖这一点，沿它走过的路画一道十字细条。</p>
 *
 * <p>谁的挥击画风痕由 {@link #drawFor} 定，默认都画；装了功法库时由粘合层接到格斗特效的总开关，只画本机玩家自己的。
 * 破风声不受它管，谁挥都响。</p>
 */
public final class SwingTrails {
    /** 一条带子上的一处：两端的位置和它已经过去了多久（0 到 1，1 是该消失了）。 */
    public record Edge(Vector3f inner, Vector3f outer, float age) { }

    /** 本帧要画的一条带子；style 为 null 时用通用的样子，那时 blunt 为 true 是钝器、软兵的弧光。 */
    public record Ribbon(List<Edge> edges, boolean heavy, boolean weapon, Style style, boolean blunt) { }

    /**
     * 一件兵器自己的风痕样子。
     *
     * @param inner 带子靠里的一边，挂点坐标，格（{@link HeldItemEffects.Held#mount} 那个坐标系）
     * @param outer 带子靠外的一边，同上
     * @param color 刚划过处的颜色，0xRRGGBB
     * @param tailColor 快消失处的颜色，0xRRGGBB
     * @param seconds 划过之后留多久，秒
     * @param everyone true 时不管 {@link #drawFor} 怎么定，谁挥都画
     */
    public record Style(Vector3f inner, Vector3f outer, int color, int tailColor, double seconds,
                        boolean everyone) {
        public Style {
            // 坏数据在这里就拦下，不留到画的时候。
            if (!inner.isFinite() || !outer.isFinite() || !(seconds > 0 && seconds <= MAX_SECONDS)) {
                throw new IllegalArgumentException("风痕样式不对：" + inner + " " + outer + " " + seconds);
            }
            inner = new Vector3f(inner);
            outer = new Vector3f(outer);
        }
    }

    /**
     * 按手里这件东西给样子；用通用的就返回空表。一件给几个就同时拖几道（比如分叉的刃，每锋一道）。
     * 挥击期间每帧调用，同一件东西每次要给相等的样子，变了会断开重画。
     */
    @FunctionalInterface
    public interface StyleSource {
        List<Style> styles(LivingEntity entity, HumanoidArm arm, ItemStack stack);
    }

    /** 一只手：拿着什么、这一帧画的是哪个模型画在哪（没画时 held 为 null）。 */
    public record Hand(ItemStack stack, EntityFrame.HeldItem held) { }

    private enum Kind { WEAPON, HAND, FOOT }

    /** strand：同一件兵器拖几道时的第几道，其余都是 0。 */
    private record Limb(Kind kind, boolean right, int strand) { }

    private record Sample(double time, Vector3f inner, Vector3f outer) {
        TrailCurve.Point innerPoint() {
            return new TrailCurve.Point(time, inner);
        }

        TrailCurve.Point outerPoint() {
            return new TrailCurve.Point(time, outer);
        }
    }

    private static final class Track {
        final Deque<Sample> samples = new ArrayDeque<>();
        boolean heavy;
        Style style;
        boolean blunt;
    }

    private static final class State {
        final Map<Limb, Track> tracks = new HashMap<>();
        /** 每个挥击段上一次出声的时刻。 */
        final Map<String, Double> sounded = new HashMap<>();
        double seen;
    }

    /** 能割、能刺的兵器。前两个标签归伤害仓，没装时不存在；后几个是它们默认收的，照样认得出原版刀剑。 */
    private static final List<TagKey<Item>> EDGED = List.of(meridian("kind/cutting"), meridian("kind/piercing"),
            ItemTags.SWORDS, ItemTags.AXES, ItemTags.SPEARS, meridian("sabers"));
    private static final double WEAPON_SECONDS = 0.2;
    /** 样式里残留时间的上限，秒：再长每帧要连的点就太多了。 */
    private static final double MAX_SECONDS = 1;
    private static final double LIMB_SECONDS = 0.16;
    /** 拳脚风痕半宽，格。 */
    private static final float LIMB_HALF_WIDTH = 0.07f;
    private static final float STILL_SQUARED = 1.0e-8f;
    private static final float NEARLY_VERTICAL = 0.9f;
    private static final double REPEAT_GAP_SECONDS = 0.1;
    /** 相邻两处之间再插几段，转弯处是弧不是折线。 */
    private static final int SUBDIVISIONS = 4;
    private static final float HEAVY_ALPHA = 0.6f;
    private static final float LIGHT_ALPHA = 0.38f;
    /** 带子靠里一侧淡到这么多，看起来是刃尖在发亮。 */
    private static final float INNER_ALPHA_SCALE = 0.12f;
    private static final float FADE_POWER = 1.5f;
    /** 钝器弧光最亮的一线在里外之间的位置，和它相对刃器的亮度。 */
    private static final float BLUNT_CORE = 0.6f;
    private static final float BLUNT_ALPHA_SCALE = 0.6f;
    /** 钝器弧光最前头这么一段（占残留时间）是渐亮的，不在兵器上切出一条硬边。 */
    private static final float BLUNT_LEAD = 0.2f;
    private static final float HEAVY_VOLUME = 0.8f;
    private static final float LIGHT_VOLUME = 0.55f;
    private static final float LOW_LAYER_PITCH = 0.85f;
    /** 同一式每次的音高在这个幅度里浮动，听着不重复。 */
    private static final float PITCH_JITTER = 0.08f;
    private static final int COLOR = 255;
    private static final int DEFAULT_TRAIL_COLOR = 0xEBF5FF;
    private static final double FORGET_SECONDS = 5;
    private static final int FORGET_ABOVE = 64;
    private static final Map<Integer, State> STATES = new HashMap<>();
    private static final Predicate<LivingEntity> EVERYONE = entity -> true;
    private static int trailColor = DEFAULT_TRAIL_COLOR;
    private static Predicate<LivingEntity> drawn = EVERYONE;
    private static final StyleSource PLAIN = (entity, arm, stack) -> List.of();
    private static StyleSource styles = PLAIN;

    private SwingTrails() {
        // 只有静态入口；状态按实体编号记，断线和换世界时清掉。
    }

    public static void clear() {
        STATES.clear();
        trailColor = DEFAULT_TRAIL_COLOR;
    }

    /** 换掉「谁的挥击画风痕」的判断。PA 自己不知道谁是玩家、谁是 NPC，规矩由上层给。 */
    public static void drawFor(Predicate<LivingEntity> whose) {
        drawn = Objects.requireNonNull(whose, "whose");
    }

    /** 换掉「哪件兵器的风痕长什么样」；null 恢复成都用通用的。出错时那一下用通用的样子。 */
    public static void styleBy(StyleSource source) {
        styles = source == null ? PLAIN : source;
    }

    public static void setTrailColor(int rgb) {
        // 颜色来自已校验的式型提示；0 保留默认的云光白。
        trailColor = rgb == 0 ? DEFAULT_TRAIL_COLOR : rgb & 0xFFFFFF;
    }

    /** 取帧时调用：记下这一帧正在挥的部位，起挥的放一声，返回这一帧要画的带子。 */
    public static List<Ribbon> observe(LivingEntity entity, AnimationPlayer animation, double now,
                                       PlayerMeshRenderer.Frame pose, Hand right, Hand left) {
        if (animation == null && !STATES.containsKey(entity.getId())) {
            return List.of();
        }
        State state = state(entity, now);
        boolean draw = drawn.test(entity);
        if (animation != null) {
            swinging(animation, now, !right.stack().isEmpty(), !left.stack().isEmpty(), (limb, swing, key) -> {
                sound(state, entity, limb, swing, key, now);
                Hand hand = limb.right() ? right : left;
                boolean heavy = swing.weight() == SwingWindow.Weight.HEAVY;
                List<Style> own = limb.kind() == Kind.WEAPON ? styles(entity, limb, hand) : List.of();
                if (own.isEmpty() && draw) {
                    record(track(state, limb, null /* style */, heavy), limb, now, pose, hand);
                }
                for (int strand = 0; strand < own.size(); strand++) {
                    if (shown(draw, own.get(strand))) {
                        Limb each = new Limb(limb.kind(), limb.right(), strand);
                        record(track(state, each, own.get(strand), heavy), each, now, pose, hand);
                    }
                }
            });
        }
        // 不画的只出声：已记下的带子也不交出去。
        return ribbons(state, now, draw);
    }

    private static boolean shown(boolean draw, Style style) {
        return draw || style != null && style.everyone();
    }

    private static Track track(State state, Limb limb, Style style, boolean heavy) {
        Track track = state.tracks.computeIfAbsent(limb, ignored -> new Track());
        if (!Objects.equals(track.style, style)) {
            // 换了兵器：旧的那条带子不和新的连在一起。
            track.samples.clear();
            track.style = style;
        }
        track.heavy = heavy;
        return track;
    }

    private static List<Style> styles(LivingEntity entity, Limb limb, Hand hand) {
        List<Style> found = new ArrayList<>();
        HumanoidArm arm = limb.right() ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
        RenderGuard.aside("swing_trail_style", null, () ->
                found.addAll(styles.styles(entity, arm, hand.stack())));
        return found;
    }

    /**
     * 每个逻辑 tick 调用：只管出声。声音不能只靠取帧：第一人称时自己的身体不画风痕，
     * 背后、视野外的人根本不取帧，可破风声都该听得见。和取帧那边共用「一段只响一声」，谁先到谁放。
     */
    public static void listen(LivingEntity entity, AnimationPlayer animation, double now) {
        boolean mainRight = entity.getMainArm() == HumanoidArm.RIGHT;
        boolean mainItem = !entity.getMainHandItem().isEmpty();
        boolean offItem = !entity.getOffhandItem().isEmpty();
        State state = state(entity, now);
        swinging(animation, now, mainRight ? mainItem : offItem, mainRight ? offItem : mainItem,
                (limb, swing, key) -> sound(state, entity, limb, swing, key, now));
    }

    private interface Swinging {
        void accept(Limb limb, SwingWindow swing, String key);
    }

    private static State state(LivingEntity entity, double now) {
        State state = STATES.get(entity.getId());
        if (state == null) {
            forgetStale(now);
            state = new State();
            STATES.put(entity.getId(), state);
        }
        state.seen = now;
        return state;
    }

    private static void swinging(AnimationPlayer animation, double now, boolean rightItem, boolean leftItem,
                                 Swinging each) {
        // 此刻正在挥、而且对得上手里拿没拿东西的每一段。
        for (AnimationPlayer.ActivePlayback active : animation.active(now)) {
            for (SwingWindow swing : active.entry().swings()) {
                if (!swing.contains(active.time())) {
                    continue;
                }
                Limb limb = limb(swing.part(), active.mirrored());
                if (applies(limb, rightItem, leftItem)) {
                    each.accept(limb, swing, active.entry().id() + '/' + swing.start() + '/' + swing.part());
                }
            }
        }
    }

    private static void sound(State state, LivingEntity entity, Limb limb, SwingWindow swing, String key,
                              double now) {
        if (starts(state, key, now, swing.end() - swing.start())) {
            whoosh(entity, limb.kind() == Kind.WEAPON, swing.weight() == SwingWindow.Weight.HEAVY);
        }
    }

    private static boolean starts(State state, String key, double now, double span) {
        // 一段挥击只响一声。时间在段的边上来回晃（游戏冻结、卡顿时一帧里的小数部分会倒回去）不算又挥了一次；
        // 过了一整段再进来，或者时钟整个往回跳了，才是新的一次。
        Double last = state.sounded.get(key);
        if (last != null && Math.abs(now - last) <= span + REPEAT_GAP_SECONDS) {
            return false;
        }
        state.sounded.put(key, now);
        return true;
    }

    private static Limb limb(SwingWindow.Part part, boolean mirrored) {
        // 索引按右撇子写：主手在右。镜像播放时左右对调。
        boolean right = switch (part) {
            case MAIN, R_HAND, R_FOOT -> !mirrored;
            case OFF, L_HAND, L_FOOT -> mirrored;
        };
        Kind kind = switch (part) {
            case MAIN, OFF -> Kind.WEAPON;
            case R_HAND, L_HAND -> Kind.HAND;
            case R_FOOT, L_FOOT -> Kind.FOOT;
        };
        return new Limb(kind, right, 0 /* strand */);
    }

    private static boolean applies(Limb limb, boolean rightItem, boolean leftItem) {
        // 兵器的挥击段要这只手里真有东西；空手的挥击段要这只手空着。脚不看手里拿什么。
        boolean holding = limb.right() ? rightItem : leftItem;
        return switch (limb.kind()) {
            case WEAPON -> holding;
            case HAND -> !holding;
            case FOOT -> true;
        };
    }

    private static void record(Track track, Limb limb, double now, PlayerMeshRenderer.Frame pose, Hand hand) {
        // 游戏暂停或冻结时时间不走，同一刻只记一次。
        if (!track.samples.isEmpty() && track.samples.getLast().time() >= now) {
            return;
        }
        var skeleton = pose.model().skeleton();
        Matrix4f[] matrices = pose.matrices();
        Vector3f inner;
        Vector3f outer;
        switch (limb.kind()) {
            case WEAPON -> {
                Matrix4f socket = Rig.itemTransform(skeleton, matrices, limb.right() ? BoneId.R_ITEM : BoneId.L_ITEM);
                Matrix4f mount = hand.held() == null ? socket : hand.held().transform();
                // 跟着兵器真正画出来的位置走（双手持、戳刺、离手都算在里面）。
                if (track.style == null) {
                    boolean edged = edged(hand.stack());
                    if (track.blunt == edged) {
                        // 挥到一半换了一类兵器：旧的带子不和新的连在一起。
                        track.samples.clear();
                        track.blunt = !edged;
                    }
                    WeaponSpan span = hand.held() == null ? WeaponSpan.SWORD
                            : WeaponSpan.of(hand.held().item(), edged);
                    inner = mount.transformPosition(new Vector3f(span.inner()));
                    outer = mount.transformPosition(new Vector3f(span.outer()));
                } else {
                    inner = mount.transformPosition(new Vector3f(track.style.inner()));
                    outer = mount.transformPosition(new Vector3f(track.style.outer()));
                }
            }
            case HAND -> {
                outer = origin(pose, limb.right() ? BoneId.R_HAND : BoneId.L_HAND);
                inner = outer;
            }
            default -> {
                outer = origin(pose, limb.right() ? BoneId.R_TOE : BoneId.L_TOE);
                inner = outer;
            }
        }
        track.samples.addLast(new Sample(now, inner, outer));
    }

    private static TagKey<Item> meridian(String path) {
        return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("meridian", path));
    }

    private static boolean edged(ItemStack stack) {
        return stack.is(Items.TRIDENT) || EDGED.stream().anyMatch(stack::is);
    }

    private static Vector3f origin(PlayerMeshRenderer.Frame pose, BoneId bone) {
        // 这根骨的枢轴此刻在实体坐标里的位置。
        return Rig.itemTransform(pose.model().skeleton(), pose.matrices(), bone).transformPosition(new Vector3f());
    }

    private static List<Ribbon> ribbons(State state, double now, boolean draw) {
        List<Ribbon> ribbons = new ArrayList<>();
        for (var entry : state.tracks.entrySet()) {
            boolean weapon = entry.getKey().kind() == Kind.WEAPON;
            Style style = entry.getValue().style;
            if (!shown(draw, style)) {
                continue;
            }
            double life = weapon ? WEAPON_SECONDS : LIMB_SECONDS;
            if (style != null) {
                life = style.seconds();
            }
            Deque<Sample> samples = entry.getValue().samples;
            while (!samples.isEmpty() && now - samples.getFirst().time() > life) {
                samples.removeFirst();
            }
            if (samples.size() < 2) {
                continue;
            }
            // 有自己样子的兵器照样式画，不分刃器钝器。
            boolean blunt = weapon && style == null && entry.getValue().blunt;
            List<Edge> edges = edges(new ArrayList<>(samples), now, life, blunt);
            if (weapon) {
                ribbons.add(new Ribbon(edges, entry.getValue().heavy, true /* weapon */, style, blunt));
                continue;
            }
            for (boolean upright : new boolean[] {false, true}) {
                ribbons.add(new Ribbon(streak(edges, upright), entry.getValue().heavy, false /* weapon */,
                        null /* style */, false /* blunt */));
            }
        }
        return ribbons;
    }

    private static List<Edge> edges(List<Sample> samples, double now, double life, boolean blunt) {
        // 相邻两处之间按样条插几段；两头没有邻居时拿自己顶替。
        // 钝器的弧光淡，折一下就看得见，按取样时刻弯；刃器和拳脚还是原来的弯法。
        List<Edge> edges = new ArrayList<>();
        for (int index = 0; index + 1 < samples.size(); index++) {
            Sample before = samples.get(Math.max(0, index - 1));
            Sample from = samples.get(index);
            Sample to = samples.get(index + 1);
            Sample after = samples.get(Math.min(samples.size() - 1, index + 2));
            for (int step = 0; step < SUBDIVISIONS; step++) {
                float amount = step / (float) SUBDIVISIONS;
                double time = from.time() + (to.time() - from.time()) * amount;
                float age = (float) ((now - time) / life);
                if (blunt) {
                    edges.add(new Edge(
                            TrailCurve.at(before.innerPoint(), from.innerPoint(), to.innerPoint(), after.innerPoint(),
                                    amount),
                            TrailCurve.at(before.outerPoint(), from.outerPoint(), to.outerPoint(), after.outerPoint(),
                                    amount), age));
                    continue;
                }
                edges.add(new Edge(spline(before.inner(), from.inner(), to.inner(), after.inner(), amount),
                        spline(before.outer(), from.outer(), to.outer(), after.outer(), amount), age));
            }
        }
        Sample last = samples.getLast();
        edges.add(new Edge(last.inner(), last.outer(), (float) ((now - last.time()) / life)));
        return edges;
    }

    private static List<Edge> streak(List<Edge> path, boolean upright) {
        // 拳脚的风痕跟着拳头、脚尖走成一道细条。直拳是顺着小臂捅出去的，拿小臂当带子的宽会缩成一条线，
        // 所以宽度取和行进方向垂直的方向；横竖各一片交成十字，从哪边看都有面。
        List<Edge> edges = new ArrayList<>();
        Vector3f side = new Vector3f(1, 0, 0);
        for (int index = 0; index < path.size(); index++) {
            Vector3f center = path.get(index).outer();
            Vector3f heading = new Vector3f(path.get(Math.min(path.size() - 1, index + 1)).outer())
                    .sub(path.get(Math.max(0, index - 1)).outer());
            if (heading.lengthSquared() > STILL_SQUARED) {
                heading.normalize();
                // 行进方向接近竖直时拿前后方向当参照，免得叉积退化。
                Vector3f reference = Math.abs(heading.y) > NEARLY_VERTICAL
                        ? new Vector3f(0, 0, 1) : new Vector3f(0, 1, 0);
                side = new Vector3f(heading).cross(reference).normalize();
                if (upright) {
                    side = new Vector3f(heading).cross(side).normalize();
                }
            }
            Vector3f half = new Vector3f(side).mul(LIMB_HALF_WIDTH);
            edges.add(new Edge(new Vector3f(center).sub(half), new Vector3f(center).add(half), path.get(index).age()));
        }
        return edges;
    }

    private static Vector3f spline(Vector3f before, Vector3f from, Vector3f to, Vector3f after, float amount) {
        // Catmull-Rom：经过 from 和 to，弯向前后两处。
        float squared = amount * amount;
        float cubed = squared * amount;
        return new Vector3f(
                spline(before.x, from.x, to.x, after.x, amount, squared, cubed),
                spline(before.y, from.y, to.y, after.y, amount, squared, cubed),
                spline(before.z, from.z, to.z, after.z, amount, squared, cubed));
    }

    private static float spline(float before, float from, float to, float after, float amount, float squared,
                                float cubed) {
        return 0.5f * (2 * from + (to - before) * amount + (2 * before - 5 * from + 4 * to - after) * squared
                + (3 * from - before - 3 * to + after) * cubed);
    }

    /** 提交时调用：已经在原版实体变换之内。 */
    public static void submit(List<Ribbon> ribbons, PoseStack matrices, SubmitNodeCollector collector) {
        if (ribbons.isEmpty()) {
            return;
        }
        collector.submitCustomGeometry(matrices, RenderTypes.lightning(), (pose, buffer) -> {
            for (Ribbon ribbon : ribbons) {
                if (ribbon.blunt()) {
                    drawBlunt(ribbon, pose, buffer);
                } else {
                    draw(ribbon, pose, buffer);
                }
            }
        });
    }

    private static void draw(Ribbon ribbon, PoseStack.Pose pose, VertexConsumer buffer) {
        float strength = ribbon.heavy() ? HEAVY_ALPHA : LIGHT_ALPHA;
        // 兵器的带子靠刃根一侧淡下去；拳脚的细条两边一样亮。
        float inner = ribbon.weapon() ? INNER_ALPHA_SCALE : 1;
        for (int index = 0; index + 1 < ribbon.edges().size(); index++) {
            Edge from = ribbon.edges().get(index);
            Edge to = ribbon.edges().get(index + 1);
            float fromAlpha = strength * fade(from.age());
            float toAlpha = strength * fade(to.age());
            int fromColor = color(ribbon.style(), from.age());
            int toColor = color(ribbon.style(), to.age());
            // 两面都画：带子从哪边看都在。
            vertex(buffer, pose, from.inner(), fromColor, fromAlpha * inner);
            vertex(buffer, pose, from.outer(), fromColor, fromAlpha);
            vertex(buffer, pose, to.outer(), toColor, toAlpha);
            vertex(buffer, pose, to.inner(), toColor, toAlpha * inner);
            vertex(buffer, pose, to.inner(), toColor, toAlpha * inner);
            vertex(buffer, pose, to.outer(), toColor, toAlpha);
            vertex(buffer, pose, from.outer(), fromColor, fromAlpha);
            vertex(buffer, pose, from.inner(), fromColor, fromAlpha * inner);
        }
    }

    static int color(Style style, float age) {
        // 有自己样子的从头色渐变到尾色，没有的整条用通用颜色。
        if (style == null) {
            return trailColor;
        }
        float amount = Math.clamp(age, 0, 1);
        int mixed = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int head = style.color() >> shift & COLOR;
            int tail = style.tailColor() >> shift & COLOR;
            mixed |= Math.round(head + (tail - head) * amount) << shift;
        }
        return mixed;
    }

    private static void drawBlunt(Ribbon ribbon, PoseStack.Pose pose, VertexConsumer buffer) {
        // 中间一线最亮，里外两边、最前头和尾巴都淡到没有：看得出抡过去，看不出刃。
        float strength = (ribbon.heavy() ? HEAVY_ALPHA : LIGHT_ALPHA) * BLUNT_ALPHA_SCALE;
        for (int index = 0; index + 1 < ribbon.edges().size(); index++) {
            Edge from = ribbon.edges().get(index);
            Edge to = ribbon.edges().get(index + 1);
            Vector3f fromCore = new Vector3f(from.inner()).lerp(from.outer(), BLUNT_CORE);
            Vector3f toCore = new Vector3f(to.inner()).lerp(to.outer(), BLUNT_CORE);
            float fromAlpha = strength * fade(from.age()) * lead(from.age());
            float toAlpha = strength * fade(to.age()) * lead(to.age());
            half(buffer, pose, from.inner(), to.inner(), fromCore, toCore, fromAlpha, toAlpha);
            half(buffer, pose, from.outer(), to.outer(), fromCore, toCore, fromAlpha, toAlpha);
        }
    }

    private static void half(VertexConsumer buffer, PoseStack.Pose pose, Vector3f fromSide, Vector3f toSide,
                             Vector3f fromCore, Vector3f toCore, float fromAlpha, float toAlpha) {
        // 从边上（全透）到中线的一片，两面都画。
        vertex(buffer, pose, fromSide, trailColor, 0);
        vertex(buffer, pose, fromCore, trailColor, fromAlpha);
        vertex(buffer, pose, toCore, trailColor, toAlpha);
        vertex(buffer, pose, toSide, trailColor, 0);
        vertex(buffer, pose, toSide, trailColor, 0);
        vertex(buffer, pose, toCore, trailColor, toAlpha);
        vertex(buffer, pose, fromCore, trailColor, fromAlpha);
        vertex(buffer, pose, fromSide, trailColor, 0);
    }

    private static float lead(float age) {
        return Math.clamp(age / BLUNT_LEAD, 0, 1);
    }

    private static float fade(float age) {
        // 越旧越淡，尾巴收得快一些。
        return (float) Math.pow(Math.clamp(1 - age, 0, 1), FADE_POWER);
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vector3f position, int color,
                               float alpha) {
        int red = color >> 16 & COLOR;
        int green = color >> 8 & COLOR;
        int blue = color & COLOR;
        buffer.addVertex(pose, position.x, position.y, position.z)
                .setColor(red, green, blue, Math.round(alpha * COLOR));
    }

    private static void whoosh(LivingEntity entity, boolean weapon, boolean heavy) {
        // 本机放、不经服务端：声音和画面上的动作是同一个时钟。重的再叠一层低的。
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        String name = "swing." + (weapon ? "weapon" : "limb") + '.' + (heavy ? "heavy" : "light");
        SoundSource source = entity instanceof Player ? SoundSource.PLAYERS : SoundSource.HOSTILE;
        float pitch = 1 + (entity.getRandom().nextFloat() * 2 - 1) * PITCH_JITTER;
        double height = entity.getY() + entity.getBbHeight() * 0.6;
        level.playLocalSound(entity.getX(), height, entity.getZ(), sound(name), source,
                heavy ? HEAVY_VOLUME : LIGHT_VOLUME, pitch, false /* distanceDelay */);
        if (heavy) {
            level.playLocalSound(entity.getX(), height, entity.getZ(), sound("swing.low"), source,
                    HEAVY_VOLUME, pitch * LOW_LAYER_PITCH, false /* distanceDelay */);
        }
    }

    private static SoundEvent sound(String name) {
        return SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(PlayerAnimationClient.ID, name));
    }

    private static void forgetStale(double now) {
        // 实体多了才清：好一阵没露面的（卸载了、走远了）不留着。
        if (STATES.size() > FORGET_ABOVE) {
            STATES.values().removeIf(state -> now - state.seen > FORGET_SECONDS);
        }
    }
}
