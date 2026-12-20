package dev.xkmc.youkaishomecoming.content.entity.danmaku;

import dev.xkmc.youkaishomecoming.content.capability.DanmakuProtection;
import dev.xkmc.fastprojectileapi.entity.BaseLaser;
import dev.xkmc.fastprojectileapi.entity.ProjectileMovement;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.fastprojectileapi.collision.EntityInfo;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.l2serial.serialization.codec.PacketCodec;
import dev.xkmc.l2serial.serialization.codec.TagCodec;
import dev.xkmc.l2serial.util.Wrappers;
import dev.xkmc.youkaishomecoming.content.spell.mover.CompositeMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.RectMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.ZeroMover;
import dev.xkmc.youkaishomecoming.content.spell.definition.YsmProjectileConfig;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.runtime.ProjectileCallbackContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellHitContext;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.LinkedHashSet;
import java.util.UUID;

@SerialClass
public class YHBaseLaserEntity extends BaseLaser implements IEntityAdditionalSpawnData, IYHDanmaku {
	/** Transient editor-only source action marker; never serialised to gameplay state. */
	public transient int sourceActionIndex = -1;

	@SerialClass.SerialField
	protected int life = 0, prepare, start, end;
	@SerialClass.SerialField
	private boolean bypassWall = false;
	@SerialClass.SerialField
	private boolean playerSpellDamageRestricted = false;
	@Nullable
	@SerialClass.SerialField
	private UUID playerSpellTargetId = null;
	@SerialClass.SerialField
	private boolean harmfulPlayerSnapshotPresent = false;
	@SerialClass.SerialField
	private final LinkedHashSet<UUID> harmfulPlayerIds = new LinkedHashSet<>();
	@SerialClass.SerialField
	public float damage = 0, length = 0;
	@SerialClass.SerialField
	public boolean setupLength;
	@SerialClass.SerialField
	private double callbackSourceSize = 1.0, callbackSourceSpread = 0.0, callbackSourceLifetime = 0.0;
	@SerialClass.SerialField
	private int callbackSourceColor = 0xffffffff;
	@SerialClass.SerialField
	private String sourceSpellId = "";

	/** Presentation provenance only; never used for combat or permission decisions. */
	public void setSourceSpellId(net.minecraft.resources.ResourceLocation id) { sourceSpellId = id.toString(); }
	@Override public String sourceSpellId() { return sourceSpellId; }

	/** Optional client-side YSM presentation snapshot; physics remains laser-owned. */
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
	private int ysmProjectileTint = 0xffffffff;

	@SerialClass.SerialField
	public dev.xkmc.youkaishomecoming.content.spell.spellcard.TrailAction afterExpiry = null;

	/** Per-tick trail action: executed every {@link #trailInterval} ticks during flight. */
	public dev.xkmc.youkaishomecoming.content.spell.spellcard.TrailAction onTrail = null;
	public int trailInterval = 1;

	/** Action executed once, on the first entity/block hit reported by this laser. */
	public dev.xkmc.youkaishomecoming.content.spell.spellcard.TrailAction onHitEntityAction = null;
	/** Action executed once, on the first entity/block hit reported by this laser. */
	public dev.xkmc.youkaishomecoming.content.spell.spellcard.TrailAction onHitBlockAction = null;
	/**
	 * Behavior after hitting an entity:
	 * DISCARD = remove immediately, EXPIRE = trigger expiry immediately, CONTINUE = keep flying.
	 */
	public HitBehavior hitBehaviorEntity = HitBehavior.CONTINUE;
	/**
	 * Behavior after hitting a block:
	 * CONTINUE passes through, DISCARD keeps the clipped prefix and suppresses expiry,
	 * and EXPIRE keeps the clipped prefix and triggers expiry once.
	 */
	public HitBehavior hitBehaviorBlock = HitBehavior.CONTINUE;

