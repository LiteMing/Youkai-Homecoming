package dev.xkmc.youkaishomecoming.compat.kubejs;

import dev.xkmc.youkaishomecoming.content.entity.flight.FlightRouteRequest;
import dev.xkmc.youkaishomecoming.content.entity.youkai.GeneralYoukaiEntity;
import net.minecraft.world.entity.Entity;

/** Explicit server-thread flight routes; also callable from Java without KubeJS. */
public final class YHFlightApi {
	private YHFlightApi() {}
	public static int getApiVersion() { return 1; }

	public static boolean activate(Entity entity, String owner, String json) {
		GeneralYoukaiEntity actor = requireActor(entity);
		requireOwner(owner);
		return actor.flightGoal().activate(owner, FlightRouteRequest.parse(json));
	}

	public static boolean deactivate(Entity entity, String owner) {
		GeneralYoukaiEntity actor = requireActor(entity);
		requireOwner(owner);
		return actor.flightGoal().cancel(owner);
	}

	public static String getStatusJson(Entity entity) { return requireActor(entity).flightGoal().statusJson(); }

	private static void requireOwner(String owner) {
		if (owner == null || owner.isBlank()) throw new IllegalArgumentException("Flight requires a nonblank owner");
	}

	private static GeneralYoukaiEntity requireActor(Entity entity) {
		if (!(entity instanceof GeneralYoukaiEntity actor) || entity.level().isClientSide()
				|| entity.getServer() == null || !entity.getServer().isSameThread())
			throw new IllegalArgumentException("Flight requires a GeneralYoukai/Boss on the server thread");
		return actor;
	}
}
