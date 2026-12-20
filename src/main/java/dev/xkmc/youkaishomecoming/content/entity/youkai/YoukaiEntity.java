package dev.xkmc.youkaishomecoming.content.entity.youkai;

import dev.xkmc.fastprojectileapi.collision.EntityStorageHelper;
import dev.xkmc.fastprojectileapi.collision.UserCacheHolder;
import dev.xkmc.fastprojectileapi.entity.EntityCachingUser;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.fastprojectileapi.spellcircle.SpellCircleHolder;
import dev.xkmc.youkaishomecoming.compat.furniture.FurnitureSleepCompat;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.VirtualDanmakuHolder;
import dev.xkmc.youkaishomecoming.content.entity.goal.YoukaiFlightGoal;
import dev.xkmc.youkaishomecoming.content.entity.goal.YoukaiFlyCompanionGoal;
import dev.xkmc.youkaishomecoming.content.entity.goal.YoukaiSleepGoal;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.l2serial.serialization.codec.TagCodec;
import dev.xkmc.l2serial.util.Wrappers;
import dev.xkmc.youkaishomecoming.compat.touhoulittlemaid.TouhouConditionalSpawns;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.effect.DrunkEffect;
import dev.xkmc.youkaishomecoming.content.entity.boss.BossYoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.IYHDanmaku;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathMode;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathModeHolder;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.EntitySpellProxyEntity;
import dev.xkmc.youkaishomecoming.content.entity.rumia.RestrictData;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntimeHost;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellCardType;
import dev.xkmc.youkaishomecoming.content.spell.pilot.YoukaiDodgePilot;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.SpellCardWrapper;
import dev.xkmc.youkaishomecoming.events.EffectEventHandlers;
import dev.xkmc.youkaishomecoming.events.YoukaiBeatenPhaseEvent;
import dev.xkmc.youkaishomecoming.events.YoukaiFightEvent;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHDamageTypes;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.data.YHTagGen;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import dev.xkmc.youkaishomecoming.init.registrate.YHEntities;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmPresentationRuntime;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmPresentationSignals;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmRenderOverrideTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.MinecraftForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.UUID;

