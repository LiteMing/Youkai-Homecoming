package dev.xkmc.youkaishomecoming.content.spell.preview;

import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyModifiers;
import dev.xkmc.youkaishomecoming.content.spell.pilot.DodgePilot;
import dev.xkmc.youkaishomecoming.content.spell.pilot.PilotProfile;
import dev.xkmc.youkaishomecoming.content.spell.pilot.PilotState;
import dev.xkmc.youkaishomecoming.content.spell.pilot.debug.PilotDebugView;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.BallisticProvider;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.MoverExactProvider;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.ObservedMotionProvider;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.ThreatProviderRegistry;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.CollisionOracle;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.SelfBoxModel;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.ThreatFilters;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.ThreatSnapshot;
import net.minecraft.world.entity.Entity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;

import java.util.Map;
import java.util.Set;

/**
 * Manages a virtual spell preview scene: drives SpellRuntime,
 * manages the entity pool, and provides playback controls.
 */
public class VirtualSpellScene {

	private SpellDefinition definition;
	private SpellRuntime runtime;
	private final PreviewCardHolder holder;

	private boolean playing = false;
	private Runnable beforeTimelineAdvance;
	private int speedIndex = 2; // index into SPEED_OPTIONS
	private float slowMotionAccumulator = 0.0f;
	private float targetDistance = 32f;
	private float healthRatio = 1.0f;
	/** Preview-only cadence for simulating damage dealt to the caster. Zero disables it. */
	private int damageInterval = 0;
	private int damageIntervalTicks = 0;
	private Runnable onStateChanged;

	/** Duration of the last tick() call in nanoseconds. */
	private long lastTickNanos = 0;

	// --- AI pilot (aligned with player AUTO_DODGE amp 0/1/2) ---
	public static final int PILOT_TIER_BASIC = 0;
	public static final int PILOT_TIER_ENHANCED = 1;
	public static final int PILOT_TIER_ADVANCED = 2;
	private boolean pilotEnabled = false;
	private int pilotTier = PILOT_TIER_ENHANCED;
	private Vec3 pilotAnchor;
	private final ThreatProviderRegistry pilotRegistry = new ThreatProviderRegistry();
	private final ObservedMotionProvider observedProvider = new ObservedMotionProvider();
	private DodgePilot pilot = new DodgePilot(PilotProfile.ENHANCED);
	private long pilotProfileFingerprint = Long.MIN_VALUE;
	private long lastPilotNanos = 0;
	private boolean pilotDebugOverlay = true;

	// --- Shooter trajectory preview (defaults ON whenever the spell contains SpawnShooterAction) ---
	private static final int MAX_SHOOTER_TRAILS = 64;
	private static final int MAX_TRAIL_POINTS = 320;
	private static final int STATIC_PREVIEW_BAKE_TICKS = 120;
	@org.jetbrains.annotations.Nullable
	private Boolean shooterTrailsOverride = null;
	private final java.util.IdentityHashMap<dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity, java.util.List<Vec3>> liveShooterTrails = new java.util.IdentityHashMap<>();
	private java.util.List<java.util.List<Vec3>> bakedStaticTrails = java.util.List.of();
	private int bakedStaticHash = 0;
	private boolean bakedStaticReady = false;

	public static final float[] SPEED_OPTIONS = {0.25f, 0.5f, 1.0f, 2.0f, 4.0f};
	public static final float[] DISTANCE_OPTIONS = {8f, 16f, 32f, 64f};
	public static final float[] HP_OPTIONS = {1.0f, 0.75f, 0.5f, 0.25f};

