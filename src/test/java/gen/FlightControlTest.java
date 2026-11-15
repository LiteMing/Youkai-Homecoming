package gen;

import dev.xkmc.youkaishomecoming.content.entity.flight.FlightFollower;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightPath;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightRouteRequest;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightSettings;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Focused production geometry/tracking simulation. Does not claim Minecraft collision or networking coverage. */
public final class FlightControlTest {
	private static int checks;
	private static final FlightSettings SETTINGS = new FlightSettings(.4, .85, .05, 4, 1, 16, 0, FlightSettings.Facing.TRAVEL);

	public static void main(String[] args) {
		guidanceDirection();
		if (Boolean.getBoolean("yh.test.flightObstacleOnly")) {
			System.out.println("FlightControlTest obstacle direction: " + checks + " checks passed");
			return;
		}
		Vec3 forward = new Vec3(1, 0, 0);
		near("near, flying away accelerates", FlightFollower.pacingSpeed(.3, 16, .1, new Vec3(8, 0, 0), forward), 1.1);
		near("near, flying toward target can reverse", FlightFollower.pacingSpeed(.3, 16, .1, new Vec3(8, 0, 0), forward.reverse()), -.5);
		near("far, flying away can reverse", FlightFollower.pacingSpeed(.3, 16, .1, new Vec3(24, 0, 0), forward), -.5);
		near("far, approaching accelerates", FlightFollower.pacingSpeed(.3, 16, .1, new Vec3(24, 0, 0), forward.reverse()), 1.1);
		near("perpendicular travel has no fictitious radial gain", FlightFollower.pacingSpeed(.3, 16, .1, new Vec3(0, 0, 24), forward), .3);
		near("coincident target is finite", FlightFollower.pacingSpeed(.3, 16, .1, Vec3.ZERO, forward), .3);
		authoredRoutePacing();
		FlightPath curve = new FlightPath(Vec3.ZERO, Vec3.ZERO,
				List.of(new Vec3(30, 0, 0), new Vec3(50, 10, 30), new Vec3(70, 10, 0)));
		check("path passes authored waypoint", curve.sample(curve.end(0)).position().distanceTo(new Vec3(30, 0, 0)) < 1.0e-8);
		check("waypoint tangent is continuous", curve.sample(curve.end(0) - .001).tangent()
				.distanceTo(curve.sample(curve.end(0) + .001).tangent()) < .01);
		simulate("straight", List.of(new Vec3(30, 0, 0), new Vec3(70, 0, 0)), false, false);
		simulate("3D turns", List.of(new Vec3(30, 0, 0), new Vec3(50, 15, 30), new Vec3(70, -5, 0)), false, true);
		simulate("knockback recovers without teleport", List.of(new Vec3(30, 0, 0), new Vec3(50, 15, 30), new Vec3(70, -5, 0)), true, true);
		simulate("180 degree return", List.of(new Vec3(30, 0, 0), Vec3.ZERO, new Vec3(30, 0, 0)), false, false);
		simulate("self crossing preserves ordered waypoints", List.of(new Vec3(30, 0, 30), new Vec3(0, 0, 30), new Vec3(30, 0, 0), Vec3.ZERO), true, false);
		reverseAndResume();
		reject("zero acceleration", () -> new FlightSettings(.4, .85, 0, 4, 1, 16, 0, FlightSettings.Facing.TRAVEL));
		reject("NaN settings", () -> new FlightSettings(.4, .85, .05, 4, 1, 16, Double.NaN, FlightSettings.Facing.TRAVEL));
		reject("overlapping mandatory waypoints", () -> new FlightRouteRequest(new net.minecraft.resources.ResourceLocation("minecraft:overworld"),
				List.of(Vec3.ZERO, new Vec3(1, 0, 0)), SETTINGS));
		System.out.println("FlightControlTest: " + checks + " checks passed");
	}

	private static void guidanceDirection() {
		var path = new FlightPath(Vec3.ZERO, Vec3.ZERO, List.of(new Vec3(40, 0, 0), new Vec3(80, 0, 0)));
		var combat = new FlightFollower(path, Vec3.ZERO, FlightFollower.Pacing.COMBAT);
		Vec3 position = Vec3.ZERO;
		for (int i = 0; i < 5; i++) {
			position = position.add(2, 0, 0);
			combat.desiredVelocity(position, Vec3.ZERO, SETTINGS, null);
		}
		var pacing = new FlightSettings(.4, .85, .05, 4, 1, 16, .1, FlightSettings.Facing.TRAVEL);
		Vec3 reverse = combat.desiredVelocity(position, Vec3.ZERO, pacing, new Vec3(-100, 0, 0));
		check("combat actually commands retreat", reverse.x < 0);
		check("obstacle guidance follows retreat behind the actor", combat.guidancePosition(4).x < position.x);
		near("retreat guidance stops at the path start", combat.guidancePosition(1000).x, 0);
		combat.desiredVelocity(position, Vec3.ZERO, SETTINGS, null);
		check("obstacle guidance returns forward after combat pacing resumes", combat.guidancePosition(4).x > position.x);
		var route = new FlightFollower(path, Vec3.ZERO, FlightFollower.Pacing.ROUTE);
		route.desiredVelocity(position, Vec3.ZERO, pacing, new Vec3(-100, 0, 0));
		check("authored routes keep forward obstacle guidance", route.guidancePosition(4).x > route.guidancePosition(0).x);
	}

