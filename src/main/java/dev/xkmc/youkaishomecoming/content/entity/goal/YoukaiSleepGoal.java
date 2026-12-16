package dev.xkmc.youkaishomecoming.content.entity.goal;

import dev.xkmc.youkaishomecoming.compat.furniture.FurnitureSleepCompat;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

public final class YoukaiSleepGoal extends Goal {
	private static final int RETRY_TICKS = 40;
	private static final int SCRIPTED_GROUND_SEARCH_RADIUS = 8;
	private final YoukaiEntity youkai;
	@Nullable private BedAssignment activeBed;
	private long nextAttempt;
	private float furnitureYaw = Float.NaN;

	public YoukaiSleepGoal(YoukaiEntity youkai) {
		this.youkai = youkai;
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
	}

	@Override
	public boolean canUse() {
		if (youkai.isSleeping()) return canStayAsleep();
		var assignment = youkai.getAssignedBed();
		if (!canRest(assignment)) return false;
		Level level = youkai.level();
		if (level.getGameTime() < nextAttempt) return false;
		nextAttempt = level.getGameTime() + RETRY_TICKS;
		if (!youkai.onGround()) return false;
		return availableBed(assignment) != null;
	}

	@Override
	public void start() {
		activeBed = youkai.getAssignedBed();
		if (activeBed == null || youkai.isSleeping()) return;
		youkai.setWalking();
		Level level = youkai.level();
		var site = availableBed(activeBed);
		if (site == null || trySleep(site)) return;
		var approach = site.approachCells(level);
		if (approach.isEmpty()) return;
		var path = youkai.getNavigation().createPath(approach, 0);
		if (path != null && path.canReach()) youkai.getNavigation().moveTo(path, 1);
	}

	@Override
	public boolean canContinueToUse() {
		if (youkai.isSleeping()) return canStayAsleep();
		if (!canRest(activeBed) || !activeBed.equals(youkai.getAssignedBed())) return false;
		var site = availableBed(activeBed);
		return site != null && (!youkai.getNavigation().isDone() || site.atBed(youkai));
	}

	@Override
	public void tick() {
		if (activeBed == null || youkai.isSleeping() || !youkai.onGround()) return;
		var site = availableBed(activeBed);
		if (site != null) trySleep(site);
	}

	@Override
	public void stop() {
		activeBed = null;
		youkai.getNavigation().stop();
		if (youkai.isSleeping()) youkai.stopSleeping();
		nextAttempt = youkai.level().getGameTime() + RETRY_TICKS;
	}

	public void onWake() {
		activeBed = null;
		furnitureYaw = Float.NaN;
		nextAttempt = youkai.level().getGameTime() + RETRY_TICKS;
	}

	public boolean canStayAsleep() {
		if (youkai.isScriptedSleeping())
			return youkai.canStartScriptedSleep() && youkai.level().noCollision(youkai,
					youkai.sleepingBounds(youkai.position(), youkai.scriptedSleepYaw()));
		var assignment = youkai.getAssignedBed();
		if (!canRest(assignment)) return false;
		if (youkai.getSleepingPos().filter(assignment.bed().pos()::equals).isEmpty()) return false;
		var site = resolve(assignment);
		if (site == null) return false;
		if (site.furniture == null) return site.vanillaOccupied;
		if (youkai.position().distanceToSqr(site.slot().position()) >= 1.0e-4
				|| FurnitureSleepCompat.playerOccupies((ServerLevel) youkai.level(), site.furniture, site.slotNumber)) return false;
		furnitureYaw = site.slot().yaw();
		return true;
	}

	/** Enter temporary sleep without a bed. Prefer the nearest safe floor and fall back to the current air position. */
	public boolean startScriptedSleep() {
		if (youkai.isScriptedSleeping()) return true;
		if (youkai.isSleeping() || !youkai.canStartScriptedSleep()) return false;
		float yaw = youkai.getYRot();
		Vec3 feet = nearestGroundPosition(yaw);
		activeBed = null;
		furnitureYaw = Float.NaN;
		youkai.getNavigation().stop();
		nextAttempt = youkai.level().getGameTime() + RETRY_TICKS;
		return youkai.startScriptedSleepAt(feet, yaw);
	}