	public VirtualSpellScene(SpellDefinition definition) {
		Level level = Minecraft.getInstance().level;
		if (level == null) throw new IllegalStateException("Cannot create preview without a loaded world");
		this.definition = definition;
		this.runtime = new SpellRuntime(definition);
		bindRuntime(this.runtime);
		this.holder = new PreviewCardHolder(level);
		this.holder.setTargetDistance(targetDistance);
		this.holder.setRuntimeSupplier(() -> this.runtime);
		if (Minecraft.getInstance().player != null) {
			this.holder.setCasterPower(GrazeHelper.getEffectivePowerLevel(Minecraft.getInstance().player));
		}
		this.holder.setOnSpellSwitch(this::switchSpellDefinition);
		this.holder.setOnPhaseSwitch(this::switchPreviewPhase);
		// Preview providers: T1 exact → T2 ballistic → T3 observation
		pilotRegistry.register(new MoverExactProvider());
		pilotRegistry.register(new BallisticProvider());
		pilotRegistry.register(observedProvider);
		pilot.debugView().enabled = pilotDebugOverlay;
	}

	public void releaseYsmPreview() {
		holder.releaseYsmPreviews();
		dev.xkmc.youkaishomecoming.compat.ysm.YsmClientPresentationBridge.forgetPreview(holder.getFakeCaster());
		dev.xkmc.youkaishomecoming.compat.ysm.YsmClientPresentation.forgetPreview(holder.getFakeCaster());
	}

	public void tick() {
		if (!playing) {
			lastTickNanos = 0;
			return;
		}

		long t0 = System.nanoTime();
		float speed = SPEED_OPTIONS[speedIndex];
		if (speed >= 1.0f) {
			slowMotionAccumulator = 0.0f;
			int ticks = (int) speed;
			for (int i = 0; i < ticks && playing; i++) {
				doTick();
			}
		} else {
			// Accumulate fractional ticks independently of runtime.getTotalTick() so skipped frames advance.
			slowMotionAccumulator += speed;
			if (slowMotionAccumulator >= 1.0f - 1.0e-5f) {
				slowMotionAccumulator -= 1.0f;
				if (slowMotionAccumulator < 0.0f) slowMotionAccumulator = 0.0f;
				doTick();
			}
		}
		lastTickNanos = System.nanoTime() - t0;
	}

	/** Get the duration of the last tick() call in nanoseconds. */
	public long getLastTickNanos() {
		return lastTickNanos;
	}

	private void doTick() {
		holder.setCasterHealth(healthRatio);
		if (pilotEnabled) {
			runPilotStep();
		}
		runtime.tick(holder);
		holder.tick();
		recordLiveShooterTrails();
		triggerPreviewDamageIfDue();
		// Safety: auto-pause if entity count exceeds limit
		if (holder.isSafetyTripped()) {
			playing = false;
		}
	}

	/**
	 * Simulates the target attacking the caster. This deliberately does not make
	 * the target cast a spell: it only feeds the same hurt entry point used by a
	 * real Boss/Player damage event, so on_damage callbacks can be previewed.
	 */
	private void triggerPreviewDamageIfDue() {
		if (damageInterval <= 0) {
			damageIntervalTicks = 0;
			return;
		}
		damageIntervalTicks++;
		if (damageIntervalTicks < damageInterval) return;
		damageIntervalTicks = 0;
		var attacker = holder.getFakeTarget();
		var ds = holder.getFakeTarget().level().damageSources().mobAttack(attacker);
		runtime.hurt(holder, ds, 2.0f);
	}

