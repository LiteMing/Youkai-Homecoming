package dev.xkmc.youkaishomecoming.events;

import dev.xkmc.youkaishomecoming.content.entity.flight.PlayerFlightMotionToClient;
import dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = YoukaisHomecoming.MODID, value = Dist.CLIENT)
public final class PlayerFlightClient {
	private PlayerFlightClient() { }

	public static void receive(PlayerFlightMotionToClient packet) {
		var player = Minecraft.getInstance().player;
		if (player == null || !packet.valid() || player.getId() != packet.entityId
				|| !player.level().dimension().location().toString().equals(packet.dimension)) return;
		Vec3 velocity = new Vec3(packet.x, packet.y, packet.z);
		PlayerRouteMotion.receive(player, packet.active, velocity, packet.ticks, packet.reached, packet.count,
				packet.face, packet.yaw, packet.pitch);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void input(MovementInputUpdateEvent event) {
		if (!PlayerRouteMotion.controls(event.getEntity())) return;
		var input = event.getInput();
		input.forwardImpulse = input.leftImpulse = 0;
		input.up = input.down = input.left = input.right = input.jumping = input.shiftKeyDown = false;
		event.getEntity().setSprinting(false);
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { PlayerRouteMotion.clearClient(); }
}
