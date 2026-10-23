package dev.xkmc.youkaishomecoming.content.capability;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;

/** Client-only projection of the pending PvP opponent outline. */
@SerialClass
public class PvpDuelInviteToClient extends SerialPacketBase {
	@SerialClass.SerialField public UUID opponent;
	@SerialClass.SerialField public String name;
	@SerialClass.SerialField public boolean recipient;
	@SerialClass.SerialField public boolean active;

	public PvpDuelInviteToClient() {
	}

	public PvpDuelInviteToClient(UUID opponent, String name, boolean recipient, boolean active) {
		this.opponent = opponent;
		this.name = name;
		this.recipient = recipient;
		this.active = active;
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		context.enqueueWork(() -> PvpDuelInviteClientState.set(opponent, name, recipient, active));
		context.setPacketHandled(true);
	}
}
