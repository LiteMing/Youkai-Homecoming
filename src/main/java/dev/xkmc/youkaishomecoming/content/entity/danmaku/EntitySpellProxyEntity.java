package dev.xkmc.youkaishomecoming.content.entity.danmaku;

import dev.xkmc.fastprojectileapi.collision.UserCacheHolder;
import dev.xkmc.fastprojectileapi.entity.EntityCachingUser;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.fastprojectileapi.render.virtual.DanmakuManager;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlService;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntimeHost;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import dev.xkmc.youkaishomecoming.init.registrate.YHEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A general-purpose spell proxy entity that can attach to any entity and drive a
 * {@link SpellRuntime}, emitting virtual danmaku on behalf of that entity.
 * <p>
 * Use cases:
 * <ul>
 *   <li>"Ender Dragon that casts spell cards" - attach to an EnderDragon</li>
 *   <li>Spell trap blocks - spawn without a host at a fixed position</li>
 *   <li>Any custom entity that needs danmaku abilities without implementing SpellRuntimeHost</li>
 * </ul>
 * <p>
 * Unlike {@link DanmakuProxyEntity} (which is player-bound), this proxy:
 * <ul>
 *   <li>Follows any entity's position (or stays fixed for block traps)</li>
 *   <li>Sends danmaku packets to players tracking the <em>host</em> entity</li>
 *   <li>Selects targets automatically (nearest hostile player for non-player hosts)
 *       or follows a player host's look ray</li>
 * </ul>
 */
