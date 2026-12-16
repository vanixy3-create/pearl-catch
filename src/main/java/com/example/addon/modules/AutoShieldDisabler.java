package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Kalkan tutan (block yapan) oyuncuyu bulur, hotbar'daki baltaya geçer,
 * vurup kalkanını devre dışı bırakır ve eski slota geri döner.
 */
public class AutoShieldDisabler extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range")
        .description("Hedef için maksimum mesafe.")
        .defaultValue(3.5)
        .min(1)
        .sliderMax(6)
        .build()
    );

    private final Setting<Boolean> onlyFacing = sgGeneral.add(new BoolSetting.Builder()
        .name("only-facing")
        .description("Sadece kalkanı sana dönük olan oyunculara vurur (kalkan sadece öne karşı çalışır).")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreFriends = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-friends")
        .description("Arkadaşlara vurmaz.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> waitCooldown = sgGeneral.add(new BoolSetting.Builder()
        .name("wait-cooldown")
        .description("Balta soğuması dolana kadar bekler (tam hasar/etki için).")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> swapBack = sgGeneral.add(new BoolSetting.Builder()
        .name("swap-back")
        .description("Vurduktan sonra önceki slota geri döner.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> retryDelay = sgGeneral.add(new IntSetting.Builder()
        .name("retry-delay")
        .description("Aynı oyuncuya tekrar vurmadan önce beklenecek tick (kalkan 100 tick kapalı kalır).")
        .defaultValue(100)
        .min(0)
        .sliderMax(120)
        .build()
    );

    // Hedef UUID -> tekrar denemeye kadar kalan tick
    private final Map<UUID, Integer> cooldowns = new HashMap<>();

    public AutoShieldDisabler() {
        super(Categories.Combat, "auto-shield-disabler", "Rakibin kalkanını otomatik olarak baltayla kırar.");
    }

    @Override
    public void onDeactivate() {
        cooldowns.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null || mc.interactionManager == null) return;

        // Cooldown sayaçlarını düşür
        Iterator<Map.Entry<UUID, Integer>> it = cooldowns.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> e = it.next();
            e.setValue(e.getValue() - 1);
            if (e.getValue() <= 0) it.remove();
        }

        if (waitCooldown.get() && mc.player.getAttackCooldownProgress(0.5f) < 0.95f) return;

        PlayerEntity target = findTarget();
        if (target == null) return;

        FindItemResult axe = InvUtils.findInHotbar(stack -> isAxe(stack));
        if (!axe.found()) return;

        // Balta zaten elimizdeyse geçmeye gerek yok
        boolean holdingAxe = isAxe(mc.player.getMainHandStack());
        if (!holdingAxe) InvUtils.swap(axe.slot(), swapBack.get());

        mc.interactionManager.attackEntity(mc.player, target);
        mc.player.swingHand(Hand.MAIN_HAND);

        if (!holdingAxe && swapBack.get()) InvUtils.swapBack();

        cooldowns.put(target.getUuid(), retryDelay.get());
    }

    private PlayerEntity findTarget() {
        PlayerEntity best = null;
        double bestDist = Double.MAX_VALUE;

        for (PlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player || !player.isAlive() || player.isSpectator()) continue;
            if (ignoreFriends.get() && Friends.get().isFriend(player)) continue;
            if (cooldowns.containsKey(player.getUuid())) continue;
            if (!player.isBlocking()) continue;

            double dist = mc.player.distanceTo(player);
            if (dist > range.get()) continue;

            if (onlyFacing.get() && !isShieldFacingMe(player)) continue;

            if (dist < bestDist) {
                bestDist = dist;
                best = player;
            }
        }
        return best;
    }

    /** Hedefin bakış yönü bize doğruysa kalkan bizim vuruşumuzu karşılar. */
    private boolean isShieldFacingMe(PlayerEntity target) {
        Vec3d look = target.getRotationVec(1.0f).normalize();
        Vec3d toMe = mc.player.getEntityPos().subtract(target.getEntityPos()).normalize();
        return look.dotProduct(toMe) > 0; // ~180° ön yarım küre
    }

    private boolean isAxe(ItemStack stack) {
        return stack.isIn(ItemTags.AXES);
    }
}
