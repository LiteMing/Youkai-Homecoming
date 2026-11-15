package dev.xkmc.youkaishomecoming.content.entity.flight;

import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.*;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Vanilla PathFinder fallback for players, which have no Mob/FlyingPathNavigation.
 * Only node evaluation is actor-specific: fractional feet position, full body, loaded chunks.
 * No surrogate entity, forced chunk, or second movement integrator is created.
 */
final class PlayerFlightFallback {

	static FlightAvoidance.NativeRoute plan(ServerPlayer player, Vec3 goal, int nodes) {
		Vec3 start = player.position(), delta = goal.subtract(start);
		double horizon = YHModConfig.COMMON.flightCombatPathHorizon.get();
		if (delta.length() > horizon) goal = start.add(delta.normalize().scale(horizon));
		if (PlayerRouteMotion.blockedReason(player, player.getBoundingBox()) != null)
			return new FlightAvoidance.NativeRoute(List.of(), false);
		// PathNavigationRegion uses getChunkNow; only the already checked start chunk is requested.
		var region = new PathNavigationRegion(player.level(), player.blockPosition(), player.blockPosition());
		return plan(player, goal, nodes, region);
	}

	static FlightAvoidance.NativeRoute plan(ServerPlayer player, Vec3 goal, int nodes, PathNavigationRegion region) {
		Vec3 start = player.position();
		var evaluator = new Evaluator(player, start);
		BlockPos target = BlockPos.containing(goal);
		Path path = new PathFinder(evaluator, nodes).findPath(region, null, Set.of(target),
				YHModConfig.COMMON.flightCombatPathHorizon.get() * 2, 0, 1);
		if (path == null || path.getNodeCount() < 2) return new FlightAvoidance.NativeRoute(List.of(), false);
		var points = new ArrayList<Vec3>();
		Vec3 previous = start;
		for (int i = 1; i < path.getNodeCount(); i++) {
			Node node = path.getNode(i);
			Vec3 point = evaluator.position(node);
			if (!FlightAvoidance.clearSegment(previous, point, player.getBoundingBox(), box -> PlayerRouteMotion.blockedReason(player, box)))
				return new FlightAvoidance.NativeRoute(List.of(), false);
			points.add(point); previous = point;
		}
		if (path.canReach() && FlightAvoidance.clearSegment(previous, goal, player.getBoundingBox(), box -> PlayerRouteMotion.blockedReason(player, box)))
			points.add(goal);
		return new FlightAvoidance.NativeRoute(List.copyOf(points), path.canReach());
	}

	private static final class Evaluator extends NodeEvaluator {
		private final ServerPlayer actor;
		private final Vec3 start;
		private final BlockPos startCell;
		Evaluator(ServerPlayer actor, Vec3 start) { this.actor = actor; this.start = start; startCell = BlockPos.containing(start); }
		@Override public void prepare(PathNavigationRegion region, Mob unused) { nodes.clear(); }
		@Override public void done() { nodes.clear(); }
		@Override public Node getStart() { return getNode(startCell); }
		Vec3 position(Node node) {
			return node.x == startCell.getX() && node.y == startCell.getY() && node.z == startCell.getZ()
					? start : new Vec3(node.x + .5, node.y, node.z + .5);
		}
		@Override public Target getGoal(double x, double y, double z) { return getTargetFromNode(getNode((int) x, (int) y, (int) z)); }
		@Override public int getNeighbors(Node[] output, Node node) {
			int count = 0;
			for (var direction : net.minecraft.core.Direction.values()) {
				Node next = getNode(node.x + direction.getStepX(), node.y + direction.getStepY(), node.z + direction.getStepZ());
				if (next.closed) continue;
				Vec3 from = position(node), to = position(next);
				if (!FlightAvoidance.clearSegment(from, to, actor.getBoundingBox(), box -> PlayerRouteMotion.blockedReason(actor, box))) continue;
				next.costMalus = (float) (Math.abs(next.y - start.y) * YHModConfig.COMMON.flightAvoidanceVerticalCost.get());
				output[count++] = next;
			}
			return count;
		}
		@Override public BlockPathTypes getBlockPathType(BlockGetter level, int x, int y, int z, Mob unused) { return getBlockPathType(level, x, y, z); }
		@Override public BlockPathTypes getBlockPathType(BlockGetter level, int x, int y, int z) { return BlockPathTypes.OPEN; }
	}
}