	private void runPilotStep() {
		long t0 = System.nanoTime();
		refreshPilotProfileIfNeeded();
		var config = YHModConfig.COMMON;

		Vec3 feet = holder.getTargetFeetPos();
		if (pilotAnchor == null) pilotAnchor = feet;
		Vec3 curVel = holder.targetVelocity() == null ? Vec3.ZERO : holder.targetVelocity();
		int horizon = pilot.profile().predictHorizon();
		int topK = pilot.profile().threatTopK();
		// Self = preview target; exclude target-owned / zero-damage (caster bullets remain hostile)
		Entity self = holder.getFakeTarget();
		java.util.List<Entity> hostile = new java.util.ArrayList<>();
		for (Entity e : holder.getLocalEntities()) {
			if (ThreatFilters.isHostileTo(self, e)) hostile.add(e);
		}
		ThreatSnapshot snap = ThreatSnapshot.capture(hostile, pilotRegistry, horizon, topK, feet);
		PilotState state = new PilotState(feet, curVel, SelfBoxModel.previewTarget());
		state.oracle = CollisionOracle.ALWAYS_FREE;
		state.wallClearanceRadius = pilot.profile().wallClearanceRadius();
		state.wallClearanceGain = pilot.profile().wallClearanceGain();
		state.wallClearanceDangerDist = pilot.profile().wallClearanceDangerDist();
		state.wallClearanceSafeDist = pilot.profile().wallClearanceSafeDist();
		state.anchor = pilotAnchor;
		double h = config.previewPilotArenaHalf.get();
		// Keep the existing preview arena as a horizontal convenience limit, but
		// make the block-target box the authoritative hard boundary. Convert it to
		// a feet range so the pilot cannot move its whole body through the edge.
		AABB blockBounds = PreviewTarget.safeFeetBounds(
				holder.getBlockTargetCollisionBox(), state.selfBox.bodyAt(Vec3.ZERO));
		double minX = Math.max(pilotAnchor.x - h, blockBounds.minX);
		double maxX = Math.min(pilotAnchor.x + h, blockBounds.maxX);
		if (minX > maxX) {
			minX = blockBounds.minX;
			maxX = blockBounds.maxX;
		}
		double minZ = Math.max(pilotAnchor.z - h, blockBounds.minZ);
		double maxZ = Math.min(pilotAnchor.z + h, blockBounds.maxZ);
		if (minZ > maxZ) {
			minZ = blockBounds.minZ;
			maxZ = blockBounds.maxZ;
		}
		state.arena = new AABB(minX, blockBounds.minY, minZ, maxX, blockBounds.maxY, maxZ);
		state.tick = runtime.getTotalTick();

		Vec3 vel = pilot.tick(snap, state);

		Vec3 next = feet.add(vel);
		if (state.arena != null) {
			next = new Vec3(
					Math.max(state.arena.minX, Math.min(state.arena.maxX, next.x)),
					Math.max(state.arena.minY, Math.min(state.arena.maxY, next.y)),
					Math.max(state.arena.minZ, Math.min(state.arena.maxZ, next.z))
			);
			vel = next.subtract(feet);
		}
		holder.setTargetFeetPosAndVelocity(next, vel);
		lastPilotNanos = System.nanoTime() - t0;
	}

	public boolean isPilotEnabled() {
		return pilotEnabled;
	}

	public void setPilotEnabled(boolean enabled) {
		this.pilotEnabled = enabled;
		if (!enabled) {
			pilot.reset();
			pilotAnchor = null;
			holder.setTargetVelocity(Vec3.ZERO);
		} else {
			pilotAnchor = holder.getTargetFeetPos();
		}
	}

	public void togglePilot() {
		setPilotEnabled(!pilotEnabled);
	}

	/** 0 = basic, 1 = enhanced, 2 = advanced. Enables pilot. */
	public void setPilotTier(int tier) {
		this.pilotTier = Math.max(0, Math.min(2, tier));
		this.pilotEnabled = true;
		this.pilotAnchor = holder.getTargetFeetPos();
		this.pilotProfileFingerprint = Long.MIN_VALUE;
		refreshPilotProfileIfNeeded();
	}

	public int getPilotTier() {
		return pilotTier;
	}

	public String getPilotTierLabel() {
		if (!pilotEnabled) return "AI:OFF";
		return switch (pilotTier) {
			case PILOT_TIER_BASIC -> "AI:I";
			case PILOT_TIER_ENHANCED -> "AI:II";
			default -> "AI:III";
		};
	}

	public String getPilotTierName() {
		return switch (pilotTier) {
			case PILOT_TIER_BASIC -> "I Basic";
			case PILOT_TIER_ENHANCED -> "II Enhanced";
			default -> "III Advanced";
		};
	}

