package swordpilot;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;

public final class SwordPilot implements ClientModInitializer {
    public static final SwordPilot INSTANCE = new SwordPilot();
    private static final Logger LOG = LogUtils.getLogger();
    private static final int ESCAPE = InputConstants.KEY_ESCAPE;
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("sword-pilot.keys");

    enum Mode { SWORD, ELYTRA_MACE }

    final SwordDuel duel = new SwordDuel();
    private final ElytraMace flight = new ElytraMace();
    Mode mode = Mode.SWORD;
    Entity target;
    boolean enabled;
    boolean sweeping;
    private final Set<Entity> seenTargets = new LinkedHashSet<>();
    private final Set<Entity> missedTargets = new HashSet<>();
    private int sweepTicks, hitWait, lastHurt;
    private float lastHealth;
    String notice = "";
    long noticeUntil;
    boolean noticeError;
    private KeyMapping pendingSlot;
    private boolean pendingAttack;
    private boolean pendingUse;
    private boolean escapeCaptured;
    private long leftHeldSince;
    private boolean vanillaLeftHeld;
    private boolean freeCameraWasLocked;
    private boolean readingObserverMovement;
    private final Set<InputConstants.Key> observerKeysDown = new HashSet<>();
    private final Set<Integer> freeCameraKeysDown = new HashSet<>();
    private boolean firstDown;
    private boolean secondDown;
    private int firstKey = InputConstants.KEY_C;
    private int secondKey = InputConstants.KEY_Z;

    @Override
    public void onInitializeClient() {
        INSTANCE.loadBinding();
    }