	private Vec3 nearestGroundPosition(float yaw) {
		Level level = youkai.level();
		BlockPos origin = youkai.blockPosition();
		Vec3 nearest = null;
		double nearestDistance = Double.POSITIVE_INFINITY;
		for (int dx = -SCRIPTED_GROUND_SEARCH_RADIUS; dx <= SCRIPTED_GROUND_SEARCH_RADIUS; dx++) {
			for (int dz = -SCRIPTED_GROUND_SEARCH_RADIUS; dz <= SCRIPTED_GROUND_SEARCH_RADIUS; dz++) {
				for (int dy = -SCRIPTED_GROUND_SEARCH_RADIUS; dy <= SCRIPTED_GROUND_SEARCH_RADIUS; dy++) {
					BlockPos cell = origin.offset(dx, dy, dz);
					if (!isStandable(level, cell)) continue;
					Vec3 candidate = Vec3.atBottomCenterOf(cell);
					double distance = candidate.distanceToSqr(youkai.position());
					if (distance > SCRIPTED_GROUND_SEARCH_RADIUS * SCRIPTED_GROUND_SEARCH_RADIUS) continue;
					if (!level.noCollision(youkai, youkai.sleepingBounds(candidate, yaw))) continue;
					if (distance < nearestDistance) {
						nearestDistance = distance;
						nearest = candidate;
					}
				}
			}
		}
		return nearest == null ? youkai.position() : nearest;
	}

	/** Apply the sleep slot after vanilla AI and body rotation have ticked. */
	public void keepFurnitureFacing() {
		if (!youkai.isSleeping() || !Float.isFinite(furnitureYaw)) return;
		youkai.setYRot(furnitureYaw);
		youkai.setYHeadRot(furnitureYaw);
		youkai.setYBodyRot(furnitureYaw);
	}

	@Nullable
	private BedSite availableBed(BedAssignment assignment) {
		var site = resolve(assignment);
		if (site == null || site.vanillaOccupied) return null;
		if (site.furniture == null) return site;
		var level = (ServerLevel) youkai.level();
		if (FurnitureSleepCompat.playerOccupies(level, site.furniture, site.slotNumber)) return null;
		var bounds = new AABB(site.slot().position(), site.slot().position()).inflate(1);
		return level.getEntitiesOfClass(YoukaiEntity.class, bounds, other -> other != youkai && other.isSleeping()
				&& other.getSleepingPos().filter(site.head::equals).isPresent()
				&& other.getAssignedBed() != null && other.getAssignedBed().slot() == site.slotNumber).isEmpty() ? site : null;
	}

	@Nullable
	private BedSite resolve(BedAssignment assignment) {
		Level level = youkai.level();
		BlockPos head = assignment.bed().pos();
		if (assignment.slot() == 0) {
			BlockState state = bedHeadState(level, head);
			if (!isUsableBed(level, head, state)) return null;
			// Match LivingEntity's placement at the head of the bed.
			var anchor = Vec3.atBottomCenterOf(head).add(0, 11.0 / 16, 0);
			var bounds = youkai.sleepingBounds(anchor, state.getValue(BedBlock.FACING));
			if (level.getBlockCollisions(youkai, bounds).iterator().hasNext()) return null;
			return new BedSite(head, footOf(head, state), state.getValue(BedBlock.OCCUPIED), null, 0);
		}
		var bed = FurnitureSleepCompat.findBed(level, head);
		if (bed == null || !head.equals(bed.base()) || !bed.hash().equals(assignment.furnitureHash())
				|| assignment.slot() > bed.slots().size()) return null;
		var slot = bed.slots().get(assignment.slot() - 1);
		if (!isLoaded(level, BlockPos.containing(slot.position()))) return null;
		var bounds = youkai.sleepingBounds(slot.position(), slot.yaw());
		// Furniture markers can intentionally overlap pillows or bedding on their own model.
		var collisions = new BlockCollisions<>(level, youkai, bounds, false,
				(pos, shape) -> FurnitureSleepCompat.belongsTo(level, pos, head));
		while (collisions.hasNext()) if (!collisions.next()) return null;
		return new BedSite(head, bed.far(), false, bed, assignment.slot());
	}

	private boolean canRest(@Nullable BedAssignment assignment) {
		Level level = youkai.level();
		return assignment != null && !level.isClientSide() && level.dimensionType().hasSkyLight()
				&& assignment.bed().dimension().equals(level.dimension())
				&& assignment.isRestTime(level.getDayTime()) && youkai.canRest();
	}

	private boolean trySleep(BedSite site) {
		if (!site.atBed(youkai)) return false;
		youkai.getNavigation().stop();
		youkai.setWalking();
		youkai.getMoveControl().setWantedPosition(youkai.getX(), youkai.getY(), youkai.getZ(), 0);
		youkai.setSprinting(false);
		youkai.setJumping(false);
		youkai.resetFlightDodge();
		if (site.furniture == null) youkai.startSleeping(site.head);
		else {
			furnitureYaw = site.slot().yaw();
			youkai.startFurnitureSleep(site.head, site.slot().position(), furnitureYaw);
		}
		return true;
	}