	public double earlyTerminate = -1;
	private boolean expiryActionConsumed = false;
	private BlockPos activeBlockHit = null;
	/** on-hit hooks are one-shot per laser; onTrail remains per-tick by design. */
	private final LaserHitCallbackGate hitCallbackGate = new LaserHitCallbackGate();
	/** A one-shot CONTINUE callback must keep suppressing the fallback on later overlap ticks. */
	private LaserHitDispositionEffect hitCallbackDisposition = LaserHitDispositionEffect.UNRESOLVED;
	/** Hit kind that produced the remembered disposition (needed when a tick has both hits). */
	@Nullable
	private SpellHitContext.HitType hitCallbackHitType = null;
	/** True while the client is displaying a server-projected wall endpoint. */
	private transient boolean serverBlockProjection;

	/**
	 * Claims the single on-hit callback slot for this laser instance.  Preview
	 * uses the same entity class as live simulation, so both paths share the
	 * one-shot contract instead of maintaining separate collision counters.
	 */
	public boolean tryConsumeHitCallback() {
		return hitCallbackGate.tryConsume();
	}

	public LaserHitDispositionEffect hitCallbackDisposition() {
		return hitCallbackDisposition;
	}

	/** Remembers a resolved callback disposition for subsequent overlap ticks. */
	public void rememberHitCallbackDisposition(LaserHitDispositionEffect effect) {
		rememberHitCallbackDisposition(effect, null);
	}

	public void rememberHitCallbackDisposition(LaserHitDispositionEffect effect,
			@Nullable SpellHitContext.HitType hitType) {
		if (effect != LaserHitDispositionEffect.UNRESOLVED) {
			hitCallbackDisposition = effect;
			hitCallbackHitType = hitType;
		}
	}

	@Nullable
	public SpellHitContext.HitType hitCallbackHitType() {
		return hitCallbackHitType;
	}

	/** Applies the authoritative server wall result to a virtual client laser. */
	public void applyServerHitProjection(LaserHitDispositionEffect effect, double wallDistance) {
		if (!level().isClientSide()) return;
		if (effect == null || effect == LaserHitDispositionEffect.UNRESOLVED) {
			hitCallbackDisposition = LaserHitDispositionEffect.UNRESOLVED;
			hitCallbackHitType = null;
			earlyTerminate = -1;
			serverBlockProjection = false;
			return;
		}
		hitCallbackDisposition = effect;
		hitCallbackHitType = SpellHitContext.HitType.BLOCK;
		earlyTerminate = Double.isFinite(wallDistance) && wallDistance >= 0 ? wallDistance : -1;
		serverBlockProjection = true;
	}

	protected YHBaseLaserEntity(EntityType<? extends YHBaseLaserEntity> pEntityType, Level pLevel) {
		super(pEntityType, pLevel);
	}

	protected YHBaseLaserEntity(EntityType<? extends YHBaseLaserEntity> pEntityType, double pX, double pY, double pZ, Level pLevel) {
		this(pEntityType, pLevel);
		this.setPos(pX, pY, pZ);
	}

	protected YHBaseLaserEntity(EntityType<? extends YHBaseLaserEntity> pEntityType, LivingEntity pShooter, Level pLevel) {
		this(pEntityType, pShooter.getX(), pShooter.getEyeY() - (double) 0.1F, pShooter.getZ(), pLevel);
		this.setOwner(pShooter);
	}

	public void setup(float damage, int life, float length, boolean bypassWall, Vec3 vec3) {
		double d0 = vec3.horizontalDistance();
		setup(damage, life, length, bypassWall,
				(float) (-Mth.atan2(vec3.x, vec3.z) * Mth.RAD_TO_DEG),
				(float) (-Mth.atan2(vec3.y, d0) * Mth.RAD_TO_DEG));
	}

	/** Logical laser origin used by spell actions, movers, rendering, and hit callbacks. */
	public Vec3 beamStart() {
		return beamStartAt(position());
	}

	/** Converts a logical beam origin to Minecraft's bottom-center entity position. */
	public void setBeamStart(Vec3 start) {
		setPos(start.x, start.y - getBbHeight() * 0.5, start.z);
	}

