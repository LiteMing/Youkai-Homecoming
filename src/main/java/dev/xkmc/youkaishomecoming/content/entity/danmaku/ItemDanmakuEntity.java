package dev.xkmc.youkaishomecoming.content.entity.danmaku;

import dev.xkmc.fastprojectileapi.entity.ProjectileMovement;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DanmakuItem;
import dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColorAnimation;
import dev.xkmc.youkaishomecoming.content.spell.definition.EntityNumberProviderEvaluator;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.definition.YsmProjectileConfig;
import dev.xkmc.youkaishomecoming.content.spell.mover.DanmakuMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.MoverInfo;
import dev.xkmc.youkaishomecoming.content.spell.mover.MoverOwner;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.runtime.ProjectileCallbackContext;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.TrailAction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

@SerialClass
public class ItemDanmakuEntity extends YHBaseDanmakuEntity implements ItemSupplier, MoverOwner {

	@SerialClass.SerialField
	public DanmakuMover mover = null;
	@SerialClass.SerialField
	public TrailAction afterExpiry = null;

	/** Preview-only: index of the source action that spawned this danmaku (-1 = unknown). */
	public transient int sourceActionIndex = -1;
	/**
	 * Per-tick trail action: executed every {@link #trailInterval} ticks during flight.
	 * Used for generating sub-danmaku along the projectile's path (e.g. StarSpell shooting stars).
	 */
	public TrailAction onTrail = null;
	public int trailInterval = 1;

	/** Action executed when this danmaku hits a living entity. */
	public TrailAction onHitEntityAction = null;
	/** Action executed when this danmaku hits a block. */
	public TrailAction onHitBlockAction = null;
	/**
	 * Behavior after hitting an entity:
	 * DISCARD = remove immediately, EXPIRE = trigger expiry immediately, CONTINUE = keep flying.
	 */
	public HitBehavior hitBehaviorEntity = HitBehavior.DISCARD;
	/**
	 * Behavior after hitting a block:
	 * DISCARD = remove immediately, EXPIRE = trigger expiry immediately, CONTINUE = keep flying.
	 */
	public HitBehavior hitBehaviorBlock = HitBehavior.DISCARD;
	/**
	 * Bounce configuration parameters (multi-bounce limit, decay, mode, retarget, ground offset, etc.)
	 */
	public int currentBounces = 0;
	/** Target locked when the spell action created this projectile. */
	@SerialClass.SerialField
	@Nullable
	private java.util.UUID retargetTargetId;
	@SerialClass.SerialField
	@Nullable
	private Vec3 retargetTargetPosition;
	@org.jetbrains.annotations.Nullable
	public DanmakuMover suspendedMover = null;
	/**
	 * Per-danmaku damage type override. When non-null, this takes priority over
	 * the CardHolder/SpellCard damage source resolution chain.
	 * Set by data-driven {@code fire_danmaku} actions with a {@code damage_type} field.
	 */
	public dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuDamageType damageTypeOverride = null;
	@SerialClass.SerialField
	public ItemStack stack = ItemStack.EMPTY;
	@SerialClass.SerialField
	public float visualScale = 1;
	/** Optional client-only YSM presentation snapshot; never affects physics. */
	@SerialClass.SerialField
	private boolean ysmProjectileEnabled = false;
	@SerialClass.SerialField
	private String ysmProjectileModel = "";
	private String ysmProjectileClip = "", ysmProjectilePreset = "";
	@SerialClass.SerialField
	private float ysmProjectileModelScale = 1;
	@SerialClass.SerialField
	private int ysmProjectileMaxInstances = 0;
	@SerialClass.SerialField
	private boolean ysmProjectileAcknowledgeCost = false;
	@SerialClass.SerialField
	private float ysmProjectileOffsetForward = 0;
	@SerialClass.SerialField
	private float ysmProjectileOffsetRight = 0;
	@SerialClass.SerialField
	private float ysmProjectileOffsetUp = 0;
	@SerialClass.SerialField
	private float ysmProjectilePitchOffset = 0;
	@SerialClass.SerialField
	private float ysmProjectileYawOffset = 0;
	@SerialClass.SerialField
	private float ysmProjectileTiltOffset = 0;
	@SerialClass.SerialField
	private int tint = 0xffffffff;
	@SerialClass.SerialField
	private int colorAnimationMode = DanmakuColorAnimation.Resolved.NONE;
	@SerialClass.SerialField
	private float colorAnimationPeriod = 120;
	@SerialClass.SerialField
	private float colorAnimationHueOffset = 0;
	@SerialClass.SerialField
	private float colorAnimationSaturation = 1;
	@SerialClass.SerialField
	private float colorAnimationBrightness = 1;
	@SerialClass.SerialField
	private float colorAnimationAlpha = 1;
	public NumberProvider visualScaleFunction = null;

