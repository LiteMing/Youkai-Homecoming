package dev.xkmc.youkaishomecoming.content.spell.certification.network;

import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationManager;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationQuote;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationService;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftContext;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftDiagnostics;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;

/** Server-owned quote rules remain authoritative; diagnostics explain their rejection. */
public final class CertificationQuoteRequestHandler {
	private CertificationQuoteRequestHandler() { }

	public static void accept(ServerPlayer player, SpellDefinition definition) {
		accept(player, definition, 0);
	}

	public static void accept(ServerPlayer player, SpellDefinition definition, long requestId) {
		accept(player, definition, requestId, false);
	}

	public static void accept(ServerPlayer player, SpellDefinition definition, long requestId, boolean candidate) {
		CertificationManager.INSTANCE.clearQuote(player.getUUID());
		if (!dev.xkmc.youkaishomecoming.init.data.YHModConfig.COMMON.certificationEnabled.get()) {
			reject(player, definition.id.toString(), requestId, YHLangData.CERT_DISABLED.get());
			return;
		}
		ItemStack draft = candidate ? SpellDraftContext.findAuthoringDraft(player, definition.id)
				: CertificationService.findUnfinishedDraft(player, definition.id);
		if (draft.isEmpty()) {
			reject(player, definition.id.toString(), requestId, YHLangData.CERT_QUOTE_MISSING_DRAFT.get());
			return;
		}
		SpellDraftDiagnostics.Report report = SpellDraftDiagnostics.Report.EMPTY;
		CertificationQuote quote;
		try {
			definition = dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem.applyDraftTraits(draft, definition);
			report = SpellDraftDiagnostics.inspect(definition, SpellDraftContext.capture(player, definition.id), SpellRegistry::get);
			// Never replace the certification gate with a client/editor approximation.
			quote = CertificationService.quoteDraft(player, definition, draft);
			if (!dev.xkmc.youkaishomecoming.content.spell.runtime.CustomSpellStorage.saveSpell(player.server, definition)) {
				throw new IllegalStateException("Failed to persist draft card traits");
			}
			if (candidate && SpellRegistry.getOrigin(definition.id) == null) {
				dev.xkmc.youkaishomecoming.content.spell.runtime.CustomSpellStorage.saveOwner(player.server, definition.id, player.getUUID());
			}
			SpellRegistry.register(definition);
			if (dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem.getSpellId(draft) == null) {
				dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem.bindCreatedSpellId(draft, definition.id);
				player.getInventory().setChanged();
				player.containerMenu.broadcastChanges();
			}
		} catch (IllegalArgumentException e) {
			YoukaisHomecoming.LOGGER.info("Certification quote rejected for {}: {}", definition.id, e.getMessage());
			var findings = new ArrayList<>(report.findings());
			findings.add(new SpellDraftDiagnostics.Finding(true, "", Component.translatable(
					SpellDraftDiagnostics.LANG + "analysis", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())));
			report = new SpellDraftDiagnostics.Report(findings);
			reject(player, definition.id.toString(), requestId, report);
			return;
		} catch (RuntimeException e) {
			YoukaisHomecoming.LOGGER.error("Certification quote failed for {}", definition.id, e);
			reject(player, definition.id.toString(), requestId, YHLangData.CERT_QUOTE_INTERNAL_ERROR.get());
			return;
		}
		try {
			var warnings = new SpellDraftDiagnostics.Report(report.findings().stream().filter(f -> !f.blocking()).toList());
			var response = new CertificationQuoteToClient(player, definition.id.toString(), requestId, quote, warnings);
			CertificationManager.INSTANCE.setQuote(player, quote, definition);
			YoukaisHomecoming.HANDLER.toClientPlayer(response, player);
		} catch (RuntimeException e) {
			YoukaisHomecoming.LOGGER.error("Certification payment quote failed for {}", definition.id, e);
			reject(player, definition.id.toString(), requestId, YHLangData.CERT_QUOTE_INTERNAL_ERROR.get());
		}
	}

	public static void reject(ServerPlayer player, String spellId, long requestId, Component reason) {
		reject(player, spellId, requestId, new SpellDraftDiagnostics.Report(List.of(
				new SpellDraftDiagnostics.Finding(true, "", reason))));
	}

	private static void reject(ServerPlayer player, String spellId, long requestId, SpellDraftDiagnostics.Report report) {
		CertificationManager.INSTANCE.clearQuote(player.getUUID());
		YoukaisHomecoming.HANDLER.toClientPlayer(new CertificationQuoteErrorToClient(spellId, requestId, report), player);
		Component first = report.findings().stream().filter(SpellDraftDiagnostics.Finding::blocking)
				.map(SpellDraftDiagnostics.Finding::message).findFirst().orElse(YHLangData.CERT_QUOTE_ANALYSIS_REJECTED.get());
		player.displayClientMessage(YHLangData.CERT_QUOTE_FAIL.get(first), false);
	}
}
