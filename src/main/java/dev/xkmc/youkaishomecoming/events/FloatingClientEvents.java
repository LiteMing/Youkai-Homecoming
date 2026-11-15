package dev.xkmc.youkaishomecoming.events;

import dev.xkmc.youkaishomecoming.content.effect.FloatingInputToServer;
import dev.xkmc.youkaishomecoming.content.effect.FloatingMovement;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = YoukaisHomecoming.MODID, value = Dist.CLIENT)
public final class FloatingClientEvents {

	private static int last = -1;
	private static long sentAt = Long.MIN_VALUE;

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void input(MovementInputUpdateEvent event) {
		var minecraft = Minecraft.getInstance();
		var player = minecraft.player;
		if (player == null || event.getEntity() != player || !player.hasEffect(YHEffects.FLOATING.get())) {
			last = -1;
			return;
		}
		boolean jump = minecraft.screen == null && event.getInput().jumping;
		boolean descend = minecraft.screen == null && event.getInput().shiftKeyDown;
		boolean pilot = AutoDodgeClientHandlers.isControllingVelocity();
		FloatingMovement.input(player, jump, descend, pilot);
		int state = (jump ? 1 : 0) | (descend ? 2 : 0) | (pilot ? 4 : 0);
		long now = player.level().getGameTime();
		if (state != last || now - sentAt >= 20) {
			YoukaisHomecoming.HANDLER.toServer(new FloatingInputToServer(jump, descend, pilot));
			last = state;
			sentAt = now;
		}
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		last = -1;
		sentAt = Long.MIN_VALUE;
		FloatingMovement.clearClientSettings();
	}
}
