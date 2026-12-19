package dev.xkmc.youkaishomecoming.content.spell.shooter;

import dev.xkmc.fastprojectileapi.collision.EntityStorageHelper;
import dev.xkmc.fastprojectileapi.entity.ProjectileMovement;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public abstract class ProjectileHealthEntity extends BaseHealthEntity {

	protected ProjectileHealthEntity(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	public abstract int lifetime();

	/** Query availability without creating a chunk. Client previews own their local shooter pool. */
	public static boolean canOccupyPosition(Level level, Vec3 position) {
		if (!Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)) return false;
		BlockPos block = BlockPos.containing(position);
		if (!Level.isInSpawnableBounds(block)) return false;
		return !(level instanceof ServerLevel server) || server.hasChunk(block.getX() >> 4, block.getZ() >> 4)
				&& server.isPositionEntityTicking(block);
	}

	@Override
	public void tick() {
		if (isRemoved()) return;
		if (level() instanceof ServerLevel && !canOccupyPosition(level(), position())) {
			discard();
			return;
		}
		super.tick();
		if (isRemoved()) return;
		if (tickCount >= lifetime()) {
			if (!level().isClientSide()) {
				discard();
			}
		} else {
			projectileMove();
			if (!isRemoved() && level() instanceof ServerLevel server
					&& (!canOccupyPosition(server, position())
					|| isAddedToWorld() && !EntityStorageHelper.isTicking(server, this))) {
				discard();
			}
		}
	}

	protected void projectileMove() {
		if (level().isClientSide() && lerpSteps > 0) {
			// Move toward the latest server position once. Predict only on ticks
			// without a correction so velocity is not added to a corrected step.
			double weight = 1.0 / lerpSteps--;
			setPos(Mth.lerp(weight, getX(), lerpX), Mth.lerp(weight, getY(), lerpY), Mth.lerp(weight, getZ(), lerpZ));
			setYRot(getYRot() + (float) (Mth.wrapDegrees(lerpYRot - getYRot()) * weight));
			setXRot((float) Mth.lerp(weight, getXRot(), lerpXRot));
			return;
		}
		ProjectileMovement movement = updateVelocity(getDeltaMovement(), position());
		Vec3 destination = position().add(movement.vec());
		// Forge setPos synchronously loads the destination chunk for world entities.
		// Reject the final mover output before changing position or section membership.
		if (!canOccupyPosition(level(), destination)) {
			if (!level().isClientSide()) discard();
			return;
		}
		setDeltaMovement(movement.vec());
		updateRotation(movement.rot());
		setPos(destination);
	}

	protected ProjectileMovement updateVelocity(Vec3 vec, Vec3 pos) {
		return ProjectileMovement.of(vec);
	}

	public boolean shouldRenderAtSqrDistance(double pDistance) {
		double d0 = getBoundingBox().getSize() * 4;
		if (Double.isNaN(d0)) d0 = 4;
		d0 *= 64;
		return pDistance < d0 * d0;
	}

	public void lerpMotion(double pX, double pY, double pZ) {
		setDeltaMovement(pX, pY, pZ);
		if (xRotO == 0.0F && yRotO == 0.0F) {
			double d0 = Math.sqrt(pX * pX + pZ * pZ);
			setXRot((float) -(Mth.atan2(pY, d0) * Mth.RAD_TO_DEG));
			setYRot((float) -(Mth.atan2(pX, pZ) * Mth.RAD_TO_DEG));
			xRotO = getXRot();
			yRotO = getYRot();
			moveTo(getX(), getY(), getZ(), getYRot(), getXRot());
		}

	}

	public Vec3 rot() {
		return new Vec3(getXRot() * Mth.DEG_TO_RAD, getYRot() * Mth.DEG_TO_RAD, 0);
	}

	protected void updateRotation(Vec3 rot) {
		setXRot(lerpRotation(xRotO, (float) (rot.x * Mth.RAD_TO_DEG)));
		setYRot(lerpRotation(yRotO, (float) (rot.y * Mth.RAD_TO_DEG)));
	}

	protected static float lerpRotation(float pCurrentRotation, float pTargetRotation) {
		while (pTargetRotation - pCurrentRotation < -180.0F) {
			pCurrentRotation -= 360.0F;
		}

		while (pTargetRotation - pCurrentRotation >= 180.0F) {
			pCurrentRotation += 360.0F;
		}

		return Mth.lerp(0.2F, pCurrentRotation, pTargetRotation);
	}

}