	private void refreshPilotProfileIfNeeded() {
		var config = YHModConfig.COMMON;
		double baseSpeed = config.autoDodgeBaseSpeed.get();
		double speedStep = config.autoDodgeSpeedPerTier.get();
		long fingerprint = pilotTier
				^ Double.doubleToLongBits(baseSpeed) * 31
				^ Double.doubleToLongBits(speedStep) * 37;
		if (fingerprint == pilotProfileFingerprint) return;
		pilotProfileFingerprint = fingerprint;
		setPilotProfile(PilotProfile.playerTier(pilotTier, baseSpeed, speedStep));
	}

	public long getLastPilotNanos() {
		return lastPilotNanos;
	}

	public DodgePilot getPilot() {
		return pilot;
	}

	public void setPilotProfile(PilotProfile profile) {
		boolean dbg = pilotDebugOverlay;
		this.pilot = new DodgePilot(profile);
		this.pilot.debugView().enabled = dbg;
	}

	public boolean isPilotDebugOverlay() {
		return pilotDebugOverlay;
	}

	public void setPilotDebugOverlay(boolean enabled) {
		this.pilotDebugOverlay = enabled;
		pilot.debugView().enabled = enabled;
		if (!enabled) {
			pilot.debugView().clear();
		}
	}

	public void togglePilotDebugOverlay() {
		setPilotDebugOverlay(!pilotDebugOverlay);
	}

	public PilotDebugView getPilotDebugView() {
		return pilot.debugView();
	}

	public void play() {
		beforeTimelineAdvance();
		playing = true;
	}

	public void pause() {
		playing = false;
	}

	public void togglePlayPause() {
		if (playing) {
			playing = false;
		} else {
			beforeTimelineAdvance();
			playing = true;
		}
	}

	public void step() {
		beforeTimelineAdvance();
		playing = false;
		doTick();
	}

	/** Preview-only on-damage simulation cadence in logical ticks; zero disables it. */
	public int getDamageInterval() {
		return damageInterval;
	}

	public void setDamageInterval(int interval) {
		damageInterval = Math.max(0, interval);
		damageIntervalTicks = 0;
	}

	public void setBeforeTimelineAdvance(Runnable callback) {
		this.beforeTimelineAdvance = callback;
	}

	private void beforeTimelineAdvance() {
		if (beforeTimelineAdvance != null) beforeTimelineAdvance.run();
	}

	public void reset() {
		releaseYsmPreview();
		playing = false;
		slowMotionAccumulator = 0.0f;
		runtime.setPhasePreviewLock(null);
		runtime.reset();
		holder.clear();
		holder.resetTargetHitCount();
		holder.clearYsmRenderOverride();
		pilot.reset();
		pilotAnchor = null;
		observedProvider.clear();
		lastPilotNanos = 0;
		damageIntervalTicks = 0;
		clearShooterTrails();
		notifyStateChanged();
	}

	public void resetToPhase(ResourceLocation phaseId) {
		releaseYsmPreview();
		playing = false;
		slowMotionAccumulator = 0.0f;
		holder.clear();
		holder.resetTargetHitCount();
		holder.clearYsmRenderOverride();
		holder.setCasterHealth(healthRatio);
		runtime.setPhasePreviewLock(phaseId);
		DifficultyModifiers diff = definition.difficulty.resolve(healthRatio);
		SpellContext ctx = new SpellContext(holder, definition, runtime, diff);
		runtime.restartAtPhase(ctx, phaseId);
		pilot.reset();
		pilotAnchor = holder.getTargetFeetPos();
		damageIntervalTicks = 0;
		clearShooterTrails();
	}

	public boolean isPlaying() {
		return playing;
	}

	// Speed control

	public int getSpeedIndex() {
		return speedIndex;
	}

	public void setSpeedIndex(int index) {
		this.speedIndex = Math.max(0, Math.min(index, SPEED_OPTIONS.length - 1));
		this.slowMotionAccumulator = 0.0f;
	}

	public float getCurrentSpeed() {
		return SPEED_OPTIONS[speedIndex];
	}

	// Target distance

	public float getTargetDistance() {
		return targetDistance;
	}

