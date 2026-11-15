package dev.xkmc.youkaishomecoming.content.spell.preview;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.network.NetworkEvent;

@SerialClass
public class SpellDraftContextToClient extends SerialPacketBase {
	@SerialClass.SerialField public String spellId = "";
	@SerialClass.SerialField public long requestId;
	@SerialClass.SerialField public CompoundTag data = new CompoundTag();
	public SpellDraftContextToClient() { }
	public SpellDraftContextToClient(String spellId, long requestId, CompoundTag data) {
		this.spellId = spellId; this.requestId = requestId; this.data = data;
	}
	@Override public void handle(NetworkEvent.Context context) {
		context.enqueueWork(() -> SpellDraftDiagnosticsClient.accept(this));
		context.setPacketHandled(true);
	}
}
