package dev.xkmc.fastprojectileapi.entity;

import dev.xkmc.fastprojectileapi.render.virtual.DanmakuManager;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;

import javax.annotation.Nullable;
import javax.annotation.OverridingMethodsMustInvokeSuper;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public abstract class SimplifiedProjectile extends SimplifiedEntity implements TraceableEntity, IEntityAdditionalSpawnData, GrazingEntity {
	private boolean pendingVirtualMotion;

	public void requestVirtualMotionSync() { pendingVirtualMotion = true; }

	public boolean consumeVirtualMotionSync() {
		boolean pending = pendingVirtualMotion;
		pendingVirtualMotion = false;
		return pending;
	}


	@Nullable
	private UUID ownerUUID;
	@Nullable
	private Entity cachedOwner;
	private boolean retainOwnerAfterRemoval;
	private final Set<UUID> ignoredEntityIds = new HashSet<>();
	private byte virtualClockMode;

	public byte virtualClockMode() { return virtualClockMode; }

	public void setVirtualClockMode(byte mode) { virtualClockMode = mode; }

	public void snapVirtualInterpolation() {
		xOld = xo = getX();
		yOld = yo = getY();
		zOld = zo = getZ();
		xRotO = getXRot();
		yRotO = getYRot();
	}

	public SimplifiedProjectile(EntityType<?> pEntityType, Level pLevel) {
		super(pEntityType, pLevel);
	}

	public boolean canHitEntity(Entity target) {
		if (!target.canBeHitByProjectile()) {
			return false;
		} else {
			Entity entity = getOwner();
			if (entity == null || entity == target) return false;
			if (ignoresEntity(target)) return false;
			if (entity.isPassenger() || target.isPassenger()) {
				if (entity.isPassengerOfSameVehicle(target)) {
					boolean hostile = false;
					if (target instanceof LivingEntity t && entity instanceof LivingEntity owner) {
						hostile |= t.getLastHurtMob() == owner;
						hostile |= owner.getLastHurtByMob() == t;
						hostile |= t instanceof Mob tm && tm.getTarget() == owner;
						hostile |= owner instanceof Mob om && om.getTarget() == t;
					}
					return hostile;
				}
			}
			return !entity.isAlliedTo(target);
		}
	}

	public void ignoreEntity(@Nullable Entity entity) {
		if (entity != null) {
			ignoredEntityIds.add(entity.getUUID());
		}
	}

	public boolean ignoresEntity(Entity entity) {
		return ignoredEntityIds.contains(entity.getUUID());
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

	public void snapMotionAndRotation(Vec3 velocity) {
		setDeltaMovement(velocity);
		Vec3 rot = ProjectileMovement.of(velocity).rot();
		float targetXRot = (float) (rot.x * Mth.RAD_TO_DEG);
		float targetYRot = (float) (rot.y * Mth.RAD_TO_DEG);
		xRotO = targetXRot;
		yRotO = targetYRot;
		setXRot(targetXRot);
		setYRot(targetYRot);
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

	public void setOwner(@Nullable Entity pOwner) {
		if (pOwner != null) {
			ownerUUID = pOwner.getUUID();
			cachedOwner = pOwner;
		}
	}

	@Nullable
	public Entity getOwner() {
		if (cachedOwner != null && (retainOwnerAfterRemoval || !cachedOwner.isRemoved())) {
			return cachedOwner;
		} else if (ownerUUID != null && level() instanceof ServerLevel) {
			cachedOwner = ((ServerLevel) level()).getEntity(ownerUUID);
			return cachedOwner;
		} else {
			return null;
		}
	}

	/** Explicit runtime opt-in for draining projectiles; normal owner lookup is unchanged. */
	public void retainOwnerAfterRemoval() {
		retainOwnerAfterRemoval = true;
	}

	public boolean retainsOwnerAfterRemoval() {
		return retainOwnerAfterRemoval;
	}

	@OverridingMethodsMustInvokeSuper
	protected void addAdditionalSaveData(CompoundTag nbt) {
		if (ownerUUID != null) {
			nbt.putUUID("Owner", ownerUUID);
		}
		if (!ignoredEntityIds.isEmpty()) {
			ListTag ignored = new ListTag();
			for (UUID id : ignoredEntityIds) {
				CompoundTag tag = new CompoundTag();
				tag.putUUID("UUID", id);
				ignored.add(tag);
			}
			nbt.put("IgnoredEntities", ignored);
		}
		nbt.putInt("Age", tickCount);
	}

	@OverridingMethodsMustInvokeSuper
	protected void readAdditionalSaveData(CompoundTag nbt) {
		if (nbt.hasUUID("Owner")) {
			ownerUUID = nbt.getUUID("Owner");
			cachedOwner = null;
		}
		ignoredEntityIds.clear();
		if (nbt.contains("IgnoredEntities", Tag.TAG_LIST)) {
			ListTag ignored = nbt.getList("IgnoredEntities", Tag.TAG_COMPOUND);
			for (int i = 0; i < ignored.size(); i++) {
				CompoundTag tag = ignored.getCompound(i);
				if (tag.hasUUID("UUID")) {
					ignoredEntityIds.add(tag.getUUID("UUID"));
				}
			}
		}
		tickCount = nbt.getInt("Age");
	}

	@OverridingMethodsMustInvokeSuper
	@Override
	public void writeSpawnData(FriendlyByteBuf buffer) {
		buffer.writeLong(level().getGameTime() - tickCount);
		var owner = getOwner();
		buffer.writeInt(owner == null ? -1 : owner.getId());
		buffer.writeBoolean(retainOwnerAfterRemoval);
	}

	@OverridingMethodsMustInvokeSuper
	@Override
	public void readSpawnData(FriendlyByteBuf data) {
		xOld = xo = position().x;
		yOld = yo = position().y;
		zOld = zo = position().z;
		tickCount = (int) (level().getGameTime() - data.readLong());
		int id = data.readInt();
		if (id >= 0) {
			var e = level().getEntity(id);
			if (e != null) {
				setOwner(e);
			}
		}
		retainOwnerAfterRemoval = data.readBoolean();
	}

	public abstract boolean isValid();

	private boolean isErased = false;

	public final boolean isErased() {
		return isErased;
	}

	public void markErased(boolean kill) {
		if (isErased) return;
		isErased = true;
		if (isAddedToWorld()) {
			if (kill) {
				if (level().isClientSide()) poof();
				else level().broadcastEntityEvent(this, EntityEvent.POOF);
			}
			discard();
		} else if (getOwner() instanceof LivingEntity le) {
			if (!level().isClientSide()) DanmakuManager.erase(le, this, kill);
			else if (kill) poof();
		}
	}

	public void erase(LivingEntity user) {
		if (getOwner() == user) return;
		markErased(true);
	}


	public void poof() {

	}

	@Override
	public void setPosRaw(double x, double y, double z) {
		if (!isAddedToWorld() && tickCount > 0) {
			position = new Vec3(x, y, z);
			blockPosition = BlockPos.containing(position);
		} else {
			super.setPosRaw(x, y, z);
		}
	}

	@Override
	public boolean isInvisible() {
		return false;
	}

	@Override
	public boolean isInvisibleTo(Player player) {
		return true;
	}

	@Override
	public boolean isCurrentlyGlowing() {
		return false;
	}

}