	public Vec3 beamStartAt(Vec3 entityPosition) {
		return entityPosition.add(0, getBbHeight() * 0.5, 0);
	}


	public void setupTime(int prepare, int start, int life, int end) {
		this.prepare = prepare;
		this.start = this.prepare + start;
		this.end = this.start + life;
		this.life = this.end + end;
	}

	public void setup(float damage, int life, float length, boolean bypassWall, float rY, float rX) {
		this.damage = damage;
		this.bypassWall = bypassWall;
		this.length = length;
		setupTime(20, 20, life, 20);
		setYRot(rY);
		setXRot(rX);
		// Initialize previous rotation to the same direction (mirror YHBaseDanmakuEntity.setup).
		// Prevents tick-0 interpolation/angle unwrapping from starting at the default 0°.
		yRotO = rY;
		xRotO = rX;
	}

	@Override
	public SimplifiedProjectile self() {
		return this;
	}

	public void setCallbackSourceMetadata(double size, double spread, double lifetime,
			dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor color) {
		callbackSourceSize = Double.isFinite(size) ? size : 1.0;
		callbackSourceSpread = Double.isFinite(spread) ? spread : 0.0;
		callbackSourceLifetime = Double.isFinite(lifetime) ? lifetime : 0.0;
		callbackSourceColor = color == null ? 0xffffffff : color.argb();
	}

	public void configureYsmProjectile(YsmProjectileConfig config) {
		configureYsmProjectile(config, ysmProjectileTint);
	}

