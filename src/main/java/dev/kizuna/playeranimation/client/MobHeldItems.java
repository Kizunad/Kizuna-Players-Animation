package dev.kizuna.playeranimation.client;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** 生物手里画什么：缺省画它真拿着的；附属放自己的动作时可以换成动作用的东西，或者让那只手空着。只管画，不动真物品。 */
public final class MobHeldItems {
    /** 空的 Optional 表示不管；里面是空物品表示这只手空着。 */
    @FunctionalInterface
    public interface Source {
        Optional<ItemStack> held(LivingEntity entity, HumanoidArm arm);
    }

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();

    private MobHeldItems() {
        // 只有静态调用。
    }

    /** 客户端启动时登记；先登记的先问。 */
    public static void register(Source source) {
        SOURCES.add(source);
    }

    static ItemStack shown(LivingEntity entity, HumanoidArm arm, ItemStack own) {
        for (Source source : SOURCES) {
            Optional<ItemStack> held = source.held(entity, arm);
            if (held.isPresent()) {
                return held.get();
            }
        }
        return own;
    }
}
