package swordpilot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class ElytraMace {
    private enum Phase { LAUNCH, CLIMB, APPROACH, DIVE, ARMOR, DROP, RECOVER }

    private Phase phase = Phase.LAUNCH;
    private boolean glideEntry;
    private int tick, phaseTick, boostUntil, lastBoost, swapSlot = -1, nextGearUse, lastStrike;
    private double yaw, pitch;
    private boolean flightAim, flare, windLift;
    private boolean exiting, exitBoosted;
    private Vec3 trackedPosition, stride = Vec3.ZERO;
    private int motionSampleAge, recentTurn;
    private double turnRate;
    boolean jump, forward, back, left, right, use, attack, missedPass;
    int selectSlot = -1;
    String status = "准备起飞";
    String failure = "";

    int storage() {
        return swapSlot;
    }

    void begin(FlightKit kit) {
        phase = Phase.LAUNCH;
        glideEntry = false;
        flightAim = false;
        status = "准备接近";
        tick = phaseTick = boostUntil = nextGearUse = 0;
        lastBoost = -100;
        lastStrike = -100;
        swapSlot = kit.swapSlot();
        failure = "";
        flare = false;
        windLift = false;
        exiting = exitBoosted = false;
        trackedPosition = null;
        motionSampleAge = recentTurn = 0;
        turnRate = 0;
        stride = Vec3.ZERO;
        release();
    }

    void release() {
        jump = forward = back = left = right = use = attack = false;
        selectSlot = -1;
    }

    void stop(Minecraft mc) {
        if (mc.player != null && mc.gui.screen() == null && !mc.player.onGround()
                && mc.player.isAlive() && !FlightKit.worn(mc.player)) {
            FlightKit.swap(mc, mc.player, swapSlot, true);
        }
        swapSlot = -1;
        exiting = false;
        flightAim = false;
        release();
    }

    void tick(Minecraft mc, LocalPlayer player, Entity target, Runnable refreshCrosshair) {
        tick++;
        missedPass = false;
        release();
        var kit = FlightKit.inspect(player, swapSlot);
        boolean needsRocket = phase == Phase.LAUNCH || phase == Phase.CLIMB && boostUntil == 0
                || phase == Phase.APPROACH;
        if (kit.mace() < 0 || needsRocket && kit.rockets() < 0) {
            failure = kit.mace() < 0 ? "快捷栏缺少重锤" : "烟花火箭已用完";
            return;
        }
        boolean aerial = target instanceof EnderDragon;
        Vec3 position = aerial ? dragonIntercept((EnderDragon) target) : target.position();
        track(position, aerial);
        boolean lateTracking = !aerial && runningTarget()
                && (target instanceof Player || stride.horizontalDistanceSqr() > 0.115 || recentTurn > 0);
        // A low target enters reach later in the fall. Account for its actual top surface.
        double contactOffset = aerial ? 1.4 : Mth.clamp(target.getBbHeight() - 0.4, 0.35, 2.1);
        Vec3 delta = position.subtract(player.position());
        double height = -delta.y;
        double gap = delta.horizontalDistance();
        boolean gliding = player.isFallFlying();

        // Use existing altitude before LAUNCH can request an upward camera turn.
        if (gliding && FlightKit.worn(player) && (phase == Phase.LAUNCH || phase == Phase.RECOVER && !windLift)) {
            Vec3 velocity = player.getDeltaMovement();
            double down = Math.max(0, -velocity.y);
            double lateral = delta.subtract(velocity.multiply(3, 0, 3)).horizontalDistance();
            double budget = height - contactOffset;
            boolean enough = budget >= Math.max(7.0, 4.8 + 4 * down)
                    && lateral <= Math.max(3.25, budget * (budget >= 17 ? 1.1 : .65));
            if (aerial || enough && clear(mc, player, target.getBoundingBox().getCenter())) {
                change(Phase.APPROACH);
                glideEntry = !aerial;
            }
        }
        switch (phase) {
            case LAUNCH -> {
                status = "起跳 / 展翅";
                point(delta, -88.5);
                if (!FlightKit.worn(player)) {
                    equipWings(mc, player, kit, refreshCrosshair);
                    break;
                }
                if (gliding) {
                    change(aerial ? Phase.APPROACH : Phase.CLIMB);
                } else if (player.onGround() && !clear(mc, player, player.getEyePosition().add(0, 5, 0))) {
                    status = "上方有障碍";
                } else {
                    jump = player.onGround() || tick % 2 == 0;
                }
            }
            case CLIMB -> {
                status = "烟花拉升";
                Vec3 intercept = position.add(stride.scale(8)).subtract(player.position());
                point(intercept, -90 + Mth.clamp(intercept.horizontalDistance() * 1.35, 1.5, 19));
                if (!gliding) {
                    change(Phase.LAUNCH);
                    break;
                }
                if (boostUntil == 0) {
                    if (!FlightKit.hasTwoRockets(player)) {
                        failure = "下一轮需要两发烟花";
                        break;
                    }
                    Vec3 eye = player.getEyePosition();
                    if (!clear(mc, player, eye.add(0, 6, 0))) {
                        status = "上方有障碍";
                        change(Phase.APPROACH);
                        break;
                    }
                    if (kit.rockets() >= 0 && player.getXRot() < -67) {
                        boost(player, kit.rockets(), refreshCrosshair);
                    } else if (tick - phaseTick > 30) change(Phase.APPROACH);
                } else if (tick >= boostUntil || tick - lastBoost >= 4 && height >= Mth.clamp(23 + gap * 0.4, 23, 32)
                        || !clear(mc, player, player.getEyePosition().add(0, 6, 0))) {
                    change(Phase.APPROACH);
                }
            }
            case APPROACH -> {
                status = "滑翔找落点";
                if (!gliding) {
                    change(Phase.RECOVER);
                    break;
                }
                if (aerial) {
                    followDragon(mc, player, position, kit, refreshCrosshair);
                    break;
                }
                if (height < 2.7) {
                    boostUntil = 0;
                    change(Phase.CLIMB);
                    break;
                }
                Vec3 motion = player.getDeltaMovement();
                double descent = Math.max(0.12, -motion.y);
                double fallTicks = timeToFall(height, descent);
                Vec3 reachPoint = projectedFall(player.position(), motion, fallTicks);
                Vec3 leadTarget = leadTarget(position, Math.min(14, fallTicks * 0.75));
                boolean onCourse = reachPoint.subtract(leadTarget).horizontalDistance() < 2.35;
                boolean sight = clear(mc, player, target.getBoundingBox().getCenter());
                if (glideEntry && sight && height >= 7 && tick-phaseTick < 15) {
                    status = "借势俯冲";
                    aimDive(player,position,height);
                    // Already on the impact line: preserve momentum, avoid a late rocket.
                    if (height < 16 && onCourse && motion.y <= 0.05) {
                        change(Phase.DIVE);
                        phaseTick = tick - 4;
                    } else if (height >= 11 && diveAligned(player) && clearAhead(mc,player)
                            && boost(player,kit.rockets(),refreshCrosshair)) {
                        change(Phase.DIVE);
                    } else if (height < 11 && gap < 3.25) {
                        change(Phase.DIVE);
                        phaseTick = tick - 4;
                    }
                    break;
                }
                glideEntry = false;
                if (height >= 19 && sight && !flare) {
                    status = "翻转视角 / 准备俯冲";
                    aimDive(player, position, height);
                    if ((motion.y <= 0.27 || tick - phaseTick >= 9) && diveAligned(player) && clearAhead(mc, player)
                            && boost(player, kit.rockets(), refreshCrosshair)) change(Phase.DIVE);
                    break;
                }
                double lead = Mth.clamp(height * 0.22, 3.5, 8);
                Vec3 follow = leadTarget.subtract(player.position()).subtract(motion.multiply(lead, 0, lead));
                double angle = Math.toDegrees(Math.atan2(Math.max(2.2, height - 6), Math.max(0.35, gap)));
                if (height >= 6 && height < 19 && gap > 3.5 && sight
                        && motion.lengthSqr() < 0.27 && tick - lastBoost >= 6) {
                    status = "低速拉起 / 烟花追击";
                    point(follow, Mth.clamp(angle, 3, 27));
                    if (headingAligned(player) && clearAhead(mc, player)
                            && boost(player, kit.rockets(), refreshCrosshair)) change(Phase.DIVE);
                    break;
                }
                boolean missedLine = !onCourse && gap > 2.2;
                if (height < 19 && motion.y < -0.8 && missedLine) flare = true;
                if (flare) {
                    status = "拉平滑翔 / 重找落点";
                    if (height > 14 && (motion.y > -0.28 || motion.y > -0.72 && tick - phaseTick >= 11)) {
                        flare = false;
                        if (gap > 5.5 && sight) {
                            status = "恢复后加速追击";
                            point(follow, height > 22 ? 17 : -8);
                            if (headingAligned(player) && clearAhead(mc, player)
                                    && tick - lastBoost >= 6 && boost(player, kit.rockets(), refreshCrosshair)) {
                                change(Phase.DIVE);
                            }
                            break;
                        }
                    }
                    if (!flare) break;
                    point(follow, -27);
                    if (height < 15 && motion.y < -0.65 && kit.rockets() >= 0 && player.getXRot() < -8
                            && clear(mc, player, player.getEyePosition().add(0, 5, 0)) && choose(player, kit.rockets())) {
                        boost(player, kit.rockets(), refreshCrosshair);
                        change(Phase.CLIMB);
                    }
                    break;
                }
                point(follow, Mth.clamp(angle, 12, gap < 2.45 ? 76 : 39));
                Vec3 ahead = player.getEyePosition().add(player.getViewVector(1).scale(4));
                if (!clear(mc, player, ahead) && tick >= boostUntil) {
                    boostUntil = 0;
                    change(Phase.CLIMB);
                }
            }
            case DIVE -> {
                status = "烟花加速接近";
                if (!gliding) {
                    change(Phase.RECOVER);
                    break;
                }
                if (aerial) aimDragonDive(player, position, height);
                else aimDive(player, position, height);
                Vec3 motion = player.getDeltaMovement();
                double remaining = timeToFall(height - contactOffset, Math.max(0.12, stride.y - motion.y));
                Vec3 error = interceptError(player, position, remaining);
                double reachWindow = Mth.clamp(-motion.y * 5 + 5.0, 8.5, 16.0);
                boolean runner = runningTarget();
                if (lateTracking) reachWindow = Math.min(reachWindow, 10.5 + contactOffset);
                double lateralWindow = aerial ? 3.65 : lateTracking ? 1.85 + target.getBbWidth() * 0.45
                        : Mth.clamp(target.getBbWidth() * 0.48 + 1.3, 1.55, 2.25);
                boolean nearIntercept = error.horizontalDistance() < lateralWindow
                        && (aerial || !runner || interceptError(player, position, remaining + 1.5).horizontalDistance()
                        < lateralWindow + 0.4);
                boolean sight = clear(mc, player, aerial ? position : target.getBoundingBox().getCenter());
                // projectedFall predicts a chest swap NOW. While thrust is still carrying us
                // toward the target, a short projection is a reason to keep flying, not pull up.
                double closingSpeed = motion.subtract(stride).dot(delta.multiply(1, 0, 1).normalize());
                boolean poweredApproach = tick < boostUntil && gap <= height * 1.1
                        && error.dot(delta.multiply(1, 0, 1)) > 0;
                boolean catchingUp = closingSpeed > 0.22 && (runner || poweredApproach);
                boolean missedDive = aerial ? height < 2.8 || tick - phaseTick > 21 && !nearIntercept
                        : (height <= Math.max(lateTracking ? 12.0 : 17.0, -motion.y * (lateTracking ? 4 : 8) + 9)
                        && (error.horizontalDistance() > (lateTracking ? 4.2 : 3.4) && !catchingUp || !sight))
                        || height <= Math.max(lateTracking ? 5.2 : 7.0, -motion.y * 3.2 + 2) && !nearIntercept;
                if (!aerial && !lateTracking && height <= reachWindow + (runner ? 4 : 6) && nearIntercept && sight) flightAim = false;
                if (tick - phaseTick >= (aerial ? 2 : 4) && height >= (aerial ? 3.5 : 5.5)
                        && height <= reachWindow && nearIntercept && sight && (!aerial || motion.y < -0.4)) {
                    flightAim = false;
                    change(Phase.ARMOR);
                    stowWings(mc, player, kit, refreshCrosshair);
                } else if (missedDive) {
                    change(Phase.APPROACH);
                    flare = true;
                    if (!aerial) point(delta, -33);
                } else if (height > reachWindow + 6 && sight && headingAligned(player) && clearAhead(mc, player)
                        && kit.rockets() >= 0 && tick - lastBoost >= 8
                        && (tick >= boostUntil || !nearIntercept && gap > 7 && motion.horizontalDistance() < 0.65)) {
                    boost(player, kit.rockets(), refreshCrosshair);
                }
            }
            case ARMOR -> {
                status = kit.armor() >= 0 ? "右键换胸甲" : "收起鞘翅";
                flightAim = false;
                double remaining = timeToFall(height - contactOffset, Math.max(0.12, stride.y - player.getDeltaMovement().y));
                nudge(player, interceptError(player, position, remaining));
                if (!FlightKit.worn(player)) {
                    choose(player, kit.mace());
                    change(Phase.DROP);
                } else if (height < 2.9 || tick - phaseTick > 9) {
                    change(Phase.APPROACH);
                    flare = true;
                } else stowWings(mc, player, kit, refreshCrosshair);
            }
            case DROP -> {
                status = "自由落体 / 修正落点";
                flightAim = false;
                if (player.onGround()) {
                    change(Phase.RECOVER);
                    break;
                }
                if (choose(player, kit.mace()) && !gliding && MaceItem.canSmashAttack(player)) {
                    HitboxAim.correctStrikeView(player, target);
                    refreshCrosshair.run();
                    if (mc.hitResult instanceof EntityHitResult hit && SwordPilot.targetOwner(hit.getEntity()) == target) {
                        attack = true;
                        lastStrike = tick;
                        windLift = false;
                        status = "重锤砸击";
                        change(Phase.RECOVER);
                        break;
                    }
                }
                Vec3 motion = player.getDeltaMovement();
                double time = timeToFall(height - contactOffset, Math.max(0.12, stride.y - motion.y));
                Vec3 error = interceptError(player, position, time);
                nudge(player, error);
                if (tick - phaseTick > 1 && (height < (lateTracking ? 6 : 11.5)
                        && error.horizontalDistance() > (aerial ? 5 : 2.65)
                        || height < (aerial ? -1.5 : 0.7) || tick - phaseTick > 38)) {
                    change(Phase.RECOVER);
                    if (motion.y < -0.7 && FlightKit.swap(mc, player, swapSlot, true)) {
                        point(delta, -28);
                        jump = true;
                    }
                }
            }
            case RECOVER -> {
                if (!player.onGround() && tick - lastStrike < 12 && player.getDeltaMovement().y > 0.38) {
                    windLift = true;
                }
                status = windLift ? "借风爆重新展翅" : "重整 / 再次起飞";
                point(delta, player.onGround() ? -88.5 : -31);
                if (tick - phaseTick < 2 && player.getDeltaMovement().y > -0.7) break;
                if (!FlightKit.worn(player)) {
                    if (!windLift && height < 7 && player.getDeltaMovement().y < -0.65) {
                        jump = tick % 2 == 0;
                        if (!FlightKit.swap(mc, player, swapSlot, true)) equipWings(mc, player, kit, refreshCrosshair);
                    } else equipWings(mc, player, kit, refreshCrosshair);
                    break;
                }
                if (windLift && !gliding && !player.onGround()) {
                    jump = tick % 2 == 0;
                    break;
                }
                windLift = false;
                if (kit.rockets() < 0) {
                    if (player.onGround() || gliding) failure = "烟花火箭已用完";
                    else jump = tick % 2 == 0;
                    break;
                }
                boostUntil = 0;
                change(gliding ? (aerial ? Phase.APPROACH : Phase.CLIMB) : Phase.LAUNCH);
            }
        }
    }

    private static Vec3 dragonIntercept(EnderDragon dragon) {
        for (var part : dragon.getSubEntities()) {
            if (!part.name.equals("body")) continue;
            var box = part.getBoundingBox();
            return new Vec3(box.getCenter().x, box.maxY - 0.5, box.getCenter().z);
        }
        return dragon.head.getBoundingBox().getCenter();
    }

    private void followDragon(Minecraft mc, LocalPlayer player, Vec3 position, FlightKit kit, Runnable refreshCrosshair) {
        status = "追上末影龙 / 抢占上方";
        Vec3 motion = player.getDeltaMovement();
        Vec3 offset = position.subtract(player.position());
        double height = -offset.y;
        double gap = offset.horizontalDistance();
        double lead = Mth.clamp(gap * 0.65 + 3, 4, 13);
        Vec3 intercept = leadTarget(position, lead).subtract(player.position());
        double closing = motion.subtract(stride).dot(offset.multiply(1, 0, 1).normalize());
        if (height >= 10 && gap < 6 + height * 0.55 && clear(mc, player, position)) {
            status = "转向末影龙 / 准备俯冲";
            aimDragonDive(player, position, height);
            if (headingAligned(player) && clearAhead(mc, player)
                    && boost(player, kit.rockets(), refreshCrosshair)) change(Phase.DIVE);
            return;
        }
        double angle = -Math.toDegrees(Math.atan2(15 + intercept.y, Math.max(3, intercept.horizontalDistance())));
        point(intercept.subtract(motion.multiply(1.8, 0, 1.8)), Mth.clamp(angle, -78, 43));
        if (headingAligned(player) && clearAhead(mc, player) && tick - lastBoost >= 6
                && (tick >= boostUntil || closing < 0.25 || height < 6 && motion.y < 0.05)) {
            boost(player, kit.rockets(), refreshCrosshair);
        }
    }

    private void aimDragonDive(LocalPlayer player, Vec3 position, double height) {
        Vec3 motion = player.getDeltaMovement();
        double impactTicks = timeToFall(height, Math.max(0.85, stride.y - motion.y));
        Vec3 approach = leadTarget(position, impactTicks + 2).subtract(player.position());
        Vec3 steer = approach.multiply(1, 0, 1).scale(1.45 / Math.max(3, horizontalCarry(impactTicks)))
                .subtract(motion.multiply(0.45, 0, 0.45));
        double speed = Mth.clamp(steer.horizontalDistance(), 0.075, 1.35);
        point(steer.scale(6), Math.toDegrees(Math.acos(speed / 1.55)));
    }

    private boolean choose(LocalPlayer player, int slot) {
        if (player.getInventory().getSelectedSlot() == slot) return true;
        selectSlot = slot;
        return false;
    }

    private void stowWings(Minecraft mc, LocalPlayer player, FlightKit kit, Runnable refreshCrosshair) {
        if (kit.armor() >= 0) {
            int armor = kit.armor();
            swapSlot = InventoryMenu.USE_ROW_SLOT_START + armor;
            useGear(armor, refreshCrosshair);
        } else if (!FlightKit.swap(mc, player, swapSlot, false)) {
            failure = "无法收起鞘翅";
        }
    }

    private boolean boost(LocalPlayer player, int slot, Runnable refreshCrosshair) {
        if (!choose(player, slot)) return false;
        var data = player.getMainHandItem().get(DataComponents.FIREWORKS);
        int duration = data == null ? 1 : Mth.clamp(data.flightDuration(), 0, 3);
        refreshCrosshair.run();
        use = true;
        lastBoost = tick;
        boostUntil = tick + 10 * (1 + duration) + 11;
        return true;
    }

    private void aimDive(LocalPlayer player, Vec3 target, double height) {
        Vec3 motion = player.getDeltaMovement();
        double time = timeToFall(height, Math.max(0.9, -motion.y));
        if (runningTarget()) {
            // Keep enough forward momentum to intercept after the armor swap cuts rocket thrust.
            double impactTicks = timeToFall(height - 1.4, Math.max(0.9, -motion.y));
            Vec3 aim = leadTarget(target, impactTicks + 1.0).subtract(player.position()).multiply(1, 0, 1);
            Vec3 closing = target.subtract(player.position()).multiply(1, 0, 1);
            if (closing.horizontalDistance() > Math.max(5.5, height * 0.27)
                    && motion.subtract(stride).dot(closing.normalize()) < 0.85) {
                point(aim.subtract(motion.multiply(1.7, 0, 1.7)), height < 17 ? -13 : 39);
                return;
            }
            // During powered descent the rocket sustains speed until the chest swap.
            // Only apply free-fall drag to the final, unpowered portion of the approach.
            double carry = horizontalCarry(impactTicks);
            if (stride.horizontalDistanceSqr() > 0.20 && height > 12 && tick < boostUntil) {
                double powered = Math.min(boostUntil - tick, (height - 12) / 1.5);
                double drop = timeToFall(10.6, 1.5);
                aim = leadTarget(target, powered + drop + 0.5).subtract(player.position()).multiply(1, 0, 1);
                carry = powered + horizontalCarry(drop);
            }
            Vec3 desired = aim.scale(1.0 / Math.max(3, carry))
                    .scale(1.44).subtract(motion.multiply(0.44, 0, 0.44));
            double speed = Mth.clamp(desired.horizontalDistance(), 0.055, 1.28);
            point(desired.scale(6), Mth.clamp(Math.toDegrees(Math.acos(speed / 1.55)), 34, 88));
            return;
        }
        Vec3 aim = target.add(stride.scale(Math.min(9, time + 1))).subtract(player.position());
        double drag = (1 - Math.pow(0.91, time)) / 0.09;
        Vec3 steering = aim.multiply(1, 0, 1).scale(1.5 / Math.max(3, drag + 2))
                .subtract(motion.multiply(0.5, 0, 0.5));
        double horizontal = Mth.clamp(steering.horizontalDistance(), 0.025, 1.15);
        double angle = Math.toDegrees(Math.acos(horizontal / 1.55));
        point(steering.scale(6), Mth.clamp(angle, 49, 88));
    }

    private void track(Vec3 position, boolean aerial) {
        if (recentTurn > 0) recentTurn--;
        if (trackedPosition == null) {
            trackedPosition = position;
            return;
        }
        motionSampleAge++;
        Vec3 step = position.subtract(trackedPosition);
        if (!aerial) step = step.multiply(1, 0, 1);
        double motion = step.lengthSqr();
        if (motion > 0.000025) {
            Vec3 sample = step.scale(1.0 / motionSampleAge);
            boolean turned = stride.lengthSqr() > 0.035 && sample.lengthSqr() > 0.01
                    && sample.normalize().dot(stride.normalize()) < 0.60;
            if (turned) recentTurn = 5;
            if (aerial && !turned && stride.horizontalDistanceSqr() > 0.09 && sample.horizontalDistanceSqr() > 0.09) {
                // The filtered heading lags the latest sample, so damp the measured curvature.
                double angle = Math.atan2(stride.x * sample.z - stride.z * sample.x,
                        stride.x * sample.x + stride.z * sample.z);
                turnRate = turnRate * 0.58 + Mth.clamp(angle / motionSampleAge, -0.16, 0.16) * 0.26;
            } else turnRate = 0;
            stride = sample.lengthSqr() > (aerial ? 5 : 0.68) ? Vec3.ZERO
                    : stride.lerp(sample, turned ? 0.92 : 0.62);
            trackedPosition = position;
            motionSampleAge = 0;
        } else if (motionSampleAge >= 3) {
            turnRate = 0;
            stride = stride.scale(0.50);
            if (motionSampleAge >= 5) {
                trackedPosition = position;
                motionSampleAge = 0;
                stride = Vec3.ZERO;
            }
        }
    }

    private boolean runningTarget() {
        return stride.horizontalDistanceSqr() > 0.035;
    }

    private Vec3 leadTarget(Vec3 position, double ticks) {
        double horizon = recentTurn > 0 ? 8 : runningTarget() ? 16 : 9;
        double time = Math.min(horizon, ticks);
        if (Math.abs(turnRate) < 0.003) return position.add(stride.scale(time));
        // Integrate the turn over the prediction window, bounded for sudden phase changes.
        double arc = Mth.clamp(turnRate * time, -0.95, 0.95);
        double along = time * Math.sin(arc) / arc;
        double side = time * (1 - Math.cos(arc)) / arc;
        return position.add(stride.x * along - stride.z * side, stride.y * time,
                stride.z * along + stride.x * side);
    }

    private Vec3 interceptError(LocalPlayer player, Vec3 position, double ticks) {
        return leadTarget(position, ticks).subtract(projectedFall(player.position(), player.getDeltaMovement(), ticks));
    }

    private boolean diveAligned(LocalPlayer player) {
        return player.getXRot() > 32 && headingAligned(player);
    }

    private boolean headingAligned(LocalPlayer player) {
        return Math.abs(pitch - player.getXRot()) < 18
                && (pitch > 80 || Math.abs(Mth.wrapDegrees(yaw - player.getYRot())) < 28);
    }

    private static boolean clearAhead(Minecraft mc, LocalPlayer player) {
        return clear(mc, player, player.getEyePosition().add(player.getViewVector(1).scale(5)));
    }

    boolean afterKill(Minecraft mc, Entity target, Runnable refreshCrosshair) {
        if (!exiting) {
            if (!(target instanceof LivingEntity living) || !living.isDeadOrDying() || tick - lastStrike > 22) return true;
            exiting = true;
            phaseTick = tick;
            yaw = mc.player.getYRot();
        }
        LocalPlayer player = mc.player;
        tick++;
        release();
        status = "击杀后离场 / 重新展翅";
        if (tick - phaseTick > 64 || !failure.isEmpty()) return true;
        flightAim = true;
        pitch = -57;
        FlightKit kit = FlightKit.inspect(player, swapSlot);
        windLift |= !player.onGround() && player.getDeltaMovement().y > 0.38;
        if (!FlightKit.worn(player)) {
            equipWings(mc, player, kit, refreshCrosshair);
        } else if (!player.isFallFlying()) {
            if (player.onGround() && !clear(mc, player, player.getEyePosition().add(0, 4, 0))) return true;
            jump = player.onGround() || tick % 2 == 0;
        } else if (windLift || kit.rockets() < 0 || exitBoosted && tick - boostUntil > 5) {
            return true;
        } else if (!exitBoosted && player.getXRot() < -40 && choose(player, kit.rockets())) {
            refreshCrosshair.run();
            use = true;
            exitBoosted = true;
            boostUntil = tick;
        }
        return false;
    }

    boolean exiting() {
        return exiting;
    }

    private void equipWings(Minecraft mc, LocalPlayer player, FlightKit kit, Runnable refreshCrosshair) {
        if (kit.wings() >= 0) {
            int wingSlot = kit.wings();
            if (InventoryMenu.isHotbarSlot(swapSlot)
                    && player.inventoryMenu.getSlot(swapSlot).getItem().is(Items.ELYTRA)) {
                wingSlot = swapSlot - InventoryMenu.USE_ROW_SLOT_START;
            }
            if (player.getXRot() < -10 || player.onGround()) useGear(wingSlot, refreshCrosshair);
        } else if (!FlightKit.swap(mc, player, swapSlot, true)) {
            failure = "无法重新装备鞘翅";
        }
    }

    private void useGear(int slot, Runnable refreshCrosshair) {
        if (tick < nextGearUse) return;
        selectSlot = slot;
        refreshCrosshair.run();
        use = true;
        nextGearUse = tick + 4;
    }

    private void change(Phase next) {
        if ((phase == Phase.DIVE || phase == Phase.ARMOR || phase == Phase.DROP)
                && (next == Phase.APPROACH || next == Phase.RECOVER) && !attack) missedPass = true;
        glideEntry = false;
        phase = next;
        phaseTick = tick;
        flare = false;
    }

    private void point(Vec3 heading, double angle) {
        if (heading.horizontalDistanceSqr() > 0.04) yaw = Math.toDegrees(Math.atan2(heading.z, heading.x)) - 90;
        pitch = angle;
        flightAim = true;
    }

    boolean turn(LocalPlayer player, double elapsed) {
        if (!flightAim) return false;
        double yawRate = 280 / Math.max(0.34, Math.cos(Math.toRadians(player.getXRot())));
        HitboxAim.turnTowards(player, yaw, pitch, elapsed, 400, yawRate);
        return true;
    }

    private static boolean clear(Minecraft mc, LocalPlayer player, Vec3 point) {
        return mc.level.clip(new ClipContext(player.getEyePosition(), point,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    private void nudge(LocalPlayer player, Vec3 delta) {
        if (delta.horizontalDistanceSqr() < 0.07) return;
        double bearing = Math.toRadians(player.getYRot());
        double along = -delta.x * Math.sin(bearing) + delta.z * Math.cos(bearing);
        double aside = -delta.x * Math.cos(bearing) - delta.z * Math.sin(bearing);
        double forwardLimit = Math.max(0.14, Math.abs(aside) * 0.35);
        double sideLimit = Math.max(0.14, Math.abs(along) * 0.35);
        forward = along > forwardLimit;
        back = along < -forwardLimit;
        right = aside > sideLimit;
        left = aside < -sideLimit;
    }

    private static double timeToFall(double height, double descent) {
        return Math.min(27, (-descent + Math.sqrt(descent * descent + 0.16 * Math.max(0, height - 1.6))) / 0.08);
    }

    private static Vec3 projectedFall(Vec3 start, Vec3 motion, double ticks) {
        double carry = horizontalCarry(ticks);
        return start.add(motion.multiply(carry, 0, carry));
    }

    private static double horizontalCarry(double ticks) {
        return (1 - Math.pow(0.91, ticks)) / 0.09;
    }
}
