package dev.xkmc.youkaishomecoming.content.entity.flight;

import com.google.gson.JsonObject;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server-thread native player routes over the same request, curve and receipt logic as NPC flight. */
@Mod.EventBusSubscriber(modid = YoukaisHomecoming.MODID)
public final class PlayerFlightRoutes {

	private static final Map<UUID, Route> ROUTES = new HashMap<>();
	private PlayerFlightRoutes() { }

	public static boolean activate(ServerPlayer player, String owner, FlightRouteRequest request) {
		Route previous = ROUTES.get(player.getUUID());
		if (previous != null && previous.active && !previous.owner.equals(owner)) return false;
		if (!PlayerRouteMotion.eligible(player)) return false;
		if (!request.dimension().equals(player.level().dimension().location()))
			throw new IllegalArgumentException("Flight route must use the actor's current dimension");
		for (Vec3 point : request.waypoints()) {
			AABB box = player.getBoundingBox().move(point.subtract(player.position()));
			if (box.minY < player.level().getMinBuildHeight() || box.maxY > player.level().getMaxBuildHeight()
					|| !player.level().getWorldBorder().isWithinBounds(box))
				throw new IllegalArgumentException("Flight waypoint outside world or build bounds");
		}
		ROUTES.put(player.getUUID(), new Route(player, owner, request));
		return true;
	}

	public static boolean deactivate(ServerPlayer player, String owner) {
		Route route = ROUTES.get(player.getUUID());
		if (route == null || !route.active || !route.owner.equals(owner)) return false;
		route.finish("CANCELLED");
		return true;
	}

	public static boolean controls(ServerPlayer player) {
		Route route = ROUTES.get(player.getUUID());
		return route != null && route.player == player && route.active && route.controlling
				&& route.level == player.level() && PlayerRouteMotion.eligible(player) && !PlayerRouteMotion.spellOwnsMovement(player);
	}

	public static String statusJson(ServerPlayer player) {
		Route route = ROUTES.get(player.getUUID());
		if (route != null) return route.status();
		return "{\"mode\":\"IDLE\",\"controlling\":false,\"movement_status\":\"IDLE\",\"owner\":\"\",\"route_status\":\"IDLE\",\"reached_waypoints\":0,\"waypoint_count\":0}";
	}

	@SubscribeEvent
	public static void tick(TickEvent.PlayerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
		Route route = ROUTES.get(player.getUUID());
		if (route != null && route.active) route.tick();
	}

	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { ROUTES.remove(event.getEntity().getUUID()); }
	@SubscribeEvent
	public static void respawn(PlayerEvent.PlayerRespawnEvent event) { ROUTES.remove(event.getEntity().getUUID()); }
	@SubscribeEvent
	public static void stopped(ServerStoppedEvent event) { ROUTES.clear(); }

	static class Route {
		private final ServerPlayer player;
		private final ServerLevel level;
		private final String owner;
		private final FlightRouteRequest request;
		private final FlightFollower follower;
		private final FlightAvoidance avoidance = new FlightAvoidance();
		private boolean avoidingTerrain;
		private boolean active = true, controlling, spellSuspended;
		private String receipt = "PENDING", movement = "PENDING";
		private Vec3 velocity;
		private Vec3 facing = Vec3.ZERO;

		Route(ServerPlayer player, String owner, FlightRouteRequest request) {
			this.player = player;
			this.level = player.serverLevel();
			this.owner = owner;
			this.request = request;
			velocity = player.onGround() ? Vec3.ZERO : player.getDeltaMovement();
			follower = new FlightFollower(new FlightPath(player.position(), player.onGround() ? Vec3.ZERO : velocity,
					request.waypoints()), player.position(), FlightFollower.Pacing.ROUTE);
		}