	public void setTargetDistance(float distance) {
		this.targetDistance = distance;
		holder.setTargetDistance(distance);
		pilotAnchor = holder.getTargetFeetPos();
	}

	public Vec3 getCasterPos() {
		return holder.getCasterCenter();
	}

	public void setCasterPos(Vec3 pos) {
		holder.setCasterCenter(pos);
	}

	public void moveCaster(Vec3 delta) {
		holder.setCasterCenter(holder.getCasterCenter().add(delta));
	}

	public void resetCasterPos() {
		holder.setCasterCenter(Vec3.ZERO);
	}

	public void resetTargetPos() {
		holder.setTargetCenter(new Vec3(0, 0, -targetDistance));
		pilotAnchor = holder.getTargetFeetPos();
	}

	public void moveTarget(Vec3 delta) {
		holder.setTargetCenter(holder.getTargetCenter().add(delta));
		pilotAnchor = holder.getTargetFeetPos();
	}

	public Vec3 getTargetPos() {
		return holder.getTargetCenter();
	}

	public void setTargetPos(Vec3 pos) {
		holder.setTargetCenter(pos);
		pilotAnchor = holder.getTargetFeetPos();
	}

	public void setTargetFacing(Vec3 facing) {
		holder.setTargetFacing(facing);
	}

	public Vec3 getTargetFacing() {
		return holder.getTargetFacing();
	}

	/** Set only the Y coordinate of the target position (target_height). */
	public void setTargetHeight(double y) {
		Vec3 current = holder.getTargetCenter();
		holder.setTargetCenter(new Vec3(current.x, y, current.z));
		pilotAnchor = holder.getTargetFeetPos();
	}

	/** Get the target's Y coordinate (target_height). */
	public double getTargetHeight() {
		return holder.getTargetCenter().y;
	}

	// Target properties

	public void setTargetOnGround(boolean v) { holder.setTargetOnGround(v); }
	public boolean isTargetOnGround() { return holder.isTargetOnGround(); }

	public void setTargetHealthRatio(float v) { holder.setTargetHealthRatio(v); }
	public float getTargetHealthRatio() { return holder.getTargetHealthRatio(); }

	public void setTargetFlying(boolean v) { holder.setTargetFlying(v); }
	public boolean isTargetFlying() { return holder.isTargetFlying(); }
	public void setCasterLowSpeed(boolean v) { holder.setCasterLowSpeed(v); }
	public boolean isCasterLowSpeed() { return holder.isCasterLowSpeed(); }

	public void setTargetFallFlying(boolean v) { holder.setTargetFallFlying(v); }
	public boolean isTargetFallFlying() { return holder.isTargetFallFlying(); }
	public void setCasterPower(double v) { holder.setCasterPower(v); }
	public double getCasterPower() { return holder.casterPower(); }

	public void setTargetBoxSize(Vec3 size) { holder.setTargetBoxSize(size); }
	public Vec3 getTargetBoxSize() { return holder.getTargetBoxSize(); }
	public void setBlockTargetPos(Vec3 pos) { holder.setBlockTargetPos(pos); }
	public Vec3 getBlockTargetPos() { return holder.getBlockTargetPos(); }
	public Vec3 getBlockTargetHandlePos() {
		AABB box = holder.getBlockTargetCollisionBox();
		return new Vec3((box.minX + box.maxX) * 0.5, box.maxY, (box.minZ + box.maxZ) * 0.5);
	}

	public void moveBlockTarget(Vec3 delta) {
		holder.setBlockTargetPos(holder.getBlockTargetPos().add(delta));
	}

	public void resetBlockTargetPos() { holder.setBlockTargetPos(PreviewTarget.configuredBoxPos()); }

	public AABB getEntityTargetCollisionBox() { return holder.getEntityTargetCollisionBox(); }
	public AABB getBlockTargetCollisionBox() { return holder.getBlockTargetCollisionBox(); }

	// Health ratio

	public float getHealthRatio() {
		return healthRatio;
	}

