package dev.xkmc.youkaishomecoming.compat.kubejs;

import dev.xkmc.youkaishomecoming.compat.furniture.FurnitureSleepCompat;
import dev.xkmc.youkaishomecoming.content.entity.goal.YoukaiSleepGoal;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Persistent bed assignments for server-side scripts and Java integrations. */
public final class YHSleepApi {
	private YHSleepApi() {}

	/** True for a loaded Youkai whose sleep API may be called from the server thread. */
	public static boolean isYoukai(Entity entity) {
		return serverYoukai(entity) != null;
	}

	/** Start temporary unassigned sleep at the nearest safe ground position, or in place if airborne. */
	public static boolean sleepNow(Entity entity) {
		var youkai = serverYoukai(entity);
		return youkai != null && youkai.startScriptedSleep();
	}

	/** Wake only a sleep started through {@link #sleepNow(Entity)}. */
	public static boolean wakeNow(Entity entity) {
		var youkai = serverYoukai(entity);
		if (youkai == null || !youkai.isScriptedSleeping()) return false;
		youkai.stopSleeping();
		return true;
	}

	public static boolean isScriptSleeping(Entity entity) {
		var youkai = serverYoukai(entity);
		return youkai != null && youkai.isScriptedSleeping();
	}

	public static boolean isSleeping(Entity entity) {
		var youkai = serverYoukai(entity);
		return youkai != null && youkai.isSleeping();
	}

	/** Accepts either half of a loaded vanilla bed or the nearest sleep slot of supported furniture. */
	public static boolean bindBed(Entity entity, int x, int y, int z, boolean daytime) {
		return bindBed(entity, x, y, z, daytime, 0);
	}

	/** A positive slot number selects a specific furniture sleep marker, in order of definition. */
	public static boolean bindBed(Entity entity, int x, int y, int z, boolean daytime, int slot) {
		var youkai = requireServerYoukai(entity);
		if (slot < 0) return false;
		var level = youkai.level();
		var pos = new BlockPos(x, y, z);
		var head = YoukaiSleepGoal.findBedHead(level, pos);
		if (head != null) {
			if (slot != 0) return false;
			youkai.setAssignedBed(new YoukaiSleepGoal.BedAssignment(GlobalPos.of(level.dimension(), head), daytime));
			return true;
		}
		var bed = FurnitureSleepCompat.findBed(level, pos);
		if (bed == null || slot > bed.slots().size()) return false;
		int selected = slot == 0 ? bed.nearest(Vec3.atCenterOf(pos), false) : slot;
		youkai.setAssignedBed(new YoukaiSleepGoal.BedAssignment(GlobalPos.of(level.dimension(), bed.base()),
				daytime, selected, bed.hash()));
		return true;
	}

	public static boolean clearBed(Entity entity) {
		var youkai = requireServerYoukai(entity);
		if (youkai.getAssignedBed() == null) return false;
		youkai.setAssignedBed(null);
		return true;
	}

	/** Returns a snapshot of the assignment, or an empty tag. */
	public static CompoundTag getBed(Entity entity) {
		var assignment = requireServerYoukai(entity).getAssignedBed();
		var result = new CompoundTag();
		if (assignment != null) {
			var bed = assignment.bed();
			result.putString("dimension", bed.dimension().location().toString());
			result.putInt("x", bed.pos().getX());
			result.putInt("y", bed.pos().getY());
			result.putInt("z", bed.pos().getZ());
			result.putBoolean("daytime", assignment.daytime());
			if (assignment.slot() > 0) result.putInt("slot", assignment.slot());
		}
		return result;
	}

	@Nullable
	private static YoukaiEntity serverYoukai(Entity entity) {
		if (!(entity instanceof YoukaiEntity youkai) || youkai.isRemoved() || youkai.level().isClientSide()
				|| youkai.getServer() == null || !youkai.getServer().isSameThread()) return null;
		return youkai;
	}

	private static YoukaiEntity requireServerYoukai(Entity entity) {
		var youkai = serverYoukai(entity);
		if (youkai == null) throw new IllegalArgumentException("Bed assignments require a loaded Youkai on the server thread");
		return youkai;
	}
}