		void tick() {
			if (!active) return;
			if (player.level() != level) { finish("DIMENSION_CHANGED"); return; }
			if (!ready()) { finish(player.isAlive() ? "INTERRUPTED" : "DEFEATED"); return; }
			if (spellOwnsMovement()) {
				spellSuspended = true;
				follower.rebase(player.position());
				receipt = movement = "YIELDING_SPELL";
				velocity = Vec3.ZERO;
				if (controlling) { controlling = false; send(false); }
				return;
			}
			if (spellSuspended) {
				follower.rebase(player.position());
				avoidance.reset(); avoidingTerrain = false;
				spellSuspended = false;
			}
			var settings = request.settings();
			if (controlling) velocity = player.getDeltaMovement();
			if (!Double.isFinite(velocity.lengthSqr()) || velocity.lengthSqr() > 16) { finish("INTERRUPTED"); return; }
			var target = target();
			Vec3 enemy = target != null && target.isAlive() && target.level() == level ? target.position() : null;
			Vec3 desired = follower.desiredVelocity(player.position(), velocity, settings, enemy);
			if (follower.completed()) { finish("COMPLETED"); return; }
			boolean planning = false;
			String bodyReason = PlayerRouteMotion.blockedReason(player, player.getBoundingBox());
			String obstruction = bodyReason != null ? bodyReason : avoidance.obstruction(follower, player.position(), velocity,
					player.getBoundingBox(), settings, box -> PlayerRouteMotion.blockedReason(player, box), level, level.getGameTime(), !avoidingTerrain);
			if (avoidingTerrain && obstruction == null && avoidance.canResume(follower, player.position(), player.getBoundingBox(), settings, box -> PlayerRouteMotion.blockedReason(player, box))) {
				avoidingTerrain = false; avoidance.reset();
			}
			if (obstruction != null && !obstruction.equals("BLOCKED_TERRAIN") && !obstruction.equals("BLOCKED_CLEARANCE")) {
				desired = Vec3.ZERO;
				velocity = Vec3.ZERO;
			} else if (avoidingTerrain || obstruction != null) {
				avoidingTerrain = true;
				desired = avoidance.steer(player.position(), velocity, player.getBoundingBox(), follower.nextWaypoint(), settings,
						box -> PlayerRouteMotion.blockedReason(player, box), level, level.getGameTime(), this::nativeRoute);
				if (desired == null) { desired = Vec3.ZERO; planning = true; }
				if (avoidance.completed() && avoidance.partial()) avoidance.nextLeg();
				else if (avoidance.completed()) { avoidingTerrain = false; avoidance.reset(); }
			}
			var step = FlightMotion.step(velocity, desired, settings, player.getBoundingBox(),
					box -> PlayerRouteMotion.blockedReason(player, box), value -> value, !avoidingTerrain);
			velocity = step.velocity();
			String blocked = step.blocked();
			if ("BLOCKED_TERRAIN".equals(blocked)) { avoidingTerrain = true; avoidance.invalidate(); }
			movement = blocked != null && velocity.lengthSqr() < 1.0e-8 ? blocked
					: bodyReason != null ? bodyReason : planning ? "PLANNING_ROUTE"
					: obstruction != null && !avoidingTerrain ? obstruction : avoidingTerrain ? "AVOIDING_TERRAIN" : "ACTIVE";
			receipt = movement;
			controlling = true;
			facing = settings.facing() == FlightSettings.Facing.TARGET && enemy != null
					? target.getEyePosition().subtract(player.getEyePosition()) : velocity;
			// Set expected momentum for vanilla packet validation, never call move()/teleport() here.
			player.setDeltaMovement(velocity);
			player.resetFallDistance();
			send(true);
		}

		void finish(String reason) {
			boolean owned = controlling;
			active = false;
			avoidance.reset(); avoidingTerrain = false;
			controlling = false;
			receipt = reason;
			movement = reason;
			velocity = Vec3.ZERO;
			if (owned && !spellOwnsMovement()) player.setDeltaMovement(Vec3.ZERO);
			send(false);
		}

		FlightAvoidance.NativeRoute nativeRoute(Vec3 destination, int nodes) { return PlayerFlightFallback.plan(player, destination, nodes); }

		boolean ready() { return PlayerRouteMotion.eligible(player); }
		boolean spellOwnsMovement() { return PlayerRouteMotion.spellOwnsMovement(player); }
		net.minecraft.world.entity.LivingEntity target() { return GrazeCapability.HOLDER.get(player).findAny(player).orElse(null); }

		void send(boolean controlling) {
			YoukaisHomecoming.HANDLER.toClientPlayer(new PlayerFlightMotionToClient(player, controlling, velocity,
					YHModConfig.COMMON.playerFlightControlTimeoutTicks.get(), follower.reached(), follower.size(), facing), player);
		}

		String status() {
			var out = new JsonObject();
			out.addProperty("mode", active ? "ROUTE" : "IDLE");
			out.addProperty("controlling", controls(player));
			out.addProperty("movement_status", movement);
			out.addProperty("owner", owner);
			out.addProperty("avoidance_active", avoidingTerrain);
			out.addProperty("avoidance_curve", avoidance.hasCurve());
			out.addProperty("avoidance_path_status", avoidance.status());
			out.addProperty("avoidance_search_budget", avoidance.lastBudget());
			out.addProperty("route_status", receipt);
			out.addProperty("reached_waypoints", follower.reached());
			out.addProperty("waypoint_count", follower.size());
			return out.toString();
		}
	}
}