@SerialClass
public abstract class YoukaiEntity extends PathfinderMob
		implements SpellCircleHolder, SpellRuntimeHost, EntityCachingUser, YsmRenderOverrideTarget, DanmakuDeathModeHolder {

	private static final int GROUND_HEIGHT = 5, ATTEMPT_ABOVE = 3;
	private static final String ASSIGNED_BED_TAG = "YoukaiBed";
	private static final String FURNITURE_SLEEP_EXIT_TAG = "YoukaiFurnitureSleepExit";
	private YoukaiSleepGoal sleepGoal;
	@Nullable private YoukaiSleepGoal.BedAssignment assignedBed;
	@Nullable private Vec3 furnitureSleepExit;
	private float scriptedSleepYaw = Float.NaN;

	private static <T> EntityDataAccessor<T> defineId(EntityDataSerializer<T> ser) {
		return SynchedEntityData.defineId(YoukaiEntity.class, ser);
	}

	protected static final SyncedData YOUKAI_DATA = new SyncedData(YoukaiEntity::defineId);

	protected static final EntityDataAccessor<Integer> DATA_FLAGS_ID = YOUKAI_DATA.define(SyncedData.INT, 0, "youkai_flags");
	private static final EntityDataAccessor<Integer> DATA_BEATEN_PHASE = YOUKAI_DATA.define(SyncedData.INT, 0, "beaten_phase");
	private static final EntityDataAccessor<Integer> DATA_BEATEN_PHASE_START = YOUKAI_DATA.define(SyncedData.INT, 0, "beaten_phase_start");

	// OYSM presentation is open to every youkai character: the target lives on the shared base,
	// so any subclass (boss, maiden, fairy, Rumia) can bind a model. Animal entities do not
	// extend YoukaiEntity, so they stay on their vanilla renderers by construction.
	protected static final SyncedData SPELL_DATA = new SyncedData(YoukaiEntity::defineId, YOUKAI_DATA);

	private static final EntityDataAccessor<String> SPELL_MODEL = SPELL_DATA.define(SyncedData.STRING, "", "modelId");
	private static final EntityDataAccessor<String> YSM_MODEL_OVERRIDE = SPELL_DATA.define(SyncedData.STRING, "", "ysmModelOverride");
	private static final EntityDataAccessor<String> YSM_TEXTURE_OVERRIDE = SPELL_DATA.define(SyncedData.STRING, "", "ysmTextureOverride");
	private static final EntityDataAccessor<String> YSM_ANIMATION_OVERRIDE = SPELL_DATA.define(SyncedData.STRING, "", "ysmAnimationOverride");
	private static final EntityDataAccessor<Integer> YSM_OVERRIDE_UNTIL = SPELL_DATA.define(SyncedData.INT, 0, "ysmOverrideUntil");
	private static final EntityDataAccessor<Integer> YSM_MODEL_OVERRIDE_UNTIL = SPELL_DATA.define(SyncedData.INT, 0, "ysmModelOverrideUntil");
	private static final EntityDataAccessor<Integer> YSM_TEXTURE_OVERRIDE_UNTIL = SPELL_DATA.define(SyncedData.INT, 0, "ysmTextureOverrideUntil");
	private static final EntityDataAccessor<Integer> YSM_ANIMATION_OVERRIDE_UNTIL = SPELL_DATA.define(SyncedData.INT, 0, "ysmAnimationOverrideUntil");
	private static final EntityDataAccessor<CompoundTag> YSM_SIGNALS = SPELL_DATA.define(
			new SyncedData.Serializer<>(EntityDataSerializers.COMPOUND_TAG, CompoundTag::copy,
					tag -> tag instanceof CompoundTag value ? value.copy() : new CompoundTag()), new CompoundTag(), null);

	private final YsmPresentationSignals.Cache ysmSignalsCache = new YsmPresentationSignals.Cache();

	public static final int BEATEN_NONE = 0;
	public static final int BEATEN_DEFEAT = 1;
	public static final int BEATEN_FALLING = 2;
	public static final int BEATEN_PRONE = 3;
	public static final int DEFEAT_ANIMATION_TICKS = 20;
	public static final int FALL_ANIMATION_MIN_TICKS = 6;
	public static final int FALL_SPIN_TICKS = 12;
	private static final double BEATEN_FALL_STEP = 0.2D;

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
				.add(Attributes.MOVEMENT_SPEED, 0.3)
				.add(Attributes.FLYING_SPEED, 0.4)
				.add(Attributes.FOLLOW_RANGE, 48);
	}

	public final MoveControl walkCtrl, flyCtrl;
	public final PathNavigation walkNav, fltNav;
	private final YoukaiDodgePilot dodgePilot = new YoukaiDodgePilot();
	private boolean deathSpellCleanupDone;
	@SerialClass.SerialField
	private DanmakuDeathMode danmakuDeathMode = DanmakuDeathMode.CLEAR;
	private final LinkedHashSet<UUID> drainingDanmakuTargetIds = new LinkedHashSet<>();
	private final ArrayList<SimplifiedProjectile> worldDanmaku = new ArrayList<>();
	@Nullable
	private EntitySpellProxyEntity drainingDanmakuProxy;
	@SerialClass.SerialField
	private boolean recoverFromBeaten;

	@SerialClass.SerialField
	public final YoukaiTargetContainer targets;

	@SerialClass.SerialField
	public SpellCardWrapper spellCard;

	@SerialClass.SerialField
	public CombatProgress combatProgress = new CombatProgress();

	// New spell runtime (coexists with legacy spellCard)
	@Nullable
	public SpellRuntime spellRuntime;

	// Client-side spell state (set via SpellStateToClient packet)
	@Nullable
	public ResourceLocation clientSpellId;
	@Nullable
	public ResourceLocation clientPhaseId;
	public int clientPhaseTick;
	public boolean clientInDanmakuCombat;
	public int clientSpellMaxHealth;
	public int clientSpellElapsedTicks;
	public int clientSpellDurationTicks;
	public int clientSpellHealthTotal;
	public int clientSpellHealthCompleted;
	public int clientSpellHealthSegmentCount;
	public int[] clientSpellHealthSegments = new int[0];
	public int clientSpellStateReceivedTick;

	public YoukaiEntity(EntityType<? extends YoukaiEntity> pEntityType, Level pLevel) {
		this(pEntityType, pLevel, 10);
	}

	public YoukaiEntity(EntityType<? extends YoukaiEntity> pEntityType, Level pLevel, int maxSize) {
		super(pEntityType, pLevel);
		this.danmakuDeathMode = defaultDanmakuDeathMode();
		this.walkCtrl = moveControl;
		this.walkNav = navigation;
		if (walkNav instanceof GroundPathNavigation ground) {
			ground.setCanPassDoors(true);
			ground.setCanOpenDoors(true);
		}
		this.flyCtrl = new FlyingMoveControl(this, 10, false);
		this.fltNav = new FlyingPathNavigation(this, level());
		this.targets = new YoukaiTargetContainer(this, maxSize);
		combatProgress.init(this);
	}

	/**
	 * Supplies the type default before any script or integration override is
	 * applied. Subclasses should override this instead of mutating the field.
	 */
	protected DanmakuDeathMode defaultDanmakuDeathMode() {
		return DanmakuDeathMode.CLEAR;
	}

	@Override
	public DanmakuDeathMode getDanmakuDeathMode() {
		return danmakuDeathMode;
	}

	@Override
	public void setDanmakuDeathMode(DanmakuDeathMode mode) {
		this.danmakuDeathMode = Objects.requireNonNull(mode, "mode");
	}

	@Override
	protected PathNavigation createNavigation(Level level) {
		return new YoukaiGroundNavigation(this, level);
	}

	@Override
	protected void registerGoals() {
		super.registerGoals();
		sleepGoal = new YoukaiSleepGoal(this);
		goalSelector.addGoal(6, sleepGoal);
		if (getNavigation() instanceof GroundPathNavigation) {
			// Path planning through doors and actually opening them are separate.
			// This vanilla goal has no MOVE flag, so it also works while scripts
			// own navigation and temporarily disable the selector's MOVE goals.
			goalSelector.addGoal(3, new OpenDoorGoal(this, true));
		}
	}

	protected SoundEvent getAmbientSound() {
		return SoundEvents.EMPTY;
	}

	protected SoundEvent getHurtSound(DamageSource pDamageSource) {
		return SoundEvents.EMPTY;
	}

	protected SoundEvent getDeathSound() {
		return SoundEvents.EMPTY;
	}

	@Override
	public boolean canBeLeashed(Player pPlayer) {
		return false;
	}

	// base

	protected SyncedData data() {
		return SPELL_DATA;
	}

	protected void defineSynchedData() {
		super.defineSynchedData();
		data().register(entityData);
	}

	protected static boolean acceptsEffectWithImmunity(MobEffect effect) {
		return effect == MobEffects.GLOWING || effect == YHEffects.BEATEN.get()
				|| effect == YHEffects.AUTO_DODGE.get() || effect == YHEffects.HYPNOSIS.get()
				|| effect == YHEffects.APHRODISIAC.get() || effect == YHEffects.DRUNK.get();
	}

	public void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		if (assignedBed != null) tag.put(ASSIGNED_BED_TAG, assignedBed.save());
		if (furnitureSleepExit != null && isSleeping()) {
			Vec3.CODEC.encodeStart(NbtOps.INSTANCE, furnitureSleepExit).result()
					.ifPresent(exit -> tag.put(FURNITURE_SLEEP_EXIT_TAG, exit));
		}
		tag.putFloat("Health", this.getCombatProgress());
		tag.putInt("Age", tickCount);
		tag.put("auto-serial", Objects.requireNonNull(TagCodec.toTag(new CompoundTag(), this)));
		data().write(tag, entityData);
		if (hasRestriction()) {
			var data = TagCodec.valueToTag(new RestrictData(getRestrictCenter(), getRestrictRadius()));
			if (data != null) tag.put("Restrict", data);
		}
		// Save SpellRuntime state for data-driven spells
		if (spellRuntime != null) {
			tag.put("SpellRuntime", spellRuntime.saveToTag());
		}
	}

	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		assignedBed = YoukaiSleepGoal.BedAssignment.load(tag.getCompound(ASSIGNED_BED_TAG));
		furnitureSleepExit = null;
		if (tag.contains(FURNITURE_SLEEP_EXIT_TAG, Tag.TAG_LONG)) {
			furnitureSleepExit = Vec3.atBottomCenterOf(BlockPos.of(tag.getLong(FURNITURE_SLEEP_EXIT_TAG)));
		} else if (tag.contains(FURNITURE_SLEEP_EXIT_TAG)) {
			furnitureSleepExit = Vec3.CODEC.parse(NbtOps.INSTANCE, tag.get(FURNITURE_SLEEP_EXIT_TAG)).result().orElse(null);
		}
		for (var effect : getActiveEffects()) {
			if (effect.getEffect() instanceof DrunkEffect drunk) {
				drunk.removeAttributeModifiers(this, getAttributes(), effect.getAmplifier());
			}
		}
		tickCount = tag.getInt("Age");
		if (tag.contains("auto-serial")) {
			Wrappers.run(() -> TagCodec.fromTag(tag.getCompound("auto-serial"), getClass(), this, (f) -> true));
		}
		data().read(tag, entityData);
		if (getTarget() == null) {
			setWalking();
		}
		var data = tag.get("Restrict");
		if (data != null) {
			RestrictData res = TagCodec.valueFromTag(data, RestrictData.class);
			if (res != null) {
				restrictTo(res.center(), (int) res.radius());
			}
		}
		// Note: SpellRuntime state is restored in GeneralYoukaiEntity.readAdditionalSaveData
		// AFTER spell reconstruction, since spellRuntime is null at this point.
	}

	public boolean getFlag(int flag) {
		return (this.entityData.get(DATA_FLAGS_ID) & flag) != 0;
	}

	public void setFlag(int flag, boolean enable) {
		int b0 = this.entityData.get(DATA_FLAGS_ID);
		if (enable) {
			b0 = (byte) (b0 | flag);
		} else {
			b0 = (byte) (b0 & (-1 - flag));
		}
		this.entityData.set(DATA_FLAGS_ID, b0);
	}

	// features

	public boolean invalidTarget(LivingEntity e) {
		return !e.isAlive() || !e.isAddedToWorld() || e.level() != level() || e == this || !EntityStorageHelper.isPresent(e);
	}

	public boolean shouldIgnore(LivingEntity e) {
		if (e.hasEffect(YHEffects.BEATEN.get()))
			return true;
		if (e.getType().is(YHTagGen.YOUKAI_IGNORE))
			return true;
		if (invalidTarget(e))
			return true;
		var event = new YoukaiFightEvent(this, e);
		return MinecraftForge.EVENT_BUS.post(event);
	}

	@Override
	public boolean isInvulnerableTo(DamageSource pSource) {
		if (!pSource.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && spellRuntime != null
				&& spellRuntime.isCasterInvulnerable(level().getGameTime())) {
			return true;
		}
		if (hasEffect(YHEffects.BEATEN.get())) {
			return true;
		}
		if (pSource.getEntity() instanceof LivingEntity le && shouldIgnore(le)) {
			return true;
		}
		return pSource.is(DamageTypeTags.IS_FALL);
	}

	@Override
	protected boolean canRide(Entity pVehicle) {
		return false;
	}

	@Override
	protected boolean shouldDespawnInPeaceful() {
		return false;
	}

	@Override
	public float getDamage(YHDanmaku.IDanmakuType type) {
		return (float) getAttributeValue(Attributes.ATTACK_DAMAGE);
	}

	public double getStopRange() {
		return 64;
	}

	@Nullable
	@Override
	public LivingEntity targetEntity() {
		return getTarget();
	}

	@Override
	public LivingEntity shooter() {
		return this;
	}

	public void shoot(float dmg, int life, Vec3 vec, DyeColor color) {
		ItemDanmakuEntity danmaku = new ItemDanmakuEntity(YHEntities.ITEM_DANMAKU.get(), this, level());
		danmaku.setItem(YHDanmaku.Bullet.CIRCLE.get(color).asStack());
		danmaku.setup(dmg, life, true, true, vec);
		if (getDanmakuDeathMode() == DanmakuDeathMode.DRAIN) danmaku.retainOwnerAfterRemoval();
		level().addFreshEntity(danmaku);
		if (!level().isClientSide() && !danmaku.isRemoved()) worldDanmaku.add(danmaku);
	}

	public void onDanmakuHit(LivingEntity e, IYHDanmaku danmaku) {
		if (EffectEventHandlers.canDanmakuCombat(e)) return;
		if (targets.contains(e)) {
			double heal = YHModConfig.COMMON.danmakuHealOnHitTarget.get();
			heal(getMaxHealth() * (float) heal);
		}
	}

	public void onDanmakuImmune(LivingEntity e, IYHDanmaku danmaku, DamageSource source) {

	}

	public float percentageDamage(LivingEntity le) {
		if (le instanceof Player)
			return YHModConfig.COMMON.danmakuPlayerPHPDamage.get().floatValue();
		else return YHModConfig.COMMON.danmakuMinPHPDamage.get().floatValue();
	}

	// flying

	public final void setFlying() {
		setNoGravity(true);
		if (moveControl == flyCtrl) return;
		getNavigation().stop();
		moveControl = flyCtrl;
		navigation = fltNav;
	}

	public final void setWalking() {
		setNoGravity(false);
		if (moveControl == walkCtrl) return;
		getNavigation().stop();
		setYya(0);
		setXxa(0);
		setZza(0);
		moveControl = walkCtrl;
		navigation = walkNav;
	}

	public final boolean isFlying() {
		return moveControl == flyCtrl;
	}

	// combat

	@Nullable
	public YoukaiFlightGoal flightGoal() { return null; }

	@Nullable
	public dev.xkmc.youkaishomecoming.content.entity.flight.ActorChunkLease actorChunkLeases() { return null; }

	@Nullable
	public YoukaiFlyCompanionGoal<?> companionFlightGoal() { return null; }

	/** Ownership includes a suspended flight Goal, so other movement writers cannot fill the gap. */
	public boolean isFlightControlled() {
		return flightGoal() != null && flightGoal().ownsMovement()
				|| companionFlightGoal() != null && companionFlightGoal().ownsMovement();
	}

	@Override
	public boolean shouldDiscardFriction() {
		// Flight commands already integrate acceleration. Applying vanilla drag afterwards
		// imposes a hidden terminal speed (0.05 / 0.09), regardless of the configured cap.
		return flightGoal() != null && flightGoal().ownsMovement() && !isSpellMovementControlled()
				|| super.shouldDiscardFriction();
	}

	public boolean hasAvailableCompanionFlight() {
		return companionFlightGoal() != null && companionFlightGoal().available();
	}

	public void stopFlightGoal() { stopMovementGoal(flightGoal()); }

	public void stopCompanionFlightGoal() { stopMovementGoal(companionFlightGoal()); }

	private void stopMovementGoal(@Nullable net.minecraft.world.entity.ai.goal.Goal goal) {
		if (goal == null) return;
		for (var wrapped : goalSelector.getAvailableGoals()) {
			if (wrapped.getGoal() == goal && wrapped.isRunning()) {
				wrapped.stop();
				return;
			}
		}
		goal.stop();
	}

	private boolean spellMovementClaimed;
	private long spellMovementTick;

	@Override
	public void claimSpellMovement() {
		spellMovementClaimed = true;
		spellMovementTick = level().getGameTime();
	}

	public boolean isSpellMovementControlled() {
		return spellMovementClaimed && spellMovementTick == level().getGameTime();
	}

	@Nullable
	public YoukaiSleepGoal.BedAssignment getAssignedBed() {
		return assignedBed;
	}

	public void setAssignedBed(@Nullable YoukaiSleepGoal.BedAssignment assignment) {
		if (Objects.equals(assignedBed, assignment)) return;
		if (isSleeping()) stopSleeping();
		assignedBed = assignment;
	}

	public boolean isScriptedSleeping() {
		return isSleeping() && Float.isFinite(scriptedSleepYaw);
	}

	public float scriptedSleepYaw() {
		return isScriptedSleeping() ? scriptedSleepYaw : Float.NaN;
	}

	public boolean startScriptedSleep() {
		if (!canStartScriptedSleep()) return false;
		stopFlightGoal();
		stopCompanionFlightGoal();
		return sleepGoal != null && sleepGoal.startScriptedSleep();
	}

	public boolean canStartScriptedSleep() {
		return isAlive() && !isNoAi() && !isBeaten() && !isPassenger() && !isVehicle()
				&& !isInWaterOrBubble() && !isInLava() && !isOnFire() && !isSpellMovementControlled()
				&& super.getTarget() == null && getTarget() == null;
	}

	public boolean startScriptedSleepAt(Vec3 feet, float yaw) {
		if (level().isClientSide() || !canStartScriptedSleep() || isSleeping() || !Float.isFinite(yaw)) return false;
		if (!level().noCollision(this, sleepingBounds(feet, yaw))) return false;
		getNavigation().stop();
		setWalking();
		setDeltaMovement(Vec3.ZERO);
		setSprinting(false);
		setJumping(false);
		resetFlightDodge();
		setPos(feet.x, feet.y, feet.z);
		scriptedSleepYaw = yaw;
		startSleeping(BlockPos.containing(feet));
		setYRot(yaw);
		setYHeadRot(yaw);
		setYBodyRot(yaw);
		return true;
	}

	public boolean canRest() {
		return isAlive() && !isNoAi() && !isBeaten() && !isPassenger() && !isVehicle()
				&& !isInWaterOrBubble() && !isInLava() && !isOnFire() && !isSpellMovementControlled()
				&& super.getTarget() == null && getTarget() == null
				&& (flightGoal() == null || !flightGoal().hasRoute()) && !hasAvailableCompanionFlight();
	}

	@Override
	public void stopSleeping() {
		boolean sleeping = isSleeping();
		scriptedSleepYaw = Float.NaN;
		Vec3 exit = furnitureSleepExit;
		furnitureSleepExit = null;
		if (exit != null && !level().isClientSide() && getSleepingPos()
				.filter(pos -> !FurnitureSleepCompat.isFurniture(level(), pos)).isPresent()) {
			// The anchor may now belong to a different bed. Keep its occupancy untouched.
			clearSleepingPos();
		}
		super.stopSleeping();
		if (sleeping && !level().isClientSide()) {
			if (exit != null && !moveToFurnitureSleepExit(exit)) {
				for (BlockPos cell : BlockPos.spiralAround(BlockPos.containing(exit), 1, Direction.EAST, Direction.SOUTH)) {
					if (!YoukaiSleepGoal.isStandable(level(), cell)) continue;
					if (moveToFurnitureSleepExit(Vec3.atBottomCenterOf(cell))) break;
				}
			}
			sleepGoal.onWake();
		}
	}

	private boolean moveToFurnitureSleepExit(Vec3 feet) {
		if (!FurnitureSleepCompat.isLoaded(level(), BlockPos.containing(feet))
				|| !level().noCollision(this, getDimensions(Pose.STANDING).makeBoundingBox(feet))) return false;
		setPos(feet.x, feet.y, feet.z);
		return true;
	}

	@Override
	public void startSleeping(BlockPos bed) {
		super.startSleeping(bed);
		setBoundingBox(makeBoundingBox());
	}

	public void startFurnitureSleep(BlockPos base, Vec3 position, float yaw) {
		furnitureSleepExit = position();
		startSleeping(base);
		setYRot(yaw);
		setPos(position.x, position.y, position.z);
	}

	@Override
	protected AABB makeBoundingBox() {
		if (getPose() == Pose.SLEEPING && isSleeping()) {
			float scriptedYaw = scriptedSleepYaw();
			if (Float.isFinite(scriptedYaw)) return sleepingBounds(position(), scriptedYaw);
			float yaw = FurnitureSleepCompat.sleepingYaw(this);
			if (Float.isFinite(yaw)) return sleepingBounds(position(), yaw);
			Direction bedDirection = getBedOrientation();
			if (bedDirection != null && bedDirection.getAxis().isHorizontal()) {
				return sleepingBounds(position(), bedDirection);
			}
		}
		return super.makeBoundingBox();
	}

	public AABB sleepingBounds(Vec3 anchor, Direction bedDirection) {
		return sleepingBounds(anchor, -bedDirection.getStepX(), -bedDirection.getStepZ());
	}

	public AABB sleepingBounds(Vec3 anchor, float furnitureYaw) {
		float angle = furnitureYaw * Mth.DEG_TO_RAD;
		return sleepingBounds(anchor, Mth.cos(angle), -Mth.sin(angle));
	}

	private AABB sleepingBounds(Vec3 anchor, double feetX, double feetZ) {
		var standing = getDimensions(Pose.STANDING);
		double halfLength = standing.height / 2.0;
		double halfWidth = standing.width / 2.0;
		// The sleep anchor is near the head. Vanilla and furniture both shift the model origin toward the feet.
		double centerOffset = getEyeHeight(Pose.STANDING) - 0.1 - halfLength;
		double centerX = anchor.x + feetX * centerOffset;
		double centerZ = anchor.z + feetZ * centerOffset;
		double halfX = Math.abs(feetX) * halfLength + Math.abs(feetZ) * halfWidth;
		double halfZ = Math.abs(feetZ) * halfLength + Math.abs(feetX) * halfWidth;
		return new AABB(centerX - halfX, anchor.y, centerZ - halfZ,
				centerX + halfX, anchor.y + standing.width, centerZ + halfZ);
	}

	@Override
	public void travel(Vec3 movement) {
		if (isSleeping()) {
			setDeltaMovement(Vec3.ZERO);
			return;
		}
		super.travel(movement);
	}

	@Override
	public boolean isPushable() {
		return !isSleeping() && super.isPushable();
	}

	/** Flight consumes dodge advice; it remains the sole velocity writer. */
	public Vec3 suggestFlightDodge(Vec3 preferred) { return dodgePilot.suggest(this, preferred); }

	public dev.xkmc.youkaishomecoming.content.spell.pilot.debug.PilotDebugView flightDodgeDebug(boolean enabled) {
		return dodgePilot.debug(enabled);
	}

	public void resetFlightDodge() { dodgePilot.reset(); }

	public void aiStep() {
		if (isBeaten()) {
			clearVanillaDefeatState();
		}
		if (!level().isClientSide()) {
			worldDanmaku.removeIf(projectile -> projectile.isRemoved() || !projectile.isValid());
			if (recoverFromBeaten && !hasEffect(YHEffects.BEATEN.get())) {
				recoverFromBeaten = false;
				setCombatProgress(combatProgress.maxProgress);
				validateData();
			}
			boolean beaten = hasEffect(YHEffects.BEATEN.get());
			if (!beaten && !isFlightControlled() && !this.onGround() && this.getDeltaMovement().y < 0.0D) {
				double fall = getTarget() != null ? 0.6 : 0.8;
				this.setDeltaMovement(this.getDeltaMovement().multiply(1.0D, fall, 1.0D));
			}
			if (!beaten && isAlive() && deathTime == 0 && !dead) {
				deathSpellCleanupDone = false;
				targets.tick(super.getTarget());
				if (spellRuntime != null) {
					// New runtime takes priority over legacy
					if (!isSleeping() && shouldTickSpell()) {
						spellRuntime.tick(this);
						applySpellMovement();
						tickDanmaku();
						if (spellRuntime.isFinished()) {
							clearTemporarySpellCircle();
						}
					} else {
						clearTemporarySpellCircle();
						spellRuntime.reset();
						eraseAllDanmaku(null);
						danmakuHolder.clearSentQueue();
					}
				} else if (spellCard != null) {
					if (!isSleeping() && shouldTickSpell()) {
						spellCard.tick(this);
						tickDanmaku();
					} else {
						spellCard.reset();
						eraseAllDanmaku(null);
						danmakuHolder.clearSentQueue();
					}
				}
			} else if (!beaten) {
				stopSpellsAndClearDanmaku();
			}
		}
		super.aiStep();
		if (!level().isClientSide()) {
			if ((tickCount & 15) == 0) {
				syncSpellState();
			}
			if (!isSleeping() && !hasEffect(YHEffects.BEATEN.get()) && !isFlightControlled() && !isSpellMovementControlled()
					&& !(this instanceof GeneralYoukaiEntity g && g.isStaticCombatAi())) {
				dodgePilot.tick(this);
			}
		}
	}

	/**
	 * Controls spell execution independently from spell-circle rendering.
	 * Subclasses with casting restrictions should override this predicate.
	 */
	public boolean shouldTickSpell() {
		return getTarget() != null && shouldShowSpellCircle();
	}

	public void trySummonReinforcementOnDeath(LivingEntity le) {
		TouhouConditionalSpawns.triggetYukari(le, position());
	}

	@Override
	protected void actuallyHurt(DamageSource source, float amount) {
		if (spellRuntime != null && shouldTriggerSpellDamage(source, amount)) {
			spellRuntime.hurt(this, source, amount);
		}
		if (spellCard != null) spellCard.hurt(this, source, amount);
		actuallyHurtImpl(source, amount);
	}

	/**
	 * Allows entity state machines to suppress a data-driven on_damage callback
	 * for an otherwise valid hurt event. The default is the real-game behavior:
	 * every accepted hurt event reaches the spell runtime.
	 */
	protected boolean shouldTriggerSpellDamage(DamageSource source, float amount) {
		return true;
	}

	protected final void actuallyHurtImpl(DamageSource source, float amount) {
		if (!isInvulnerableTo(source)) {
			amount = ForgeHooks.onLivingHurt(this, source, amount);
			if (amount <= 0) return;
			amount = getDamageAfterArmorAbsorb(source, amount);
			amount = getDamageAfterMagicAbsorb(source, amount);
			amount = ForgeHooks.onLivingDamage(this, source, amount);
			hurtFinal(source, amount);

		}
	}

	protected void hurtFinal(DamageSource source, float amount) {
		if (!Float.isFinite(amount)) return;
		float abs = getAbsorptionAmount();
		if (!Float.isFinite(abs)) return;
		float actual = Math.max(amount - Math.max(0, abs), 0);
		float absorb = amount - actual;
		setAbsorptionAmount(Math.max(0, getAbsorptionAmount() - absorb));
		if (absorb > 0.0F && absorb < 3.4028235E37F) {
			Entity entity = source.getEntity();
			if (entity instanceof ServerPlayer serverplayer) {
				serverplayer.awardStat(Stats.DAMAGE_DEALT_ABSORBED, Math.round(absorb * 10.0F));
			}
		}
		if (actual != 0.0F) {
			getCombatTracker().recordDamage(source, actual);
			hurtFinalImpl(source, actual);
			setAbsorptionAmount(Math.max(0, getAbsorptionAmount() - actual));
			gameEvent(GameEvent.ENTITY_DAMAGE);
		}
	}

	protected void hurtFinalImpl(DamageSource source, float amount) {
		if (combatProgress == null) return;
		// Ending a player session can clear the live target list before die().
		if (getCombatProgress() - amount <= 0 && getDanmakuDeathMode() == DanmakuDeathMode.DRAIN) {
			drainingDanmakuTargetIds.clear();
			drainingDanmakuTargetIds.addAll(targets.snapshotIds());
			if (source.getEntity() instanceof LivingEntity attacker) {
				drainingDanmakuTargetIds.add(attacker.getUUID());
			}
		}
		if (!source.is(YHDamageTypes.DANMAKU_TYPE) && source.getEntity() instanceof Player player) {
			GrazeCapability.HOLDER.get(player).stopSession(getUUID());
		}
		float remaining = getCombatProgress() - amount;
		if (remaining > 0) {
			setCombatProgress(remaining);
			return;
		}
		if (spellRuntime != null && spellRuntime.triggerSpellHealthBreak(this, source)) {
			return;
		}
		if (getDanmakuDeathMode() == DanmakuDeathMode.CLEAR) eraseAllDanmaku(null);
		boolean defeated = source.getEntity() instanceof Player player &&
				GrazeHelper.tryDanmakuDefeat(player, this, source);
		// A recoverable STG defeat still clears the screen. If the hit is lethal,
		// stopSpellsAndClearDanmaku() applies the configured death mode instead.
		if (defeated && getDanmakuDeathMode() == DanmakuDeathMode.DRAIN) {
			eraseAllDanmaku(null);
		}
		if (!defeated) {
			setCombatProgress(remaining);
		}
	}

	public void validateData() {
		if (combatProgress == null || getCombatProgress() != combatProgress.progress || getCombatProgress() > 0) {
			clearVanillaDeathState();
		}
	}

	private void clearVanillaDeathState() {
		deathTime = 0;
		dead = false;
	}

	private void clearVanillaDefeatState() {
		clearVanillaDeathState();
		hurtTime = 0;
		hurtDuration = 0;
		lastHurt = 0;
	}

	@Override
	public void setHealth(float amount) {
		if (!Float.isFinite(amount)) return;
		setCombatProgress(amount);
	}

	@Override
	protected boolean isImmobile() {
		if (combatProgress != null && isBeaten()) return true;
		if (combatProgress == null || getCombatProgress() != combatProgress.progress)
			return false;
		return this.getCombatProgress() <= 0.0F;
	}

	@Override
	public boolean isDeadOrDying() {
		if (combatProgress != null && isBeaten()) return false;
		if (combatProgress == null || getCombatProgress() != combatProgress.progress)
			return false;
		return this.getCombatProgress() <= 0.0F;
	}

	public boolean isAlive() {
		if (isRemoved()) return false;
		if (combatProgress != null && isBeaten()) return true;
		if (combatProgress == null || getCombatProgress() != combatProgress.progress)
			return true;
		return this.getCombatProgress() > 0.0F;
	}

	protected float getVanillaProgress() {
		return super.getHealth();
	}

	public void setCombatProgress(float amount) {
		if (!Float.isFinite(amount)) return;
		float progress = combatProgress == null ? amount : combatProgress.clampToMaximum(amount, getMaxHealth());
		super.setHealth(CombatProgress.vanillaHealth(progress, getMaxHealth()));
		if (combatProgress != null) combatProgress.set(this, progress);
	}

	public float getCombatProgress() {
		return combatProgress == null ? super.getHealth() : combatProgress.getProgress();
	}

	@Override
	public float getHealth() {
		return getCombatProgress();
	}

	@Override
	protected void tickDeath() {
		if (combatProgress != null && isBeaten()) {
			clearVanillaDefeatState();
			return;
		}
		if (combatProgress == null || getCombatProgress() != combatProgress.progress)
			return;
		if (getCombatProgress() > 0) return;
		stopSpellsAndClearDanmaku();
		super.tickDeath();
	}

	@Override
	public void die(DamageSource source) {
		if (combatProgress != null && isBeaten()) {
			clearVanillaDefeatState();
			return;
		}
		if (combatProgress == null || getCombatProgress() != combatProgress.progress)
			return;
		if (getCombatProgress() > 0) return;
		stopSpellsAndClearDanmaku();
		super.die(source);
	}

	private void stopSpellsAndClearDanmaku() {
		if (level().isClientSide() || deathSpellCleanupDone) return;
		deathSpellCleanupDone = true;
		clearTemporarySpellCircle();
		if (getDanmakuDeathMode() == DanmakuDeathMode.DRAIN) {
			drainingDanmakuTargetIds.addAll(targets.snapshotIds());
			LivingEntity target = getTarget();
			if (target != null) {
				drainingDanmakuTargetIds.add(target.getUUID());
			}
			drainingDanmakuProxy = EntitySpellProxyEntity.drainRemaining(this, danmakuHolder);
		} else {
			if (spellRuntime != null) spellRuntime.reset();
			if (spellCard != null) spellCard.reset();
			danmakuHolder.cleanup(this);
		}
		for (var projectile : worldDanmaku) {
			if (getDanmakuDeathMode() == DanmakuDeathMode.DRAIN) projectile.retainOwnerAfterRemoval();
			else projectile.markErased(true);
		}
		worldDanmaku.clear();
	}

	@Override
	public void setTarget(@Nullable LivingEntity e) {
		if (e != null && isSleeping()) return;
		setCombatTarget(e);
	}

	private void setCombatTarget(@Nullable LivingEntity e) {
		if (e != null && (!GrazeHelper.canReceiveDanmaku(this) || shouldIgnore(e))) return;
		super.setTarget(e);
		if (e != null && super.getTarget() != null && !level().isClientSide() && isSleeping()) stopSleeping();
	}

	@Nullable
	@Override
	public LivingEntity getTarget() {
		if (targets == null) return null;
		return targets.getTarget();
	}

	public void setTargetAndInitSession(LivingEntity le) {
		if (le instanceof Player player) {
			var cap = GrazeCapability.HOLDER.get(player);
			cap.initSession(this);
			return;
		}
		setCombatTarget(le);
	}

	protected void customServerAiStep() {
		LivingEntity target = this.getTarget();
		if (!isFlightControlled() && !isSpellMovementControlled() && target != null && this.canAttack(target) && moveControl == flyCtrl
				&& !(this instanceof GeneralYoukaiEntity general && general.isStaticCombatAi())) {
			boolean tooHigh = tooHigh();
			int expectedHeight = tooHigh ? 0 : ATTEMPT_ABOVE;
			double low = -0.5;
			double high = tooHigh ? 0 : 0.5;
			double diff = target.getEyeY() + expectedHeight - getEyeY();
			Vec3 vec3 = this.getDeltaMovement();
			double moveY = vec3.y * 0.5 + diff * 0.02;
			if (getEyeY() < target.getEyeY() + expectedHeight + low) {
				setY(Math.max(vec3.y, moveY));
			}
			if (getEyeY() > target.getEyeY() + expectedHeight + high) {
				if (diff < -1) {
					setY(Math.min(vec3.y, moveY));
				} else if (tooHigh) {
					setY(Math.min(vec3.y, -0.01));
				}
			}
		}

		super.customServerAiStep();
	}

	private void setY(double vy) {
		Vec3 vec3 = getDeltaMovement();
		setDeltaMovement(vec3.x, vy, vec3.z);
		if (vy > 0 && onGround()) {
			hasImpulse = true;
		}
	}

	public boolean tooHigh() {
		BlockPos pos = getOnPos();
		for (int i = 0; i < GROUND_HEIGHT; i++) {
			BlockPos off = pos.offset(0, -i, 0);
			if (!level().getBlockState(off).isAir()) return false;
		}
		return true;
	}

	public boolean shouldHurt(LivingEntity le) {
		if (isAlive()) return targets.contains(le);
		return getDanmakuDeathMode() == DanmakuDeathMode.DRAIN
				&& drainingDanmakuTargetIds.contains(le.getUUID());
	}

	@Override
	public LivingEntity self() {
		return super.self();
	}

	@Override
	public DamageSource getDanmakuDamageSource(IYHDanmaku danmaku) {
		if (spellCard != null && spellCard.card != null) return spellCard.card.getDanmakuDamageSource(danmaku);
		return YHDamageTypes.danmaku(danmaku);
	}

	public void resetTarget(Player target) {
		targets.remove(target.getUUID());
		setTarget(null);
		setLastHurtByMob(null);
		setAggressive(false);
		getNavigation().stop();
		// Kill path also stops the session; do not refill HP after lethal damage.
		if (getCombatProgress() > 0) {
			float health = hasEffect(YHEffects.BEATEN.get()) ? getMaxHealth() : combatProgress.maxProgress;
			setCombatProgress(health);
		}
	}

	/** Starts a fresh STG health bar without changing the vanilla aggro that selected this opponent. */
	public void resetCombatProgressForDanmakuSession() {
		if (level().isClientSide() || combatProgress == null || isBeaten()) return;
		setCombatProgress(combatProgress.maxProgress);
		validateData();
	}

	public void queueBeatenRecovery() {
		clearVanillaDefeatState();
		setBeatenPhase(BEATEN_NONE);
		setSwimming(false);
		setWalking();
		setNoAi(false);
		setPose(Pose.STANDING);
		recoverFromBeaten = true;
	}

	public void beginDanmakuDefeat() {
		if (isSleeping()) stopSleeping();
		clearVanillaDefeatState();
		recoverFromBeaten = false;
		setBeatenPhase(BEATEN_DEFEAT);
		setSwimming(false);
		setPose(Pose.STANDING);
		setSprinting(false);
		setAggressive(false);
		setNoAi(true);
		// keep no-gravity off for the whole beaten state: isNoGravity() drives the YSM fly
		// animation (wing flapping) via ctrl.fly, so leaving it on keeps flapping after landing
		setNoGravity(false);
		getNavigation().stop();
		setDeltaMovement(Vec3.ZERO);
	}

	public boolean canEnterBeatenState() {
		return true;
	}

	public void tickBeatenState() {
		if (level().isClientSide()) return;
		clearVanillaDefeatState();
		if (getBeatenPhase() == BEATEN_NONE) {
			beginDanmakuDefeat();
		}
		setNoAi(true);
		setSprinting(false);
		setAggressive(false);
		getNavigation().stop();
		switch (getBeatenPhase()) {
			case BEATEN_DEFEAT -> {
				setSwimming(false);
				setPose(Pose.STANDING);
				setNoGravity(false);
				setDeltaMovement(Vec3.ZERO);
				if (getBeatenPhaseTicks() >= DEFEAT_ANIMATION_TICKS) {
					setWalking();
					setBeatenPhase(BEATEN_FALLING);
				}
			}
			case BEATEN_FALLING -> {
				setSwimming(false);
				setPose(Pose.STANDING);
				setWalking();
				setNoGravity(false);
				boolean landed = getBeatenPhaseTicks() >= FALL_ANIMATION_MIN_TICKS && onGround();
				if (!landed) {
					move(MoverType.SELF, new Vec3(0, -BEATEN_FALL_STEP, 0));
					setDeltaMovement(Vec3.ZERO);
				} else {
					setDeltaMovement(Vec3.ZERO);
					setPose(Pose.STANDING);
					setBeatenPhase(BEATEN_PRONE);
				}
			}
			case BEATEN_PRONE -> {
				setNoGravity(false);
				setSwimming(false);
				// STANDING keeps TLM SwimAnimation (which would counter-rotate the prone pose by -90 deg) inactive;
				// the crawl-sized hitbox is preserved via getDimensions() instead.
				setPose(Pose.STANDING);
				setDeltaMovement(Vec3.ZERO);
			}
		}
	}

	public int getBeatenPhase() {
		return entityData.get(DATA_BEATEN_PHASE);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (level().isClientSide() && accessor.equals(DATA_BEATEN_PHASE)) {
			MinecraftForge.EVENT_BUS.post(new YoukaiBeatenPhaseEvent(this, getBeatenPhase()));
		}
	}

	public int getBeatenPhaseTicks() {
		return Math.max(0, (int) level().getGameTime() - entityData.get(DATA_BEATEN_PHASE_START));
	}

	public boolean isBeaten() {
		return getBeatenPhase() != BEATEN_NONE || hasEffect(YHEffects.BEATEN.get());
	}

	private void setBeatenPhase(int phase) {
		if (entityData.get(DATA_BEATEN_PHASE) == phase) return;
		entityData.set(DATA_BEATEN_PHASE, phase);
		entityData.set(DATA_BEATEN_PHASE_START, (int) level().getGameTime());
	}

	public void dropDanmakuDefeatLoot(Player winner, DamageSource source) {
		if (level().isClientSide()) return;
		setLastHurtByPlayer(winner);
		dropAllDeathLoot(source);
	}

	public void syncSpellState() {
		if (level().isClientSide()) return;
		ResourceLocation spellId = null;
		ResourceLocation phaseId = null;
		int phaseTick = 0;
		int spellMaxHealth = 0;
		int spellElapsedTicks = 0;
		int spellDurationTicks = 0;
		int spellHealthTotal = 0;
		int spellHealthCompleted = 0;
		int spellHealthSegmentCount = 0;
		int[] spellHealthSegments = new int[0];
		boolean inCombat = getTarget() != null;
		if (spellRuntime != null) {
			spellId = spellRuntime.getDefinition().id;
			phaseId = spellRuntime.getCurrentPhaseId();
			phaseTick = spellRuntime.getPhaseTick();
			spellMaxHealth = spellRuntime.getSpellMaxHealth();
			spellElapsedTicks = spellRuntime.getSpellElapsedTicks();
			spellDurationTicks = spellRuntime.getSpellDurationTicks();
			spellHealthTotal = spellRuntime.getSpellHealthTotal();
			spellHealthCompleted = spellRuntime.getSpellHealthCompleted();
			spellHealthSegmentCount = spellRuntime.getSpellHealthSegmentCount();
			spellHealthSegments = spellRuntime.getSpellHealthSegments();
		} else if (spellCard != null && spellCard.spellId != null) {
			spellId = spellCard.spellId;
		}
		YoukaisHomecoming.HANDLER.toTrackingPlayers(
				new SpellStateToClient(getId(), spellId, phaseId, phaseTick, inCombat,
						spellMaxHealth, spellElapsedTicks, spellDurationTicks,
						spellHealthTotal, spellHealthCompleted, spellHealthSegmentCount,
						spellHealthSegments), this);
	}

	@Nullable
	public ResourceLocation activeSpellCardId() {
		if (spellRuntime != null && !spellRuntime.isFinished()
				&& spellRuntime.getDefinition().itemForm.cardType() != SpellCardType.NON_SPELL) {
			return spellRuntime.getDefinition().id;
		}
		return spellCard != null && spellCard.spellId != null && getTarget() != null
				? spellCard.spellId : null;
	}

	public void setSpellRuntime(@Nullable SpellRuntime runtime) {
		if (spellRuntime != null && spellRuntime != runtime) spellRuntime.clearActionTracks();
		this.spellRuntime = runtime;
		if (runtime != null) {
			runtime.setOnPhaseChange(r -> syncSpellState());
		}
		syncSpellState();
	}

	@Nullable
	@Override
	public SpellRuntime getSpellRuntime() {
		return spellRuntime;
	}

	@Override
	public LivingEntity owner() {
		return this;
	}

	@Override
	public void eraseDanmaku(@Nullable Player player) {
		eraseAllDanmaku(player);
	}

	@Override
	public boolean isBossHost() {
		return true;
	}

	public void danmakuHitTarget(IYHDanmaku self, DamageSource source, LivingEntity target) {
		// A command-bound spell may start emitting before the normal AI target list
		// contains the combat player.  Let the player's authoritative STG context
		// admit that first contact, then use the same resource path as ordinary
		// Youkai danmaku.  Non-combat players still require the normal target gate.
		if (!shouldHurt(target)) {
			if (!(target instanceof Player player)
					|| !GrazeCapability.HOLDER.get(player).prepareDanmakuHitContext(this)) return;
		}
		float damage = self.damage(target);
		if (target instanceof Player player) {
			var graze = GrazeCapability.HOLDER.get(player);
			var type = graze.performErase(this, damage);
			if (type.erase()) {
				eraseAllDanmaku(player);
			}
			if (type.skipDamage()) {
				return;
			}
		}
		// Player STG contact establishes its session and initializes combat progress
		// inside performErase().  Checking an empty progress bar first prevented that
		// first authoritative hit from reaching the resource/combat state machine.
		if (combatProgress.progress <= 0 && (isAlive() || getDanmakuDeathMode() != DanmakuDeathMode.DRAIN)) return;
		float hp = target.getHealth();
		boolean immune = !target.hurt(source, damage);
		float ahp = target.getHealth();
		if (ahp >= hp && ahp > 0) immune = true;
		if (isAlive()) onDanmakuHit(target, self);
		if (target instanceof ServerPlayer player
				&& this instanceof BossYoukaiEntity
				&& YHModConfig.COMMON.bossDanmakuDefeatOutsideCombat.get()
				&& !EffectEventHandlers.canDanmakuCombat(player)
				&& !player.hasEffect(YHEffects.BEATEN.get())) {
			int duration = YHModConfig.COMMON.beatenDurationTicks.get();
			if (duration > 0) {
				player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
						YHEffects.BEATEN.get(), duration, 0));
			}
		}
		if (immune && isAlive()) {
			onDanmakuImmune(target, self, source);
		}
	}

	private final VirtualDanmakuHolder danmakuHolder = new VirtualDanmakuHolder();
	public VirtualDanmakuHolder getDanmakuHolder() { return danmakuHolder; }

	@Override
	public int activeDanmakuCount() {
		var proxy = activeDrainingDanmakuProxy();
		return proxy == null ? danmakuHolder.activeProjectileCount() : proxy.activeDanmakuCount();
	}

	@Override
	public void settleSpellHealthTimeout() {
		if (level().isClientSide() || combatProgress == null || getCombatProgress() <= 0) return;
		if (getDanmakuDeathMode() == DanmakuDeathMode.CLEAR) eraseAllDanmaku(null);
		else {
			drainingDanmakuTargetIds.clear();
			drainingDanmakuTargetIds.addAll(targets.snapshotIds());
		}
		boolean defeated = false;
		if (targetEntity() instanceof Player player) {
			defeated = GrazeHelper.tryDanmakuDefeat(player, this,
					player.damageSources().playerAttack(player));
		}
		if (defeated && getDanmakuDeathMode() == DanmakuDeathMode.DRAIN) {
			eraseAllDanmaku(null);
		}
		if (!defeated) {
			setCombatProgress(0);
		}
	}

	public void shoot(Entity danmaku) {
		if (!isAlive()) {
			var proxy = activeDrainingDanmakuProxy();
			if (getDanmakuDeathMode() == DanmakuDeathMode.DRAIN && proxy != null) {
				proxy.shoot(danmaku);
				return;
			}
			if (danmaku instanceof SimplifiedProjectile projectile) projectile.markErased(false);
			else danmaku.discard();
			return;
		}
		if (getDanmakuDeathMode() == DanmakuDeathMode.DRAIN && danmaku instanceof SimplifiedProjectile projectile) {
			projectile.retainOwnerAfterRemoval();
		}
		if (!danmakuHolder.shoot(danmaku)) {
			SpellRuntimeHost.super.shoot(danmaku);
			if (danmaku instanceof SimplifiedProjectile projectile && !projectile.isRemoved()) worldDanmaku.add(projectile);
		}
	}

	private void tickDanmaku() {
		danmakuHolder.tickDanmaku(this, self());
	}

	public void eraseAllDanmaku(@Nullable Player player) {
		eraseAllDanmakuAndCount(player);
	}

	public int eraseAllDanmakuAndCount(@Nullable Player player) {
		var proxy = activeDrainingDanmakuProxy();
		if (proxy != null) return proxy.eraseAllDanmakuAndCount(player);
		return danmakuHolder.eraseAllDanmakuAndCount(this, player);
	}

	public int eraseDanmakuInRadius(Vec3 center, double radius, @Nullable Player player) {
		var proxy = activeDrainingDanmakuProxy();
		if (proxy != null) return proxy.eraseDanmakuInRadius(center, radius, player);
		return danmakuHolder.eraseDanmakuInRadius(this, center, radius, player);
	}

	public void countDanmakuInFrustum(dev.xkmc.youkaishomecoming.compat.exposure.DanmakuFrustum frustum, int limit, dev.xkmc.youkaishomecoming.compat.exposure.EraseResult result) {
		var proxy = activeDrainingDanmakuProxy();
		if (proxy != null) {
			proxy.countDanmakuInFrustum(frustum, limit, result);
			return;
		}
		danmakuHolder.countDanmakuInFrustum(this, frustum, limit, result, getSpellDefinitionId());
	}

	public void eraseDanmakuInFrustum(dev.xkmc.youkaishomecoming.compat.exposure.DanmakuFrustum frustum, @Nullable Player player, int limit) {
		var proxy = activeDrainingDanmakuProxy();
		if (proxy != null) {
			proxy.eraseDanmakuInFrustum(frustum, player, limit);
			return;
		}
		danmakuHolder.eraseDanmakuInFrustum(this, frustum, player, limit);
	}

	@Nullable
	private EntitySpellProxyEntity activeDrainingDanmakuProxy() {
		return drainingDanmakuProxy != null && !drainingDanmakuProxy.isRemoved() ? drainingDanmakuProxy : null;
	}

	@Override
	public void remove(RemovalReason reason) {
		if (!level().isClientSide() && isSleeping()
				&& (reason.shouldDestroy() || reason == RemovalReason.CHANGED_DIMENSION)) stopSleeping();
		if (flightGoal() != null) flightGoal().removed();
		if (actorChunkLeases() != null) actorChunkLeases().close();
		if (companionFlightGoal() != null) stopCompanionFlightGoal();
		clearTemporarySpellCircle();
		if (reason == RemovalReason.KILLED) {
			stopSpellsAndClearDanmaku();
		}
		if (!danmakuHolder.isEmpty()) {
			danmakuHolder.cleanup(this);
		}
		super.remove(reason);
	}

	private final UserCacheHolder cache = new UserCacheHolder();

	@Override
	public UserCacheHolder entityCache() {
		return cache;
	}

	public String getModelId() {
		return entityData.get(SPELL_MODEL);
	}

	public void syncModel() {
		String model = null;
		if (spellCard != null) model = spellCard.getModelId();
		if (model == null) model = "";
		entityData.set(SPELL_MODEL, model);
	}

	@Override
	public boolean doHurtTarget(Entity target) {
		boolean hit = super.doHurtTarget(target);
		if (hit) YsmPresentationRuntime.meleeHit(this);
		return hit;
	}

	@Override
	public long getYsmPresentationTime() {
		return level().getGameTime();
	}

	@Override
	public YsmPresentationSignals getYsmSignals() {
		return ysmSignalsCache.read(entityData.get(YSM_SIGNALS));
	}

	@Override
	public void setYsmSignals(YsmPresentationSignals signals) {
		entityData.set(YSM_SIGNALS, signals.toTag());
	}

	public void setYsmRenderOverride(String modelId, String textureName, String animationHint, int duration, String clearTarget) {
		String model = YsmRenderOverrideTarget.normalizeYsmOverride(modelId);
		String texture = YsmRenderOverrideTarget.normalizeYsmOverride(textureName);
		String animation = YsmRenderOverrideTarget.normalizeYsmOverride(animationHint);
		if (!model.isBlank()) {
			entityData.set(YSM_MODEL_OVERRIDE, model);
		}
		if (!texture.isBlank()) {
			entityData.set(YSM_TEXTURE_OVERRIDE, texture);
		}
		if (!animation.isBlank()) {
			entityData.set(YSM_ANIMATION_OVERRIDE, animation);
		}
		updateYsmFieldExpirations(changedMask(model, texture, animation),
				clearMask(clearTarget, changedMask(model, texture, animation)), duration);
	}

	public void clearYsmRenderOverride() {
		clearYsmRenderOverride("all");
	}

	public void clearYsmRenderOverride(String target) {
		clearYsmRenderOverride(clearMask(target, YSM_CLEAR_ALL));
	}

	private void clearYsmRenderOverride(int mask) {
		if ((mask & YSM_CLEAR_MODEL) != 0) {
			entityData.set(YSM_MODEL_OVERRIDE, "");
			entityData.set(YSM_MODEL_OVERRIDE_UNTIL, 0);
		}
		if ((mask & YSM_CLEAR_TEXTURE) != 0) {
			entityData.set(YSM_TEXTURE_OVERRIDE, "");
			entityData.set(YSM_TEXTURE_OVERRIDE_UNTIL, 0);
		}
		if ((mask & YSM_CLEAR_ANIMATION) != 0) {
			entityData.set(YSM_ANIMATION_OVERRIDE, "");
			entityData.set(YSM_ANIMATION_OVERRIDE_UNTIL, 0);
		}
		if (!hasYsmRenderOverride()) {
			entityData.set(YSM_OVERRIDE_UNTIL, 0);
		} else {
			entityData.set(YSM_OVERRIDE_UNTIL, getMaxYsmOverrideUntil());
		}
	}

	public boolean hasYsmRenderOverride() {
		return hasActiveYsmField(YSM_MODEL_OVERRIDE, YSM_MODEL_OVERRIDE_UNTIL) ||
				hasActiveYsmField(YSM_TEXTURE_OVERRIDE, YSM_TEXTURE_OVERRIDE_UNTIL) ||
				hasActiveYsmField(YSM_ANIMATION_OVERRIDE, YSM_ANIMATION_OVERRIDE_UNTIL);
	}

	public String getYsmModelOverride() {
		return hasActiveYsmField(YSM_MODEL_OVERRIDE, YSM_MODEL_OVERRIDE_UNTIL) ? entityData.get(YSM_MODEL_OVERRIDE) : "";
	}

	public String getYsmTextureOverride() {
		return hasActiveYsmField(YSM_TEXTURE_OVERRIDE, YSM_TEXTURE_OVERRIDE_UNTIL) ? entityData.get(YSM_TEXTURE_OVERRIDE) : "";
	}

	public String getYsmAnimationOverride() {
		return hasActiveYsmField(YSM_ANIMATION_OVERRIDE, YSM_ANIMATION_OVERRIDE_UNTIL) ? entityData.get(YSM_ANIMATION_OVERRIDE) : "";
	}

	public int getYsmOverrideTicksRemaining() {
		int remaining = 0;
		remaining = mergeYsmRemaining(remaining, entityData.get(YSM_MODEL_OVERRIDE_UNTIL));
		remaining = mergeYsmRemaining(remaining, entityData.get(YSM_TEXTURE_OVERRIDE_UNTIL));
		remaining = mergeYsmRemaining(remaining, entityData.get(YSM_ANIMATION_OVERRIDE_UNTIL));
		return remaining;
	}

	public String describeYsmRenderOverride() {
		if (!hasYsmRenderOverride()) {
			return "none";
		}
		return "model=" + displayYsmOverride(YSM_MODEL_OVERRIDE, YSM_MODEL_OVERRIDE_UNTIL) +
				", texture=" + displayYsmOverride(YSM_TEXTURE_OVERRIDE, YSM_TEXTURE_OVERRIDE_UNTIL) +
				", animation=" + displayYsmOverride(YSM_ANIMATION_OVERRIDE, YSM_ANIMATION_OVERRIDE_UNTIL);
	}

	private boolean hasActiveYsmField(EntityDataAccessor<String> field, EntityDataAccessor<Integer> untilField) {
		return !entityData.get(field).isBlank() && !isYsmFieldExpired(untilField);
	}

	private boolean isYsmFieldExpired(EntityDataAccessor<Integer> untilField) {
		if (level().isClientSide()) {
			return false;
		}
		int until = entityData.get(untilField);
		return until > 0 && tickCount >= until;
	}

	private static String normalizeYsmOverride(String value) {
		return YsmRenderOverrideTarget.normalizeYsmOverride(value);
	}

	private static String displayYsmOverride(String value) {
		return value.isBlank() ? "(keep)" : value;
	}

	private String displayYsmOverride(EntityDataAccessor<String> field, EntityDataAccessor<Integer> untilField) {
		String value = entityData.get(field);
		if (value.isBlank()) {
			return "(keep)";
		}
		int until = entityData.get(untilField);
		if (level().isClientSide()) {
			return until > 0 ? value + " (timed)" : value;
		}
		return until > 0 && tickCount < until ? value + " (" + (until - tickCount) + "t)" : value;
	}

	private int mergeYsmRemaining(int current, int until) {
		if (level().isClientSide()) {
			return current;
		}
		if (until <= tickCount) {
			return current;
		}
		int remaining = until - tickCount;
		return current <= 0 ? remaining : Math.min(current, remaining);
	}

	private static int changedMask(String model, String texture, String animation) {
		return YsmRenderOverrideTarget.changedMask(model, texture, animation);
	}

	private static int clearMask(String target, int changedMask) {
		return YsmRenderOverrideTarget.clearMask(target, changedMask);
	}

	private void updateYsmFieldExpirations(int changedMask, int expireMask, int duration) {
		int until = duration > 0 ? tickCount + duration : 0;
		updateYsmFieldExpiration(YSM_CLEAR_MODEL, changedMask, expireMask, until, YSM_MODEL_OVERRIDE_UNTIL);
		updateYsmFieldExpiration(YSM_CLEAR_TEXTURE, changedMask, expireMask, until, YSM_TEXTURE_OVERRIDE_UNTIL);
		updateYsmFieldExpiration(YSM_CLEAR_ANIMATION, changedMask, expireMask, until, YSM_ANIMATION_OVERRIDE_UNTIL);
		entityData.set(YSM_OVERRIDE_UNTIL, getMaxYsmOverrideUntil());
	}

	private void updateYsmFieldExpiration(int bit, int changedMask, int expireMask, int until, EntityDataAccessor<Integer> untilField) {
		if ((changedMask & bit) != 0 || (expireMask & bit) != 0) {
			entityData.set(untilField, (expireMask & bit) != 0 ? until : 0);
		}
	}

	private int getMaxYsmOverrideUntil() {
		return Math.max(entityData.get(YSM_MODEL_OVERRIDE_UNTIL),
				Math.max(entityData.get(YSM_TEXTURE_OVERRIDE_UNTIL), entityData.get(YSM_ANIMATION_OVERRIDE_UNTIL)));
	}

	@Override
	public void tick() {
		var tracedGoal = level().isClientSide() ? null : flightGoal();
		Vec3 traceStart = tracedGoal != null && tracedGoal.isTracing() ? position() : null;
		if (!level().isClientSide()) {
			if (isSleeping() && !sleepGoal.canStayAsleep()) stopSleeping();
			if (flightGoal() != null) flightGoal().checkLifecycle();
			if (companionFlightGoal() != null) companionFlightGoal().checkLifecycle();
			if (flightGoal() != null) flightGoal().refreshChunkLease();
			if (actorChunkLeases() != null) actorChunkLeases().tick();
		}
		super.tick();
		if (traceStart != null) tracedGoal.traceTick(traceStart);
		if (!level().isClientSide()) {
			sleepGoal.keepFurnitureFacing();
			YsmPresentationRuntime.tick(this);
			int expiredMask = 0;
			if (isYsmFieldExpired(YSM_MODEL_OVERRIDE_UNTIL)) {
				expiredMask |= YSM_CLEAR_MODEL;
			}
			if (isYsmFieldExpired(YSM_TEXTURE_OVERRIDE_UNTIL)) {
				expiredMask |= YSM_CLEAR_TEXTURE;
			}
			if (isYsmFieldExpired(YSM_ANIMATION_OVERRIDE_UNTIL)) {
				expiredMask |= YSM_CLEAR_ANIMATION;
			}
			if (expiredMask != 0) {
				clearYsmRenderOverride(expiredMask);
			}
		}
		// The client's interpolated yaw can change after its position update.
		if (isSleeping()) setBoundingBox(makeBoundingBox());
	}

}