	private static final float VISUAL_SCALE_EPSILON = 1.0E-4f;
	private float currentVisualScale = 1;
	private boolean isErased = false;

	@Override
	public dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuDamageType getDamageTypeOverride() {
		return damageTypeOverride;
	}

	public ItemDanmakuEntity(EntityType<? extends ItemDanmakuEntity> pEntityType, Level pLevel) {
		super(pEntityType, pLevel);
	}

	public ItemDanmakuEntity(EntityType<? extends ItemDanmakuEntity> pEntityType, double pX, double pY, double pZ, Level pLevel) {
		super(pEntityType, pX, pY, pZ, pLevel);
	}

	public ItemDanmakuEntity(EntityType<? extends ItemDanmakuEntity> pEntityType, LivingEntity pShooter, Level pLevel) {
		super(pEntityType, pShooter, pLevel);
	}

	public void setItem(ItemStack pStack) {
		stack = pStack.copyWithCount(1);
		if (stack.getItem() instanceof DanmakuItem) {
			tint = DanmakuItem.getColor(stack).argb();
		}
		sizeCache = null;
		refreshDimensions();
	}

	public void setTint(int tint) {
		this.tint = tint;
	}

	public int getTint() {
		return tint;
	}

	public void configureColorAnimation(DanmakuColorAnimation.Resolved animation) {
		colorAnimationMode = animation.mode();
		colorAnimationPeriod = Math.max(1.0e-3f, animation.period());
		colorAnimationHueOffset = animation.hueOffset();
		colorAnimationSaturation = Mth.clamp(animation.saturation(), 0, 1);
		colorAnimationBrightness = Mth.clamp(animation.brightness(), 0, 1);
		colorAnimationAlpha = Mth.clamp(animation.alpha(), 0, 1);
	}

	public int getRenderTint(float pTick) {
		if (colorAnimationMode == DanmakuColorAnimation.Resolved.HUE_CYCLE) {
			float hue = colorAnimationHueOffset + (tickCount + pTick) / colorAnimationPeriod;
			hue -= Mth.floor(hue);
			int rgb = Mth.hsvToRgb(hue, colorAnimationSaturation, colorAnimationBrightness) & 0xffffff;
			int alpha = Mth.clamp((int) (colorAnimationAlpha * 255), 0, 255);
			return alpha << 24 | rgb;
		}
		return tint;
	}

	public void configureVisualScale(float scale, NumberProvider function) {
		visualScale = Math.max(0.05f, scale);
		visualScaleFunction = function;
		updateVisualScaleDimensions(true);
	}

	public void configureYsmProjectile(YsmProjectileConfig config) {
		if (config == null || !config.enabled()) {
			ysmProjectileEnabled = false;
			ysmProjectileModel = "";
			ysmProjectileClip = ysmProjectilePreset = "";
			ysmProjectileModelScale = 1;
			ysmProjectileMaxInstances = 0;
			ysmProjectileAcknowledgeCost = false;
			ysmProjectileOffsetForward = 0;
			ysmProjectileOffsetRight = 0;
			ysmProjectileOffsetUp = 0;
			ysmProjectilePitchOffset = 0;
			ysmProjectileYawOffset = 0;
			ysmProjectileTiltOffset = 0;
			return;
		}
		ysmProjectileEnabled = true;
		ysmProjectileModel = config.model();
		ysmProjectileClip = config.clip();
		ysmProjectilePreset = config.preset();
		ysmProjectileModelScale = config.modelScale();
		ysmProjectileMaxInstances = config.maxInstances();
		ysmProjectileAcknowledgeCost = config.acknowledgeCost();
		ysmProjectileOffsetForward = config.offsetForward();
		ysmProjectileOffsetRight = config.offsetRight();
		ysmProjectileOffsetUp = config.offsetUp();
		ysmProjectilePitchOffset = config.pitchOffset();
		ysmProjectileYawOffset = config.yawOffset();
		ysmProjectileTiltOffset = config.tiltOffset();
	}

