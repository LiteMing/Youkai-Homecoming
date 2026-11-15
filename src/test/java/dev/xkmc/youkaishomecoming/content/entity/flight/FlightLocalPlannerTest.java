package dev.xkmc.youkaishomecoming.content.entity.flight;

import com.electronwill.nightconfig.core.CommentedConfig;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Real geometry, incremental search and shared steering; no game launch or scripted detour. */
public final class FlightLocalPlannerTest {
	private static int checks;
	private static final Vec3 START = new Vec3(0, 64, 0), GOAL = new Vec3(20, 64, 0);
	private static final AABB BODY = new AABB(-.3, 64, -.3, .3, 65.8, .3);
	private static final FlightSettings SETTINGS = new FlightSettings(.35, .85, .05, 4, .5, 16, 0, FlightSettings.Facing.TRAVEL);

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(FlightLocalPlannerTest.class, args)) return;
		SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
		var config = CommentedConfig.inMemory();
		YHModConfig.COMMON_SPEC.correct(config); YHModConfig.COMMON_SPEC.setConfig(config);
		testWall(); testNarrow(); testCenter(); testVerticalDetour(); testBudget(); testCombatCurveBudget(); testSteering(); testDynamicWall();
		System.out.println("FlightLocalPlannerTest: " + checks + " checks passed");
	}

	private static void testWall() {
		var obstacles = List.of(new AABB(6, 50, -3, 8, 90, 3));
		var planner = plan(obstacles, START, GOAL);
		check("sparse search routes around a thick wall", !planner.result().isEmpty());
		checkPath(planner.result(), obstacles);
		check("same-height bypass wins over climbing", planner.result().stream().allMatch(p -> p.y == 64));
		int expanded = planner.expanded();
		planner.advance(5000);
		check("accepted route stops exploring", planner.expanded() == expanded);
		var multiple = plan(List.of(new AABB(5, 50, -3, 7, 90, 2), new AABB(11, 50, -2, 13, 90, 3)), START, GOAL);
		check("successive obstacles can be repaired", !multiple.result().isEmpty());
		checkPath(multiple.result(), List.of(new AABB(5, 50, -3, 7, 90, 2), new AABB(11, 50, -2, 13, 90, 3)));
	}

	private static void testNarrow() {
		var obstacles = List.of(new AABB(-2, 50, .5, 24, 90, 4), new AABB(-2, 50, -4, 24, 90, -.5),
				new AABB(-2, 50, -4, 24, 64, 4), new AABB(-2, 66, -4, 24, 90, 4));
		var planner = plan(obstacles, START, GOAL);
		check("one-block-wide low corridor remains traversable", !planner.result().isEmpty());
		checkPath(planner.result(), obstacles);
		check("narrow corridor never adds a climb", planner.result().stream().allMatch(p -> Math.abs(p.y - 64) < .15));
	}

	private static void testCenter() {
		var obstacles = List.of(new AABB(-2, 50, 4, 24, 90, 8), new AABB(-2, 50, -8, 24, 90, -1));
		var planner = plan(obstacles, START, GOAL);
		check("long wall-hugging route receives a repair", !planner.result().isEmpty());
		check("wide passage guidance moves toward the cross-section centre", planner.result().stream().anyMatch(p -> p.x > 3 && p.x < 17 && p.z > 1));
		checkPath(planner.result(), obstacles);
		var floor = plan(List.of(new AABB(-100, 0, -100, 100, 64, 100)), START, GOAL);
		check("open sky and nearby floor do not push altitude upward", floor.result().stream().allMatch(p -> p.y == 64));
	}

	private static void testBudget() {
		int old = YHModConfig.COMMON.flightAvoidanceQueriesPerTick.get();
		YHModConfig.COMMON.flightAvoidanceQueriesPerTick.set(64);
		try {
			int[] calls = {0};
			Predicate<AABB> clear = box -> { calls[0]++; return !box.intersects(new AABB(6, 50, -3, 8, 90, 3)); };
			Object world = new Object();
			var budget = new FlightPlanningBudget();
			var search = new FlightLocalPlanner(START, GOAL, BODY, clear, budget, world);
			search.advance(1);
			check("collision work is bounded per actor tick", calls[0] <= 64 && !search.finished());
			int before = calls[0]; search.advance(1);
			check("re-entry cannot spend the tick budget twice", calls[0] == before);
			for (int tick = 2; tick < 1000 && !search.finished(); tick++) {
				before = calls[0]; search.advance(tick); check("resumed collision budget", calls[0] - before <= 64);
			}
			check("small budgets make progress across ticks", search.finished() && !search.result().isEmpty());
			var global = new FlightPlanningBudget();
			check("world budget can be reserved", global.spend(world, 2000, YHModConfig.COMMON.flightAvoidanceWorldBudget.get(), true));
			check("another actor shares the same world budget", !new FlightPlanningBudget().spend(world, 2000, 1, false));
			check("world budget resets next tick", new FlightPlanningBudget().spend(world, 2001, 1, false));
			int originalLimit = YHModConfig.COMMON.flightAvoidanceQueryLimit.get();
			try {
				YHModConfig.COMMON.flightAvoidanceQueryLimit.set(128);
				calls[0] = 0;
				var bounded = new FlightLocalPlanner(START, GOAL, BODY, box -> { calls[0]++; return true; },
						new FlightPlanningBudget(), new Object());
				for (int tick = 0; tick < 10 && !bounded.finished(); tick++) bounded.advance(tick);
				check("total query limit bounds both work and cache", bounded.finished() && calls[0] <= 128);
				check("exhausted comfort search retains its verified safe route", !bounded.result().isEmpty());
			} finally { YHModConfig.COMMON.flightAvoidanceQueryLimit.set(originalLimit); }
		} finally { YHModConfig.COMMON.flightAvoidanceQueriesPerTick.set(old); }
	}

	private static void testVerticalDetour() {
		var obstacles = List.of(new AABB(-100, 0, -100, 100, 64, 100), new AABB(6, 64, -100, 8, 66, 100));
		var planner = plan(obstacles, START, GOAL);
		check("actual obstacles still allow a required vertical bypass", !planner.result().isEmpty()
				&& planner.result().stream().anyMatch(point -> point.y >= 66));
		checkPath(planner.result(), obstacles);
		check("vertical bypass returns to the original altitude", planner.result().get(planner.result().size() - 1).y == 64);
	}

	private static void testCombatCurveBudget() {
		var config = YHModConfig.COMMON.flightAvoidanceQueriesPerTick;
		int original = config.get();
		config.set(64);
		try {
			var planner = new FlightCombatPlanner(new FlightPlanningBudget());
			var anchors = List.of(START.add(7, 0, 0), START.add(14, 0, 0), GOAL);
			int[] calls = {0};
			var door = new AABB(2, 64, -20, 3, 68, 20);
			Object world = new Object();
			for (boolean closes : new boolean[]{false, true}) {
				long tick = closes ? 100 : 0;
				planner.begin(START, Vec3.ZERO, BODY, anchors, List.of(), false, Vec3.ZERO, SETTINGS, tick);
				calls[0] = 0;
				var initial = planner.advance(START, Vec3.ZERO, BODY, SETTINGS,
						box -> { calls[0]++; return null; }, anchor -> 2, world, tick);
				check("combat curve probes yield and keep the search under a small tick budget", initial == null && planner.pending() && calls[0] <= 64);
				int firstTick = calls[0];
				planner.advance(START, Vec3.ZERO, BODY, SETTINGS, box -> { calls[0]++; return null; }, anchor -> 2, world, tick);
				check("re-entering a combat search does not spend its slice twice", calls[0] == firstTick);
				FlightPath path = null;
				for (int i = 1; i <= 45 && planner.pending(); i++) {
					path = planner.advance(START, Vec3.ZERO, BODY, SETTINGS,
							box -> closes && box.intersects(door) ? "BLOCKED_TERRAIN" : null, anchor -> 2, world, tick + i);
				}
				check(closes ? "a door closed behind the sampled prefix invalidates the curve before use"
						: "a viable combat curve survives and completes a split search", !planner.pending() && (path == null) == closes);
			}
		} finally { config.set(original); }
	}

	private static void testSteering() {
		var obstacles = List.of(new AABB(6, 50, -3, 8, 90, 3));
		FlightAvoidance avoidance = new FlightAvoidance();
		Object world = new Object();
		Vec3 position = START, velocity = Vec3.ZERO;
		int fallback[] = {0};
		for (int tick = 0; tick < 1800 && !avoidance.completed(); tick++) {
			AABB body = BODY.move(position.subtract(START));
			Vec3 desired = avoidance.steer(position, velocity, body, GOAL, SETTINGS, box -> blocked(box, obstacles), world, tick,
					(goal, nodes) -> { fallback[0]++; return new FlightAvoidance.NativeRoute(List.of(), false); });
			velocity = desired == null ? Vec3.ZERO : FlightFollower.accelerate(velocity, desired, SETTINGS.maxAcceleration());
			check("shared follower keeps the full body out of terrain", blocked(body.expandTowards(velocity), obstacles) == null);
			position = position.add(velocity);
			check("wall bypass does not accumulate altitude", Math.abs(position.y - 64) < .01);
		}
		check("shared smooth steering actually passes the wall", avoidance.completed() && position.distanceTo(GOAL) < .5);
		check("simple sparse repair avoids invoking the native fallback", fallback[0] == 0);
	}

	private static void testDynamicWall() {
		var obstacles = new ArrayList<AABB>();
		var avoidance = new FlightAvoidance();
		Object world = new Object();
		Vec3 position = START, velocity = Vec3.ZERO;
		boolean waited = false;
		for (int tick = 0; tick < 1200 && !avoidance.completed(); tick++) {
			if (tick == 15) obstacles.add(new AABB(12, 50, -3, 14, 90, 3));
			AABB body = BODY.move(position.subtract(START));
			Vec3 desired = avoidance.steer(position, velocity, body, GOAL, SETTINGS, box -> blocked(box, obstacles), world, tick,
					(goal, nodes) -> new FlightAvoidance.NativeRoute(List.of(), false));
			waited |= tick > 15 && desired == null;
			velocity = desired == null ? Vec3.ZERO : FlightFollower.accelerate(velocity, desired, SETTINGS.maxAcceleration());
			if (blocked(body.expandTowards(velocity), obstacles) != null) { velocity = Vec3.ZERO; avoidance.invalidate(); }
			position = position.add(velocity);
		}
		check("terrain changes invalidate cached guidance and replan", waited && avoidance.completed());
	}

	private static FlightLocalPlanner plan(List<AABB> obstacles, Vec3 start, Vec3 goal) {
		var planner = new FlightLocalPlanner(start, goal, BODY.move(start.subtract(START)), box -> blocked(box, obstacles) == null,
				new FlightPlanningBudget(), new Object());
		for (int tick = 0; tick < 1500 && !planner.finished(); tick++) planner.advance(tick);
		check("bounded search terminates", planner.finished());
		return planner;
	}
	private static void checkPath(List<Vec3> points, List<AABB> obstacles) {
		Vec3 previous = START;
		for (Vec3 next : points) {
			check("repaired segment is body-safe", FlightAvoidance.clearSegment(previous, next, BODY, box -> blocked(box, obstacles)));
			previous = next;
		}
		check("repair retains the requested endpoint", previous.equals(GOAL));
	}
	private static String blocked(AABB box, List<AABB> obstacles) { return obstacles.stream().anyMatch(box::intersects) ? "BLOCKED_TERRAIN" : null; }
	private static void check(String label, boolean passed) { if (!passed) throw new AssertionError(label); checks++; }
}
