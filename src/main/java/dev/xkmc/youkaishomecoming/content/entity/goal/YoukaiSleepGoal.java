package dev.xkmc.youkaishomecoming.content.entity.goal;

import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

public final class YoukaiSleepGoal extends Goal {
	private static final int RETRY_TICKS = 40;
	private final YoukaiEntity youkai;
	@Nullable private BedAssignment activeBed;
	private long nextAttempt;

	public YoukaiSleepGoal(YoukaiEntity youkai) {
		this.youkai = youkai;
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
	}

	@Override
	public boolean canUse() {
		var assignment = youkai.getAssignedBed();
		if (!canRest(assignment)) return false;
		if (youkai.isSleeping()) return true;
		Level level = youkai.level();
		if (level.getGameTime() < nextAttempt) return false;
		nextAttempt = level.getGameTime() + RETRY_TICKS;
		if (!youkai.onGround()) return false;
		BlockPos head = assignment.bed().pos();
		BlockState state = bedHeadState(level, head);
		return isUsableBed(level, head, state) && !state.getValue(BedBlock.OCCUPIED);
	}

	@Override
	public void start() {
		activeBed = youkai.getAssignedBed();
		if (activeBed == null || youkai.isSleeping()) return;
		youkai.setWalking();
		Level level = youkai.level();
		BlockPos head = activeBed.bed().pos();
		BlockState state = bedHeadState(level, head);
		if (!isUsableBed(level, head, state) || state.getValue(BedBlock.OCCUPIED)) return;
		if (trySleep(head, state)) return;
		var approach = approachCells(level, head, state);
		if (approach.isEmpty()) return;
		var path = youkai.getNavigation().createPath(approach, 0);
		if (path != null && path.canReach()) youkai.getNavigation().moveTo(path, 1);
	}

	@Override
	public boolean canContinueToUse() {
		if (youkai.isSleeping()) return canStayAsleep();
		if (!canRest(activeBed) || !activeBed.equals(youkai.getAssignedBed())) return false;
		BlockPos head = activeBed.bed().pos();
		BlockState state = bedHeadState(youkai.level(), head);
		return isUsableBed(youkai.level(), head, state) && !state.getValue(BedBlock.OCCUPIED)
				&& (!youkai.getNavigation().isDone() || atBed(head, state));
	}

	@Override
	public void tick() {
		if (activeBed == null || youkai.isSleeping() || !youkai.onGround()) return;
		Level level = youkai.level();
		BlockPos head = activeBed.bed().pos();
		BlockState state = bedHeadState(level, head);
		if (!isUsableBed(level, head, state) || state.getValue(BedBlock.OCCUPIED)) return;
		trySleep(head, state);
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
		nextAttempt = youkai.level().getGameTime() + RETRY_TICKS;
	}

	public boolean canStayAsleep() {
		var assignment = youkai.getAssignedBed();
		if (!canRest(assignment)) return false;
		Level level = youkai.level();
		BlockPos head = assignment.bed().pos();
		if (youkai.getSleepingPos().filter(head::equals).isEmpty()) return false;
		BlockState state = bedHeadState(level, head);
		return isUsableBed(level, head, state) && state.getValue(BedBlock.OCCUPIED);
	}

	private boolean canRest(@Nullable BedAssignment assignment) {
		Level level = youkai.level();
		return assignment != null && !level.isClientSide() && level.dimensionType().hasSkyLight()
				&& assignment.bed().dimension().equals(level.dimension())
				&& assignment.isRestTime(level.getDayTime()) && youkai.canRest();
	}

	private boolean trySleep(BlockPos head, BlockState state) {
		if (!atBed(head, state)) return false;
		youkai.getNavigation().stop();
		youkai.setWalking();
		youkai.getMoveControl().setWantedPosition(youkai.getX(), youkai.getY(), youkai.getZ(), 0);
		youkai.setSprinting(false);
		youkai.setJumping(false);
		youkai.resetFlightDodge();
		youkai.startSleeping(head);
		return true;
	}

	private boolean atBed(BlockPos head, BlockState state) {
		if (!youkai.onGround()) return false;
		BlockPos cell = youkai.blockPosition();
		BlockPos foot = footOf(head, state);
		return cell.equals(head) || cell.equals(foot) || cell.getY() == head.getY()
				&& (cell.distManhattan(head) == 1 || cell.distManhattan(foot) == 1)
				&& isStandable(youkai.level(), cell);
	}

	private static Set<BlockPos> approachCells(Level level, BlockPos head, BlockState state) {
		BlockPos foot = footOf(head, state);
		Set<BlockPos> cells = new LinkedHashSet<>();
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			BlockPos byHead = head.relative(direction);
			BlockPos byFoot = foot.relative(direction);
			if (!byHead.equals(foot) && isStandable(level, byHead)) cells.add(byHead);
			if (!byFoot.equals(head) && isStandable(level, byFoot)) cells.add(byFoot);
		}
		return cells;
	}

	private static boolean isStandable(Level level, BlockPos cell) {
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

	public record BedAssignment(GlobalPos bed, boolean daytime) {
		public boolean isRestTime(long dayTime) {
			return daytime == (Math.floorMod(dayTime, 24000L) < 12000);
		}

		public CompoundTag save() {
			var tag = new CompoundTag();
			GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, bed).result().ifPresent(pos -> tag.put("bed", pos));
			tag.putBoolean("daytime", daytime);
			return tag;
		}

		@Nullable
		public static BedAssignment load(CompoundTag tag) {
			if (!tag.contains("bed")) return null;
			return GlobalPos.CODEC.parse(NbtOps.INSTANCE, tag.get("bed")).result()
					.map(bed -> new BedAssignment(bed, tag.getBoolean("daytime"))).orElse(null);
		}
	}
}
