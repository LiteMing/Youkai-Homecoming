package dev.xkmc.youkaishomecoming.content.entity.youkai;

import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;

public class MultiHurtByTargetGoal extends HurtByTargetGoal {

	private final YoukaiEntity youkai;

	public MultiHurtByTargetGoal(YoukaiEntity mob, Class<?>... ignore) {
		super(mob, ignore);
		this.youkai = mob;
	}

	@Override
	public boolean canUse() {
		return !youkai.isSleeping() && super.canUse();
	}

	@Override
	public void start() {
		youkai.targets.checkTarget();
		super.start();
	}

	@Override
	public boolean canContinueToUse() {
		if (youkai.isSleeping()) return false;
		targetMob = youkai.getTarget();
		if (targetMob == null) {
			youkai.setLastHurtByMob(null);
		}
		return super.canContinueToUse();
	}
}
