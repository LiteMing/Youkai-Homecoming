package dev.xkmc.fastprojectileapi.render.virtual;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.LaserHitDispositionEffect;
import net.minecraftforge.network.NetworkEvent;

/**
 * Server-authoritative wall projection for virtual lasers.
 *
 * <p>Virtual client projectiles intentionally do not run world block collision,
 * so their visible endpoint must be projected from the server hit result.</p>
 */
@SerialClass
public class DanmakuLaserHitSyncPacket extends SerialPacketBase {

	@SerialClass.SerialField
	private int entityId;
	@SerialClass.SerialField
	private LaserHitDispositionEffect disposition = LaserHitDispositionEffect.UNRESOLVED;
	@SerialClass.SerialField
	private double wallDistance;

	public DanmakuLaserHitSyncPacket() {
	}

	public DanmakuLaserHitSyncPacket(int entityId, LaserHitDispositionEffect disposition,
			double wallDistance) {
		this.entityId = entityId;
		this.disposition = disposition == null ? LaserHitDispositionEffect.UNRESOLVED : disposition;
		this.wallDistance = wallDistance;
	}

	@Override
	public void handle(NetworkEvent.Context ctx) {
		ctx.enqueueWork(() -> DanmakuClientHandler.applyLaserHitProjection(
				entityId, disposition, wallDistance));
		ctx.setPacketHandled(true);
	}
}
