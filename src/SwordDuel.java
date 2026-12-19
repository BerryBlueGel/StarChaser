package swordpilot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

final class SwordDuel {
    boolean forward, back, left, right, jump, sprint;
    private final TerrainRoute route = new TerrainRoute();
    private int tick, tapUntil, sideUntil, strafeSign, lastHurt, critAfter, pCritUntil, lastStrike;
    private boolean openingPending;
    private boolean stepBack, jumpingForCrit;
    String move = "接近";

    void begin(Entity target, LocalPlayer player) {
        release();
        tick = tapUntil = pCritUntil = lastStrike = 0;
        openingPending = true;
        route.reset();
        sideUntil = 10;
        strafeSign = target.getId() % 2 == 0 ? 1 : -1;
        critAfter = 12;
        lastHurt = player.hurtTime;
        move = "接近";
    }

    void release() {
        clearKeys();
        jumpingForCrit = false;
    }

    private void clearKeys() {
        forward = back = left = right = jump = sprint = false;
    }

    boolean tick(Minecraft mc, LocalPlayer player, Entity target, Runnable refreshCrosshair) {
        tick++;
        clearKeys();
        Vec3 eye = player.getEyePosition();
        double distance = HitboxAim.contactBox(target, eye).getBoundingBox().distanceToSqr(eye);
        refreshCrosshair.run();
        boolean onTarget = mc.hitResult instanceof EntityHitResult hit && SwordPilot.targetOwner(hit.getEntity()) == target;
        if (!onTarget && distance > 8) {
            openingPending = true;
            jumpingForCrit = false;
        }
        boolean freshHit = player.hurtTime > lastHurt;
        lastHurt = player.hurtTime;
        if (freshHit) pCritUntil = tick + 8;
        boolean enemyRising = target instanceof LivingEntity living && !living.onGround()
                && living.getDeltaMovement().y > 0.04;

        if (tick >= sideUntil) {
            strafeSign = -strafeSign;
            sideUntil = tick + 9 + player.getRandom().nextInt(8);
        }
        if (player.isUsingItem() || player.isPassenger() || player.isFallFlying()) {
            move = "等待";
            return false;
        }
        float charge = player.getAttackStrengthScale(0.5F);
        boolean grounded = player.onGround();
        boolean canJump = grounded && !player.onClimbable() && !player.isInWater();
        boolean falling = !grounded && player.fallDistance > 0;
        if (grounded) jumpingForCrit = false;
        var ground = grounded ? new TerrainRoute.Ground(mc.level, player) : null;

        if (openingPending && onTarget && charge >= 0.85F) {
            finishHit(player, ground, distance < 4);
            move = "抢首刀";
            return true;
        }
        boolean passiveCrit = falling && tick < pCritUntil && distance < 7;
        if (onTarget && charge >= (enemyRising ? 0.85F : 0.95F)
                && (!jumpingForCrit || falling || enemyRising)) {
            boolean crit = falling && !player.isSprinting() && (jumpingForCrit || passiveCrit);
            finishHit(player, ground, distance < 4);
            if (crit) move = "跳劈";
            return true;
        }

        if (jumpingForCrit && onTarget) {
            move = "准备落地前暴击";
            return false;
        }
        if (tick < tapUntil && onTarget) {
            move = stepBack ? "S-tap 拉距" : "W-tap 重置";
            back = stepBack;
            return false;
        }

        Vec3 separation = target.position().subtract(player.position());
        double closingSpeed = target.getDeltaMovement().dot(separation.normalize());
        boolean critWindow = !openingPending && lastStrike != 0 && tick - lastStrike <= 24 && tick >= critAfter
                && tick >= pCritUntil && onTarget && charge >= 0.48F && charge < 0.75F
                && distance > 2.4 && distance < 5.6 && Math.abs(separation.y) < 0.5
                && target.onGround() && closingSpeed > -0.12;
        if (canJump && critWindow && safeHop(player, ground)) {
            jump = true;
            jumpingForCrit = true;
            critAfter = tick + 24;
            move = "准备跳劈";
            return false;
        }
        if (freshHit && canJump && onTarget && charge < 0.68F && safeHop(player, ground)) {
            jump = true;
            move = "受击调整";
            return false;
        }
        if (!onTarget || distance > 6.9) {
            pursue(player, target, ground, canJump);
            return false;
        }
        Vec3 view = horizontalView(player);
        Vec3 side = new Vec3(view.z * strafeSign, 0, -view.x * strafeSign);
        Vec3 direction = distance < 2.6 ? side.subtract(view) : side;
        move = distance < 2.6 ? "拉开距离" : "横移等充能";
        drive(player, ground, direction, false, false);
        return false;
    }