	public void setHealthRatio(float ratio) {
		this.healthRatio = Math.max(0.01f, Math.min(1.0f, ratio));
		holder.setCasterHealth(healthRatio);
	}

	// Phase control

	public void forcePhase(ResourceLocation phaseId) {
		resetToPhase(phaseId);
	}

	public void setOnStateChanged(Runnable callback) {
		this.onStateChanged = callback;
	}

	private void bindRuntime(SpellRuntime runtime) {
		runtime.setOnPhaseChange(ignored -> notifyStateChanged());
	}

	private void notifyStateChanged() {
		if (onStateChanged != null) {
			onStateChanged.run();
		}
	}

	public void switchPreviewPhase(ResourceLocation phaseId, boolean clearScreen) {
		if (definition.getPhase(phaseId) == null) {
			return;
		}
		DifficultyModifiers diff = definition.difficulty.resolve(healthRatio);
		SpellContext ctx = new SpellContext(holder, definition, runtime, diff);
		runtime.setPhasePreviewLock(null);
		runtime.forceTransition(ctx, phaseId, clearScreen);
		runtime.setPhasePreviewLock(phaseId);
	}

	public void switchSpellDefinition(SpellDefinition definition, boolean clearScreen) {
		runtime.clearActionTracks();
		if (clearScreen) {
			releaseYsmPreview();
			var signals = holder.getYsmSignals();
			holder.clear();
			holder.clearYsmRenderOverride();
			// Clearing bullets resets the local clock, but does not turn a spell switch into battle entry.
			holder.setYsmSignals(new dev.xkmc.youkaishomecoming.compat.ysm.YsmPresentationSignals(
					signals.state(), 0, signals.stateSequence(), signals.combatMode(), 0,
					signals.combatModeSequence(), signals.combat(), Map.of()));
		}
		this.definition = definition;
		this.runtime = new SpellRuntime(definition);
		holder.resetTargetHitCount();
		bindRuntime(this.runtime);
		this.runtime.setPhasePreviewLock(definition.entryPhase);
		damageIntervalTicks = 0;
		shooterTrailsOverride = null;
		clearShooterTrails();
		notifyStateChanged();
	}

	// --- Shooter trajectory preview helpers ---

	public boolean hasShooterAction() {
		if (definition == null || definition.phases == null) return false;
		for (var phase : definition.phases.values()) {
			if (containsShooter(phase.onEnter) || containsShooter(phase.onTick)
					|| containsShooter(phase.onExit) || containsShooter(phase.onDamage)) {
				return true;
			}
		}
		return false;
	}

