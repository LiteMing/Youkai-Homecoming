package dev.xkmc.youkaishomecoming.content.effect;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraftforge.network.NetworkEvent;

import java.util.Map;
import java.util.WeakHashMap;

@SerialClass
public final class FloatingInputToServer extends SerialPacketBase {

	private static final Map<net.minecraft.server.level.ServerPlayer, FloatingMovement.Settings> SENT = new WeakHashMap<>();
	@SerialClass.SerialField public boolean jump;
	@SerialClass.SerialField public boolean descend;
	@SerialClass.SerialField public boolean pilot;

	public FloatingInputToServer() { }

	public FloatingInputToServer(boolean jump, boolean descend, boolean pilot) {
		this.jump = jump;
		this.descend = descend;
		this.pilot = pilot;
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		var player = context.getSender();
		if (player == null || !player.hasEffect(YHEffects.FLOATING.get())) return;
		FloatingMovement.input(player, jump, descend, pilot);
		var settings = FloatingMovement.Settings.configured();
		if (!settings.equals(SENT.put(player, settings))) {
			YoukaisHomecoming.HANDLER.toClientPlayer(new FloatingSettingsToClient(settings), player);
		}
	}
}
