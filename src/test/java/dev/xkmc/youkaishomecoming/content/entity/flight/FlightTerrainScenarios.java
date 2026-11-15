package dev.xkmc.youkaishomecoming.content.entity.flight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Shared voxel terrain for real NPC Goal and player-route execution, not pre-authored detours. */
final class FlightTerrainScenarios {
	static List<Scene> create() { return List.of(city(), tunnel(false), tunnel(true), rooms()); }

	static final class Scene {
		final String name;
		final Set<BlockPos> solids = new HashSet<>();
		final Map<BlockPos, BlockState> doors = new HashMap<>();
		final Vec3 start;
		final List<Vec3> waypoints;
		final boolean dynamic;
		final List<Double> routeSwitchDistance = new ArrayList<>();
		int changes, allClosedTicks;
		private final int[] phase = new int[3];
		private int openAt;

		Scene(String name, Vec3 start, List<Vec3> waypoints, boolean dynamic) {
			this.name = name; this.start = start; this.waypoints = waypoints; this.dynamic = dynamic;
		}

		void fill(int x0, int y0, int z0, int x1, int y1, int z1, boolean solid) {
			for (BlockPos point : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
				if (solid) solids.add(point.immutable()); else solids.remove(point);
			}
		}
		BlockState state(BlockPos pos) { return doors.getOrDefault(pos, solids.contains(pos) ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState()); }
		boolean clear(AABB box) {
			for (BlockPos point : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
				if (solids.contains(point) && box.intersects(new AABB(point))) return false;
				BlockState door = doors.get(point);
				if (door != null) for (AABB part : door.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, point).toAabbs())
					if (box.intersects(part.move(point))) return false;
			}
			return true;
		}
		void door(int x, int z, boolean open) {
			for (int y = 64; y <= 65; y++) {
				for (int side : new int[]{-1, 1}) {
					BlockPos frame = new BlockPos(x, y, z + side);
					if (open) solids.remove(frame); else solids.add(frame);
				}
				BlockPos pos = new BlockPos(x, y, z);
				solids.remove(pos);
				doors.put(pos, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST)
						.setValue(DoorBlock.OPEN, open).setValue(DoorBlock.HALF, y == 64 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER));
			}
		}
		boolean allDoorsClosed() { return dynamic && phase[2] == 1; }
		void update(int tick, Vec3 actor) {
			if (!dynamic) return;
			for (int i = 0; i < 2; i++) {
				int wall = (i + 1) * 10;
				// Switch each upcoming doorway 6-8 blocks ahead, giving pursuit time to replace its corridor.
				double lead = 6;
				if (phase[i] == 0 && actor.x > wall - lead - 2 && actor.x < wall - lead) {
					door(wall, -3, false); door(wall, 3, true); phase[i] = 1; changes++;
					routeSwitchDistance.add(wall - actor.x);
				}
			}
			if (phase[2] == 0 && actor.x > 25) {
				door(30, -3, false); door(30, 3, false); phase[2] = 1; openAt = tick + 80; changes++;
			}
			if (phase[2] == 1) {
				allClosedTicks++;
				if (tick >= openAt) { door(30, -3, true); phase[2] = 2; changes++; }
			}
		}
	}

	private static Scene city() {
		var scene = new Scene("city-tower-slalom", new Vec3(.5, 64, .5), List.of(
				new Vec3(20.5, 64, 7.5), new Vec3(38.5, 64, -7.5), new Vec3(56.5, 64, 7.5), new Vec3(72.5, 64, .5)), false);
		scene.fill(-6, 63, -18, 80, 63, 18, true);
		scene.fill(8, 64, -7, 14, 220, 4, true);
		scene.fill(26, 64, -4, 32, 240, 10, true);
		scene.fill(44, 64, -10, 50, 200, 4, true);
		scene.fill(62, 64, -4, 68, 230, 10, true);
		return scene;
	}

	private static Scene tunnel(boolean narrow) {
		var scene = new Scene(narrow ? "one-block-L-tunnel" : "three-block-S-tunnel", new Vec3(.5, 64, .5),
				List.of(new Vec3(38.5, 64, 10.5)), false);
		scene.fill(-2, 63, -3, 44, 69, 14, true);
		int width = narrow ? 0 : 1, top = narrow ? 65 : 66;
		scene.fill(0, 64, -width, 12 + width, top, width, false);
		scene.fill(12 - width, 64, 0, 12 + width, top, 10 + width, false);
		scene.fill(12 - width, 64, 10 - width, 44, top, 10 + width, false);
		return scene;
	}

	private static Scene rooms() {
		var scene = new Scene("rooms-switching-real-doors", new Vec3(.5, 64, .5), List.of(
				new Vec3(15.5, 64, .5), new Vec3(25.5, 64, .5), new Vec3(38.5, 64, .5)), true);
		scene.fill(-2, 63, -6, 82, 68, 6, true);
		scene.fill(-1, 64, -5, 81, 67, 5, false);
		for (int wall : new int[]{10, 20, 30}) {
			scene.fill(wall, 64, -5, wall, 67, 5, true);
			scene.door(wall, -3, true); scene.door(wall, 3, false);
		}
		return scene;
	}
}