    private void finishHit(LocalPlayer player, TerrainRoute.Ground ground, boolean close) {
        lastStrike = tick;
        openingPending = false;
        jumpingForCrit = false;
        stepBack = close && (ground == null || ground.edge(player.position(),
                player.position().subtract(horizontalView(player).scale(0.55))) != null);
        tapUntil = tick + 2;
        clearKeys();
        back = stepBack;
        move = stepBack ? "S-tap 拉距" : "W-tap 重置";
    }

    private static boolean safeHop(LocalPlayer player, TerrainRoute.Ground ground) {
        return ground.edge(player.position(), player.position().add(
                player.getDeltaMovement().multiply(3, 0, 3))) != null;
    }

    private void pursue(LocalPlayer player, Entity target, TerrainRoute.Ground ground, boolean canJump) {
        Vec3 start = player.position();
        Vec3 delta = target.position().subtract(start);
        Vec3 bearing = new Vec3(delta.x, 0, delta.z).normalize();
        if (ground == null) {
            move = "追击";
            drive(player, null, bearing, true, false);
            return;
        }
        double lookAhead = Mth.clamp(delta.horizontalDistance() - 0.55, 0.55, 2.1);
        Vec3 ahead = ground.edge(start, start.add(bearing.scale(lookAhead)));
        if (ahead != null && (Math.abs(delta.y - (ahead.y - start.y)) < 1.35 || delta.horizontalDistance() > 3)) {
            route.reset();
            move = "追击";
            drive(player, ground, bearing, true, canJump);
            return;
        }
        Vec3 waypoint = route.next(ground, start, target.position(), tick);
        move = waypoint == null ? "寻找安全路线" : "绕开障碍";
        if (waypoint != null) drive(player, ground, waypoint.subtract(start), false, canJump);
    }

    private static Vec3 horizontalView(LocalPlayer player) {
        double yaw = Math.toRadians(player.getYRot());
        return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    private void drive(LocalPlayer player, TerrainRoute.Ground ground, Vec3 direction, boolean run, boolean canJump) {
        Vec3 desired = new Vec3(direction.x, 0, direction.z).normalize();
        if (desired.lengthSqr() < 1e-6) return;
        Vec3 view = horizontalView(player);
        Vec3 sideways = new Vec3(-view.z, 0, view.x);
        Vec3 start = player.position();
        double best = 0.12;
        for (int f = -1; f <= 1; f++) {
            for (int s = -1; s <= 1; s++) {
                if (f == 0 && s == 0) continue;
                Vec3 step = view.scale(f).add(sideways.scale(s)).normalize();
                double alignment = step.dot(desired);
                if (alignment <= best) continue;
                Vec3 end = ground == null ? start
                        : ground.edge(start, start.add(step.scale(run ? 0.7 : 0.51)));
                if (end == null || end.y > start.y + 0.5 && !canJump) continue;
                best = alignment;
                forward = f > 0;
                back = f < 0;
                left = s < 0;
                right = s > 0;
                jump = end.y > start.y + 0.5;
                sprint = run && forward;
            }
        }
    }
}
