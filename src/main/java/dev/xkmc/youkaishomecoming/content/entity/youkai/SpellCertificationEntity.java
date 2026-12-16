package dev.xkmc.youkaishomecoming.content.entity.youkai;

import dev.xkmc.youkaishomecoming.content.entity.danmaku.IYHDanmaku;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationContactGateway;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationController;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationFlightGoal;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationState;
import dev.xkmc.youkaishomecoming.content.spell.certification.network.CertificationClientHandler;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * A single card-shaped certification target. Reuses the spell runtime and health
 * machinery, without a character model or a second, physical display item.
 * <ul>
	 *   <li>only player danmaku can deplete its spell health; normal death is disabled;</li>
 *   <li>shared flight Goal, no loot, an author-only boss bar, no persistence (shouldBeSaved false);</li>
 *   <li>danmaku only hits the creator (shouldHurt by author id, D13);</li>
 *   <li>No-Hit contacts funnel through {@link CertificationContactGateway} (D8).</li>
 * </ul>
 */
public class SpellCertificationEntity extends YoukaiEntity {

	private static final EntityDataAccessor<ItemStack> DISPLAY_CARD = SynchedEntityData.defineId(
			SpellCertificationEntity.class, EntityDataSerializers.ITEM_STACK);

	@Nullable
	private UUID authorId;
	@Nullable
	private CertificationController controller;
	private CertificationFlightGoal flightGoal;

	public SpellCertificationEntity(EntityType<? extends SpellCertificationEntity> type, Level level) {
		super(type, level);
		setNoGravity(true);
		// Waypoints prefer open space, but walls cannot pin the target in place.
		noPhysics = true;
	}

	@Override
	protected void defineSynchedData() {
		super.defineSynchedData();
		entityData.define(DISPLAY_CARD, ItemStack.EMPTY);
	}

	public ItemStack displayCard() {
		return entityData.get(DISPLAY_CARD);
	}

	public void setDisplayCard(ItemStack stack) {
		entityData.set(DISPLAY_CARD, stack.copy());
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public void push(Entity other) {
		// A certification card does not push players or other entities.
	}

	@Override
	protected void pushEntities() {
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	@Override
	public @Nullable ResourceLocation getSpellCircle() {
		return shouldShowSpellCircle() ? dev.xkmc.youkaishomecoming.init.YoukaisHomecoming.loc("ex_rumia") : null;
	}

	@Override
	public float getCircleSize(float partialTick) {
		return shouldShowSpellCircle() ? 1 : 0;
	}

	@Override
	public void knockback(double strength, double dx, double dz) {
		// the certification target never gets knocked back by player attacks
	}

	/**
	 * Must be called before addFreshEntity. movementSeed is locked at payment time
	 * and drives the dedicated waypoint RandomSource (D5).
	 */
	public void initCertification(ServerPlayer author, SpellDefinition definition, String definitionHash,
								  dev.xkmc.youkaishomecoming.content.spell.certification.CertificationQuote quote,
								  long movementSeed, boolean timeoutCompletes) {
		this.authorId = author.getUUID();
		this.controller = new CertificationController(this, author, definition, definitionHash, quote,
				movementSeed, timeoutCompletes);
		flightGoal.initialize(controller.arena(), movementSeed);
	}

	@Nullable
	public CertificationController controller() {
		return controller;
	}

	@Nullable
	public UUID authorId() {
		return authorId;
	}

	// ------------------------------------------------------------ disabled semantics

	@Override
	protected void registerGoals() {
		flightGoal = new CertificationFlightGoal(this);
		goalSelector.addGoal(5, flightGoal);
	}

	@Override
	public CertificationFlightGoal flightGoal() { return flightGoal; }

	@Override
	public boolean shouldTickSpell() {
		return controller != null && controller.isActive();
	}

	@Override
	public boolean shouldShowSpellCircle() {
		if (level().isClientSide()) {
			var state = CertificationClientHandler.getState(getId());
			return state != null && state.active();
		}
		if (controller == null) {
			return false;
		}
		return controller.state() == CertificationState.PREPARE || controller.state() == CertificationState.ACTIVE;
	}

	@Override
	public void applySpellMovement() {
		if (controller != null && spellRuntime != null) {
			controller.applySpellMovement(this, spellRuntime.getMovementDirective());
		}
	}

	@Override
	public boolean shouldHurt(LivingEntity target) {
		// certification danmaku may only hit the creator (D13)
		return target instanceof ServerPlayer p && p.getUUID().equals(authorId);
	}

	private boolean isOwnedByAuthor(DamageSource source) {
		var direct = source.getDirectEntity();
		var owner = direct instanceof net.minecraft.world.entity.projectile.Projectile projectile
				? projectile.getOwner() : null;
		return controller != null && CertificationContactGateway.caster(owner != null ? owner : source.getEntity())
				== controller.author();
	}

	@Override
	protected void actuallyHurt(DamageSource source, float amount) {
		// The certification enemy cannot be killed, but it CAN be damaged: only
		// the author's own danmaku damage counts (melee/other damage sources and
		// third-party attacks are ignored). Plain health: the spell is broken when it reaches zero.
		if (level().isClientSide || controller == null || !controller.canBeBroken()
				|| !isDanmakuDamage(source) || !isOwnedByAuthor(source)) {
			return;
		}
		if (controller.state() != dev.xkmc.youkaishomecoming.content.spell.certification.CertificationState.ACTIVE) {
			return;
		}
		if (spellRuntime != null) {
			spellRuntime.hurt(this, source, amount);
		}
		float remaining = this.getHealth() - amount;
		if (remaining > 0) {
			this.setHealth(remaining);
			return;
		}
		if (spellRuntime != null) {
			boolean next = spellRuntime.hasSpellBreakTarget();
			if (spellRuntime.triggerSpellHealthBreak(this, source)) return;
			if (next) {
				controller.onTransitionFailed();
				return;
			}
		}
		controller.onSpellBroken();
	}

	@Override
	public void spellHealthTransitionFailed() {
		if (controller != null) controller.onTransitionFailed();
	}

	@Override
	public boolean spellHealthTimeoutEndsFight() {
		return controller != null && controller.canBeBroken();
	}

	@Override
	public void settleSpellHealthTimeout() {
		if (controller != null) controller.onSpellTimeout();
	}

	private static boolean isDanmakuDamage(DamageSource source) {
		if (source.getDirectEntity() instanceof IYHDanmaku) {
			return true;
		}
		return source.is(dev.xkmc.youkaishomecoming.init.data.YHDamageTypes.DANMAKU_TYPE);
	}

	@Override
	public void die(DamageSource source) {
		// only the state machine may end a certification
	}

	@Override
	public void danmakuHitTarget(IYHDanmaku self, DamageSource source, LivingEntity target) {
		// primary contact entry is IYHDanmaku.hurtTarget (D8); this is the fallback
		// for any path that still reaches the entity gateway
		if (controller != null && target instanceof ServerPlayer p) {
			CertificationContactGateway.onCertificationContact(this, p);
		}
	}

	@Override
	public void aiStep() {
		if (!level().isClientSide() && controller != null) {
			controller.tick(this);
		}
		// The controller owns cleanup, including its short terminal display interval.
		if (controller == null || controller.isActive() || controller.isSuccess()) {
			super.aiStep();
		}
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean isPersistenceRequired() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public void remove(RemovalReason reason) {
		if (!level().isClientSide && controller != null && !isRemoved()) {
			// unified cleanup path (design doc §7): never leak virtual danmaku
			controller.abortIfUnfinished();
		}
		super.remove(reason);
	}
}
