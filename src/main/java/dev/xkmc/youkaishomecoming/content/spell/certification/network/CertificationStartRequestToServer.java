package dev.xkmc.youkaishomecoming.content.spell.certification.network;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationManager;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationQuote;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationService;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellStorage;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/**
 * Client → server: start the certification for a previously quoted definition.
 * Only the quoteId travels — the server resolves the cached definition, so a
 * tampered client cannot substitute its own (design doc §18).
 */
@SerialClass
public class CertificationStartRequestToServer extends SerialPacketBase {

	@SerialClass.SerialField
	public String quoteId = "";

	@SerialClass.SerialField
	// l2serial allocates incoming arrays only when their initial value is null.
	public byte[] snapshotPng;

	@SerialClass.SerialField
	public boolean freshSnapshot;

	public CertificationStartRequestToServer() {
	}

	public CertificationStartRequestToServer(String quoteId) {
		this(quoteId, new byte[0]);
	}

	public CertificationStartRequestToServer(String quoteId, byte[] snapshotPng) {
		this(quoteId, snapshotPng, false);
	}

	public CertificationStartRequestToServer(String quoteId, byte[] snapshotPng, boolean freshSnapshot) {
		this.quoteId = quoteId;
		this.snapshotPng = snapshotPng == null ? new byte[0] : snapshotPng;
		this.freshSnapshot = freshSnapshot;
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player == null) return;
		context.enqueueWork(() -> {
			CertificationQuote quote = CertificationManager.INSTANCE.getQuote(player);
			if (quote == null || !quote.quoteId().equals(quoteId)) {
				player.displayClientMessage(YHLangData.CERT_START_FAIL.get(
						YHLangData.CERT_START_QUOTE_EXPIRED.get()), false);
				return;
			}
			if (freshSnapshot && snapshotPng != null && snapshotPng.length > 0) {
				DynamicSpellItem.setCardFaceRefreshRequired(CertificationService.findUnfinishedDraft(
						player, quote.healthPlan().rootDefinition().id), false);
			}
			if (!CertificationService.start(player, quote)) {
				player.displayClientMessage(YHLangData.CERT_START_FAIL.get(
						YHLangData.CERT_START_REJECTED.get()), false);
			} else if (snapshotPng != null && snapshotPng.length > 0) {
				CertifiedSpellStorage.saveSnapshot(player.server, quote.definitionHash(), snapshotPng);
				// Refresh existing viewers too, including a previously cached face of this definition.
				for (ServerPlayer viewer : player.server.getPlayerList().getPlayers()) {
					dev.xkmc.youkaishomecoming.init.YoukaisHomecoming.HANDLER.toClientPlayer(
							new CertifiedSpellSnapshotToClient(quote.definitionHash(), snapshotPng), viewer);
				}
			}
		});
		context.setPacketHandled(true);
	}
}
