package swordpilot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class TargetView {
    private TargetView() {}

    static Entity pick(Minecraft mc, LocalPlayer player) {
        Entity cameraEntity = mc.getCameraEntity();
        if (cameraEntity == null || mc.level == null) return null;
        var camera = mc.gameRenderer.mainCamera();
        boolean thirdPerson = camera.isInitialized() && !mc.options.getCameraType().isFirstPerson();
        Vec3 origin = thirdPerson ? camera.position() : cameraEntity.getEyePosition();
        Vec3 direction = thirdPerson ? new Vec3(camera.forwardVector()) : cameraEntity.getViewVector(1);
        double distance = mc.options.getEffectiveRenderDistance() * 16.0;
        Vec3 ray = direction.scale(distance);
        Vec3 end = origin.add(ray);
        var block = mc.level.clip(new ClipContext(origin, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, cameraEntity));
        double limit = block.getType() == HitResult.Type.MISS ? distance * distance : origin.distanceToSqr(block.getLocation());
        var hit = ProjectileUtil.getEntityHitResult(cameraEntity, origin, end,
                new AABB(origin, end).inflate(1), part -> part.isPickable()
                        && selectable(mc, player, SwordPilot.targetOwner(part), origin), limit);
        return hit == null ? null : SwordPilot.targetOwner(hit.getEntity());
    }

    static boolean selectable(Minecraft mc, LocalPlayer player, Entity entity, Vec3 origin) {
        double range = mc.options.getEffectiveRenderDistance() * 16.0;
        double distance = entity.distanceToSqr(origin);
        return SwordPilot.validTarget(player, entity) && entity.level() == mc.level
                && !entity.isInvisibleTo(player) && distance <= range * range && entity.shouldRenderAtSqrDistance(distance);
    }

    static boolean visible(Minecraft mc, LocalPlayer player, Entity entity, boolean onScreen) {
        var camera = mc.gameRenderer.mainCamera();
        if (!camera.isInitialized() || !selectable(mc, player, entity, camera.position())) return false;
        if (entity instanceof EnderDragon dragon) {
            for (var part : dragon.getSubEntities()) {
                if (visibleBox(mc, player, part.getBoundingBox(), onScreen)) return true;
            }
            return false;
        }
        return visibleBox(mc, player, entity.getBoundingBox(), onScreen);
    }

    private static boolean visibleBox(Minecraft mc, LocalPlayer player, AABB box, boolean onScreen) {
        if (visiblePoint(mc, player, box.getCenter(), onScreen)) return true;
        AABB inside = box.deflate(Math.min(0.05, box.getXsize() * 0.1), Math.min(0.05, box.getYsize() * 0.1),
                Math.min(0.05, box.getZsize() * 0.1));
        for (int corner = 0; corner < 8; corner++) {
            var point = new Vec3((corner & 1) == 0 ? inside.minX : inside.maxX,
                    (corner & 2) == 0 ? inside.minY : inside.maxY, (corner & 4) == 0 ? inside.minZ : inside.maxZ);
            if (visiblePoint(mc, player, point, onScreen)) return true;
        }
        return false;
    }

    private static boolean visiblePoint(Minecraft mc, LocalPlayer player, Vec3 point, boolean onScreen) {
        var camera = mc.gameRenderer.mainCamera();
        Vec3 origin = camera.position();
        if (onScreen) {
            if (point.subtract(origin).dot(new Vec3(camera.forwardVector())) <= 0) return false;
            Vec3 projected = mc.gameRenderer.projectPointToScreen(point);
            if (!(Math.abs(projected.x) <= 1 && Math.abs(projected.y) <= 1)) return false;
        }
        return clear(mc, player, origin, point) && (onScreen || clear(mc, player, player.getEyePosition(), point));
    }

    private static boolean clear(Minecraft mc, LocalPlayer player, Vec3 origin, Vec3 point) {
        return mc.level.clip(new ClipContext(origin, point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }
}