	private record BedSite(BlockPos head, BlockPos far, boolean vanillaOccupied,
						   @Nullable FurnitureSleepCompat.Bed furniture, int slotNumber) {
		private FurnitureSleepCompat.Slot slot() {
			return furniture.slots().get(slotNumber - 1);
		}

		private boolean atBed(YoukaiEntity youkai) {
			if (!youkai.onGround()) return false;
			BlockPos cell = youkai.blockPosition();
			if (furniture == null && (cell.equals(head) || cell.equals(far))) return true;
			if (furniture != null && Math.abs(youkai.getY() - slot().position().y) <= 1
					&& FurnitureSleepCompat.belongsTo(youkai.level(), youkai.getOnPos(), head)) return true;
			return cell.getY() == head.getY() && beside(cell) && isStandable(youkai.level(), cell);
		}

		private boolean beside(BlockPos cell) {
			int dx = Math.max(0, Math.max(Math.min(head.getX(), far.getX()) - cell.getX(),
					cell.getX() - Math.max(head.getX(), far.getX())));
			int dz = Math.max(0, Math.max(Math.min(head.getZ(), far.getZ()) - cell.getZ(),
					cell.getZ() - Math.max(head.getZ(), far.getZ())));
			return dx + dz == 1;
		}

		private Set<BlockPos> approachCells(Level level) {
			Set<BlockPos> cells = new LinkedHashSet<>();
			for (BlockPos cell : BlockPos.betweenClosed(Math.min(head.getX(), far.getX()) - 1, head.getY(),
					Math.min(head.getZ(), far.getZ()) - 1, Math.max(head.getX(), far.getX()) + 1,
					head.getY(), Math.max(head.getZ(), far.getZ()) + 1)) {
				if (beside(cell) && isStandable(level, cell)) cells.add(cell.immutable());
			}
			return cells;
		}
	}

	public static boolean isStandable(Level level, BlockPos cell) {
		if (!isLoaded(level, cell) || !isLoaded(level, cell.below())) return false;
		BlockPos floor = cell.below();
		return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
				&& isClear(level, cell) && isClear(level, cell.above());
	}

	@Nullable
	public static BlockPos findBedHead(Level level, BlockPos part) {
		if (!isLoaded(level, part)) return null;
		BlockState state = level.getBlockState(part);
		if (!(state.getBlock() instanceof BedBlock)) return null;
		BlockPos head = state.getValue(BedBlock.PART) == BedPart.HEAD ? part : part.relative(state.getValue(BedBlock.FACING));
		return bedHeadState(level, head) == null ? null : head.immutable();
	}

	@Nullable
	private static BlockState bedHeadState(Level level, BlockPos head) {
		if (!isLoaded(level, head)) return null;
		BlockState state = level.getBlockState(head);
		if (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.PART) != BedPart.HEAD) return null;
		BlockPos foot = footOf(head, state);
		if (!isLoaded(level, foot)) return null;
		BlockState other = level.getBlockState(foot);
		return other.is(state.getBlock()) && other.getValue(BedBlock.PART) == BedPart.FOOT
				&& other.getValue(BedBlock.FACING) == state.getValue(BedBlock.FACING) ? state : null;
	}

	private static BlockPos footOf(BlockPos head, BlockState state) {
		return head.relative(state.getValue(BedBlock.FACING).getOpposite());
	}

	private static boolean isLoaded(Level level, BlockPos pos) {
		return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos);
	}

	private static boolean isClear(Level level, BlockPos pos) {
		return isLoaded(level, pos) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	private static boolean isUsableBed(Level level, BlockPos head, @Nullable BlockState state) {
		return state != null && isClear(level, head.above()) && isClear(level, footOf(head, state).above());
	}

	public record BedAssignment(GlobalPos bed, boolean daytime, int slot, String furnitureHash) {
		public BedAssignment(GlobalPos bed, boolean daytime) {
			this(bed, daytime, 0, "");
		}

		public boolean isRestTime(long dayTime) {
			return daytime == (Math.floorMod(dayTime, 24000L) < 12000);
		}

		public CompoundTag save() {
			var tag = new CompoundTag();
			GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, bed).result().ifPresent(pos -> tag.put("bed", pos));
			tag.putBoolean("daytime", daytime);
			if (slot > 0) {
				tag.putInt("slot", slot);
				tag.putString("furnitureHash", furnitureHash);
			}
			return tag;
		}

		@Nullable
		public static BedAssignment load(CompoundTag tag) {
			if (!tag.contains("bed")) return null;
			return GlobalPos.CODEC.parse(NbtOps.INSTANCE, tag.get("bed")).result()
					.map(bed -> new BedAssignment(bed, tag.getBoolean("daytime"),
							Math.max(0, tag.getInt("slot")), tag.getString("furnitureHash"))).orElse(null);
		}
	}
}
