package dev.xkmc.youkaishomecoming.content.entity.youkai;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.List;
import java.util.function.BooleanSupplier;

public class YoukaiAttackGoal<T extends YoukaiEntity> extends Goal {

	protected final T youkai;
	private int meleeTime;
	private int shootTime;
	private final BooleanSupplier stationary;
	private boolean priorNoGravity;

	public YoukaiAttackGoal(T youkai) {
		this(youkai, () -> false);
	}

	public YoukaiAttackGoal(T youkai, BooleanSupplier stationary) {
		this.youkai = youkai;
		this.stationary = stationary;
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
	}

	public boolean canUse() {
		if (stationary.getAsBoolean()) return false;
		LivingEntity livingentity = youkai.getTarget();
		return livingentity != null && livingentity.isAlive() && youkai.canAttack(livingentity);
	}

	public void start() {
		meleeTime = 10;
		shootTime = 20;
		youkai.setAggressive(true);
		priorNoGravity = youkai.isNoGravity();
		youkai.setFlying();
	}

	public void stop() {
		youkai.setAggressive(false);
		if (!stationary.getAsBoolean()) {
			youkai.setWalking();
		} else if (!youkai.isFlightControlled() && !youkai.isSpellMovementControlled()
				&& !youkai.isSleeping() && !youkai.isBeaten()) {
			youkai.setWalking();
			youkai.setNoGravity(priorNoGravity);
		}
	}

	public boolean requiresUpdateEveryTick() {
		return true;
	}

	public void tick() {
		youkai.setAggressive(true);
		if (shootTime > 0) {
			shootTime--;
		}
		if (meleeTime > 0) {
			meleeTime--;
		}
		if (specialAction()) {
			return;
		}
		LivingEntity target = youkai.getTarget();
		if (target == null)
			return;
		boolean sight = youkai.getSensing().hasLineOfSight(target);
		double dist = youkai.distanceToSqr(target);
		double follow = getShootRange();
		double range = Math.min(follow, youkai.getStopRange());

		// 应用移动控制器
		if (applyMovementController(target, sight, dist)) {
			// 控制器处理了移动，只需要看向目标
			if (dist < follow * follow) {
				youkai.getLookControl().setLookAt(target, 10.0F, 10.0F);
			}
		} else if (youkai.isSpellMovementControlled()) {
			// Yield navigation cleanly when a spell card drives caster movement.
			youkai.getNavigation().stop();
		} else {
			// 默认移动逻辑
			if (!sight) {
				if (dist < follow * follow && youkai.getNavigation().isDone()) {
					youkai.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), 1.0D);
				}
			}
			if (sight && dist * 2 < range * range) {
				youkai.getNavigation().stop();
			}
			if (dist > range * range && youkai.getNavigation().isDone()) {
				youkai.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), 2.0D);
			}
		}

		if (dist < follow * follow) {
			if (youkai.spellCard == null)
				attack(target, dist, sight);
			youkai.getLookControl().setLookAt(target, 10.0F, 10.0F);
		}
	}

	/**
	 * 应用移动控制器
	 *
	 * @return 如果控制器处理了移动返回 true
	 */
	protected boolean applyMovementController(LivingEntity target, boolean sight, double distSqr) {
		return false;
	}

	protected void attack(LivingEntity target, double dist, boolean sight) {
		double melee = getMeleeRange();
		if (sight && dist < melee * melee) {
			if (meleeTime <= 0) {
				meleeTime = 20;
				meleeAttack(target);
			}
		}
		if (shootTime <= 0) {
			shootTime = shoot(target, youkai.targets.getTargets());
		}
	}

	protected void meleeAttack(LivingEntity target) {
		youkai.doHurtTarget(target);
	}

	protected boolean specialAction() {
		return false;
	}

	protected int shoot(LivingEntity target, List<LivingEntity> all) {
		return 20;
	}

	protected double getMeleeRange() {
		return 2;
	}

	public double getShootRange() {
		return youkai.getAttributeValue(Attributes.FOLLOW_RANGE);
	}
}
