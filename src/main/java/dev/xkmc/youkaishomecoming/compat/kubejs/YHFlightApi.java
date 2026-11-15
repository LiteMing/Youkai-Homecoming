package dev.xkmc.youkaishomecoming.compat.kubejs;

import dev.xkmc.youkaishomecoming.content.entity.flight.FlightRouteRequest;
import dev.xkmc.youkaishomecoming.content.entity.flight.PlayerFlightRoutes;
import dev.xkmc.youkaishomecoming.content.entity.youkai.GeneralYoukaiEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Explicit server-thread flight routes; also callable from Java without KubeJS. */
public final class YHFlightApi {
	private YHFlightApi() {}
	public static int getApiVersion() { return 2; }

	public static boolean activate(Entity entity, String owner, String json) {
		requireActor(entity);
		requireOwner(owner);
		var route = FlightRouteRequest.parse(json);
		return entity instanceof ServerPlayer player ? PlayerFlightRoutes.activate(player, owner, route)
				: ((GeneralYoukaiEntity) entity).flightGoal().activate(owner, route);
	}

	public static boolean deactivate(Entity entity, String owner) {
		requireActor(entity);
		requireOwner(owner);
		return entity instanceof ServerPlayer player ? PlayerFlightRoutes.deactivate(player, owner)
				: ((GeneralYoukaiEntity) entity).flightGoal().cancel(owner);
	}

	public static String getStatusJson(Entity entity) {
		requireActor(entity);
		return entity instanceof ServerPlayer player ? PlayerFlightRoutes.statusJson(player)
				: ((GeneralYoukaiEntity) entity).flightGoal().statusJson();
	}

	private static void requireOwner(String owner) {
		if (owner == null || owner.isBlank()) throw new IllegalArgumentException("Flight requires a nonblank owner");
	}

	private static void requireActor(Entity entity) {
		if (!(entity instanceof GeneralYoukaiEntity || entity instanceof ServerPlayer) || entity.level().isClientSide()
				|| entity.getServer() == null || !entity.getServer().isSameThread())
			throw new IllegalArgumentException("Flight requires a GeneralYoukai/Boss or player on the server thread");
	}
}