public class EntitySpellProxyEntity extends PathfinderMob
		implements SpellRuntimeHost, EntityCachingUser, DanmakuHostProxy {
	private static final EntityDataAccessor<Optional<UUID>> PLAYER_HOST =
			SynchedEntityData.defineId(EntitySpellProxyEntity.class, EntityDataSerializers.OPTIONAL_UUID);
	@Override
	public boolean isOwnedBy(@Nullable Player player) {
		return player != null && entityData.get(PLAYER_HOST).filter(player.getUUID()::equals).isPresent();
	}

	// ==================== Virtual danmaku infrastructure ====================

	private final VirtualDanmakuHolder danmakuHolder = new VirtualDanmakuHolder();
	@Nullable
	private LivingEntity drainingSource;

	/** Keep only emitted danmaku alive, independently of the source's death animation. */
	@Nullable
	public static EntitySpellProxyEntity drainRemaining(LivingEntity source, VirtualDanmakuHolder holder) {
		if (!(source.level() instanceof ServerLevel level)) return null;
		SpellRuntime sourceRuntime = source instanceof SpellRuntimeHost host ? host.getSpellRuntime() : null;
		if (holder.isEmpty() && (sourceRuntime == null || !sourceRuntime.hasPendingHoldActions())) return null;
		var proxy = new EntitySpellProxyEntity(YHEntities.ENTITY_SPELL_PROXY.get(), level);
		proxy.drainingSource = source;
		proxy.syncPlayerHost(source);
		if (source instanceof SpellRuntimeHost host) {
			proxy.setTarget(host.targetEntity());
			proxy.runtime = host.getSpellRuntime();
		}
		proxy.copyHostTransform(source);
		if (level.addFreshEntity(proxy)) {
			holder.transferTo(proxy.danmakuHolder);
			return proxy;
		}
		holder.cleanup(source);
		return null;
	}

	// ==================== Host binding ====================

	@Nullable
	private UUID hostId;
	@Nullable
	private Entity hostEntity;
	private boolean destroyWhenHostDies = true;

	// ==================== Target tracking ====================

	@Nullable
	private UUID targetId;
	@Nullable
	private LivingEntity targetCache;
	@Nullable
	private Vec3 targetPos;
	/** Command-bound proxies follow their host Mob's aggro instead of auto-selecting a player. */
	@SerialClass.SerialField
	private boolean followHostAggro;

	// ==================== Spell driving ====================

	@Nullable
	private SpellRuntime runtime;
	private int spellTickCount = 0;
	private int maxDuration = -1;
	@Nullable
	private java.util.function.Consumer<dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity> onShooterSpawned;
	private boolean clearShooterDanmakuOnDiscard;

	// ==================== Constructor ====================

	public EntitySpellProxyEntity(EntityType<? extends EntitySpellProxyEntity> type, Level level) {
		super(type, level);
		this.setInvisible(true);
		this.setSilent(true);
		this.setNoGravity(true);
		this.noPhysics = true;
	}

	@Override
	protected void defineSynchedData() {
		super.defineSynchedData();
		entityData.define(PLAYER_HOST, Optional.empty());
	}

	private void syncPlayerHost(@Nullable Entity host) {
		entityData.set(PLAYER_HOST, host instanceof Player player ? Optional.of(player.getUUID()) : Optional.empty());
	}

	public static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 20.0);
	}

	// ==================== Initialization ====================

	/**
	 * Attach this proxy to a host entity. The proxy will follow the host's position.
	 */
	public void attachTo(Entity host, SpellDefinition definition, int duration,
						  @Nullable LivingEntity target) {
		this.hostId = host.getUUID();
		this.hostEntity = host;
		syncPlayerHost(host);
		this.maxDuration = duration;
		this.runtime = new SpellRuntime(definition);
		this.runtime.reset();
		this.spellTickCount = 0;
		setTarget(target);

		copyHostTransform(host);
	}

	/**
	 * Spawn this proxy at a fixed position for block traps.
	 * No host entity: the proxy stays at the given position.
	 */
	public void spawnAtPosition(Vec3 position, float yRot, SpellDefinition definition,
								 int duration, @Nullable LivingEntity target) {
		spawnAtPosition(position, yRot, 0, definition, duration, target);
	}

	/**
	 * Spawn this proxy at a fixed position with an explicit rotation.
	 */
	public void spawnAtPosition(Vec3 position, float yRot, float xRot, SpellDefinition definition,
								 int duration, @Nullable LivingEntity target) {
		this.hostId = null;
		this.hostEntity = null;
		this.maxDuration = duration;
		this.runtime = new SpellRuntime(definition);
		this.runtime.reset();
		this.spellTickCount = 0;
		setTarget(target);

		this.moveTo(position);
		this.setYRot(yRot);
		this.setXRot(xRot);
		this.setYHeadRot(yRot);
	}

	public void setDestroyWhenHostDies(boolean value) {
		this.destroyWhenHostDies = value;
	}

	public void setFollowHostAggro(boolean value) {
		this.followHostAggro = value;
	}

	public void setOnShooterSpawned(
			@Nullable java.util.function.Consumer<dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity> callback) {
		this.onShooterSpawned = callback;
	}

	public void setClearShooterDanmakuOnDiscard(boolean value) {
		this.clearShooterDanmakuOnDiscard = value;
	}

	@Nullable
	public Entity attachedHost() {
		if (drainingSource != null) return drainingSource;
		if (hostEntity == null && hostId != null) {
			resolveHost();
		}
		return hostEntity;
	}

	public boolean isFixedPositionProxy() {
		return drainingSource == null && hostId == null && hostEntity == null;
	}

	public void setTarget(@Nullable LivingEntity target) {
		if (target == null || !GrazeHelper.canReceiveDanmaku(target)) {
			targetId = null;
			targetCache = null;
			targetPos = null;
			return;
		}
		targetId = target.getUUID();
		targetCache = target;
		targetPos = target.position().add(0, target.getBbHeight() / 2, 0);
	}

	// ==================== Core tick ====================

	@Override
	public void tick() {
		this.baseTick();
		if (level().isClientSide()) return;

		if (drainingSource != null) {
			refreshTarget();
			// Only callbacks belonging to emitted projectiles may continue; no cast loop.
			DanmakuManager.setTrackingOverride(this);
			try {
				if (runtime != null) runtime.tickDelayed(this);
			} finally {
				DanmakuManager.flushErases();
				DanmakuManager.setTrackingOverride(null);
			}
			danmakuHolder.tickDanmaku(this, drainingSource);
			if (danmakuHolder.isEmpty() && (runtime == null || !runtime.hasPendingHoldActions())) discard();
			return;
		}

		if (!validateHost()) {
			return;
		}

		// Follow host position
		if (hostEntity != null) {
			copyHostTransform(hostEntity);
		}

		if (followHostAggro) {
			LivingEntity aggro = hostEntity instanceof Mob mob ? mob.getTarget() : null;
			if (aggro != targetCache) {
				if (targetCache != null) eraseAllDanmaku(null);
				setTarget(aggro);
			}
			// A command-bound spell is dormant until the host actually has an
			// aggro target. Do not auto-select a nearby player or advance its phases.
			if (targetCache == null) return;
		}

		// Refresh target tracking
		refreshTarget();

		// Auto-select target if none set
		if (!followHostAggro && (targetCache == null || !targetCache.isAlive())) {
			autoSelectTarget();
		}

		// Drive the spell runtime
		if (runtime != null) {
			// Stop ordinary phase actions at the fixed duration while retaining the
			// proxy for persistent hold-release callbacks.
			if (SpellProxyLifecycle.castLoopActive(maxDuration, spellTickCount, runtime.isFinished())) {
				runtime.tick(this);
			} else {
				runtime.tickDelayed(this);
			}
			applySpellMovement();
			tickDanmaku();
		}

		// Check for completion
		spellTickCount++;
		boolean runtimeFinished = runtime != null && runtime.isFinished();
		boolean pendingHold = runtime != null && runtime.hasPendingHoldActions();
		if (SpellProxyLifecycle.shouldCleanup(maxDuration, spellTickCount, runtimeFinished, pendingHold)) {
			cleanup();
		}
	}

	private boolean validateHost() {
		if (hostEntity == null && hostId != null) {
			resolveHost();
		}
		if (hostEntity == null) {
			if (hostId == null) {
				return true;
			}
			if (destroyWhenHostDies) {
				cleanup();
				return false;
			}
			hostId = null;
			return true;
		}
		boolean dying = hostEntity instanceof LivingEntity living && living.deathTime > 0;
		if (!hostEntity.isRemoved() && hostEntity.isAlive() && !dying) {
			return true;
		}
		if (destroyWhenHostDies) {
			cleanup();
			return false;
		}
		hostEntity = null;
		hostId = null;
		return true;
	}

	private void resolveHost() {
		if (hostId == null || !(level() instanceof ServerLevel sl)) return;
		Entity entity = sl.getEntity(hostId);
		if (entity != null && entity.isAlive() && !entity.isRemoved()) {
			hostEntity = entity;
			syncPlayerHost(entity);
		}
	}

	private void copyHostTransform(Entity host) {
		this.moveTo(host.position());
		this.setYRot(host.getYRot());
		this.setXRot(host.getXRot());
		this.setYHeadRot(host instanceof LivingEntity le ? le.getYHeadRot() : host.getYRot());
	}

	private void autoSelectTarget() {
		if (!(level() instanceof ServerLevel)) return;
		// A player-hosted proxy follows the player's current look ray. Selecting the
		// nearest player here would make target-dependent aim differ between /proxy
		// casts and ordinary player casts.
		if (hostEntity instanceof Player) return;
		Vec3 searchCenter = hostEntity != null ? hostEntity.position() : position();
		AABB searchBox = AABB.ofSize(searchCenter, 64, 64, 64);
		List<Player> players = level().getEntitiesOfClass(Player.class, searchBox,
				this::canAutoTarget);
		if (!players.isEmpty()) {
			Player nearest = null;
			double bestDistSq = Double.MAX_VALUE;
			for (Player p : players) {
				double distSq = p.distanceToSqr(searchCenter);
				if (distSq < bestDistSq) {
					bestDistSq = distSq;
					nearest = p;
				}
			}
			if (nearest != null) {
				setTarget(nearest);
			}
		}
	}

	private boolean canAutoTarget(Player player) {
		if (!player.isAlive() || !player.isAddedToWorld() || player.isSpectator()
				|| !GrazeHelper.canReceiveDanmaku(player)) return false;
		if (player == hostEntity) return false;
		return !(hostEntity instanceof LivingEntity owner) || !owner.isAlliedTo(player);
	}

	private void refreshTarget() {
		if (targetCache != null) {
			if (targetCache.isAlive() && GrazeHelper.canReceiveDanmaku(targetCache)) {
				targetPos = targetCache.position().add(0, targetCache.getBbHeight() / 2, 0);
				return;
			} else {
				targetId = null;
				targetCache = null;
			}
		}
		if (targetId == null) {
			targetPos = hostEntity instanceof Player player
				? GrazeHelper.getAimTarget(player, center()) : null;
			return;
		}
		if (!(level() instanceof ServerLevel sl)) return;
		var entity = sl.getEntity(targetId);
		if (entity instanceof LivingEntity le && le.isAlive() && GrazeHelper.canReceiveDanmaku(le)) {
			targetCache = le;
			targetPos = le.position().add(0, le.getBbHeight() / 2, 0);
		} else {
			targetId = null;
			targetPos = null;
		}
	}

	// ==================== Virtual danmaku methods ====================

	@Override
	public void shoot(Entity danmaku) {
		if (drainingSource != null && danmaku instanceof SimplifiedProjectile projectile) {
			projectile.retainOwnerAfterRemoval();
		}
		if (danmaku instanceof ItemDanmakuEntity e) {
			if (e.afterExpiry != null) {
				e.afterExpiry.setup(this);
			}
		}
		if (danmaku instanceof ItemLaserEntity e) {
			if (e.afterExpiry != null) {
				e.afterExpiry.setup(this);
			}
		}
		if (danmaku instanceof dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity shooter
				&& clearShooterDanmakuOnDiscard) {
			shooter.setDanmakuDeathMode(DanmakuDeathMode.CLEAR);
		}
		if (!danmakuHolder.shoot(danmaku)) {
			SpellRuntimeHost.super.shoot(danmaku);
			if (danmaku instanceof dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity shooter
					&& onShooterSpawned != null && shooter.isAddedToWorld()) {
				onShooterSpawned.accept(shooter);
			}
		}
	}

	private void tickDanmaku() {
		// Use host as tracking target so packets go to players watching the host
		danmakuHolder.tickDanmaku(trackingHost(), shooter());
	}

	public void eraseAllDanmaku(@Nullable Player player) {
		danmakuHolder.eraseAllDanmaku(trackingHost(), player);
	}

	public int eraseAllDanmakuAndCount(@Nullable Player player) {
		return danmakuHolder.eraseAllDanmakuAndCount(trackingHost(), player);
	}

	public int eraseDanmakuInRadius(Vec3 center, double radius, @Nullable Player player) {
		return danmakuHolder.eraseDanmakuInRadius(trackingHost(), center, radius, player);
	}

	public void countDanmakuInFrustum(dev.xkmc.youkaishomecoming.compat.exposure.DanmakuFrustum frustum, int limit, dev.xkmc.youkaishomecoming.compat.exposure.EraseResult result) {
		danmakuHolder.countDanmakuInFrustum(trackingHost(), frustum, limit, result, getSpellDefinitionId());
	}

	public void eraseDanmakuInFrustum(dev.xkmc.youkaishomecoming.compat.exposure.DanmakuFrustum frustum, @Nullable Player player, int limit) {
		danmakuHolder.eraseDanmakuInFrustum(trackingHost(), frustum, player, limit);
	}

	private LivingEntity trackingHost() {
		return hostEntity instanceof LivingEntity le && !le.isRemoved() ? le : this;
	}

	/**
	 * The entity whose spell created the projectiles. During death draining the
	 * proxy is only a packet-tracking and ticking host; it must not replace the
	 * original caster for ownership, damage attribution, or combat cleanup.
	 */
	private LivingEntity sourceEntity() {
		return drainingSource != null ? drainingSource : trackingHost();
	}

	@Override
	public int activeDanmakuCount() {
		return danmakuHolder.activeProjectileCount();
	}

	// ==================== LivingCardHolder implementation ====================

	@Override
	public LivingEntity self() {
		return sourceEntity();
	}

	@Override
	public LivingEntity shooter() {
		return sourceEntity();
	}

	@Override
	public double casterPower() {
		Entity host = attachedHost();
		return host instanceof Player player ? GrazeHelper.getEffectivePowerLevel(player) : 0;
	}

	@Nullable
	@Override
	public LivingEntity owner() {
		return sourceEntity();
	}

	@Nullable
	@Override
	public SpellRuntime getSpellRuntime() {
		return runtime;
	}

	@Override
	public void setSpellRuntime(@Nullable SpellRuntime runtime) {
		this.runtime = runtime;
	}

	@Override
	public void eraseDanmaku(@Nullable Player player) {
		eraseAllDanmaku(player);
	}

	@Override
	public void syncSpellState() {
	}

	@Override
	public boolean isBossHost() {
		return false;
	}

	@Override
	public @Nullable LivingEntity targetEntity() {
		LivingEntity locked = hostEntity instanceof Player player ? ClassicControlService.getSpellAimTarget(player) : null;
		if (locked != null) return locked;
		return targetCache;
	}

	@Override
	public @Nullable Vec3 target() {
		LivingEntity locked = hostEntity instanceof Player player ? ClassicControlService.getSpellAimTarget(player) : null;
		if (locked != null) return locked.getEyePosition();
		return targetPos;
	}

	@Override
	public float getDamage(YHDanmaku.IDanmakuType type) {
		return type.damage();
	}

	@Override
	public UserCacheHolder entityCache() {
		return danmakuHolder.entityCache();
	}

	// ==================== Lifecycle ====================

	public void cleanup() {
		eraseAllDanmaku(null);
		this.discard();
	}

	@Override
	public void remove(RemovalReason reason) {
		clearTemporarySpellCircle();
		if (!danmakuHolder.isEmpty()) {
			eraseAllDanmaku(null);
		}
		super.remove(reason);
	}

	public boolean isFinished() {
		if (isRemoved()) return true;
		if (drainingSource != null) {
			return danmakuHolder.isEmpty() && (runtime == null || !runtime.hasPendingHoldActions());
		}
		boolean runtimeFinished = runtime != null && runtime.isFinished();
		boolean pendingHold = runtime != null && runtime.hasPendingHoldActions();
		return SpellProxyLifecycle.isFinished(maxDuration, spellTickCount,
				runtimeFinished, pendingHold, danmakuHolder.isEmpty());
	}

	// ==================== Entity properties ====================

	@Override
	protected void registerGoals() {
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean canBeCollidedWith() {
		return false;
	}

	@Override
	public boolean canBeHitByProjectile() {
		return false;
	}

	@Override
	public boolean isInvulnerableTo(DamageSource source) {
		return true;
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean isNoGravity() {
		return true;
	}

	@Override
	public boolean isInvisible() {
		return true;
	}

	@Override
	public boolean isInvisibleTo(Player player) {
		return true;
	}

	@Override
	public boolean removeWhenFarAway(double distanceToClosestPlayer) {
		return false;
	}

	// ==================== Serialization ====================

	@Override
	public void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		if (hostId != null) {
			tag.putUUID("Host", hostId);
		}
		if (targetId != null) {
			tag.putUUID("Target", targetId);
		}
		tag.putBoolean("DestroyWhenHostDies", destroyWhenHostDies);
	}

	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		if (tag.hasUUID("Host")) {
			hostId = tag.getUUID("Host");
		}
		if (tag.hasUUID("Target")) {
			targetId = tag.getUUID("Target");
		}
		destroyWhenHostDies = !tag.contains("DestroyWhenHostDies") || tag.getBoolean("DestroyWhenHostDies");
	}
}
