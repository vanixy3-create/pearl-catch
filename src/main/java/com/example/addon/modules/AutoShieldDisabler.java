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
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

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
        .description("Sadece kalkanı sana dönük olan oyunculara vurur.")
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
        .description("Balta soğuması dolana kadar bekler.")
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
        .description("Aynı oyuncuya tekrar vurmadan önce beklenecek tick.")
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
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        Iterator<Map.Entry<UUID, Integer>> it = cooldowns.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> e = it.next();
            e.setValue(e.getValue() - 1);
            if (e.getValue() <= 0) it.remove();
        }

        if (waitCooldown.get() && mc.player.getAttackStrengthScale(0.5f) < 0.95f) return;

        Player target = findTarget();
        if (target == null) return;

        FindItemResult axe = InvUtils.findInHotbar(stack -> isAxe(stack));
        if (!axe.found()) return;

        boolean holdingAxe = isAxe(mc.player.getMainHandItem());
        if (!holdingAxe) InvUtils.swap(axe.slot(), swapBack.get());

        mc.gameMode.attack(mc.player, target);
        if (mc.getConnection() != null) {
            mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
        }

        if (!holdingAxe && swapBack.get()) InvUtils.swapBack();

        cooldowns.put(target.getUUID(), retryDelay.get());
    }

    private Player findTarget() {
        Player best = null;
        double bestDist = Double.MAX_VALUE;

        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive() || player.isSpectator()) continue;
            if (ignoreFriends.get() && Friends.get().isFriend(player)) continue;
            if (cooldowns.containsKey(player.getUUID())) continue;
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

    /** Hedefin bakış yönü bize doğruysa kalkan vuruşumuzu karşılar. */
    private boolean isShieldFacingMe(Player target) {
        Vec3 look = target.getViewVector(1.0f).normalize();
        Vec3 toMe = mc.player.position().subtract(target.position()).normalize();
        return look.dot(toMe) > 0;
    }

    private boolean isAxe(ItemStack stack) {
        return stack.is(ItemTags.AXES);
    }
}