	public boolean hasYsmProjectile() { return ysmProjectileEnabled && !ysmProjectileModel.isBlank() && ysmProjectileMaxInstances >= 0; }
	public String ysmProjectileModel() { return ysmProjectileModel; }
	public String ysmProjectileClip() { return ysmProjectileClip; }
	public String ysmProjectilePreset() { return ysmProjectilePreset; }
	public float ysmProjectileModelScale() { return ysmProjectileModelScale; }
	public int ysmProjectileMaxInstances() { return ysmProjectileMaxInstances; }
	public boolean ysmProjectileAcknowledgeCost() { return ysmProjectileAcknowledgeCost; }
	public float ysmProjectileOffsetForward() { return ysmProjectileOffsetForward; }
	public float ysmProjectileOffsetRight() { return ysmProjectileOffsetRight; }
	public float ysmProjectileOffsetUp() { return ysmProjectileOffsetUp; }
	public float ysmProjectilePitchOffset() { return ysmProjectilePitchOffset; }
	public float ysmProjectileYawOffset() { return ysmProjectileYawOffset; }
	public float ysmProjectileTiltOffset() { return ysmProjectileTiltOffset; }

	public void enterHoldState(Vec3 holdPos, Vec3 incomingVel) {
		if (this.mover != null && !(this.mover instanceof dev.xkmc.youkaishomecoming.content.spell.physics.HitHoldMover)) {
			this.suspendedMover = this.mover;
		}
		this.mover = new dev.xkmc.youkaishomecoming.content.spell.physics.HitHoldMover(incomingVel);
		setPos(holdPos);
		snapMotionAndRotation(Vec3.ZERO);
		notifyTrajectoryChanged();
	}

	public void clearHoldState() {
		this.suspendedMover = null;
		if (this.mover instanceof dev.xkmc.youkaishomecoming.content.spell.physics.HitHoldMover) {
			this.mover = null;
		}
	}

	public void applyContinueState(Vec3 newPos, Vec3 newVel) {
		clearHoldState();
		setPos(newPos);
		snapMotionAndRotation(newVel);
		notifyTrajectoryChanged();
	}

	public void applyBounceState(Vec3 newPos, Vec3 newVel, int bounceCount) {
		DanmakuMover oldMover = this.suspendedMover != null ? this.suspendedMover : this.mover;
		this.suspendedMover = null;
		if (oldMover instanceof dev.xkmc.youkaishomecoming.content.spell.mover.CollisionRebasableMover rebasable) {
			this.mover = rebasable.rebaseAfterCollision(newPos, newVel, this.tickCount);
		} else {
			this.mover = null;
		}
		this.currentBounces = bounceCount;
		notifyTrajectoryChanged();
		setPos(newPos);
		snapMotionAndRotation(newVel);
	}

	@Override
	public void tick() {
		if (visualScaleFunction != null) {
			updateVisualScaleDimensions(false);
		}
		super.tick();
	}

	@Override
	public TraceableEntity asTraceable() {
		return this;
	}

	/**
	 * Locks the action's target independently of the projectile owner. Real player
	 * spells use a plain Player as owner, so owner-side CardHolder lookup is not a
	 * reliable source for BounceAction retargeting.
	 */
	public void setRetargetTarget(@Nullable LivingEntity target) {
		if (target == null) {
			retargetTargetId = null;
			retargetTargetPosition = null;
			return;
		}
		retargetTargetId = target.getUUID();
		retargetTargetPosition = targetPosition(target);
	}

	@Nullable
	public Vec3 resolveRetargetTarget() {
		if (retargetTargetId != null && level() instanceof ServerLevel server) {
			Entity entity = server.getEntity(retargetTargetId);
			if (entity instanceof LivingEntity living && living.isAlive()) {
				retargetTargetPosition = targetPosition(living);
			}
		}
		return retargetTargetPosition;
	}

	private static Vec3 targetPosition(LivingEntity target) {
		return target.position().add(0, target.getBbHeight() / 2, 0);
	}

	public boolean isHolding() {
		return mover instanceof dev.xkmc.youkaishomecoming.content.spell.physics.HitHoldMover;
	}

	@Override
	protected void prepareMoveState(int moveTick) {
		if (mover != null) mover.prepare(this, moveTick);
	}

	@Override
	protected void terminate() {
		if (afterExpiry == null) return;
		CardHolder holder = null;
		Entity e = getOwner();
		if (e instanceof CardHolder h) holder = h;
		Vec3 pos = position();
		Vec3 velocity = getDeltaMovement();
		var callback = ProjectileCallbackContext.point(ProjectileCallbackContext.Kind.EXPIRY,
				this, pos, velocity, pos, pos, null, null, null);
		if (holder == null) afterExpiry.execute(callback);
		else afterExpiry.execute(holder, callback);
	}

