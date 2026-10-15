package dev.xkmc.youkaishomecoming.content.spell.certification.network;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.client.render.SpellCardTextureCache;
import net.minecraftforge.network.NetworkEvent;

/**
 * 服务端 -> 客户端：下发符卡 84x128 材质快照
 */
@SerialClass
public class CertifiedSpellSnapshotToClient extends SerialPacketBase {

	@SerialClass.SerialField
	public String hash = "";

	@SerialClass.SerialField
	// l2serial allocates incoming arrays only when their initial value is null.
	public byte[] pngBytes;

	public CertifiedSpellSnapshotToClient() {
	}

	public CertifiedSpellSnapshotToClient(String hash, byte[] pngBytes) {
		this.hash = hash;
		this.pngBytes = pngBytes == null ? new byte[0] : pngBytes;
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		context.enqueueWork(() -> {
			if (hash != null && !hash.isBlank() && pngBytes != null) {
				SpellCardTextureCache.onSnapshotReceived(hash, pngBytes);
			}
		});
		context.setPacketHandled(true);
	}
}
