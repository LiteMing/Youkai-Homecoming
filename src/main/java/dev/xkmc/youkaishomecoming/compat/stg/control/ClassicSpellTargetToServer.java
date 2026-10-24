package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.NetworkEvent;

/** A client target is only a request; entity lookup and eligibility stay server-owned. */
@SerialClass
public class ClassicSpellTargetToServer extends SerialPacketBase {

	@SerialClass.SerialField
	public int entityId = -1;

	public ClassicSpellTargetToServer() {
	}

	public ClassicSpellTargetToServer(int entityId) {
		this.entityId = entityId;
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player != null) {
			context.enqueueWork(() -> {
				var entity = entityId < 0 ? null : player.serverLevel().getEntity(entityId);
				ClassicControlService.setSpellAimTarget(player, entity instanceof LivingEntity living ? living : null);
			});
		}
		context.setPacketHandled(true);
	}
}
