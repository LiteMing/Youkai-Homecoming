package dev.xkmc.youkaishomecoming.content.spell.preview;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftContext;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Read-only limits/permission request; never imports, registers or saves editor content. */
@SerialClass
public class SpellDraftContextRequestToServer extends SerialPacketBase {
	@SerialClass.SerialField public String spellId = "";
	@SerialClass.SerialField public long requestId;
	private static final java.util.Map<ServerPlayer, Integer> LAST_REQUEST = new java.util.WeakHashMap<>();
	public SpellDraftContextRequestToServer() { }
	public SpellDraftContextRequestToServer(ResourceLocation spellId, long requestId) {
		this.spellId = spellId.toString(); this.requestId = requestId;
	}
	@Override public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player == null) return;
		context.enqueueWork(() -> {
			if (spellId.length() > 256) return;
			ResourceLocation id = ResourceLocation.tryParse(spellId);
			if (id == null) return;
			int now = player.server.getTickCount(); Integer previous = LAST_REQUEST.get(player);
			if (previous != null && now >= previous && now - previous < 10) return;
			LAST_REQUEST.put(player, now);
			YoukaisHomecoming.HANDLER.toClientPlayer(new SpellDraftContextToClient(spellId, requestId,
					SpellDraftContext.capture(player, id).save()), player);
		});
		context.setPacketHandled(true);
	}
}
