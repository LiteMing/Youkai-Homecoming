package dev.xkmc.youkaishomecoming.content.spell.certification;

import dev.xkmc.youkaishomecoming.content.entity.flight.FlightPath;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightSettings;
import dev.xkmc.youkaishomecoming.content.entity.goal.YoukaiFlightGoal;
import dev.xkmc.youkaishomecoming.content.entity.youkai.SpellCertificationEntity;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;

/** Certification supplies bounded, independently seeded plans to the shared flight executor. */
public final class CertificationFlightGoal extends YoukaiFlightGoal {

	private final SpellCertificationEntity actor;
	@Nullable private CertificationArena arena;
	@Nullable private RandomSource movementRandom;

	public CertificationFlightGoal(SpellCertificationEntity actor) {
		super(actor);
		this.actor = actor;
	}

	public void initialize(CertificationArena arena, long movementSeed) {
		this.arena = arena;
		movementRandom = RandomSource.create(movementSeed);
	}

	@Override
	protected boolean ready() {
		return super.ready() && arena != null && actor.controller() != null && actor.controller().isActive()
				&& YHModConfig.COMMON.certificationEnemyRandomMovementEnabled.get();
	}

	@Override
	protected LivingEntity combatTarget() {
		return actor.controller() == null ? null : actor.controller().author();
	}

	@Override
	protected FlightSettings combatSettings() {
		var config = YHModConfig.COMMON;
		var base = FlightSettings.defaults();
		double max = Math.min(base.maxSpeed(), config.certificationEnemyMaxSpeed.get());
		return new FlightSettings(Math.min(base.cruiseSpeed(), max), max,
				Math.min(base.maxAcceleration(), max * config.certificationEnemyAcceleration.get()),
				base.lookAhead(), base.arrivalRadius(), base.targetDistance(), base.distanceSpeedFactor(), base.facing());
	}

	@Override
	protected int combatReplanTicks() {
		var config = YHModConfig.COMMON;
		int min = config.certificationEnemyWaypointMinTicks.get();
		int max = Math.max(min, config.certificationEnemyWaypointMaxTicks.get());
		return movementRandom.nextInt(min, max + 1);
	}

	@Override
	protected boolean usesDodgeAdvice() { return false; }

	@Override
	protected boolean checksTerrainCollision() { return false; }

	@Override
	protected void attack(LivingEntity target, double distanceSquared, boolean sight) {
		// Only the submitted spell may hurt the author; never add melee or ordinary shooting.
	}

	@Override
	protected Vec3 constrainVelocity(Vec3 velocity) {
		Vec3 bounded = arena.clamp(actor.position().add(velocity), YHModConfig.COMMON.certificationEnemyBoundaryMargin.get())
				.subtract(actor.position());
		// An external teleport outside the arena must not turn boundary correction into a snap.
		return bounded.lengthSqr() > velocity.lengthSqr() ? bounded.normalize().scale(velocity.length()) : bounded;
	}

	@Override
	@Nullable
	protected FlightPath planCombat(LivingEntity target) {
		var config = YHModConfig.COMMON;
		var points = new ArrayList<Vec3>();
		Vec3 previous = actor.position();
		double minTravel = Math.max(config.certificationEnemyMinimumTravelDistance.get(), 2 * settings.arrivalRadius());
		for (int i = 0; i < 3; i++) {
			Vec3 best = null;
			for (int attempt = 0; attempt < 8; attempt++) {
				Vec3 candidate = arena.randomPoint(movementRandom, config.certificationEnemyBoundaryMargin.get());
				if (!actor.level().noCollision(actor, actor.getBoundingBox().move(candidate.subtract(actor.position())))) continue;
				if (best == null || candidate.distanceToSqr(previous) > best.distanceToSqr(previous)) best = candidate;
				if (candidate.distanceToSqr(previous) >= minTravel * minTravel) break;
			}
			if (best == null || best.distanceToSqr(previous) <= 4 * settings.arrivalRadius() * settings.arrivalRadius()) break;
			points.add(best);
			previous = best;
		}
		return points.isEmpty() ? null : new FlightPath(actor.position(), actor.getDeltaMovement(), points);
	}
}
