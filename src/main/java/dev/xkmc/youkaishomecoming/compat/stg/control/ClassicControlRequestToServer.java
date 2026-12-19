package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Client requests for server-authoritative STG combat and classic controls. */
@SerialClass
public class ClassicControlRequestToServer extends SerialPacketBase {

	public static final int TOGGLE_MODE = 0;
	public static final int NON_SPELL_ON = 1;
	public static final int NON_SPELL_OFF = 2;
	public static final int CAST_NEXT_SPELL = 3;
	public static final int TOGGLE_COMBAT = 4;
	public static final int FOCUS_ON = 5;
	public static final int FOCUS_OFF = 6;
	static final int FOCUS_REFRESH_TICKS = 10;

	@SerialClass.SerialField
	public int action;

	public ClassicControlRequestToServer() {
	}

	public ClassicControlRequestToServer(int action) {
		this.action = action;
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player != null) {
			context.enqueueWork(() -> ClassicControlService.handleInput(player, action));
		}
		context.setPacketHandled(true);
	}
}
