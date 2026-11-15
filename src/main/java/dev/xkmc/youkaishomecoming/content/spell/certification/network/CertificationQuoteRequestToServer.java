package dev.xkmc.youkaishomecoming.content.spell.certification.network;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/**
 * Client → server: request a firm certification quote for a candidate
	 * definition (design doc §18). The client supplies only the id; the server
	 * resolves the canonical definition from its registry.
 */
@SerialClass
public class CertificationQuoteRequestToServer extends SerialPacketBase {

	@SerialClass.SerialField
	public String spellId = "";

	@SerialClass.SerialField
	public long requestId;

	public CertificationQuoteRequestToServer() {
	}

	public CertificationQuoteRequestToServer(dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition definition) {
		this(definition, 0);
	}

	public CertificationQuoteRequestToServer(dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition definition, long requestId) {
		this.spellId = definition.id.toString();
		this.requestId = requestId;
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player == null) return;
		context.enqueueWork(() -> {
			try {
				if (spellId.isEmpty() || spellId.length() > 256) {
					CertificationQuoteRequestHandler.reject(player, spellId, requestId, YHLangData.CERT_QUOTE_MISSING_SPELL_ID.get());
					return;
				}
				var id = net.minecraft.resources.ResourceLocation.tryParse(spellId);
				var definition = id == null ? null : SpellRegistry.get(id);
				if (definition == null) {
					CertificationQuoteRequestHandler.reject(player, spellId, requestId, YHLangData.CERT_QUOTE_UNKNOWN_DEFINITION.get());
					return;
				}
				CertificationQuoteRequestHandler.accept(player, definition, requestId);
			} catch (Exception e) {
				YoukaisHomecoming.LOGGER.error("Unexpected certification quote failure for {}", spellId, e);
				CertificationQuoteRequestHandler.reject(player, spellId, requestId, YHLangData.CERT_QUOTE_INTERNAL_ERROR.get());
			}
		});
		context.setPacketHandled(true);
	}
}
