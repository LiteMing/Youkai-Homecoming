package dev.xkmc.youkaishomecoming.content.entity.flight;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.google.gson.JsonParser;
import dev.xkmc.l2serial.serialization.codec.PacketCodec;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

import java.util.List;
import java.util.UUID;

/** Headless route/motor-boundary checks. The fake network applies each issued motion exactly once. */
public final class PlayerFlightRouteTest {
	private static int checks;
	private static final FlightSettings SETTINGS = new FlightSettings(.35, .85, .05, 4, .5, 16, .04, FlightSettings.Facing.TARGET);

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(PlayerFlightRouteTest.class, args)) return;
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		var config = CommentedConfig.inMemory();
		YHModConfig.COMMON_SPEC.correct(config);
		YHModConfig.COMMON_SPEC.setConfig(config);
		if (Boolean.getBoolean("yh.test.flightScenariosOnly")) {
			testTerrainScenes();
			System.out.println("Player flight terrain scenarios: " + checks + " checks passed");
			return;
		}
		testRoute();
		testSuspension();
		testSafety();
		testCornerRetainsMotion();
		testObstacleRoutes();
		testTerrainScenes();
		testLifecycleAndOwners();
		testPacket();
		System.out.println("PlayerFlightRouteTest: " + checks + " checks passed");
	}

	private static void testRoute() throws Exception {
		TestPlayer player = player();
		TestRoute route = route(player, List.of(new Vec3(0, 70, 0), new Vec3(12, 70, 0), new Vec3(12, 74, 12)));
		int previousReached = 0;
		for (int tick = 0; tick < 1600 && !status(route, "route_status").equals("COMPLETED"); tick++) {
			Vec3 before = player.position(), velocity = player.velocity;
			route.tick();
			check("server never integrates player position", before.equals(player.position()));
			check("route respects speed limit", player.velocity.length() <= SETTINGS.maxSpeed() + 1e-8);
			if (route.controlled) check("route respects acceleration", player.velocity.subtract(velocity).length() <= SETTINGS.maxAcceleration() + 1e-8);
			int reached = JsonParser.parseString(route.status()).getAsJsonObject().get("reached_waypoints").getAsInt();
			check("ordered receipts never decrease", reached >= previousReached);
			previousReached = reached;
			if (route.controlled) position(player, before.add(player.velocity));
		}
		check("3D player route completes", status(route, "route_status").equals("COMPLETED"));
		check("all waypoints confirmed from actual motion", previousReached == 3);
		check("completion releases client control", !route.controlled && player.velocity.equals(Vec3.ZERO));
	}

	private static void testObstacleRoutes() throws Exception {
		for (int scenario = 0; scenario < 3; scenario++) {
			TestPlayer player = player();
			player.world.obstacles = new java.util.ArrayList<>();
			if (scenario == 0) player.world.obstacles.add(new AABB(6, 50, -3, 8, 90, 3));
			if (scenario == 1) {
				player.world.obstacles.add(new AABB(-4, 50, .5, 30, 90, 8));
				player.world.obstacles.add(new AABB(-4, 50, -8, 30, 90, -.5));
				player.world.obstacles.add(new AABB(-4, 50, -8, 30, 64, 8));
				player.world.obstacles.add(new AABB(-4, 66, -8, 30, 90, 8));
			}
			if (scenario == 2) {
				// A box whose only opening is behind the player: sparse local offsets cannot escape it.
				player.world.obstacles.add(new AABB(4, 60, -4, 5, 69, 4));
				player.world.obstacles.add(new AABB(-5, 60, -5, 5, 69, -4));
				player.world.obstacles.add(new AABB(-5, 60, 4, 5, 69, 5));
				player.world.obstacles.add(new AABB(-5, 60, -5, 5, 64, 5));
				player.world.obstacles.add(new AABB(-5, 67, -5, 5, 69, 5));
			}
			TestRoute route = route(player, List.of(new Vec3(16, 64, 0), new Vec3(22, 64, 0)));
			boolean avoiding = false, retreated = false;
			int reached = 0;
			for (int tick = 0; tick < 2400 && !status(route, "route_status").equals("COMPLETED"); tick++) {
				Vec3 before = player.position();
				route.tick();
				avoiding |= JsonParser.parseString(route.status()).getAsJsonObject().get("avoidance_active").getAsBoolean();
				check("player detour uses native travel rather than server teleport", player.position().equals(before));
				check("player detour full-body collision gate", player.world.noCollision(player, player.getBoundingBox().expandTowards(player.velocity)));
				int next = JsonParser.parseString(route.status()).getAsJsonObject().get("reached_waypoints").getAsInt();
				check("detours preserve ordered player waypoint receipts", next >= reached && next <= reached + 1);
				reached = next;
				position(player, before.add(player.velocity));
				retreated |= player.getX() < -5;
				if (scenario < 2) check("player detour does not drift upward", Math.abs(player.getY() - 64) < .2);
			}
			check("player obstacle route completes all waypoints", status(route, "route_status").equals("COMPLETED") && reached == 2);
			check("player obstacle route actually used avoidance", avoiding);
			if (scenario == 2) check("player can retreat through the rear using vanilla PathFinder fallback", retreated && route.fallbackCalls > 0);
		}
	}

	private static void testTerrainScenes() throws Exception {
		for (var scene : FlightTerrainScenarios.create()) {
			TestPlayer player = player();
			position(player, scene.start); player.world.scene = scene;
			TestRoute route = route(player, scene.waypoints);
			int reached = 0, tick = 0, stationary = 0, longestWait = 0;
			double highest = player.getY();
			for (; tick < 2800 && !status(route, "route_status").equals("COMPLETED"); tick++) {
				scene.update(tick, player.position());
				route.tick();
				check(scene.name + " player complete-body collision", scene.clear(player.getBoundingBox().expandTowards(player.velocity)));
				int next = JsonParser.parseString(route.status()).getAsJsonObject().get("reached_waypoints").getAsInt();
				check(scene.name + " player ordered receipts", next >= reached && next <= reached + 1);
				reached = next;
				stationary = player.velocity.lengthSqr() < 1e-8 ? stationary + 1 : 0;
				longestWait = Math.max(longestWait, stationary);
				position(player, player.position().add(player.velocity)); highest = Math.max(highest, player.getY());
			}
			System.out.println("Player scene=" + scene.name + " ticks=" + tick + " searches=" + route.fallbackCalls + " maxY=" + highest
					+ " longestWait=" + longestWait + " doorChanges=" + scene.changes + " end=" + player.position() + " status=" + route.status());
			check(scene.name + " player completes", status(route, "route_status").equals("COMPLETED") && reached == scene.waypoints.size());
			check(scene.name + " player no upward drift", highest < 66);
			check(scene.name + " player retries stay bounded", route.fallbackCalls <= tick / YHModConfig.COMMON.flightCombatObstacleRetryTicks.get() + 2);
			if (scene.dynamic) check("player changes doorway and resumes after temporary full closure", scene.changes == 4 && scene.allClosedTicks >= 80);
		}
	}

	private static void testSuspension() throws Exception {
		TestPlayer player = player();
		TestRoute route = route(player, List.of(new Vec3(12, 64, 0), new Vec3(24, 64, 0)));
		route.tick();
		route.spell = true;
		position(player, new Vec3(30, 64, 0));
		route.tick();
		check("spell movement receives exclusive control", !route.controlled && status(route, "route_status").equals("YIELDING_SPELL"));
		check("spell movement does not confirm crossed waypoints", JsonParser.parseString(route.status()).getAsJsonObject().get("reached_waypoints").getAsInt() == 0);
		route.spell = false;
		route.tick();
		check("resume returns toward unconfirmed waypoint", route.controlled && player.velocity.x < 0);
		check("resume does not count spell displacement", JsonParser.parseString(route.status()).getAsJsonObject().get("reached_waypoints").getAsInt() == 0);
		route.spell = true;
		route.tick();
		position(player, new Vec3(0, 64, 0));
		route.spell = false;
		route.tick();
		check("last spell displacement is rebased on resume", JsonParser.parseString(route.status()).getAsJsonObject().get("reached_waypoints").getAsInt() == 0);
	}

	private static void testSafety() throws Exception {
		TestPlayer player = player();
		TestRoute route = route(player, List.of(new Vec3(16, 64, 0)));
		player.world.loaded = false;
		route.tick();
		check("unloaded chunks stop motion", player.velocity.equals(Vec3.ZERO) && status(route, "route_status").equals("UNLOADED"));
		player.world.loaded = true;
		player.world.wall = new AABB(.31, 65.2, -.5, .32, 66, .5);
		check("full body sweep catches thin head-height wall", PlayerRouteMotion.blockedReason(player, player.getBoundingBox().expandTowards(new Vec3(1, 0, 0))).equals("BLOCKED_TERRAIN"));
		player.world.wall = new AABB(-.3, 64, -.3, .4, 66, .3);
		route.tick();
		check("blocked routes hold ownership at rest", route.controlled && player.velocity.equals(Vec3.ZERO)
				&& status(route, "route_status").equals("BLOCKED_TERRAIN"));
		player.world.wall = null;
		route.tick();
		check("safe routes resume after obstruction clears", route.controlled && player.velocity.x > 0);
		Vec3 knockback = new Vec3(-.5, .3, 0);
		player.velocity = knockback;
		route.tick();
		check("route recovers external knockback with bounded acceleration", player.velocity.subtract(knockback).length() <= SETTINGS.maxAcceleration() + 1e-8);
		check("build ceiling checked with body height", PlayerRouteMotion.blockedReason(player, new AABB(0, 319, 0, .6, 321, .6)).equals("OUT_OF_BOUNDS"));
		check("world border checked with body width", PlayerRouteMotion.blockedReason(player, new AABB(30_000_000, 64, 0, 30_000_001, 66, 1)).equals("OUT_OF_BOUNDS"));
	}

	private static void testCornerRetainsMotion() throws Exception {
		TestPlayer player = player();
		TestRoute route = route(player, List.of(new Vec3(16, 64, 0)));
		route.tick();
		// A wall appears during a diagonal step: there is still room to move along it.
		Vec3 incoming = new Vec3(.04, 0, .25);
		player.velocity = incoming;
		player.world.wall = new AABB(.32, 64, -.5, 1, 66, .9);
		route.tick();
		check("player keeps safe tangential motion when a diagonal step is blocked", player.velocity.z > .15
				&& player.world.noCollision(player, player.getBoundingBox().expandTowards(player.velocity)));
		check("recovery respects the route's change of velocity limit",
				incoming.distanceTo(player.velocity) <= SETTINGS.maxAcceleration() + 1e-8);
	}

	@SuppressWarnings("unchecked")
	private static void testLifecycleAndOwners() throws Exception {
		TestPlayer player = player();
		TestRoute route = route(player, List.of(new Vec3(16, 64, 0)));
		var field = PlayerFlightRoutes.class.getDeclaredField("ROUTES");
		field.setAccessible(true);
		var routes = (java.util.Map<UUID, PlayerFlightRoutes.Route>) field.get(null);
		routes.put(player.getUUID(), route);
		check("other owner cannot replace player route", !PlayerFlightRoutes.activate(player, "other", request(List.of(new Vec3(32, 64, 0)))));
		check("other owner cannot cancel player route", !PlayerFlightRoutes.deactivate(player, "other"));
		check("owner can cancel player route", PlayerFlightRoutes.deactivate(player, "test"));
		check("cancellation receipt survives", status(route, "route_status").equals("CANCELLED"));
		routes.clear();
		route.tick();
		check("cancelled route never reactivates", !route.controlled);
		route = route(player, List.of(new Vec3(16, 64, 0)));
		route.tick();
		player.world = world();
		route.tick();
		check("even same-dimension world replacement stops route", !route.controlled && status(route, "route_status").equals("DIMENSION_CHANGED"));
		route = route(player, List.of(new Vec3(16, 64, 0)));
		route.tick();
		route.ready = false;
		route.tick();
		check("ineligible state releases route", !route.controlled && status(route, "route_status").equals("INTERRUPTED"));
		route = route(player, List.of(new Vec3(16, 64, 0)));
		player.alive = false;
		route.ready = false;
		route.tick();
		check("death has defeat receipt", status(route, "route_status").equals("DEFEATED"));
	}

	private static void testPacket() throws Exception {
		var player = player();
		var packet = new PlayerFlightMotionToClient(player, true, new Vec3(.1, .2, .3), 20, 2, 4, new Vec3(1, 1, 0));
		var buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			PacketCodec.to(buffer, packet);
			var received = PacketCodec.from(buffer, PlayerFlightMotionToClient.class, null);
			check("motion packet round trip", received.valid() && received.entityId == player.getId()
					&& received.dimension.equals(Level.OVERWORLD.location().toString()) && received.reached == 2 && received.count == 4
					&& received.x == .1 && received.y == .2 && received.z == .3 && received.face
					&& Math.abs(received.yaw + 90) < 1e-5 && Math.abs(received.pitch + 45) < 1e-5);
		} finally { buffer.release(); }
		packet.x = Double.NaN; check("reject nonfinite command", !packet.valid());
		packet.x = 5; check("reject command beyond route speed contract", !packet.valid());
		packet.x = .1; packet.ticks = 0; check("reject zero lease", !packet.valid());
		packet.ticks = 201; check("reject excessive lease", !packet.valid());
		packet.ticks = 20; packet.reached = 5; check("reject impossible receipt", !packet.valid());
		packet.reached = 0; packet.pitch = Float.NaN; check("reject nonfinite facing", !packet.valid());
	}

	private static FlightRouteRequest request(List<Vec3> points) { return new FlightRouteRequest(Level.OVERWORLD.location(), points, SETTINGS); }
	private static TestRoute route(TestPlayer player, List<Vec3> points) { return new TestRoute(player, request(points)); }
	private static String status(TestRoute route, String key) { return JsonParser.parseString(route.status()).getAsJsonObject().get(key).getAsString(); }
	private static void check(String label, boolean value) { if (!value) throw new AssertionError(label); checks++; }

	private static final class TestRoute extends PlayerFlightRoutes.Route {
		boolean ready = true, spell, controlled;
		int fallbackCalls;
		TestRoute(TestPlayer player, FlightRouteRequest request) { super(player, "test", request); actor = player; }
		@Override void tick() { actor.world.time++; super.tick(); }
		private final TestPlayer actor;
		@Override boolean ready() { return ready; }
		@Override boolean spellOwnsMovement() { return spell; }
		@Override LivingEntity target() { return null; }
		@Override void send(boolean controlled) { this.controlled = controlled; }
		@Override FlightAvoidance.NativeRoute nativeRoute(Vec3 goal, int nodes) {
			fallbackCalls++;
			try { return PlayerFlightFallback.plan(actor, goal, nodes, allocate(TestRegion.class)); }
			catch (Exception ex) { throw new AssertionError(ex); }
		}

	}

	private static final class TestPlayer extends ServerPlayer {
		TestLevel world;
		Vec3 velocity;
		boolean alive;
		private TestPlayer() { super(null, null, null); }
		@Override public Level level() { return world; }
		@Override public ServerLevel serverLevel() { return world; }
		@Override public boolean isAlive() { return alive; }
		@Override public void resetFallDistance() { fallDistance = 0; }
		@Override public Vec3 getDeltaMovement() { return velocity; }
		@Override public void setDeltaMovement(Vec3 value) { velocity = value; }
	}

	private static final class TestLevel extends ServerLevel {
		boolean loaded;
		long time;
		WorldBorder border;
		@Override public long getGameTime() { return time; }
		AABB wall;
		FlightTerrainScenarios.Scene scene;
		java.util.List<AABB> obstacles;
		private TestLevel() { super(null, null, null, null, null, null, null, false, 0, null, false, null); }
		@Override public boolean hasChunk(int x, int z) { return loaded; }
		@Override public boolean isPositionEntityTicking(BlockPos pos) { return loaded; }
		@Override public boolean noCollision(Entity actor, AABB box) { return (scene == null || scene.clear(box)) && (wall == null || !wall.intersects(box)) && (obstacles == null || obstacles.stream().noneMatch(box::intersects)); }
		@Override public WorldBorder getWorldBorder() { return border; }
		@Override public int getMinBuildHeight() { return -64; }
		@Override public int getHeight() { return 384; }
	}

	private static final class TestRegion extends net.minecraft.world.level.PathNavigationRegion {
		private TestRegion() { super(null, null, null); }
		@Override public net.minecraft.util.profiling.ProfilerFiller getProfiler() { return net.minecraft.util.profiling.InactiveProfiler.INSTANCE; }
	}

	private static TestPlayer player() throws Exception {
		var player = allocate(TestPlayer.class);
		player.world = world(); player.velocity = Vec3.ZERO; player.alive = true;
		player.setUUID(UUID.randomUUID()); player.setId(77);
		position(player, new Vec3(0, 64, 0));
		return player;
	}
	private static TestLevel world() throws Exception {
		var world = allocate(TestLevel.class);
		world.loaded = true; world.border = new WorldBorder();
		set(Level.class, world, "dimension", Level.OVERWORLD);
		return world;
	}
	private static void position(TestPlayer player, Vec3 point) throws Exception {
		set(Entity.class, player, "position", point);
		player.setBoundingBox(new AABB(point.x - .3, point.y, point.z - .3, point.x + .3, point.y + 1.8, point.z + .3));
	}
	private static void set(Class<?> type, Object target, String name, Object value) throws Exception {
		var field = type.getDeclaredField(name); field.setAccessible(true); field.set(target, value);
	}
	private static <T> T allocate(Class<T> type) throws Exception {
		var field = Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
		return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
	}
}
