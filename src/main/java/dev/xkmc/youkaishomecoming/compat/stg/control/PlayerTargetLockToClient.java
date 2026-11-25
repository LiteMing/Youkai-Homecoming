package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraftforge.network.NetworkEvent;

/** Server confirmation for the local screen marker and spell focus projection. */
@SerialClass
public class PlayerTargetLockToClient extends SerialPacketBase {
	@SerialClass.SerialField
	public int entityId = -1;

	public PlayerTargetLockToClient() {}
	public PlayerTargetLockToClient(int entityId) { this.entityId = entityId; }

	@Override
	public void handle(NetworkEvent.Context context) {
		context.enqueueWork(() -> dev.xkmc.youkaishomecoming.content.client.SpellTargetLockClient.applyServerTarget(entityId));
		context.setPacketHandled(true);
	}
}