	private static boolean containsShooter(java.util.List<dev.xkmc.youkaishomecoming.content.spell.action.SpellAction> actions) {
		if (actions == null) return false;
		for (var action : actions) {
			if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.SpawnShooterAction
					|| action instanceof dev.xkmc.youkaishomecoming.content.spell.action.TrackActions.Orbit) {
				return true;
			}
			if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.SpellActions.ConditionalAction cond) {
				if (containsShooter(cond.ifTrue()) || containsShooter(cond.ifFalse())) return true;
			} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.SpellActions.SequenceAction seq) {
				if (containsShooter(seq.actions())) return true;
			} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.BurstAction burst) {
				if (containsShooter(burst.body())) return true;
			} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.BodyAction delay) {
				if (containsShooter(delay.body())) return true;
			}
		}
		return false;
	}

	public boolean isShowShooterTrails() {
		return shooterTrailsOverride != null ? shooterTrailsOverride : hasShooterAction();
	}

	public void setShowShooterTrails(boolean show) {
		shooterTrailsOverride = show;
		if (!show) {
			liveShooterTrails.clear();
		}
	}

	public void toggleShooterTrails() {
		setShowShooterTrails(!isShowShooterTrails());
	}

	private void clearShooterTrails() {
		liveShooterTrails.clear();
		bakedStaticTrails = java.util.List.of();
		bakedStaticReady = false;
	}

	private void recordLiveShooterTrails() {
		if (!isShowShooterTrails()) return;
		var entities = holder.getLocalEntities();
		for (int i = 0, size = entities.size(); i < size; i++) {
			if (entities.get(i) instanceof dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity shooter) {
				var trail = liveShooterTrails.get(shooter);
				if (trail == null) {
					if (liveShooterTrails.size() >= MAX_SHOOTER_TRAILS) continue;
					trail = new java.util.ArrayList<>(64);
					liveShooterTrails.put(shooter, trail);
				}
				if (trail.size() >= MAX_TRAIL_POINTS) continue;
				Vec3 pos = shooter.position().add(0, shooter.getBbHeight() * 0.5, 0);
				if (trail.isEmpty() || trail.get(trail.size() - 1).distanceToSqr(pos) > 0.04) {
					trail.add(pos);
				}
			}
		}
	}

	/**
	 * Returns Shooter trajectory polylines for viewport rendering: live recorded trails once
	 * playback begins, or a lightweight pre-baked lookahead at tick 0 so authors immediately
	 * see Shooter paths upon opening a Shooter spell.
	 */
	public java.util.Collection<java.util.List<Vec3>> getShooterTrailsForRender() {
		if (!isShowShooterTrails()) return java.util.List.of();
		if (!liveShooterTrails.isEmpty() || runtime.getTotalTick() > 0) {
			return liveShooterTrails.values();
		}
		if (!hasShooterAction()) return java.util.List.of();
		int sig = System.identityHashCode(definition)
				^ java.util.Objects.hash(holder.getCasterCenter(), holder.getTargetCenter(), runtime.getCurrentPhaseId());
		if (!bakedStaticReady || bakedStaticHash != sig) {
			bakedStaticTrails = bakeStaticShooterTrails();
			bakedStaticHash = sig;
			bakedStaticReady = true;
		}
		return bakedStaticTrails;
	}

	private java.util.List<java.util.List<Vec3>> bakeStaticShooterTrails() {
		Level level = Minecraft.getInstance().level;
		if (level == null) return java.util.List.of();
		PreviewCardHolder simHolder = new PreviewCardHolder(level);
		simHolder.setTargetCollisionsEnabled(false);
		simHolder.random().setSeed(definition.id.hashCode() * 31L + 17L);
		simHolder.setCasterCenter(holder.getCasterCenter());
		simHolder.setTargetCenter(holder.getTargetCenter());
		simHolder.setTargetVelocity(Vec3.ZERO);
		SpellRuntime simRuntime = new SpellRuntime(definition);
		simHolder.setRuntimeSupplier(() -> simRuntime);
		var phaseLock = runtime.getCurrentPhaseId();
		if (phaseLock != null) {
			simRuntime.setPhasePreviewLock(phaseLock);
		}
		var tracks = new java.util.IdentityHashMap<dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity, java.util.List<Vec3>>();
		try {
			for (int t = 0; t < STATIC_PREVIEW_BAKE_TICKS; t++) {
				simRuntime.tick(simHolder);
				simHolder.tick();
				var entities = simHolder.getLocalEntities();
				for (int i = 0, size = entities.size(); i < size; i++) {
					if (entities.get(i) instanceof dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity shooter) {
						var pts = tracks.get(shooter);
						if (pts == null) {
							if (tracks.size() >= MAX_SHOOTER_TRAILS) continue;
							pts = new java.util.ArrayList<>(64);
							tracks.put(shooter, pts);
						}
						Vec3 p = shooter.position().add(0, shooter.getBbHeight() * 0.5, 0);
						if (pts.isEmpty() || pts.get(pts.size() - 1).distanceToSqr(p) > 0.04) {
							pts.add(p);
						}
					}
				}
				if (simHolder.getEntityCount() > 2500) break;
			}
		} catch (RuntimeException ignored) {
		} finally {
			simHolder.releaseYsmPreviews();
			dev.xkmc.youkaishomecoming.compat.ysm.YsmClientPresentationBridge.forgetPreview(simHolder.getFakeCaster());
			dev.xkmc.youkaishomecoming.compat.ysm.YsmClientPresentation.forgetPreview(simHolder.getFakeCaster());
			simHolder.clear();
		}
		return new java.util.ArrayList<>(tracks.values());
	}

	// Accessors

	public SpellDefinition getDefinition() {
		return definition;
	}

	public SpellRuntime getRuntime() {
		return runtime;
	}

	public PreviewCardHolder getHolder() {
		return holder;
	}

	/** Move only the already-rendered projectiles emitted by one action. This is
	 * used by paused origin dragging so the viewport updates without replaying
	 * the whole spell on every mouse event. */
	public void translateActionProjectiles(int actionIndex, Vec3 delta) {
		if (delta == null || delta.lengthSqr() < 1.0e-12) return;
		for (Entity entity : holder.getLocalEntities()) {
			int source = entity instanceof ItemDanmakuEntity ide ? ide.sourceActionIndex
					: entity instanceof dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity laser
					? laser.sourceActionIndex : -1;
			if (source != actionIndex) continue;
			entity.setPos(entity.position().add(delta));
			entity.setOldPosAndRot();
		}
	}

	public void rotateActionProjectiles(int actionIndex, Vec3 pivot, Vec3 axis, double degrees) {
		if (actionIndex < 0 || pivot == null || axis == null || axis.lengthSqr() < 1.0e-12) return;
		double radians = Math.toRadians(degrees);
		for (Entity entity : holder.getLocalEntities()) {
			int source = entity instanceof ItemDanmakuEntity ide ? ide.sourceActionIndex
					: entity instanceof dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity laser
					? laser.sourceActionIndex : -1;
			if (source != actionIndex) continue;
			Vec3 sourcePosition = entity instanceof dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity laser
					? laser.beamStart() : entity.position();
			Vec3 position = pivot.add(rotateAroundAxis(sourcePosition.subtract(pivot), axis, radians));
			Vec3 velocity = rotateAroundAxis(entity.getDeltaMovement(), axis, radians);
			if (entity instanceof dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity laser) {
				laser.setBeamStart(position);
			} else {
				entity.setPos(position);
			}
			entity.setDeltaMovement(velocity);
			Vec3 facing = entity instanceof dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity laser
					? rotateAroundAxis(laser.getForward(), axis, radians) : velocity;
			if (facing.lengthSqr() > 1.0e-12) {
				var rotation = dev.xkmc.fastprojectileapi.entity.ProjectileMovement.of(facing).rot();
				float pitch = (float) Math.toDegrees(rotation.x);
				float yaw = (float) Math.toDegrees(rotation.y);
				entity.setXRot(pitch);
				entity.setYRot(yaw);
				entity.xRotO = pitch;
				entity.yRotO = yaw;
			}
			entity.setOldPosAndRot();
		}
	}

	private static Vec3 rotateAroundAxis(Vec3 value, Vec3 axis, double angle) {
		Vec3 normalized = axis.normalize();
		double cos = Math.cos(angle);
		double sin = Math.sin(angle);
		return value.scale(cos)
				.add(normalized.cross(value).scale(sin))
				.add(normalized.scale(normalized.dot(value) * (1.0 - cos)));
	}

	/** Transient context for paused editor transform evaluation. */
	public SpellContext previewContext() {
		return new SpellContext(holder, definition, runtime,
				definition.difficulty.resolve(1.0f));
	}

	public ResourceLocation getCurrentPhaseId() {
		return runtime.getCurrentPhaseId();
	}

	public int getTotalTick() {
		return runtime.getTotalTick();
	}

	public int getPhaseTick() {
		return runtime.getPhaseTick();
	}

	public int getEntityCount() {
		return holder.getEntityCount();
	}

	public boolean isSafetyTripped() {
		return holder.isSafetyTripped();
	}

	public int getTargetHitCount() {
		return holder.getTargetHitCount();
	}

	public Map<String, Double> getVariables() {
		return runtime.getVariables();
	}

	public Set<ResourceLocation> getPhaseIds() {
		return definition.phases.keySet();
	}
}
