package swordpilot;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class HitboxAim {
    private HitboxAim() {}

    static Entity contactBox(Entity target, Vec3 eye) {
        if (!(target instanceof EnderDragon dragon)) return target;
        Entity closest = dragon.head;
        double distance = closest.getBoundingBox().distanceToSqr(eye);
        for (var part : dragon.getSubEntities()) {
            double candidate = part.getBoundingBox().distanceToSqr(eye);
            if (candidate < distance) {
                closest = part;
                distance = candidate;
            }
        }
        return closest;
    }

    static void turn(LocalPlayer player, Entity target, float partialTick, double elapsedSeconds, boolean aerial) {
        Vec3 eye = player.getEyePosition(partialTick);
        target = contactBox(target, eye);
        Vec3 view = player.getViewVector(1);
        AABB box = target.getBoundingBox().move(target.getPosition(partialTick).subtract(target.position()));
        if (box.contains(eye)) return;
        double insetX = Math.min(0.075, box.getXsize() * 0.14);
        double insetY = Math.min(0.09, box.getYsize() * 0.1);
        double insetZ = Math.min(0.075, box.getZsize() * 0.14);
        Vec3 correction = correctionPoint(eye, view, box.deflate(insetX, insetY, insetZ));
        if (correction == null) return;

        Vec3 delta = correction.subtract(eye);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
        double yawRate = aerial ? 280 / Math.max(0.45, Math.cos(Math.toRadians(player.getXRot()))) : 280;
        turnTowards(player, yaw, pitch, elapsedSeconds, aerial ? 180 : 145, yawRate);
    }

    static void correctStrikeView(LocalPlayer player, Entity target) {
        Vec3 eye = player.getEyePosition();
        AABB box = contactBox(target, eye).getBoundingBox();
        if (box.distanceToSqr(eye) > 16) return;
        Vec3 view = player.getViewVector(1);
        double reach = player.entityInteractionRange();
        if (box.contains(eye) || box.clip(eye, eye.add(view.scale(reach))).isPresent()) return;
        // A ray through the far edge may miss during the only tick within reach.
        Vec3 point = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX),
                Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ));
        Vec3 inside = point.lerp(box.getCenter(), 0.16);
        if (inside.distanceToSqr(eye) <= reach * reach) point = inside;
        Vec3 desired = point.subtract(eye).normalize();
        double angle = Math.acos(Mth.clamp(view.dot(desired), -1, 1));
        if (angle > Math.toRadians(48)) return;
        float yaw = (float) (Math.toDegrees(Math.atan2(desired.z, desired.x)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(desired.y, desired.horizontalDistance()));
        player.turn(Mth.wrapDegrees(yaw - player.getYRot()) / 0.15, (pitch - player.getXRot()) / 0.15);
    }

    static void turnTowards(LocalPlayer player, double yaw, double pitch, double elapsedSeconds) {
        turnTowards(player, yaw, pitch, elapsedSeconds, 145);
    }

    static void turnTowards(LocalPlayer player, double yaw, double pitch, double elapsedSeconds, double pitchRate) {
        turnTowards(player, yaw, pitch, elapsedSeconds, pitchRate, 280);
    }

    static void turnTowards(LocalPlayer player, double yaw, double pitch, double elapsedSeconds,
                            double pitchRate, double yawRate) {
        double time = Mth.clamp(elapsedSeconds, 0, 0.05);
        double gain = -Math.expm1(-19 * time);
        double dx = Mth.clamp(Mth.wrapDegrees(yaw - player.getYRot()) * gain, -yawRate * time, yawRate * time);
        double dy = Mth.clamp((pitch - player.getXRot()) * gain, -pitchRate * time, pitchRate * time);
        // Entity.turn applies the same angular scale as the vanilla mouse path.
        player.turn(dx / 0.15, dy / 0.15);
    }

    static Vec3 correctionPoint(Vec3 eye, Vec3 view, AABB box) {
        Vec3 centerOffset = box.getCenter().subtract(eye);
        double rayLength = centerOffset.length() + box.getSize() + 1;
        if (box.contains(eye) || box.clip(eye, eye.add(view.scale(rayLength))).isPresent()) return null;

        // Aim just inside whichever part of the box is closest to the current view ray.
        Vec3 projected = eye.add(view.scale(Math.max(0, centerOffset.dot(view))));
        double marginX = Math.min(0.12, box.getXsize() * 0.22);
        double marginY = Math.min(0.16, box.getYsize() * 0.22);
        double marginZ = Math.min(0.12, box.getZsize() * 0.22);
        return new Vec3(
                Mth.clamp(projected.x, box.minX + marginX, box.maxX - marginX),
                Mth.clamp(projected.y, box.minY + marginY, box.maxY - marginY),
                Mth.clamp(projected.z, box.minZ + marginZ, box.maxZ - marginZ));
    }
}