    private void loadBinding() {
        if (Files.isRegularFile(CONFIG)) {
            try {
                String[] keys = Files.readString(CONFIG).trim().split("\\s+");
                int first = Integer.parseInt(keys[0]);
                int second = Integer.parseInt(keys[1]);
                if (first > 0 && first != ESCAPE && (second == -1 || second > 0 && second != ESCAPE && first != second)) {
                    firstKey = first;
                    secondKey = second;
                }
            } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException error) {
                LOG.warn("Could not read Sword Pilot hotkey", error);
            }
        }
        LOG.info("Sword Pilot initialized for Minecraft 26.3");
    }

    boolean bind(int first, int second) {
        try {
            Files.createDirectories(CONFIG.getParent());
            Files.writeString(CONFIG, first + " " + second + System.lineSeparator());
        } catch (IOException error) {
            LOG.warn("Could not save Sword Pilot hotkey", error);
            return false;
        }
        firstKey = first;
        secondKey = second;
        firstDown = secondDown = false;
        return true;
    }

    static String keyName(int key) {
        return InputConstants.Type.KEYBOARD.getOrCreate(key).getDisplayName().getString();
    }

    String bindingLabel() {
        return keyName(firstKey) + (secondKey == -1 ? "" : " + " + keyName(secondKey));
    }

    public boolean keyboard(Minecraft mc, KeyEvent event, int action) {
        if (!keyboard(mc, event.key(), action)) return false;
        if (freeCameraLocked(mc)) {
            Options opts = mc.options;
            if (opts.keyUp.matches(event) || opts.keyDown.matches(event)
                    || opts.keyLeft.matches(event) || opts.keyRight.matches(event)
                    || opts.keyJump.matches(event) || opts.keyShift.matches(event)
                    || opts.keySprint.matches(event)) {
                var key = InputConstants.getKey(event);
                if (action == InputConstants.RELEASE) observerKeysDown.remove(key);
                else if (action == InputConstants.PRESS) observerKeysDown.add(key);
            }
        }
        return true;
    }

    public boolean keyboard(Minecraft mc, int key, int action) {
        if (action == InputConstants.RELEASE) {
            if (key == firstKey) firstDown = false;
            if (key == secondKey) secondDown = false;
        }
        if (key == ESCAPE && escapeCaptured) {
            if (action == 0) escapeCaptured = false;
            return true;
        }
        if (enabled && key != ESCAPE && TweakerooCamera.handleKey(mc, freeCameraKeysDown, key, action)) {
            observerKeysDown.clear();
            return true;
        }
        if (freeCameraLocked(mc)) {
            if (key == ESCAPE && action == InputConstants.PRESS) {
                TweakerooCamera.exit(mc);
                endMode();
                KeyMapping.releaseAll();
                escapeCaptured = true;
            }
            return true;
        }
        if (mc.player == null || mc.gui.screen() != null) return false;
        if (action == 1 && key == ESCAPE && enabled) {
            endMode();
            escapeCaptured = true;
            return true;
        }
        boolean z = key == InputConstants.KEY_Z;
        if (z && action == InputConstants.RELEASE) {
            boolean tap = domain.held;
            domain.held = false;
            if (!domain.popup()) domain.focus = null;
            if (enabled && legacy && mode == Mode.ELYTRA_MACE && tap && !domain.popup()) {
                if (sweeping) stopSweep("扫荡已停止", false);
                else filterMenu(mc);
            }
        }
        if (action == InputConstants.PRESS) {
            if (key == firstKey) firstDown = true;
            if (key == secondKey) secondDown = true;
            boolean chord = secondKey == -1 ? key == firstKey
                    : (key == firstKey || key == secondKey) && firstDown && secondDown;
            // A single Z binding still needs a way to hold Z for targeting.
            if (enabled && secondKey == -1 && firstKey == InputConstants.KEY_Z)
                chord = key == InputConstants.KEY_C && firstDown;
            if (chord && !mc.player.isSpectator() && !mc.player.isSleeping()) {
                domain.dismiss();
                firstDown = secondDown = false;
                if (!enabled) {
                    enabled = true;
                    legacy = false;
                    mode = Mode.SWORD;
                    domain.expand(mc);
                } else {
                    clearSweep();
                    leaveFight();
                    legacy = false;
                    mc.gui.setScreen(new PilotScreen(this));
                }
                return true;
            }
        }
        if (enabled && z) {
            if (action == InputConstants.PRESS && !domain.popup() && (target == null || legacy))
                domain.held = true;
            return true;
        }
        return controls(mc);
    }

    final Domain domain = new Domain();
    boolean legacy;
    int filter = 2;

    void filterMenu(Minecraft mc) {
        clearSweep();
        leaveFight();
        mode = Mode.ELYTRA_MACE;
        noticeUntil = 0;
        domain.open(3, 2);
    }

    public boolean scroll(Minecraft mc,double amount) {
        if (!enabled || !domain.popup() || mc.gui.screen()!=null || freeCameraLocked(mc)) return false;
        domain.scroll(amount);
        return true;
    }

    private boolean choose(Minecraft mc,int button,int action) {
        if (action != InputConstants.PRESS) return false;
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            domain.close();
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        Entity locked = domain.focus;
        int size = domain.size, choice = domain.index;
        domain.close();
        if (size == 3) {
            filter = choice;
            toggleSweep(mc);
        } else if (locked != null && TargetView.visible(mc,mc.player,locked,false)) {
            mode = Mode.values()[choice];
            select(mc,locked);
        } else message("目标已失效或被遮挡", true);
        return true;
    }

    public boolean mouse(Minecraft mc, int button, int action) {
        if (freeCameraLocked(mc)) return true;
        if (button == InputConstants.MOUSE_BUTTON_LEFT && action == InputConstants.RELEASE && vanillaLeftHeld) {
            vanillaLeftHeld = false;
            return false;
        }
        if (!enabled || mc.gui.screen() != null || mc.player == null) return false;
        if (domain.popup()) return choose(mc,button,action);
        if (!legacy && target == null) {
            if (domain.held && button == InputConstants.MOUSE_BUTTON_LEFT && action == InputConstants.PRESS) {
                domain.track(mc);
                if (domain.focus != null) { noticeUntil=0; domain.open(2,mode.ordinal()); }
                else message("准星附近没有可见目标",true);
                return true;
            }
            return false;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT && action == InputConstants.RELEASE && leftHeldSince != 0) {
            leftHeldSince = 0;
            Entity picked = TargetView.pick(mc, mc.player);
            if (picked != null) select(mc, picked);
            return true;
        }
        if (action != 1) return controls(mc);
        if (sweeping) {
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) stopSweep("扫荡已停止", false);
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT && target != null) {
            leaveFight();
            message("已停止交战，可以重新选择目标", false);
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return controls(mc);
        Entity picked = TargetView.pick(mc, mc.player);
        if (picked == null) {
            vanillaLeftHeld = true;
            return false;
        }
        if (target != null && picked == target) leftHeldSince = System.nanoTime();
        else select(mc, picked);
        return true;
    }

    private boolean select(Minecraft mc, Entity picked) {
        if (picked != target) {
            FlightKit kit = mode == Mode.ELYTRA_MACE ? FlightKit.inspect(mc.player, flight.storage()) : null;
            String missing = kit == null ? (firstSword(mc.player) < 0 ? "快捷栏里没有剑" : "") : kit.missing(mc.player);
            if (!missing.isEmpty()) {
                message("操作失败  " + missing, true);
                return false;
            }
            leaveFight();
            target = picked;
            domain.strike(mode,sweeping);
            KeyMapping.releaseAll();
            if (mode == Mode.SWORD) {
                duel.begin(picked, mc.player);
            } else {
                flight.begin(kit);
            }
            noticeUntil = 0;
            LOG.debug("Sword Pilot selected entity {}", picked.getId());
        }
        return true;
    }

    void start(Minecraft mc, Mode selected) {
        clearSweep();
        leaveFight();
        domain.dismiss();
        legacy = true;
        mode = selected;
        enabled = true;
        noticeUntil = 0;
        mc.gui.setScreen(null);
    }

    private void endMode() {
        clearSweep();
        leaveFight();
        enabled = legacy = false;
        firstDown = secondDown = false;
        domain.dismiss();
        domain.finish();
        freeCameraWasLocked = false;
        freeCameraKeysDown.clear();
        observerKeysDown.clear();
        noticeUntil = 0;
    }

    private void leaveFight() {
        if (target != null && mode == Mode.ELYTRA_MACE) flight.stop(Minecraft.getInstance());
        target = null;
        vanillaLeftHeld = false;
        duel.release();
        pendingSlot = null;
        pendingAttack = false;
        pendingUse = false;
        leftHeldSince = 0;
    }

    private void message(String text, boolean error) {
        notice = text;
        noticeError = error;
        noticeUntil = System.nanoTime() + 2_500_000_000L;
    }

    private void toggleSweep(Minecraft mc) {
        if (sweeping) {
            stopSweep("扫荡已停止", false);
            return;
        }
        sweeping = true;
        vanillaLeftHeld = false;
        leftHeldSince = 0;
        collectVisible(mc);
        if (!seenTargets.isEmpty()) nextSweepTarget(mc);
        else stopSweep("视野内没有可打击目标", false);
    }

    private void collectVisible(Minecraft mc) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!accepts(entity)) continue;
            if (!seenTargets.contains(entity) && !missedTargets.contains(entity)
                    && TargetView.visible(mc, mc.player, entity, true)) seenTargets.add(entity);
        }
    }

    boolean accepts(Entity e) {
        return filter == 2 || (filter == 0 ? e instanceof Player : e instanceof LivingEntity && !(e instanceof Player));
    }

    private void nextSweepTarget(Minecraft mc) {
        Entity next = null;
        double distance = Double.POSITIVE_INFINITY;
        int priority = Integer.MAX_VALUE;
        for (Entity candidate : seenTargets) {
            int candidatePriority = sweepPriority(candidate);
            double candidateDistance = candidate.distanceToSqr(mc.player);
            if ((candidatePriority < priority || candidatePriority == priority && candidateDistance < distance)
                    && !missedTargets.contains(candidate) && TargetView.visible(mc, mc.player, candidate, false)) {
                next = candidate;
                priority = candidatePriority;
                distance = candidateDistance;
            }
        }
        if (next == null) {
            stopSweep("扫荡结束  ·  没有可追击目标", false);
        } else if (!select(mc, next)) {
            clearSweep();
            leaveFight();
        } else {
            sweepTicks = hitWait = 0;
        }
    }

    static int sweepPriority(Entity candidate) {
        if (candidate instanceof Player) return 0;
        if (candidate instanceof Enemy) return 1;
        return 2;
    }

    private boolean advanceSweep(Minecraft mc) {
        if (!controls(mc)) return false;
        if (++sweepTicks % 5 == 0) collectVisible(mc);
        if (target.isAlive() && (target.level() != mc.level || !validTarget(mc.player, target)
                || sweepTicks > 200 || hitWait > 0 && !confirmSweepHit())) {
            missedTargets.add(target);
            nextSweepTarget(mc);
            return false;
        }
        return true;
    }

    private boolean confirmSweepHit() {
        if (target instanceof LivingEntity living && (living.getHealth() < lastHealth || living.hurtTime > lastHurt)) {
            hitWait = 0;
            sweepTicks = 0;
            return true;
        }
        return --hitWait > 0;
    }

    private void stopSweep(String text, boolean error) {
        clearSweep();
        leaveFight();
        message(text, error);
    }

    private void clearSweep() {
        sweeping = false;
        seenTargets.clear();
        missedTargets.clear();
        sweepTicks = hitWait = 0;
    }

    static Entity targetOwner(Entity entity) {
        return entity instanceof EnderDragonPart part ? part.parentMob : entity;
    }

    static boolean validTarget(LocalPlayer player, Entity entity) {
        return entity != player && entity.isAlive() && (entity instanceof EnderDragon || entity.isPickable())
                && entity.isAttackable() && !entity.isInvulnerable() && !entity.isSpectator()
                && !player.isPassengerOfSameVehicle(entity)
                && (!(entity instanceof Player opponent) || player.canHarmPlayer(opponent));
    }

    private static int firstSword(LocalPlayer player) {
        for (int slot = 0; slot < 9; slot++) {
            if (player.getInventory().getItem(slot).is(ItemTags.SWORDS)) return slot;
        }
        return -1;
    }

    public void beginTick(Minecraft mc) {
        pendingAttack = false;
        pendingUse = false;
        pendingSlot = null;
        if (!mc.isWindowActive()) {
            firstDown = secondDown = escapeCaptured = false;
            freeCameraKeysDown.clear();
            observerKeysDown.clear();
            leftHeldSince = 0;
            vanillaLeftHeld = false;
        }
        if (!enabled) return;
        if (mc.player == null || mc.level == null || mc.player.isSleeping() || domain.world != null && domain.world != mc.level) {
            endMode(); return;
        }
        if (mc.gui.screen()!=null || !mc.isWindowActive() || freeCameraLocked(mc)) {
            domain.dismiss();
            firstDown = secondDown = false;
        } else {
            domain.tick(mc);
            if (!legacy && domain.held && !domain.popup() && target == null) domain.track(mc);
        }
        boolean freeCamera = freeCameraLocked(mc);
        if (freeCamera && !freeCameraWasLocked) {
            KeyMapping.releaseAll();
            vanillaLeftHeld = false;
            leftHeldSince = 0;
        }
        freeCameraWasLocked = freeCamera;
        if (mc.player == null || mc.level == null || !mc.player.isAlive() || mc.player.isSpectator()) {
            endMode();
        } else if (mc.gui.screen() != null || !mc.isWindowActive() || mc.isPaused()) {
            duel.release();
            flight.release();
        }
    }

    public void prepareInput(Minecraft mc, Runnable refreshCrosshair) {
        if (sweeping && !advanceSweep(mc)) return;
        if (!controls(mc)) return;
        if (isAiming() || vanillaLeftHeld) {
            duel.release();
            flight.release();
            return;
        }
        LocalPlayer player = mc.player;
        if (mode == Mode.ELYTRA_MACE && (flight.exiting() || !target.isAlive() && target.level() == mc.level)) {
            if (flight.afterKill(mc, target, refreshCrosshair)) {
                boolean departed = flight.exiting() && player.isFallFlying();
                if (sweeping) nextSweepTarget(mc);
                else {
                    leaveFight();
                    message(departed ? "已击杀，展翅离场" : "交战结束", false);
                }
            } else prepareFlightKeys(mc);
            return;
        }
        if (!target.isAlive()) {
            leaveFight();
            message("交战结束  可以重新选择目标", false);
            return;
        }
        if (target.level() != mc.level || !validTarget(player, target)) {
            leaveFight();
            message("目标已不可追踪", false);
            return;
        }
        if (mode == Mode.ELYTRA_MACE) {
            flight.tick(mc, player, target, refreshCrosshair);
            if (!flight.failure.isEmpty()) {
                String failure = flight.failure;
                if (sweeping) stopSweep("扫荡中止  ·  " + failure, true);
                else {
                    leaveFight();
                    message("操作失败  " + failure, true);
                }
                return;
            }
            if (sweeping && flight.missedPass && hitWait == 0) {
                missedTargets.add(target);
                nextSweepTarget(mc);
                return;
            }
            if (sweeping && flight.attack) {
                hitWait = 16;
                if (target instanceof LivingEntity living) {
                    lastHealth = living.getHealth();
                    lastHurt = living.hurtTime;
                }
            }
            prepareFlightKeys(mc);
            return;
        }
        int sword = firstSword(player);
        if (sword < 0) {
            leaveFight();
            message("操作失败  快捷栏里没有剑", true);
            return;
        }
        if (player.getInventory().getSelectedSlot() != sword) {
            pendingSlot = mc.options.keyHotbarSlots[sword];
            duel.release();
            return;
        }
        pendingAttack = duel.tick(mc, player, target, refreshCrosshair);
    }

    public boolean controls(Minecraft mc) {
        return target != null && mc.player != null && mc.gui.screen() == null
                && mc.isWindowActive() && !mc.isPaused();
    }

    public boolean freeCameraLocked(Minecraft mc) {
        return enabled && TweakerooCamera.active(mc);
    }

    public boolean isAiming() {
        return leftHeldSince != 0 && System.nanoTime() - leftHeldSince >= 250_000_000L;
    }

    public boolean rotateObserver(Minecraft mc, double dx, double dy) {
        if (!freeCameraLocked(mc)) return false;
        TweakerooCamera.rotate(mc, dx, dy);
        return true;
    }

    public void readObserverMovement(boolean reading) {
        readingObserverMovement = reading;
    }

    public boolean turnCamera(Minecraft mc, double elapsedSeconds) {
        if (!controls(mc) || isAiming() || vanillaLeftHeld) return false;
        if (mode == Mode.ELYTRA_MACE && flight.exiting()) {
            flight.turn(mc.player, elapsedSeconds);
        } else if (target.isAlive() && target.level() == mc.level) {
            if (mode == Mode.SWORD || !flight.turn(mc.player, elapsedSeconds)) {
                HitboxAim.turn(mc.player, target, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false),
                        elapsedSeconds, mode == Mode.ELYTRA_MACE);
            }
        }
        return true;
    }

    private void prepareFlightKeys(Minecraft mc) {
        pendingAttack = flight.attack;
        pendingUse = flight.use;
        if (flight.selectSlot >= 0) pendingSlot = mc.options.keyHotbarSlots[flight.selectSlot];
    }

    public Boolean held(KeyMapping key, Minecraft mc) {
        if (readingObserverMovement) return observerKeysDown.stream().anyMatch(key::matches);
        Options opts = mc.options;
        if (freeCameraLocked(mc) && !controls(mc)) {
            if (key == opts.keyUp || key == opts.keyDown || key == opts.keyLeft || key == opts.keyRight
                    || key == opts.keyJump || key == opts.keySprint || key == opts.keyShift
                    || key == opts.keyAttack || key == opts.keyUse) return false;
            return null;
        }
        if (!controls(mc)) return null;
        boolean flyingMode = mode == Mode.ELYTRA_MACE;
        if (key == opts.keyUp) return flyingMode ? flight.forward : duel.forward;
        if (key == opts.keyDown) return flyingMode ? flight.back : duel.back;
        if (key == opts.keyLeft) return flyingMode ? flight.left : duel.left;
        if (key == opts.keyRight) return flyingMode ? flight.right : duel.right;
        if (key == opts.keyJump) return flyingMode ? flight.jump : duel.jump;
        if (key == opts.keySprint) return !flyingMode && duel.sprint;
        if (key == opts.keyAttack && vanillaLeftHeld) return null;
        if (key == opts.keyAttack || key == opts.keyShift || key == opts.keyUse
                || key == opts.keySaveHotbarActivator || key == opts.keyLoadHotbarActivator) return false;
        return null;
    }

    public boolean consume(KeyMapping key, Minecraft mc) {
        if (key == pendingSlot) {
            pendingSlot = null;
            return true;
        }
        if (key == mc.options.keyAttack && pendingAttack) {
            pendingAttack = false;
            return true;
        }
        if (key == mc.options.keyUse && pendingUse) {
            pendingUse = false;
            return true;
        }
        return false;
    }

    String actionLabel() {
        return mode == Mode.SWORD ? duel.move : flight.status;
    }
}