	public void configureYsmProjectile(YsmProjectileConfig config, int tint) {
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
			ysmProjectileTint = tint;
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
		ysmProjectileTint = tint;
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
	public int ysmProjectileTint() { return ysmProjectileTint; }

	/** Base visual scale used by the YSM bridge; lasers override this with thickness. */
	public float ysmProjectileBaseScale() { return 1; }

	@Override public double callbackSourceSize() { return callbackSourceSize; }
	@Override public double callbackSourceSpread() { return callbackSourceSpread; }
	@Override public double callbackSourceLifetime() { return callbackSourceLifetime; }
	@Override public dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor callbackSourceColor() {
		return new dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor(callbackSourceColor);
	}

	@Override
	public void restrictPlayerSpellDamage(@Nullable LivingEntity target) {
		playerSpellDamageRestricted = true;
		playerSpellTargetId = target == null ? null : target.getUUID();
	}

	@Override
	public boolean isPlayerSpellProjectile() {
		return playerSpellDamageRestricted;
	}

	@Override
	public boolean canHitDanmakuTarget(EntityInfo target) {
		return IYHDanmaku.canPlayerSpellHit(this, target, playerSpellDamageRestricted, playerSpellTargetId);
	}

	@Override
	public void setHarmfulPlayerSnapshot(java.util.Collection<UUID> playerIds) {
		harmfulPlayerSnapshotPresent = true;
		harmfulPlayerIds.clear();
		harmfulPlayerIds.addAll(playerIds);
	}

	@Override
	public boolean hasHarmfulPlayerSnapshot() {
		return harmfulPlayerSnapshotPresent;
	}

	@Override
	public boolean isHarmfulToPlayer(UUID playerId) {
		return !harmfulPlayerSnapshotPresent || harmfulPlayerIds.contains(playerId);
	}

	@Override
	public double getLength() {
		return length;
	}

	@Override
	public boolean checkBlockHit() {
		return !bypassWall && !passesThroughBlocks();
	}

	public void setBypassWall(boolean bypassWall) {
		this.bypassWall = bypassWall;
	}

	/** Set rotation and old rotation without lerp (used at spawn to seed the real first path segment). */
	public void setInitialRotation(Vec3 rot) {
		float pitch = (float) (rot.x * Mth.RAD_TO_DEG);
		float yaw = (float) (rot.y * Mth.RAD_TO_DEG);
		setXRot(pitch);
		setYRot(yaw);
		xRotO = pitch;
		yRotO = yaw;
	}

	@Override
	public float getEffectiveHitRadius() {
		return getBbWidth() / 4f;
	}

	@Override
	public boolean checkEntityHit() {
		return isHitWindowOpen(tickCount);
	}

	/** The final movement still participates in collision before natural expiry. */
	public boolean isFinalFlightTick() {
		return tickCount == life && !isErased();
	}

	/** Absolute-tick hit window for Pilot prediction (warn/fade are inactive). */
	public boolean isHitWindowOpen(int absTick) {
		return dev.xkmc.youkaishomecoming.content.spell.action.LaserTiming.canHit(absTick, start, end);
	}

	@Override
	public float damage(Entity target) {
		return damage;
	}

	public float percentOpen(float pTick) {
		return setupLength ? 1 : percentLoad(pTick);
	}

	public float percentLoad(float pTick) {
		pTick += tickCount;
		if (pTick < prepare) return 0.1f;
		else if (pTick < start)
			return (pTick - prepare) / (start - prepare) * 0.9f + 0.1f;
		else if (pTick < end) return 1;
		else if (pTick < life)
			return (pTick - end) / (life - end) * -0.9f + 1f;
		else return 0;
	}

	public float effectiveLength(float pTick) {
		float visualLength = setupLength ? percentLoad(pTick) * length : length;
		return effectiveBlockHitEffect().visibleLength(visualLength, earlyTerminate);
	}

	public boolean passesThroughBlocks() {
		return effectiveBlockHitEffect() == LaserBlockHitEffect.PASS_THROUGH;
	}

	private LaserBlockHitEffect effectiveBlockHitEffect() {
		if (hitCallbackHitType == SpellHitContext.HitType.BLOCK) {
			return switch (hitCallbackDisposition) {
				case KEEP -> LaserBlockHitEffect.PASS_THROUGH;
				case DISCARD -> LaserBlockHitEffect.CLIP_AND_SUPPRESS_EXPIRY;
				case EXPIRE -> LaserBlockHitEffect.CLIP_AND_RUN_EXPIRY;
				case UNRESOLVED -> LaserBlockHitEffect.from(hitBehaviorBlock);
			};
		}
		// The first wall must remain detectable until its one-shot callback decides
		// whether CONTINUE overrides the configured fallback behavior.
		if (onHitBlockAction != null && !hitCallbackGate.consumed()) {
			return LaserBlockHitEffect.CLIP_ONLY;
		}
		return LaserBlockHitEffect.from(hitBehaviorBlock);
	}

	@Override
	protected void planMove(TickData data) {
		data.moveSrc = position();
		data.inputVelocity = getDeltaMovement();
		data.plannedMovement = computeMove(data.inputVelocity, data.moveSrc);
		data.plannedMovementVec = data.plannedMovement.vec();
		data.untrimmedMoveDst = data.moveSrc.add(data.plannedMovementVec);
		data.moveDst = data.untrimmedMoveDst;
	}

	@Override
	protected void applyMoveTick(TickData data) {
		if (data.plannedMovement != null) {
			applyMove(data.plannedMovement);
		}
	}

	@Override
	protected void finishTick(TickData data) {
		super.finishTick(data);
		if (level().isClientSide()) {
			Vec3 src = beamStartAt(data.moveDst == null ? position() : data.moveDst);
			if (data.blockHit != null) {
				earlyTerminate = src.distanceTo(data.blockHit.getLocation());
				serverBlockProjection = false;
			} else if (!serverBlockProjection) {
				earlyTerminate = -1;
			}
		} else if (data.blockHit == null) {
			boolean clearedBlock = activeBlockHit != null;
			activeBlockHit = null;
			if (clearedBlock) syncBlockProjectionClear();
		}
		// Per-tick trail action (mirror ItemDanmakuEntity.commitPreMoveEffects).
		// Like danmaku, the hook is transient (server-only); the client copy has no onTrail.
		if (!isErased() && onTrail != null && tickCount > 0 && tickCount <= life && tickCount % trailInterval == 0) {
			CardHolder holder = getOwner() instanceof CardHolder h ? h : null;
			Vec3 entityMoveStart = data.moveSrc == null ? position() : data.moveSrc;
			Vec3 pos = beamStartAt(entityMoveStart);
			Vec3 vec = data.incomingMovementOr(getDeltaMovement());
			Vec3 direction = getForward();
			Vec3 start = pos;
			Vec3 end = start.add(direction.scale(length));
			Vec3 clipped = data.blockHit == null ? end : data.blockHit.getLocation();
			var callback = ProjectileCallbackContext.laser(ProjectileCallbackContext.Kind.TRAIL, this,
					pos, vec, pos, beamStartAt(data.movementEndOr(entityMoveStart.add(vec))), direction, vec.length(),
					start, end, clipped, null, null, null);
			if (holder != null) onTrail.execute(holder, callback);
			else onTrail.execute(callback);
		}
		if (!level().isClientSide() && !isErased() && tickCount >= life) {
			runExpiryActionOnce(null, beamStart(), getDeltaMovement());
			markErased(false);
		}
	}

	protected ProjectileMovement computeMove() {
		return computeMove(getDeltaMovement(), position());
	}

	/**
	 * Lasers must follow the mover's true direction exactly. The base class
	 * smooths rotation with lerpRotation (0.2/tick), which makes the beam lag
	 * the mover by ~4x its angular rate and swing the long way around when the
	 * Euler yaw/pitch flips near the vertical. Hit detection already uses the
	 * exact target rot (plannedMovement.rot()), so rendering with the exact
	 * rot keeps the rendered beam and the actual hit line consistent.
	 * <p>
	 * The new Euler angles are unwrapped to stay within ±180° of the previous
	 * tick's rotation, so the renderer's partial-tick interpolation
	 * (getViewYRot/getViewXRot, a plain lerp between yRotO/xRotO and the new
	 * value) never crosses the ±180° seam: +179° → -179° becomes
	 * +179° → +181°, a real 2° turn instead of a 358° wrong-way detour.
	 */
	@Override
	protected void updateRotation(Vec3 rot) {
		float targetX = (float) (rot.x * Mth.RAD_TO_DEG);
		float targetY = (float) (rot.y * Mth.RAD_TO_DEG);
		targetX = xRotO + Mth.wrapDegrees(targetX - xRotO);
		targetY = yRotO + Mth.wrapDegrees(targetY - yRotO);
		setXRot(targetX);
		setYRot(targetY);
	}

	protected ProjectileMovement computeMove(Vec3 vec, Vec3 pos) {
		return updateVelocity(vec, pos);
	}

	protected void applyMove(ProjectileMovement movement) {
		setDeltaMovement(movement.vec());
		updateRotation(movement.rot());
		double d2 = getX() + movement.vec().x;
		double d0 = getY() + movement.vec().y;
		double d1 = getZ() + movement.vec().z;
		setPos(d2, d0, d1);
	}

	protected ProjectileMovement updateVelocity(Vec3 vec, Vec3 pos) {
		return ProjectileMovement.of(vec);
	}

	@Override
	protected void onHit(BlockHitResult blockHit, Iterable<Entity> hitEntities) {
		boolean hitEntity = false;
		boolean entityDispositionResolved = hitCallbackDisposition == LaserHitDispositionEffect.KEEP;
		SpellHitContext firstEntityHitContext = null;
		LaserGeometry geometry = laserGeometry(blockHit);
		for (var e : hitEntities) {
			if (DanmakuProtection.isProtected(e)) continue;
			hurtTarget(new EntityHitResult(e));
			hitEntity = true;
			if (!level().isClientSide()) {
				SpellHitContext hitContext = createEntityHitContext(e, geometry);
				if (firstEntityHitContext == null) firstEntityHitContext = hitContext;
				if (onHitEntityAction != null && tryConsumeHitCallback()) {
					executeEntityHitAction(onHitEntityAction, hitContext);
					LaserHitDispositionEffect effect = LaserHitDispositionEffect.from(hitContext.disposition());
					if (effect != LaserHitDispositionEffect.UNRESOLVED) {
						rememberHitCallbackDisposition(effect, hitContext.hitType());
						entityDispositionResolved = true;
						if (applyLaserHitDisposition(effect, hitContext)) return;
					}
				}
			}
		}
		if (level().isClientSide()) return;
		if (hitEntity && !entityDispositionResolved) {
			switch (hitBehaviorEntity) {
				case CONTINUE -> {
				}
				case EXPIRE -> {
					if (firstEntityHitContext != null) expireLaserNow(firstEntityHitContext);
					else expireLaserNow();
					return;
				}
				case DISCARD -> {
					markErased(false);
					return;
				}
			}
		}
		if (blockHit != null) {
			Vec3 hitPos = blockHit.getLocation();
			BlockPos blockPos = blockHit.getBlockPos();
			boolean blockChanged = !blockPos.equals(activeBlockHit);
			SpellHitContext hitContext = createBlockHitContext(blockHit, geometry);
			if (hitCallbackDisposition == LaserHitDispositionEffect.KEEP
					&& hitCallbackHitType == SpellHitContext.HitType.BLOCK) {
				activeBlockHit = blockPos;
				if (blockChanged) syncBlockProjection(LaserHitDispositionEffect.KEEP, hitPos, geometry);
				return;
			}
			if (!blockPos.equals(activeBlockHit) && onHitBlockAction != null && tryConsumeHitCallback()) {
				executeBlockHitAction(onHitBlockAction, hitContext);
				LaserHitDispositionEffect effect = LaserHitDispositionEffect.from(hitContext.disposition());
				if (effect != LaserHitDispositionEffect.UNRESOLVED) {
					rememberHitCallbackDisposition(effect, hitContext.hitType());
					if (applyLaserHitDisposition(effect, hitContext)) return;
					activeBlockHit = blockPos;
					syncBlockProjection(effect, hitPos, geometry);
					return;
				}
			}
			activeBlockHit = blockPos;
			LaserBlockHitEffect blockEffect = LaserBlockHitEffect.from(hitBehaviorBlock);
			switch (blockEffect) {
				case PASS_THROUGH -> {
				}
				case CLIP_ONLY -> {
				}
				case CLIP_AND_RUN_EXPIRY -> runExpiryActionOnce(null,
						hitContext.callbackContext().orElseThrow().asExpiry(hitPos, getDeltaMovement()));
				case CLIP_AND_SUPPRESS_EXPIRY -> suppressExpiryAction();
			}
			if (blockChanged) syncBlockProjection(switch (blockEffect) {
				case PASS_THROUGH -> LaserHitDispositionEffect.KEEP;
				case CLIP_ONLY, CLIP_AND_SUPPRESS_EXPIRY -> LaserHitDispositionEffect.DISCARD;
				case CLIP_AND_RUN_EXPIRY -> LaserHitDispositionEffect.EXPIRE;
			}, hitPos, geometry);
		}
	}

	private void syncBlockProjection(LaserHitDispositionEffect effect, Vec3 hitPos, LaserGeometry geometry) {
		if (level().isClientSide() || !(getOwner() instanceof LivingEntity owner)) return;
		Vec3 source = geometry.start();
		double distance = source.distanceTo(hitPos);
		dev.xkmc.youkaishomecoming.init.YoukaisHomecoming.HANDLER.toTrackingPlayers(
				new dev.xkmc.fastprojectileapi.render.virtual.DanmakuLaserHitSyncPacket(
						getId(), effect, distance),
				dev.xkmc.fastprojectileapi.render.virtual.DanmakuManager.trackingEntity(owner));
	}

	private void syncBlockProjectionClear() {
		if (level().isClientSide() || !(getOwner() instanceof LivingEntity owner)) return;
		dev.xkmc.youkaishomecoming.init.YoukaisHomecoming.HANDLER.toTrackingPlayers(
				new dev.xkmc.fastprojectileapi.render.virtual.DanmakuLaserHitSyncPacket(
						getId(), LaserHitDispositionEffect.UNRESOLVED, -1),
				dev.xkmc.fastprojectileapi.render.virtual.DanmakuManager.trackingEntity(owner));
	}

	private void expireLaserNow() {
		expireLaserNow(beamStart(), getDeltaMovement());
	}

	private void expireLaserNow(Vec3 pos, Vec3 velocity) {
		runExpiryActionOnce(null, createExpiryContext(pos, velocity));
		markErased(false);
	}

	private void expireLaserNow(SpellHitContext hitContext) {
		ProjectileCallbackContext callback = hitContext.callbackContext()
				.orElseGet(() -> ProjectileCallbackContext.fromHit(hitContext,
						hitContext.hitType() == SpellHitContext.HitType.BLOCK
								? ProjectileCallbackContext.Kind.HIT_BLOCK
								: ProjectileCallbackContext.Kind.HIT_ENTITY, getForward()));
		runExpiryActionOnce(null, callback.asExpiry(hitContext.hitPosition(), hitContext.incomingVelocity()));
		markErased(false);
	}

	/** Runs the expiry hook at most once, using an explicit holder for local preview entities. */
	public void runExpiryActionOnce(CardHolder fallbackHolder, Vec3 pos, Vec3 velocity) {
		runExpiryActionOnce(fallbackHolder, createExpiryContext(pos, velocity));
	}

	public void runExpiryActionOnce(CardHolder fallbackHolder, ProjectileCallbackContext callback) {
		if (expiryActionConsumed) return;
		expiryActionConsumed = true;
		if (afterExpiry == null) return;
		CardHolder holder = getOwner() instanceof CardHolder h ? h : fallbackHolder;
		if (holder != null) afterExpiry.execute(holder, callback);
		else afterExpiry.execute(callback);
	}

	private ProjectileCallbackContext createExpiryContext(Vec3 pos, Vec3 velocity) {
		LaserGeometry geometry = laserGeometry(tickData().blockHit);
		var callback = ProjectileCallbackContext.laser(ProjectileCallbackContext.Kind.EXPIRY, this,
				beamStart(), velocity, geometry.movementStart(), geometry.movementEnd(),
				geometry.direction(), velocity.length(), geometry.start(), geometry.end(),
				geometry.clippedEnd(), null, null, null);
		return callback.asExpiry(pos, velocity);
	}

	/** DISCARD at a wall removes only the blocked suffix and must not trigger on_expiry later. */
	public void suppressExpiryAction() {
		expiryActionConsumed = true;
	}

	private void executeEntityHitAction(
			dev.xkmc.youkaishomecoming.content.spell.spellcard.TrailAction action,
			SpellHitContext hitContext) {
		CardHolder holder = getOwner() instanceof CardHolder h ? h : null;
		if (holder != null) action.executeEntityHit(holder, hitContext);
		else action.executeEntityHit(hitContext);
	}

	private void executeBlockHitAction(
			dev.xkmc.youkaishomecoming.content.spell.spellcard.TrailAction action,
			SpellHitContext hitContext) {
		CardHolder holder = getOwner() instanceof CardHolder h ? h : null;
		if (holder != null) action.executeBlockHit(holder, hitContext);
		else action.executeBlockHit(hitContext);
	}

	private SpellHitContext createBlockHitContext(BlockHitResult hit, LaserGeometry geometry) {
		Vec3 normal = new Vec3(hit.getDirection().getStepX(), hit.getDirection().getStepY(), hit.getDirection().getStepZ());
		Vec3 incoming = tickData().incomingMovementOr(getDeltaMovement());
		return SpellHitContext.laserHit(this, SpellHitContext.HitType.BLOCK,
				beamStart(), incoming, geometry.movementStart(), geometry.movementEnd(),
				geometry.direction(), geometry.start(), geometry.end(), geometry.clippedEnd(),
				hit.getLocation(), normal, null);
	}

	private SpellHitContext createEntityHitContext(Entity entity, LaserGeometry geometry) {
		Vec3 hitPos = closestPointOnSegment(entity.getBoundingBox().getCenter(), geometry.start(), geometry.clippedEnd());
		Vec3 incoming = tickData().incomingMovementOr(getDeltaMovement());
		return SpellHitContext.laserHit(this, SpellHitContext.HitType.ENTITY,
				beamStart(), incoming, geometry.movementStart(), geometry.movementEnd(),
				geometry.direction(), geometry.start(), geometry.end(), geometry.clippedEnd(),
				hitPos, Vec3.ZERO, entity);
	}

	/** @return true when the laser was removed and collision processing must stop. */
	private boolean applyLaserHitDisposition(LaserHitDispositionEffect effect, SpellHitContext hitContext) {
		return switch (effect) {
			case KEEP, UNRESOLVED -> false;
			case DISCARD -> {
				suppressExpiryAction();
				tickData().removed = true;
				markErased(false);
				yield true;
			}
			case EXPIRE -> {
				tickData().removed = true;
				expireLaserNow(hitContext);
				yield true;
			}
		};
	}

	private LaserGeometry laserGeometry(@Nullable BlockHitResult blockHit) {
		Vec3 direction = getForward();
		Vec3 start = beamStart();
		Vec3 end = start.add(direction.scale(length));
		Vec3 clippedEnd = blockHit == null ? end : blockHit.getLocation();
		Vec3 movementStart = beamStartAt(tickData().moveSrc == null ? position() : tickData().moveSrc);
		Vec3 movementEnd = beamStartAt(tickData().movementEndOr(position()));
		return new LaserGeometry(direction, start, end, clippedEnd, movementStart, movementEnd);
	}

	private static Vec3 closestPointOnSegment(Vec3 point, Vec3 start, Vec3 end) {
		Vec3 segment = end.subtract(start);
		double lengthSqr = segment.lengthSqr();
		if (lengthSqr < 1.0e-12) return start;
		double t = Math.max(0, Math.min(1, point.subtract(start).dot(segment) / lengthSqr));
		return start.add(segment.scale(t));
	}

	private record LaserGeometry(Vec3 direction, Vec3 start, Vec3 end, Vec3 clippedEnd,
			Vec3 movementStart, Vec3 movementEnd) {
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		var src = beamStart();
		return new AABB(src, src.add(getForward().scale(length))).inflate(getBbWidth() / 2f);
	}

	public void addAdditionalSaveData(CompoundTag nbt) {
		super.addAdditionalSaveData(nbt);
		nbt.put("auto-serial", Objects.requireNonNull(TagCodec.toTag(new CompoundTag(), this)));
		nbt.putBoolean("ExpiryActionConsumed", expiryActionConsumed);
	}

	public void readAdditionalSaveData(CompoundTag nbt) {
		super.readAdditionalSaveData(nbt);
		if (nbt.contains("auto-serial")) {
			Wrappers.run(() -> TagCodec.fromTag(nbt.getCompound("auto-serial"), getClass(), this, (f) -> true));
		}
		expiryActionConsumed = nbt.getBoolean("ExpiryActionConsumed");
	}

	@Override
	public void writeSpawnData(FriendlyByteBuf buffer) {
		super.writeSpawnData(buffer);
		PacketCodec.to(buffer, this);
	}

	@Override
	public void readSpawnData(FriendlyByteBuf data) {
		super.readSpawnData(data);
		PacketCodec.from(data, getClass(), Wrappers.cast(this));
		// Spawn packets carry only the current rotation, not the previous render
		// tick's. Sync the old rotation so partial-tick interpolation and angle
		// unwrapping start from the actual spawn direction instead of 0°.
		xRotO = getXRot();
		yRotO = getYRot();
	}

	@Override
	public boolean isValid() {
		return !isErased() && tickCount < life;
	}

}
