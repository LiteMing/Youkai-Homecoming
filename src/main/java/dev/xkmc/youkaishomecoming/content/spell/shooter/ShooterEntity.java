package dev.xkmc.youkaishomecoming.content.spell.shooter;

import dev.xkmc.fastprojectileapi.entity.ProjectileMovement;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.fastprojectileapi.spellcircle.SpellCircleHolder;
import dev.xkmc.fastprojectileapi.render.virtual.DanmakuManager;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.l2serial.serialization.codec.PacketCodec;
import dev.xkmc.l2serial.serialization.codec.TagCodec;
import dev.xkmc.l2serial.util.Wrappers;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlService;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuProxyEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathMode;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathModeHolder;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemLaserEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.TextDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.spell.action.DataDrivenShooterSpell;
import dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor;
import dev.xkmc.youkaishomecoming.content.spell.definition.YsmProjectileConfig;
import dev.xkmc.youkaishomecoming.content.spell.mover.DanmakuMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.MoverInfo;
import dev.xkmc.youkaishomecoming.content.spell.mover.MoverOwner;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntimeHost;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.LivingCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.SpellCard;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmRenderOverrideTarget;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmPresentationSignals;
import dev.xkmc.youkaishomecoming.init.data.YHDamageTypes;
import dev.xkmc.youkaishomecoming.content.entity.boss.BossDanmakuBucket;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Objects;

@SerialClass
public class ShooterEntity extends ProjectileHealthEntity implements SpellRuntimeHost, SpellCircleHolder, MoverOwner, YsmRenderOverrideTarget, DanmakuDeathModeHolder {

