package dev.xkmc.youkaishomecoming.compat.furniture;

import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.goal.YoukaiSleepGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3i;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Reads the furniture's pose markers without entering its player interaction flow. */
public final class FurnitureSleepCompat {

	private static final String PACKAGE = "net.conczin.immersive_furniture.";

	private FurnitureSleepCompat() {}

	public static boolean isLoaded(Level level, BlockPos pos) {
		return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos);
	}

	public static boolean isFurniture(Level level, BlockPos pos) {
		return Access.INSTANCE != null && isLoaded(level, pos) && Access.INSTANCE.isBase(level.getBlockState(pos));
	}

	public static boolean belongsTo(Level level, BlockPos pos, BlockPos base) {
		var access = Access.INSTANCE;
		if (access == null || !isLoaded(level, pos)) return false;
		try {
			return base.equals(access.basePos(level.getBlockState(pos), pos));
		} catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
			return false;
		}
	}

	@Nullable
	public static Bed findBed(Level level, BlockPos pos) {
		var access = Access.INSTANCE;
		if (access == null || !isLoaded(level, pos)) return null;
		try {
			var state = level.getBlockState(pos);
			BlockPos base = access.basePos(state, pos);
			if (base == null || !isLoaded(level, base)) return null;
			state = level.getBlockState(base);
			if (!access.isBase(state)) return null;
			Object data = access.getData.invoke(state.getBlock(), state, level, base);
			if (data == null) return null;
			Direction facing = state.getValue(access.facing);
			Vec3 adjustment = access.subOffset(level, base);
			Vec3 origin = Vec3.atLowerCornerOf(base).add(adjustment);
			List<Slot> slots = new ArrayList<>();
			for (Object element : (List<?>) access.elements.get(data)) {
				if (access.elementType.get(element) != access.playerPoseType) continue;
				Object marker = access.playerPose.get(element);
				if (marker == null || access.pose.get(marker) != Pose.SLEEPING) continue;
				Object axes = access.getAxes.invoke(element);
				Vec3 center = rotate(vector(access.center.invoke(axes)).subtract(8, 0, 8), facing)
						.add(8, 0, 8).scale(1.0 / 16);
				Vec3 forward = rotate(vector(access.forward.invoke(axes)), facing).normalize();
				Vec3 up = rotate(vector(access.up.invoke(axes)), facing).normalize();
				// These offsets match Immersive Furniture's sleeping branch in getClosestPose.
				Vec3 offset = center.add(forward.scale(9.0 / 16)).add(up.scale(1.0 / 16));
				float yaw = access.rotation.getFloat(element) - facing.toYRot() - 90;
				if (!Double.isFinite(offset.lengthSqr()) || !Float.isFinite(yaw)) return null;
				slots.add(new Slot(center.add(origin), offset.add(origin), offset, yaw));
			}
			if (slots.isEmpty()) return null;
			var size = (Vector3i) access.size.get(data);
			var far = (BlockPos) access.getProxyPosition.invoke(null, base, facing, size.x - 1, 0, size.z - 1);
			return new Bed(base.immutable(), far, (String) access.getHash.invoke(data), List.copyOf(slots));
		} catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
			return null;
		}
	}

	public static boolean playerOccupies(ServerLevel level, Bed bed, int slot) {
		var access = Access.INSTANCE;
		for (var player : level.players()) {
			if (player.getSleepingPos().filter(bed.base()::equals).isEmpty()) continue;
			try {
				Object interaction = access.getInteraction.invoke(access.interactions, player);
				if (interaction == null) return true;
				Vec3 offset = vector(access.offset.invoke(access.interactionOffset.invoke(interaction)));
				if (bed.nearest(offset, true) == slot) return true;
			} catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
				return true;
			}
		}
		return false;
	}

	public static float sleepingYaw(LivingEntity entity) {
		if (entity instanceof YoukaiEntity youkai && youkai.isSleeping()) {
			float scriptedYaw = youkai.scriptedSleepYaw();
			if (Float.isFinite(scriptedYaw)) return scriptedYaw;
			var sleepingPos = youkai.getSleepingPos();
			if (sleepingPos.isPresent() && YoukaiSleepGoal.findBedHead(entity.level(), sleepingPos.get()) == null
					&& !isFurniture(entity.level(), sleepingPos.get())) return entity.getYRot();
		}
		return entity.getSleepingPos().filter(pos -> isFurniture(entity.level(), pos)).isPresent()
				? entity.getYRot() : Float.NaN;
	}

	private static Vec3 vector(Object value) {
		var vector = (Vector3f) value;
		return new Vec3(vector.x(), vector.y(), vector.z());
	}

	private static Vec3 rotate(Vec3 vector, Direction facing) {
		return switch (facing) {
			case SOUTH -> new Vec3(-vector.x, vector.y, -vector.z);
			case EAST -> new Vec3(-vector.z, vector.y, vector.x);
			case WEST -> new Vec3(vector.z, vector.y, -vector.x);
			default -> vector;
		};
	}

	public record Slot(Vec3 center, Vec3 position, Vec3 localOffset, float yaw) {}

	public record Bed(BlockPos base, BlockPos far, String hash, List<Slot> slots) {
		public int nearest(Vec3 point, boolean local) {
			int nearest = 0;
			double distance = Double.POSITIVE_INFINITY;
			for (int i = 0; i < slots.size(); i++) {
				Slot slot = slots.get(i);
				double candidate = point.distanceToSqr(local ? slot.localOffset : slot.center);
				if (candidate < distance) {
					nearest = i + 1;
					distance = candidate;
				}
			}
			return nearest;
		}
	}

	private static final class Access {
		@Nullable private static final Access INSTANCE = load();
		private final Class<?> baseBlock = type("block.BaseFurnitureBlock");
		private final Class<?> proxyBlock = type("block.FurnitureProxyBlock");
		private final Class<?> data = type("data.FurnitureData");
		private final Class<?> element = type("data.FurnitureData$Element");
		private final Class<?> axes = type("data.FurnitureData$ElementRotationAxes");
		private final Class<?> offsetHolder = type("block.entity.FurnitureOffsetHolder");
		private final Class<?> manager = type("InteractionManager");
		private final DirectionProperty facing = (DirectionProperty) baseBlock.getField("FACING").get(null);
		private final Method getBasePos = proxyBlock.getMethod("getBasePos", BlockState.class, BlockPos.class);
		private final Method getProxyPosition = baseBlock.getMethod("getProxyPosition", BlockPos.class, Direction.class, int.class, int.class, int.class);
		private final Method getData = baseBlock.getMethod("getData", BlockState.class, BlockGetter.class, BlockPos.class);
		private final Method getHash = data.getMethod("getHash");
		private final Field size = data.getField("size"), elements = data.getField("elements");
		private final Field elementType = element.getField("type");
		private final Object playerPoseType = type("data.FurnitureData$ElementType").getField("PLAYER_POSE").get(null);
		private final Field playerPose = element.getField("playerPose"), rotation = element.getField("rotation");
		private final Field pose = type("data.FurnitureData$PlayerPose").getField("pose");
		private final Method getAxes = element.getMethod("getRotationAxes");
		private final Method center = axes.getMethod("center"), forward = axes.getMethod("forward"), up = axes.getMethod("up");
		private final Method subX = offsetHolder.getMethod("getSubOffsetX"), subY = offsetHolder.getMethod("getSubOffsetY"), subZ = offsetHolder.getMethod("getSubOffsetZ");
		private final Object interactions = manager.getField("INSTANCE").get(null);
		private final Method getInteraction = manager.getMethod("getInteraction", LivingEntity.class);
		private final Method interactionOffset = type("InteractionManager$Interaction").getMethod("offset");
		private final Method offset = type("data.FurnitureData$PoseOffset").getMethod("offset");

		private Access() throws ReflectiveOperationException {}

		private static Class<?> type(String name) throws ClassNotFoundException {
			return Class.forName(PACKAGE + name, false, FurnitureSleepCompat.class.getClassLoader());
		}

		@Nullable
		private static Access load() {
			if (!ModList.get().isLoaded("immersive_furniture")) return null;
			try {
				return new Access();
			} catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
				return null;
			}
		}

		private boolean isBase(BlockState state) {
			return baseBlock.isInstance(state.getBlock());
		}

		@Nullable
		private BlockPos basePos(BlockState state, BlockPos pos) throws ReflectiveOperationException {
			if (isBase(state)) return pos;
			if (!proxyBlock.isInstance(state.getBlock())) return null;
			return (BlockPos) getBasePos.invoke(state.getBlock(), state, pos);
		}

		private Vec3 subOffset(Level level, BlockPos base) throws ReflectiveOperationException {
			var entity = level.getBlockEntity(base);
			if (!offsetHolder.isInstance(entity)) return Vec3.ZERO;
			return new Vec3((int) subX.invoke(entity), (int) subY.invoke(entity), (int) subZ.invoke(entity))
					.scale(1.0 / 16).subtract(.5, .5, .5);
		}
	}
}