	@Override
	protected ProjectileMovement updateVelocity(Vec3 vec, Vec3 pos) {
		if (mover != null) {
			return mover.move(new MoverInfo(tickCount, pos, vec, this, tickData().ownerInfo));
		}
		return super.updateVelocity(vec, pos);
	}

	@Override
	protected void commitPreMoveEffects(TickData data) {
		if (onTrail == null || tickCount <= 0 || tickCount % trailInterval != 0) {
			return;
		}
		CardHolder holder = null;
		Entity e = getOwner();
		if (e instanceof CardHolder h) holder = h;
		Vec3 pos = data.moveSrc == null ? position() : data.moveSrc;
		Vec3 vec = data.inputVelocity == null ? getDeltaMovement() : data.inputVelocity;
		var callback = ProjectileCallbackContext.point(ProjectileCallbackContext.Kind.TRAIL,
				this, pos, vec,
				data.moveSrc == null ? pos : data.moveSrc,
				data.movementEndOr(pos.add(vec)), null, null, null);
		if (holder != null) onTrail.execute(holder, callback);
		else onTrail.execute(callback);
	}

	public ItemStack getItem() {
		return stack;
	}

	public void readAdditionalSaveData(CompoundTag nbt) {
		super.readAdditionalSaveData(nbt);
		readScaleFunction(nbt);
		updateVisualScaleDimensions(true);
	}

	@Override
	public void addAdditionalSaveData(CompoundTag nbt) {
		super.addAdditionalSaveData(nbt);
		writeScaleFunction(nbt);
	}

	@Override
	public void writeSpawnData(FriendlyByteBuf data) {
		super.writeSpawnData(data);
		CompoundTag tag = new CompoundTag();
		writeScaleFunction(tag);
		data.writeNbt(tag);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf data) {
		super.readSpawnData(data);
		CompoundTag tag = data.readNbt();
		if (tag != null) {
			readScaleFunction(tag);
		}
		updateVisualScaleDimensions(true);
	}

	@Override
	public EntityDimensions getDimensions(Pose pPose) {
		return super.getDimensions(pPose).scale(scale());
	}

	public boolean fullBright() {
		return true;
	}

	public void markErased(boolean kill) {
		if (!isErased)
			super.markErased(kill);
		tickData().removed = true;
		tickData().stopTick = true;
		isErased = true;
	}

	@Override
	public boolean isValid() {
		return !isErased && super.isValid();
	}

	private Float sizeCache = null;

	public float scale() {
		if (sizeCache == null) {
			if (getItem().getItem() instanceof DanmakuItem item) {
				sizeCache = item.size;
			}
		}
		return (sizeCache == null ? 1 : sizeCache) * currentVisualScale;
	}

	private void updateVisualScaleDimensions(boolean force) {
		float next = visualScaleFunction == null ? visualScale : evaluateVisualScaleFunction();
		if (force || Math.abs(next - currentVisualScale) > VISUAL_SCALE_EPSILON) {
			currentVisualScale = next;
			refreshDimensions();
		}
	}

	private float evaluateVisualScaleFunction() {
		if (visualScaleFunction == null) return visualScale;
		return Math.max(0.05f, (float) EntityNumberProviderEvaluator.get(visualScaleFunction, tickCount, visualScale, random));
	}

	private void writeScaleFunction(CompoundTag nbt) {
		if (visualScaleFunction == null) return;
		NumberProvider.CODEC.encodeStart(NbtOps.INSTANCE, visualScaleFunction)
				.result().ifPresent(tag -> nbt.put("visual_scale_function", tag));
	}

	private void readScaleFunction(CompoundTag nbt) {
		if (!nbt.contains("visual_scale_function")) return;
		NumberProvider.CODEC.parse(NbtOps.INSTANCE, nbt.get("visual_scale_function"))
				.result().ifPresent(provider -> visualScaleFunction = provider);
	}

	private int lastGraze = 0;

	@Override
	public void doGraze(Player entity) {
		if (tickCount < lastGraze) return;
		lastGraze = tickCount + 20;
		GrazeHelper.graze(entity, this);
	}

	@Override
	public void poof() {
		if (!level().isClientSide()) return;
		if (!(getItem().getItem() instanceof DanmakuItem item)) return;
		int col = getRenderTint(0) & 0xffffff;
		var pos = position().add(0, getBbHeight() / 2, 0);
		DanmakuParticleHelper.ball(level(), pos, col, getBbWidth() / 2, random);
	}

}
