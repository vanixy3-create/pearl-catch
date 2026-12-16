package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Modülün tuşuna basınca:
 *  1) hotbar'daki ender pearl'ü havaya atar,
 *  2) kısa bir süre sonra wind charge'ı pearl'e nişanlayıp atar,
 *  3) kendini kapatır.
 *
 * auto-pearl-catch      -> bakış yönüne atar
 * diagonal-pearl-catch  -> bakış yönünden yana doğru çapraz açıyla atar
 */
public class PearlWindCatch extends Module {
    private enum Stage { THROW, WAIT, WIND }

    private final boolean diagonal;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> windDelay = sgGeneral.add(new IntSetting.Builder()
        .name("wind-delay")
        .description("Pearl atıldıktan kaç tick sonra wind charge atılsın.")
        .defaultValue(3)
        .min(1)
        .sliderMax(15)
        .build()
    );

    private final Setting<Double> lead = sgGeneral.add(new DoubleSetting.Builder()
        .name("lead-ticks")
        .description("Pearl'ün önünü ne kadar nişanlasın (tick).")
        .defaultValue(1.5)
        .min(0)
        .sliderMax(6)
        .build()
    );

    private final Setting<Double> diagonalYaw = sgGeneral.add(new DoubleSetting.Builder()
        .name("diagonal-yaw")
        .description("Çapraz modda bakış yönünden kaç derece yana atılsın.")
        .defaultValue(45)
        .min(5)
        .max(90)
        .sliderMax(90)
        .visible(() -> diagonal)
        .build()
    );

    private final Setting<Double> diagonalPitch = sgGeneral.add(new DoubleSetting.Builder()
        .name("diagonal-pitch")
        .description("Çapraz modda pearl'ün atılacağı pitch (negatif = yukarı).")
        .defaultValue(-45)
        .min(-90)
        .max(0)
        .sliderMin(-90)
        .sliderMax(0)
        .visible(() -> diagonal)
        .build()
    );

    private final Setting<Boolean> right = sgGeneral.add(new BoolSetting.Builder()
        .name("right-side")
        .description("Açık: sağa, kapalı: sola çapraz.")
        .defaultValue(true)
        .visible(() -> diagonal)
        .build()
    );

    private Stage stage;
    private int timer;

    public PearlWindCatch(String name, boolean diagonal) {
        super(Categories.Movement, name, diagonal
            ? "Pearl'ü çapraz atıp wind charge ile vurur."
            : "Pearl'ü havaya atıp wind charge ile vurur.");
        this.diagonal = diagonal;
    }

    @Override
    public void onActivate() {
        if (mc.player == null) {
            toggle();
            return;
        }

        if (!InvUtils.findInHotbar(Items.ENDER_PEARL).found()) {
            error("Hotbar'da ender pearl yok.");
            toggle();
            return;
        }
        if (!InvUtils.findInHotbar(Items.WIND_CHARGE).found()) {
            error("Hotbar'da wind charge yok.");
            toggle();
            return;
        }

        stage = Stage.THROW;
        timer = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null || stage == null) return;

        switch (stage) {
            case THROW -> {
                double yaw = mc.player.getYRot();
                double pitch = mc.player.getXRot();

                if (diagonal) {
                    yaw += right.get() ? diagonalYaw.get() : -diagonalYaw.get();
                    pitch = diagonalPitch.get();
                }

                stage = Stage.WAIT;
                timer = 0;
                Rotations.rotate(yaw, pitch, 100, () -> useItem(Items.ENDER_PEARL));
            }

            case WAIT -> {
                timer++;
                Entity pearl = findPearl();

                if (pearl == null) {
                    if (timer > 20) {
                        error("Pearl bulunamadı, iptal edildi.");
                        toggle();
                    }
                    return;
                }

                if (timer >= windDelay.get()) stage = Stage.WIND;
            }

            case WIND -> {
                Entity pearl = findPearl();
                if (pearl == null) {
                    toggle();
                    return;
                }

                Vec3 aim = pearl.getBoundingBox().getCenter()
                    .add(pearl.getDeltaMovement().scale(lead.get()));

                Rotations.rotate(Rotations.getYaw(aim), Rotations.getPitch(aim), 100,
                    () -> useItem(Items.WIND_CHARGE));

                toggle();
            }
        }
    }

    @Override
    public void onDeactivate() {
        stage = null;
        timer = 0;
    }

    private Entity findPearl() {
        Entity best = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e.getType() == EntityType.ENDER_PEARL && e.isAlive()
                && e instanceof Projectile projectile && projectile.getOwner() == mc.player) {
                if (best == null || e.tickCount < best.tickCount) best = e;
            }
        }
        return best;
    }

    private void useItem(Item item) {
        if (mc.player == null || mc.gameMode == null) return;

        FindItemResult result = InvUtils.findInHotbar(item);
        if (!result.found()) return;

        InvUtils.swap(result.slot(), true);
        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        mc.player.swing(InteractionHand.MAIN_HAND);
        InvUtils.swapBack();
    }
}
