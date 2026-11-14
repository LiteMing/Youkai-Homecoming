package dev.xkmc.youkaishomecoming.content.entity.flight;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Explicit public route input. No tags, other mods' modes or persisted activation are consulted. */
public record FlightRouteRequest(ResourceLocation dimension, List<Vec3> waypoints, FlightSettings settings) {

	private static final Set<String> FIELDS = Set.of("dimension", "waypoints", "cruise_speed", "max_speed",
			"max_acceleration", "look_ahead", "arrival_radius", "target_distance", "distance_speed_factor", "facing");

	public FlightRouteRequest {
		if (dimension == null || settings == null || waypoints == null || waypoints.isEmpty() || waypoints.size() > 1024)
			throw new IllegalArgumentException("Flight requires a dimension and 1..1024 waypoints");
		waypoints = List.copyOf(waypoints);
		Vec3 previous = null;
		for (Vec3 point : waypoints) {
			if (!Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)
					|| Math.abs(point.x) >= 30_000_000 || Math.abs(point.z) >= 30_000_000)
				throw new IllegalArgumentException("Non-finite or out-of-world flight waypoint");
			if (previous != null && previous.distanceTo(point) <= settings.arrivalRadius() * 2)
				throw new IllegalArgumentException("Consecutive flight waypoint arrival spheres must not overlap");
			previous = point;
		}
	}

	public static FlightRouteRequest parse(String json) {
		JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
		if (!FIELDS.containsAll(obj.keySet())) throw new IllegalArgumentException("Unknown flight route field");
		if (!obj.has("dimension") || !obj.get("dimension").isJsonPrimitive()
				|| !obj.getAsJsonPrimitive("dimension").isString() || !obj.has("waypoints") || !obj.get("waypoints").isJsonArray())
			throw new IllegalArgumentException("Flight requires dimension and waypoints");
		var points = new ArrayList<Vec3>();
		for (JsonElement element : obj.getAsJsonArray("waypoints")) {
			JsonObject p = element.getAsJsonObject();
			if (!p.keySet().equals(Set.of("x", "y", "z"))) throw new IllegalArgumentException("Waypoint requires only x/y/z");
			points.add(new Vec3(number(p, "x", 0), number(p, "y", 0), number(p, "z", 0)));
		}
		var d = FlightSettings.defaults();
		var facing = d.facing();
		if (obj.has("facing")) {
			if (!obj.get("facing").isJsonPrimitive() || !obj.getAsJsonPrimitive("facing").isString())
				throw new IllegalArgumentException("Flight facing must be TARGET or TRAVEL");
			facing = FlightSettings.Facing.valueOf(obj.get("facing").getAsString());
		}
		return new FlightRouteRequest(ResourceLocation.tryParse(obj.get("dimension").getAsString()), points,
				new FlightSettings(number(obj, "cruise_speed", d.cruiseSpeed()), number(obj, "max_speed", d.maxSpeed()),
						number(obj, "max_acceleration", d.maxAcceleration()), number(obj, "look_ahead", d.lookAhead()),
						number(obj, "arrival_radius", d.arrivalRadius()), number(obj, "target_distance", d.targetDistance()),
						number(obj, "distance_speed_factor", d.distanceSpeedFactor()), facing));
	}

	private static double number(JsonObject obj, String key, double fallback) {
		if (!obj.has(key)) return fallback;
		if (!obj.get(key).isJsonPrimitive() || !obj.getAsJsonPrimitive(key).isNumber())
			throw new IllegalArgumentException("Expected numeric flight field: " + key);
		return obj.get(key).getAsDouble();
	}
}