	private static final EntityDataAccessor<net.minecraft.core.Rotations> FACING_ROTATION = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.ROTATIONS);
	private static final EntityDataAccessor<CompoundTag> CIRCLE_OVERRIDE = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.COMPOUND_TAG);
	private static final EntityDataAccessor<Integer> FACING_MODE = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> BOX_WIDTH = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> BOX_HEIGHT = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.FLOAT);
	private ShooterFacing facing = ShooterFacing.DEFAULT;
	@Nullable
	@SerialClass.SerialField
	private java.util.UUID facingCasterId;
	@Nullable
	private Entity facingCaster;

	private static final EntityDataAccessor<String> YSM_MODEL_OVERRIDE = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<String> YSM_TEXTURE_OVERRIDE = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<String> YSM_ANIMATION_OVERRIDE = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<Integer> YSM_MODEL_OVERRIDE_UNTIL = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> YSM_TEXTURE_OVERRIDE_UNTIL = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> YSM_ANIMATION_OVERRIDE_UNTIL = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<CompoundTag> YSM_SIGNALS = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.COMPOUND_TAG);
	private static final EntityDataAccessor<CompoundTag> YSM_PROJECTILE = SynchedEntityData.defineId(ShooterEntity.class, EntityDataSerializers.COMPOUND_TAG);
	private final YsmPresentationSignals.Cache ysmSignalsCache = new YsmPresentationSignals.Cache();

	@SerialClass.SerialField
	private ShooterData data = ShooterData.EMPTY;
	@SerialClass.SerialField
	private DanmakuDeathMode danmakuDeathMode = DanmakuDeathMode.DRAIN;
	private final ArrayList<SimplifiedProjectile> emittedDanmaku = new ArrayList<>();
	private boolean deathDanmakuCleanupDone;
	private final float[] inheritedBulletDamage = new float[YHDanmaku.Bullet.values().length];
	private final float[] inheritedLaserDamage = new float[YHDanmaku.Laser.values().length];
	private boolean hasInheritedDamage;
	/** Runtime-only link to the non-spell's shared spawn budget and virtual output. */
	@Nullable
	private DanmakuProxyEntity nonSpellHost;

	@Nullable
	@SerialClass.SerialField
	public DanmakuMover mover = null;

	@Nullable
	private LivingEntity target;

	@Nullable
	@SerialClass.SerialField
	private SpellCard spellCard;

	private int spellPhaseMaxHealth;
	private float spellPhaseHealth;
	private boolean bossDefense;
	private int bossHurtCd = 1000;
	private final BossDanmakuBucket danmakuBucket = new BossDanmakuBucket();
	@Nullable
	private ServerBossEvent bossEvent;
	@Nullable
	private Component bossBarTitle;

	public ShooterEntity(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	public void setBossDefense(boolean value) {
		this.bossDefense = value;
	}

	public boolean hasBossDefense() {
		return this.bossDefense;
	}

	private int bossDamageCooldown(DamageSource source) {
		if (BossDanmakuBucket.appliesTo(source)) {
			return BossDanmakuBucket.minIntervalTicks();
		}
		if (!YHModConfig.COMMON.reimuExtraDamageCoolDown.get())
			return 10;
		if (source.getEntity() instanceof Player pl && pl.getAbilities().instabuild)
			return 10;
		if (source.is(YHDamageTypes.DANMAKU))
			return 20;
		if (source.is(DamageTypeTags.BYPASSES_COOLDOWN))
			return 30;
		return 50;
	}

	private static boolean bypassesBossDefense(DamageSource source) {
		return source.is(DamageTypes.GENERIC_KILL) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
	}

	private float clampBossDamage(DamageSource source, float amount) {
		if (!bossDefense || bypassesBossDefense(source)) return amount;
		if (BossDanmakuBucket.appliesTo(source)) {
			float maximum = spellPhaseMaxHealth > 0 ? spellPhaseMaxHealth : getMaxHealth();
			return danmakuBucket.settle(level().getGameTime(), maximum, 20, source, amount);
		}
		float maximum = spellPhaseMaxHealth > 0 ? spellPhaseMaxHealth : getMaxHealth();
		float capped = Math.min(maximum / 20f, amount);
		if (YHModConfig.COMMON.reimuDamageReduction.get() && !source.is(YHDamageTypes.DANMAKU_TYPE)) {
			capped /= 5f;
		}
		return capped;
	}

	public void configureHitbox(float width, float height) {
		if (width <= 0 || height <= 0) {
			entityData.set(BOX_WIDTH, 0f);
			entityData.set(BOX_HEIGHT, 0f);
		} else {
			entityData.set(BOX_WIDTH, Mth.clamp(width, 0.2f, 4.0f));
			entityData.set(BOX_HEIGHT, Mth.clamp(height, 0.2f, 4.0f));
		}
		refreshDimensions();
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (BOX_WIDTH.equals(key) || BOX_HEIGHT.equals(key)) {
			refreshDimensions();
		}
	}

	@Override
	public EntityDimensions getDimensions(Pose pose) {
		float w = entityData.get(BOX_WIDTH);
		float h = entityData.get(BOX_HEIGHT);
		if (w > 0 && h > 0) {
			return EntityDimensions.scalable(w, h);
		}
		return super.getDimensions(pose);
	}

	public void enableBossBar(Component title, BossEvent.BossBarColor color) {
		this.bossBarTitle = title;
		if (this.bossEvent == null) {
			this.bossEvent = new ServerBossEvent(title, color, BossEvent.BossBarOverlay.PROGRESS);
		} else {
			this.bossEvent.setName(title);
			this.bossEvent.setColor(color);
		}
		this.bossEvent.setVisible(true);
		if (level() instanceof ServerLevel sl) {
			for (ServerPlayer player : sl.players()) {
				if (player.distanceToSqr(this) <= 128.0 * 128.0) {
					this.bossEvent.addPlayer(player);
				}
			}
		}
		updateBossBar();
	}

	public void applySpellPhaseHealth(int maxHealth) {
		this.spellPhaseMaxHealth = Math.max(1, maxHealth);
		this.spellPhaseHealth = this.spellPhaseMaxHealth;
		if (getMaxHealth() > 0) {
			setHealth(getMaxHealth());
		}
		updateBossBar();
	}

	private void hideBossBar() {
		if (bossEvent != null) {
			bossEvent.setVisible(false);
			bossEvent.removeAllPlayers();
		}
	}

	private void updateBossBar() {
		if (bossEvent == null || level().isClientSide()) return;
		if (!isAlive() || isRemoved()) {
			hideBossBar();
			return;
		}
		Component baseName = bossBarTitle != null ? bossBarTitle : getDisplayName();
		float progress = spellPhaseMaxHealth > 0 ? spellPhaseHealth : getHealth();
		float maximum = spellPhaseMaxHealth > 0 ? spellPhaseMaxHealth : getMaxHealth();
		SpellRuntime runtime = getSpellRuntime();
		if (runtime != null && runtime.getSpellHealthTotal() > 0) {
			int total = runtime.getSpellHealthTotal();
			int completed = Math.min(total, runtime.getSpellHealthCompleted());
			int segMax = runtime.getSpellMaxHealth();
			double remaining = total - completed;
			if (segMax > 0) {
				remaining = Math.max(0, remaining - segMax) + Mth.clamp(progress, 0, segMax);
			}
			progress = (float) remaining;
			maximum = total;
			int duration = runtime.getSpellDurationTicks();
			if (duration > 0) {
				int remTicks = Math.max(0, duration - runtime.getSpellElapsedTicks());
				int remSec = (remTicks + 19) / 20;
				baseName = Component.empty().append(baseName).append(
						Component.literal("  " + remSec + "s").withStyle(ChatFormatting.AQUA));
			}
		}
		bossEvent.setProgress(maximum <= 0 ? 0f : Mth.clamp(progress / maximum, 0f, 1f));
		bossEvent.setName(baseName);
		bossEvent.setVisible(true);
	}

	@Override
	public void startSeenByPlayer(ServerPlayer player) {
		super.startSeenByPlayer(player);
		if (bossEvent != null && isAlive()) {
			bossEvent.addPlayer(player);
		}
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		if (bossEvent != null) {
			bossEvent.removePlayer(player);
		}
	}

	@Override
	public DanmakuDeathMode getDanmakuDeathMode() {
		return danmakuDeathMode;
	}

	@Override
	public void setDanmakuDeathMode(DanmakuDeathMode mode) {
		danmakuDeathMode = Objects.requireNonNull(mode, "mode");
	}

	@Override
	public void die(DamageSource source) {
		hideBossBar();
		super.die(source);
		if (dead) finishEmittedDanmaku();
	}

	@Override
	public void remove(RemovalReason reason) {
		if (reason == RemovalReason.KILLED || reason == RemovalReason.DISCARDED) {
			hideBossBar();
			finishEmittedDanmaku();
		}
		super.remove(reason);
	}

	@Override
	public boolean isInvulnerableTo(DamageSource source) {
		return hasCasterProtection(source) || super.isInvulnerableTo(source);
	}

	private boolean hasCasterProtection(DamageSource source) {
		SpellRuntime runtime = getSpellRuntime();
		return runtime != null && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				&& runtime.isCasterInvulnerable(level().getGameTime());
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		boolean checkBossCd = false;
		if (!level().isClientSide()) {
			Entity attacker = source.getEntity();
			if (attacker == this || (attacker != null && attacker == getOwner())) {
				return false;
			}
			if (hasCasterProtection(source)) return false;
			if (bossDefense && !bypassesBossDefense(source)) {
				if (!(attacker instanceof LivingEntity)) return false;
				if (bossHurtCd < bossDamageCooldown(source)) {
					return false;
				}
				checkBossCd = true;
			}
		}
		boolean accepted = super.hurt(source, amount);
		if (accepted && checkBossCd) {
			bossHurtCd = 0;
			if (BossDanmakuBucket.appliesTo(source) && hurtTime > 4) {
				hurtTime = 4;
			}
		}
		return accepted;
	}

	@Override
	protected void actuallyHurt(DamageSource source, float amount) {
		SpellRuntime runtime = getSpellRuntime();
		if (runtime != null) {
			runtime.hurt(this, source, amount);
		} else if (spellCard != null) {
			spellCard.hurt(this, source, amount);
		}
		if (runtime != null && spellPhaseMaxHealth > 0) {
			if (!isInvulnerableTo(source)) {
				amount = ForgeHooks.onLivingHurt(this, source, amount);
				if (amount <= 0) return;
				amount = getDamageAfterArmorAbsorb(source, amount);
				amount = getDamageAfterMagicAbsorb(source, amount);
				amount = ForgeHooks.onLivingDamage(this, source, amount);
				amount = clampBossDamage(source, amount);
				if (!Float.isFinite(amount) || amount <= 0) return;
				getCombatTracker().recordDamage(source, amount);
				gameEvent(GameEvent.ENTITY_DAMAGE);
				spellPhaseHealth -= amount;
				if (spellPhaseHealth > 0) {
					setHealth(Math.max(1f, getMaxHealth() * (spellPhaseHealth / spellPhaseMaxHealth)));
					updateBossBar();
					return;
				}
				if (runtime.triggerSpellHealthBreak(this, source)) {
					if (spellPhaseHealth <= 0) {
						spellPhaseMaxHealth = 0;
						setHealth(Math.max(1f, getMaxHealth()));
					}
					updateBossBar();
					return;
				}
				spellPhaseMaxHealth = 0;
				spellPhaseHealth = 0;
				setHealth(0f);
				hideBossBar();
			}
			return;
		}
		if (bossDefense) {
			amount = clampBossDamage(source, amount);
			if (!Float.isFinite(amount) || amount <= 0) return;
		}
		super.actuallyHurt(source, amount);
		updateBossBar();
	}

	private void finishEmittedDanmaku() {
		if (level().isClientSide() || deathDanmakuCleanupDone) return;
		deathDanmakuCleanupDone = true;
		if (spellCard != null) spellCard.reset();
		// The same list covers world entities and shots forwarded to a shared proxy.
		for (var projectile : emittedDanmaku) {
			if (getDanmakuDeathMode() == DanmakuDeathMode.CLEAR) {
				if (nonSpellHost == null || !nonSpellHost.eraseDanmaku(projectile)) projectile.markErased(true);
			} else {
				projectile.retainOwnerAfterRemoval();
			}
		}
		emittedDanmaku.clear();
		DanmakuManager.flushErases();
	}

	@Override
	protected void defineSynchedData() {
		super.defineSynchedData();
		entityData.define(FACING_ROTATION, new net.minecraft.core.Rotations(0, 0, 0));
		entityData.define(FACING_MODE, ShooterFacing.Mode.MOVEMENT.ordinal());
		entityData.define(BOX_WIDTH, 0f);
		entityData.define(BOX_HEIGHT, 0f);
		entityData.define(CIRCLE_OVERRIDE, new CompoundTag());
		entityData.define(YSM_MODEL_OVERRIDE, "");
		entityData.define(YSM_TEXTURE_OVERRIDE, "");
		entityData.define(YSM_ANIMATION_OVERRIDE, "");
		entityData.define(YSM_MODEL_OVERRIDE_UNTIL, 0);
		entityData.define(YSM_TEXTURE_OVERRIDE_UNTIL, 0);
		entityData.define(YSM_ANIMATION_OVERRIDE_UNTIL, 0);
		entityData.define(YSM_SIGNALS, new CompoundTag());
		entityData.define(YSM_PROJECTILE, new CompoundTag());
	}

	public void setup(@Nullable LivingEntity owner, @Nullable LivingEntity target, ShooterData data, SpellCard card) {
		setOwner(owner);
		this.target = target;
		this.data = data;
		this.spellCard = card;
		var ins = getAttribute(Attributes.MAX_HEALTH);
		if (ins != null) ins.setBaseValue(Math.max(1, data.health()));
		setHealth(Math.max(1f, data.health()));
	}

	/** Projectile callbacks from a replaced controller cannot grant protection to a new cast. */
	public boolean isSpellRuntimeActive(dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime runtime) {
		return spellCard instanceof dev.xkmc.youkaishomecoming.content.spell.action.DataDrivenShooterSpell spell
				&& spell.ownsRuntime(runtime);
	}

	@Override
	public boolean isPickable() {
		return data.targetable() && super.isPickable();
	}

	@Override
	public boolean isAttackable() {
		return data.targetable() && super.isAttackable();
	}

	@Override
	public TraceableEntity asTraceable() {
		return this;
	}

	@Override
	public int lifetime() {
		return data.life();
	}

	@Override
	public void aiStep() {
		if (!level().isClientSide() && bossDefense && bossHurtCd < 1000) {
			bossHurtCd++;
		}
		super.aiStep();
	}

	@Override
	public void serverAiStep() {
		if (spellCard != null && isAlive() && (nonSpellHost == null || !nonSpellHost.isGenerationPaused())) {
			spellCard.tick(this);
			if (getSpellRuntime() != null) {
				applySpellMovement();
				updateBossBar();
			}
		}
	}

	@Override
	public void tick() {
		if (!level().isClientSide() && nonSpellHost != null && !nonSpellHost.isGenerating()) {
			discard();
			return;
		}
		if (this.hurtTime > 0) --this.hurtTime;
		if (this.invulnerableTime > 0) --this.invulnerableTime;
		if (this.isDeadOrDying()) {
			this.tickDeath();
			return;
		}
		super.tick();
		if (isRemoved()) return;
		yBodyRotO = yBodyRot;
		yHeadRotO = yHeadRot;
		yBodyRot = yHeadRot = getYRot();
		if (!level().isClientSide()) {
			emittedDanmaku.removeIf(projectile -> projectile.isRemoved() || !projectile.isValid());
			if (!isAlive()) finishEmittedDanmaku();
			expireYsmRenderOverride();
			dev.xkmc.youkaishomecoming.compat.ysm.YsmPresentationRuntime.tick(this);
		}
	}

	@Override
	public long getYsmPresentationTime() {
		return level().getGameTime();
	}

	@Override
	public YsmPresentationSignals getYsmSignals() { return ysmSignalsCache.read(entityData.get(YSM_SIGNALS)); }

	@Override
	public void setYsmSignals(YsmPresentationSignals signals) { entityData.set(YSM_SIGNALS, signals.toTag()); }

	/** Apply the shared danmaku YSM presentation contract to this Shooter. */
	public void configureYsmProjectile(@Nullable YsmProjectileConfig config) {
		if (config == null || !config.enabled()) {
			entityData.set(YSM_PROJECTILE, new CompoundTag());
			clearYsmRenderOverride("model");
			return;
		}
		CompoundTag tag = new CompoundTag();
		tag.putString("model", config.model());
		tag.putString("clip", config.clip());
		tag.putString("preset", config.preset());
		tag.putFloat("model_scale", config.modelScale());
		tag.putInt("max_instances", config.maxInstances());
		tag.putBoolean("acknowledge_cost", config.acknowledgeCost());
		tag.putFloat("offset_forward", config.offsetForward());
		tag.putFloat("offset_right", config.offsetRight());
		tag.putFloat("offset_up", config.offsetUp());
		tag.putFloat("pitch_offset", config.pitchOffset());
		tag.putFloat("yaw_offset", config.yawOffset());
		tag.putFloat("tilt_offset", config.tiltOffset());
		entityData.set(YSM_PROJECTILE, tag);
		// Keep the normal OYSM delegation path available as a fallback when the
		// projectile entry is not ready on the client.
		setYsmRenderOverride(config.model(), "", "", 0, "changed");
	}

	public boolean hasYsmProjectile() {
		CompoundTag tag = entityData.get(YSM_PROJECTILE);
		// Zero means unlimited instances; an empty model is the disabled sentinel.
		return !tag.getString("model").isBlank() && tag.getInt("max_instances") >= 0;
	}

	public String ysmProjectileModel() {
		CompoundTag tag = entityData.get(YSM_PROJECTILE);
		String override = getYsmModelOverride();
		return override.isBlank() ? tag.getString("model") : override;
	}

	public float ysmProjectileModelScale() { return entityData.get(YSM_PROJECTILE).getFloat("model_scale"); }
	public String ysmProjectileClip() { return entityData.get(YSM_PROJECTILE).getString("clip"); }
	public String ysmProjectilePreset() { return entityData.get(YSM_PROJECTILE).getString("preset"); }
	public int ysmProjectileMaxInstances() { return entityData.get(YSM_PROJECTILE).getInt("max_instances"); }
	public boolean ysmProjectileAcknowledgeCost() { return entityData.get(YSM_PROJECTILE).getBoolean("acknowledge_cost"); }
	public float ysmProjectileOffsetForward() { return entityData.get(YSM_PROJECTILE).getFloat("offset_forward"); }
	public float ysmProjectileOffsetRight() { return entityData.get(YSM_PROJECTILE).getFloat("offset_right"); }
	public float ysmProjectileOffsetUp() { return entityData.get(YSM_PROJECTILE).getFloat("offset_up"); }
	public float ysmProjectilePitchOffset() { return entityData.get(YSM_PROJECTILE).getFloat("pitch_offset"); }
	public float ysmProjectileYawOffset() { return entityData.get(YSM_PROJECTILE).getFloat("yaw_offset"); }
	public float ysmProjectileTiltOffset() { return entityData.get(YSM_PROJECTILE).getFloat("tilt_offset"); }

	@Override
	protected ProjectileMovement updateVelocity(Vec3 vec, Vec3 pos) {
		if (mover != null) {
			mover.prepare(this, tickCount);
			return mover.move(new MoverInfo(tickCount, pos, vec, this, snapshotOwnerInfo()));
		}
		return super.updateVelocity(vec, pos);
	}

	private MoverInfo.OwnerInfo snapshotOwnerInfo() {
		Entity owner = getOwner();
		if (owner instanceof CardHolder holder) {
			return new MoverInfo.OwnerInfo(holder.center(), holder.forward());
		}
		if (owner instanceof LivingEntity living) {
			Vec3 pos = living.position().add(0, living.getBbHeight() / 2, 0);
			return new MoverInfo.OwnerInfo(pos, living.getForward());
		}
		return new MoverInfo.OwnerInfo(null, null);
	}

	public void configureFacing(ShooterFacing facing, Entity caster) {
		this.facing = Objects.requireNonNull(facing);
		entityData.set(FACING_MODE, facing.mode().ordinal());
		this.facingCaster = caster;
		this.facingCasterId = caster.getUUID();
		if (facing.mode() != ShooterFacing.Mode.FIXED) updateRotation(ProjectileMovement.of(getDeltaMovement()).rot());
		xRotO = getXRot();
		yRotO = yBodyRot = yBodyRotO = yHeadRot = yHeadRotO = getYRot();
	}

	/** The editor explicitly simulates authority for its local shooter pool. */
	protected boolean isFacingAuthority() {
		return !level().isClientSide();
	}

	public boolean needsFacingEvaluation() {
		return isFacingAuthority() && mover == null && facing.mode() == ShooterFacing.Mode.FIXED;
	}

	/** D-mode angles use the shooter's own live runtime, including its tick and variables. */
	public void evaluateFacing(dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext ctx) {
		if (!needsFacingEvaluation()) return;
		double yaw = facing.yaw().get(ctx);
		double pitch = facing.pitch().get(ctx);
		if (Double.isFinite(yaw) && Double.isFinite(pitch)) {
			entityData.set(FACING_ROTATION, new net.minecraft.core.Rotations(
					(float) (pitch % 360), (float) (yaw % 360), 0));
			// The body can emit along caster_facing in this same tick.
			var rotation = entityData.get(FACING_ROTATION);
			setXRot(rotation.getX());
			setYRot(rotation.getY());
		}
	}

	@Override
	protected void updateRotation(Vec3 movementRotation) {
		ShooterFacing.Mode mode = ShooterFacing.Mode.values()[entityData.get(FACING_MODE)];
		// A mover owns its output rotation; presentation never changes mover mechanics.
		if (mover != null || mode == ShooterFacing.Mode.MOVEMENT) {
			super.updateRotation(movementRotation);
			return;
		}
		if (isFacingAuthority() && mode != ShooterFacing.Mode.FIXED) {
			Entity subject = target;
			if (mode == ShooterFacing.Mode.CASTER) {
				if ((facingCaster == null || facingCaster.isRemoved())
						&& facingCasterId != null && level() instanceof net.minecraft.server.level.ServerLevel server) {
					facingCaster = server.getEntity(facingCasterId);
				}
				subject = facingCaster;
			}
			if (subject != null && subject.isAlive()) {
				Vec3 direction = subject.position().add(0, subject.getBbHeight() / 2, 0).subtract(center());
				if (direction.lengthSqr() > 1.0e-8) {
					Vec3 rotation = ProjectileMovement.of(direction).rot();
					entityData.set(FACING_ROTATION, new net.minecraft.core.Rotations(
							(float) (rotation.x * Mth.RAD_TO_DEG), (float) (rotation.y * Mth.RAD_TO_DEG), 0));
				}
			}
		}
		var rotation = entityData.get(FACING_ROTATION);
		if (tickCount == 0 || mode == ShooterFacing.Mode.FIXED) {
			setXRot(rotation.getX());
			setYRot(rotation.getY());
		} else {
			super.updateRotation(new Vec3(rotation.getX() * Mth.DEG_TO_RAD, rotation.getY() * Mth.DEG_TO_RAD, 0));
		}
	}

	public void setSpellCircleOverride(@Nullable ResourceLocation circle, float size) {
		CompoundTag state = new CompoundTag();
		state.putBoolean("enabled", circle != null);
		if (circle != null) state.putString("circle", circle.toString());
		state.putFloat("size", size);
		entityData.set(CIRCLE_OVERRIDE, state);
	}

	public void clearSpellCircleOverride() {
		entityData.set(CIRCLE_OVERRIDE, new CompoundTag());
	}

	// spell

	@Override
	public boolean shouldShowSpellCircle() {
		CompoundTag state = entityData.get(CIRCLE_OVERRIDE);
		return state.isEmpty() ? data.circle() != null : state.getBoolean("enabled");
	}

	@Override
	public @Nullable ResourceLocation getSpellCircle() {
		CompoundTag state = entityData.get(CIRCLE_OVERRIDE);
		return state.isEmpty() ? data.circle() : ResourceLocation.tryParse(state.getString("circle"));
	}

	@Override
	public float getCircleSize(float pTick) {
		CompoundTag state = entityData.get(CIRCLE_OVERRIDE);
		float scale = state.isEmpty() ? 1 : state.getFloat("size");
		if (tickCount < 20) {
			return scale * Mth.clamp((tickCount + pTick) / 20f, 0, 1);
		}
		if (deathTime > 0) {
			return scale * Mth.clamp((20 - deathTime + pTick) / 20f, 0, 1);
		}
		return scale;
	}


	// card holder

	@Override
	public LivingEntity self() {
		return this;
	}

	@Override
	public LivingEntity shooter() {
		return getOwner() instanceof LivingEntity le ? le : this;
	}

	@Override
	public double casterPower() {
		Entity owner = getOwner();
		if (owner instanceof CardHolder holder) {
			return holder.casterPower();
		}
		if (owner instanceof net.minecraft.world.entity.player.Player player) {
			return GrazeHelper.getEffectivePowerLevel(player);
		}
		return 0;
	}

	public void inheritDamageFrom(CardHolder holder) {
		hasInheritedDamage = true;
		for (YHDanmaku.Bullet type : YHDanmaku.Bullet.values()) {
			inheritedBulletDamage[type.ordinal()] = holder.getDamage(type);
		}
		for (YHDanmaku.Laser type : YHDanmaku.Laser.values()) {
			inheritedLaserDamage[type.ordinal()] = holder.getDamage(type);
		}
	}

	public void bindNonSpellHost(DanmakuProxyEntity host) {
		nonSpellHost = host;
	}

	@Override
	public ShooterEntity prepareShooter(ShooterData data, SpellCard spell) {
		ShooterEntity child = SpellRuntimeHost.super.prepareShooter(data, spell);
		child.nonSpellHost = nonSpellHost;
		return child;
	}

	@Override
	public void shoot(Entity danmaku) {
		if (deathDanmakuCleanupDone && getDanmakuDeathMode() == DanmakuDeathMode.CLEAR) {
			if (danmaku instanceof SimplifiedProjectile projectile) projectile.markErased(false);
			else danmaku.discard();
			return;
		}
		// Set before fastAdd / proxy dispatch, which can serialize spawn data immediately.
		if (danmaku instanceof SimplifiedProjectile projectile && getDanmakuDeathMode() == DanmakuDeathMode.DRAIN) {
			projectile.retainOwnerAfterRemoval();
		}
		if (nonSpellHost != null) nonSpellHost.shoot(danmaku);
		else SpellRuntimeHost.super.shoot(danmaku);
		if (!deathDanmakuCleanupDone && danmaku instanceof SimplifiedProjectile projectile && !projectile.isRemoved() && projectile.isValid()) {
			emittedDanmaku.add(projectile);
		}
	}

	@Override
	public ItemDanmakuEntity prepareDanmaku(int life, Vec3 vec, YHDanmaku.Bullet type, DanmakuColor color) {
		return ignoreSelf(SpellRuntimeHost.super.prepareDanmaku(life, vec, type, color));
	}

	@Override
	public ItemLaserEntity prepareLaser(int life, Vec3 pos, Vec3 vec, float len, YHDanmaku.Laser type, DyeColor color) {
		return ignoreSelf(SpellRuntimeHost.super.prepareLaser(life, pos, vec, len, type, color));
	}

	@Override
	public TextDanmakuEntity prepareTextDanmaku(int life, Vec3 pos, Vec3 dir, float size, String text, int textColor) {
		return ignoreSelf(SpellRuntimeHost.super.prepareTextDanmaku(life, pos, dir, size, text, textColor));
	}

	private <T extends SimplifiedProjectile> T ignoreSelf(T projectile) {
		projectile.ignoreEntity(this);
		return projectile;
	}

	@Override
	public @Nullable LivingEntity targetEntity() {
		if (shooter() instanceof Player player) {
			LivingEntity locked = ClassicControlService.getSpellAimTarget(player);
			if (locked != null) return locked;
		}
		if (target != null && target.isAlive() && !target.isRemoved() && GrazeHelper.canReceiveDanmaku(target)) {
			return target;
		}
		if (isBossHost() && level() instanceof ServerLevel sl) {
			ServerPlayer best = null;
			double bestDistSq = 64.0 * 64.0;
			for (ServerPlayer player : sl.players()) {
				if (!player.isAlive() || player.isSpectator() || !GrazeHelper.canReceiveDanmaku(player)) continue;
				double d = player.distanceToSqr(this);
				if (d < bestDistSq) {
					bestDistSq = d;
					best = player;
				}
			}
			if (best != null) {
				target = best;
				return best;
			}
		}
		return null;
	}

	// SpellRuntimeHost

	@Override
	public @Nullable LivingEntity owner() {
		return getOwner() instanceof LivingEntity le ? le : null;
	}

	@Override
	public @Nullable SpellRuntime getSpellRuntime() {
		return spellCard instanceof DataDrivenShooterSpell ds ? ds.getRuntime() : null;
	}

	@Override
	public void setSpellRuntime(@Nullable SpellRuntime runtime) {
		if (runtime == null) {
			spellPhaseMaxHealth = 0;
			spellPhaseHealth = 0;
			return;
		}
		if (spellCard instanceof DataDrivenShooterSpell ds) {
			ds.replaceRuntime(runtime);
		} else {
			DataDrivenShooterSpell wrapped = new DataDrivenShooterSpell(runtime.getDefinition(), null);
			wrapped.replaceRuntime(runtime);
			this.spellCard = wrapped;
		}
		updateBossBar();
	}

	@Override
	public void eraseDanmaku(@Nullable Player player) {
		if (level().isClientSide()) return;
		for (var projectile : emittedDanmaku) {
			if (nonSpellHost == null || !nonSpellHost.eraseDanmaku(projectile)) {
				projectile.markErased(true);
			}
		}
		emittedDanmaku.clear();
		DanmakuManager.flushErases();
	}

	@Override
	public void syncSpellState() {
		updateBossBar();
	}

	@Override
	public int activeDanmakuCount() {
		return emittedDanmaku.size();
	}

	@Override
	public void settleSpellHealthTimeout() {
		if (level().isClientSide() || !isAlive()) return;
		eraseDanmaku(null);
		hideBossBar();
		spellPhaseMaxHealth = 0;
		spellPhaseHealth = 0;
		setHealth(0f);
		die(damageSources().generic());
	}

	@Override
	public boolean isBossHost() {
		return !(getOwner() instanceof Player);
	}

	@Override
	public float getDamage(YHDanmaku.IDanmakuType type) {
		float d = data.damage();
		if (d > 0) {
			return d;
		}
		if (hasInheritedDamage) {
			if (type instanceof YHDanmaku.Bullet bullet) {
				return inheritedBulletDamage[bullet.ordinal()];
			}
			if (type instanceof YHDanmaku.Laser laser) {
				return inheritedLaserDamage[laser.ordinal()];
			}
		}
		if (getOwner() instanceof CardHolder owner) {
			return owner.getDamage(type);
		}
		return type.damage();
	}

	@Override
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
		int changedMask = YsmRenderOverrideTarget.changedMask(model, texture, animation);
		updateYsmFieldExpirations(changedMask, YsmRenderOverrideTarget.clearMask(clearTarget, changedMask), duration);
	}

	@Override
	public void clearYsmRenderOverride(String target) {
		clearYsmRenderOverride(YsmRenderOverrideTarget.clearMask(target, YSM_CLEAR_ALL));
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
	}

	@Override
	public boolean hasYsmRenderOverride() {
		return hasActiveYsmField(YSM_MODEL_OVERRIDE, YSM_MODEL_OVERRIDE_UNTIL) ||
				hasActiveYsmField(YSM_TEXTURE_OVERRIDE, YSM_TEXTURE_OVERRIDE_UNTIL) ||
				hasActiveYsmField(YSM_ANIMATION_OVERRIDE, YSM_ANIMATION_OVERRIDE_UNTIL);
	}

	@Override
	public String getYsmModelOverride() {
		return hasActiveYsmField(YSM_MODEL_OVERRIDE, YSM_MODEL_OVERRIDE_UNTIL) ? entityData.get(YSM_MODEL_OVERRIDE) : "";
	}

	@Override
	public String getYsmTextureOverride() {
		return hasActiveYsmField(YSM_TEXTURE_OVERRIDE, YSM_TEXTURE_OVERRIDE_UNTIL) ? entityData.get(YSM_TEXTURE_OVERRIDE) : "";
	}

	@Override
	public String getYsmAnimationOverride() {
		return hasActiveYsmField(YSM_ANIMATION_OVERRIDE, YSM_ANIMATION_OVERRIDE_UNTIL) ? entityData.get(YSM_ANIMATION_OVERRIDE) : "";
	}

	@Override
	public int getYsmOverrideTicksRemaining() {
		if (level().isClientSide()) {
			return 0;
		}
		int remaining = 0;
		remaining = mergeYsmRemaining(remaining, entityData.get(YSM_MODEL_OVERRIDE_UNTIL));
		remaining = mergeYsmRemaining(remaining, entityData.get(YSM_TEXTURE_OVERRIDE_UNTIL));
		remaining = mergeYsmRemaining(remaining, entityData.get(YSM_ANIMATION_OVERRIDE_UNTIL));
		return remaining;
	}

	@Override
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

	private int mergeYsmRemaining(int current, int until) {
		if (until <= tickCount) {
			return current;
		}
		int remaining = until - tickCount;
		return current <= 0 ? remaining : Math.min(current, remaining);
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

	private void updateYsmFieldExpirations(int changedMask, int expireMask, int duration) {
		int until = duration > 0 ? tickCount + duration : 0;
		updateYsmFieldExpiration(YSM_CLEAR_MODEL, changedMask, expireMask, until, YSM_MODEL_OVERRIDE_UNTIL);
		updateYsmFieldExpiration(YSM_CLEAR_TEXTURE, changedMask, expireMask, until, YSM_TEXTURE_OVERRIDE_UNTIL);
		updateYsmFieldExpiration(YSM_CLEAR_ANIMATION, changedMask, expireMask, until, YSM_ANIMATION_OVERRIDE_UNTIL);
	}

	private void updateYsmFieldExpiration(int bit, int changedMask, int expireMask, int until, EntityDataAccessor<Integer> untilField) {
		if ((changedMask & bit) != 0 || (expireMask & bit) != 0) {
			entityData.set(untilField, (expireMask & bit) != 0 ? until : 0);
		}
	}

	private void expireYsmRenderOverride() {
		int mask = 0;
		if (isYsmFieldExpired(YSM_MODEL_OVERRIDE_UNTIL)) {
			mask |= YSM_CLEAR_MODEL;
		}
		if (isYsmFieldExpired(YSM_TEXTURE_OVERRIDE_UNTIL)) {
			mask |= YSM_CLEAR_TEXTURE;
		}
		if (isYsmFieldExpired(YSM_ANIMATION_OVERRIDE_UNTIL)) {
			mask |= YSM_CLEAR_ANIMATION;
		}
		if (mask != 0) {
			clearYsmRenderOverride(mask);
		}
	}

	// data

	public void addAdditionalSaveData(CompoundTag nbt) {
		super.addAdditionalSaveData(nbt);
		ShooterFacing.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, facing).result().ifPresent(value -> nbt.put("Facing", value));
		if (bossDefense) nbt.putBoolean("BossDefense", true);
		nbt.put("auto-serial", Objects.requireNonNull(TagCodec.toTag(new CompoundTag(), this)));
	}

	public void readAdditionalSaveData(CompoundTag nbt) {
		super.readAdditionalSaveData(nbt);
		bossDefense = nbt.getBoolean("BossDefense");
		if (nbt.contains("Facing")) {
			ShooterFacing.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, nbt.get("Facing")).result().ifPresent(value -> {
				facing = value;
				entityData.set(FACING_MODE, value.mode().ordinal());
			});
		}
		if (nbt.contains("auto-serial")) {
			Wrappers.run(() -> TagCodec.fromTag(nbt.getCompound("auto-serial"), getClass(), this, (f) -> true));
		}
	}

	@Override
	public void writeSpawnData(FriendlyByteBuf buffer) {
		super.writeSpawnData(buffer);
		// Clients need appearance and motion, not the server-only spell controller.
		PacketCodec.to(buffer, data);
		PacketCodec.to(buffer, mover, DanmakuMover.class);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf additionalData) {
		super.readSpawnData(additionalData);
		data = PacketCodec.from(additionalData, ShooterData.class, null);
		mover = PacketCodec.from(additionalData, DanmakuMover.class, null);
	}

}
