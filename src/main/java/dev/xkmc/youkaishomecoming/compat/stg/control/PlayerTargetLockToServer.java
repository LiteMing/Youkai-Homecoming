package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.NetworkEvent;

/** Client target requests are always rechecked by the server's spell-target policy. */
@SerialClass
public class PlayerTargetLockToServer extends SerialPacketBase {
	@SerialClass.SerialField
	public int entityId = -1;

	public PlayerTargetLockToServer() {}
	public PlayerTargetLockToServer(int entityId) { this.entityId = entityId; }

	@Override
	public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player != null) context.enqueueWork(() -> {
			var entity = entityId < 0 ? null : player.serverLevel().getEntity(entityId);
			ClassicControlService.setPlayerLockTarget(player, entity instanceof LivingEntity living ? living : null);
		});
		context.setPacketHandled(true);
	}
}