	private static void simulate(String name, List<Vec3> waypoints, boolean knockback, boolean drag) {
		FlightFollower follower = new FlightFollower(new FlightPath(Vec3.ZERO, Vec3.ZERO, waypoints), Vec3.ZERO, FlightFollower.Pacing.ROUTE);
		Vec3 position = Vec3.ZERO, velocity = Vec3.ZERO;
		int oldReached = 0;
		boolean flewThrough = false;
		for (int tick = 0; tick < 3000 && !follower.completed(); tick++) {
			if (knockback && tick == 35) { position = position.add(0, 8, -9); velocity = velocity.add(.4, .6, -.4); }
			Vec3 desired = follower.desiredVelocity(position, velocity, SETTINGS, null);
			Vec3 next = FlightFollower.accelerate(velocity, desired, SETTINGS.maxAcceleration());
			check(name + " finite velocity", Double.isFinite(next.lengthSqr()));
			check(name + " bounded acceleration", next.distanceTo(velocity) <= SETTINGS.maxAcceleration() + 1.0e-8);
			check(name + " no fake speed", desired.length() <= SETTINGS.maxSpeed() + 1.0e-8);
			check(name + " monotonic receipts", follower.reached() >= oldReached);
			if (follower.reached() > oldReached && follower.reached() < waypoints.size() && next.length() > .1) flewThrough = true;
			oldReached = follower.reached();
			velocity = next;
			position = position.add(velocity);
			if (drag) velocity = velocity.scale(.91);
		}
		check(name + " completes, position=" + position + ", arc=" + follower.distance() + ", reached=" + follower.reached(), follower.completed());
		check(name + " finishes inside final sphere", position.distanceTo(waypoints.get(waypoints.size() - 1)) <= SETTINGS.arrivalRadius() + .1);
		check(name + " ends nearly stationary", velocity.length() <= SETTINGS.maxAcceleration() + 1.0e-8);
		if (!name.contains("180")) check(name + " intermediate nodes retain forward speed", flewThrough);
	}

	private static void reverseAndResume() {
		FlightFollower follower = new FlightFollower(new FlightPath(Vec3.ZERO, Vec3.ZERO,
				List.of(new Vec3(20, 0, 0), new Vec3(60, 0, 0))), Vec3.ZERO, FlightFollower.Pacing.COMBAT);
		Vec3 position = Vec3.ZERO, velocity = Vec3.ZERO;
		for (int i = 0; i < 80; i++) {
			velocity = FlightFollower.accelerate(velocity, follower.desiredVelocity(position, velocity, SETTINGS, null), .05);
			position = position.add(velocity);
		}
		check("first waypoint confirmed before retreat", follower.reached() == 1);
		double before = follower.distance();
		FlightSettings pacing = new FlightSettings(.4, .85, .05, 4, 1, 16, .1, FlightSettings.Facing.TRAVEL);
		for (int i = 0; i < 50; i++) {
			velocity = FlightFollower.accelerate(velocity,
					follower.desiredVelocity(position, velocity, pacing, new Vec3(-100, 0, 0)), .05);
			position = position.add(velocity);
			check("retreat does not replay waypoint", follower.reached() == 1);
		}
		check("geometric cursor actually retreats", follower.distance() < before - 5);
		for (int i = 0; i < 1000 && !follower.completed(); i++) {
			velocity = FlightFollower.accelerate(velocity, follower.desiredVelocity(position, velocity, SETTINGS, null), .05);
			position = position.add(velocity);
		}
		check("forward travel resumes and completes", follower.completed());
	}

	private static void authoredRoutePacing() {
		var pacing = new FlightSettings(.3, 2, .1, 4, 1, 16, .1, FlightSettings.Facing.TARGET);
		near("route near player behind accelerates", routeVelocity(pacing, new Vec3(-8, 0, 0)).x, 1.1);
		near("route far player ahead accelerates", routeVelocity(pacing, new Vec3(24, 0, 0)).x, 1.1);
		near("route far player behind keeps cruise", routeVelocity(pacing, new Vec3(-200, 0, 0)).x, pacing.cruiseSpeed());
		near("route near player ahead keeps cruise", routeVelocity(pacing, new Vec3(8, 0, 0)).x, pacing.cruiseSpeed());
		near("route at target distance keeps cruise", routeVelocity(pacing, new Vec3(-16, 0, 0)).x, pacing.cruiseSpeed());
		near("route without target keeps cruise", routeVelocity(pacing, null).x, pacing.cruiseSpeed());
		near("route perpendicular target keeps cruise", routeVelocity(pacing, new Vec3(0, 0, 200)).x, pacing.cruiseSpeed());
		near("route pacing obeys speed cap", routeVelocity(pacing, new Vec3(200, 0, 0)).x, pacing.maxSpeed());
	}

	private static Vec3 routeVelocity(FlightSettings settings, Vec3 enemy) {
		var follower = new FlightFollower(new FlightPath(Vec3.ZERO, Vec3.ZERO, List.of(new Vec3(200, 0, 0), new Vec3(400, 0, 0))),
				Vec3.ZERO, FlightFollower.Pacing.ROUTE);
		return follower.desiredVelocity(Vec3.ZERO, Vec3.ZERO, settings, enemy);
	}

	private static void check(String name, boolean value) { checks++; if (!value) throw new AssertionError(name); }
	private static void near(String name, double actual, double expected) { check(name + ": expected=" + expected + ", actual=" + actual, Math.abs(actual - expected) < 1.0e-8); }
	private static void reject(String name, Runnable action) {
		try { action.run(); } catch (IllegalArgumentException expected) { checks++; return; }
		throw new AssertionError(name);
	}
}
