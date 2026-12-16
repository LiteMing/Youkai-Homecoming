package dev.xkmc.youkaishomecoming.client.screen;

import dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellStorage;
import dev.xkmc.youkaishomecoming.content.spell.certification.network.CertificationClientHandler;
import dev.xkmc.youkaishomecoming.content.spell.certification.network.CertificationQuoteToClient;
import dev.xkmc.youkaishomecoming.content.spell.certification.network.CertificationQuoteErrorToClient;
import dev.xkmc.youkaishomecoming.content.spell.preview.SpellEditorNetworkClient;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftContext;
import dev.xkmc.youkaishomecoming.content.spell.certification.network.CertificationStartRequestToServer;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Server certification dialog (design doc §5.2, §18): read-only health-plan
 * totals, firm quote display (server-authoritative) and start confirmation. The client never
 * declares success; every parameter is re-clamped server-side and the
 * definition is resolved from the quote cache (quoteId only).
 */
public class CertificationScreen extends Screen {

	private final SpellDefinition definition;
	private final Screen parentScreen;
	private Component status = Component.empty();
	private Button requestButton;
	private Button startButton;
	private int detailScroll;
	private int contentHeight;
	private CertificationQuoteToClient cachedQuote;
	private java.util.List<Component> cachedErrors;
	private int cachedWidth = -1;
	private java.util.List<net.minecraft.util.FormattedCharSequence> detailLines = java.util.List.of();
	private static final String LANG = "youkaishomecoming.cert.screen.";

	public CertificationScreen(SpellDefinition definition) {
		this(definition, null);
	}

	public CertificationScreen(SpellDefinition definition, @org.jetbrains.annotations.Nullable Screen parentScreen) {
		super(Component.translatable("youkaishomecoming.cert.screen.title"));
		this.definition = definition;
		this.parentScreen = parentScreen;
		CertificationClientHandler.clearPendingQuote();
	}

	@Override
	protected void init() {
		int cx = width / 2;
		int formWidth = Math.min(320, width - 24);
		var health = addRenderableWidget(Button.builder(Component.translatable(LANG + "health_source"), b -> { })
				.bounds(cx - formWidth / 2, 30, formWidth, 20).build());
		health.active = false;
		var arena = addRenderableWidget(Button.builder(Component.translatable(LANG + "arena_server"), b -> { })
				.bounds(cx - formWidth / 2, 54, formWidth, 20).build());
		arena.active = false;
		int buttonWidth = Math.min(130, (width - 36) / 2);
		requestButton = addRenderableWidget(Button.builder(Component.translatable(LANG + "request_quote"), b -> requestQuote())
				.bounds(cx - buttonWidth - 6, 80, buttonWidth, 20).build());
		startButton = addRenderableWidget(Button.builder(Component.translatable(LANG + "start"), b -> startCertification())
				.bounds(cx + 6, 80, buttonWidth, 20).build());
		startButton.active = false;
		addRenderableWidget(Button.builder(Component.translatable(LANG + "cancel"), b -> onClose())
				.bounds(cx - 40, height - 26, 80, 20).build());
		cachedWidth = -1;
	}

	private void requestQuote() {
		long requestId = CertificationClientHandler.beginQuoteRequest(definition.id.toString());
		detailScroll = 0;
		if (SpellEditorNetworkClient.quote(definition, requestId)) {
			status = Component.translatable(LANG + "quote_requested");
		} else {
			CertificationClientHandler.clearPendingQuote();
			status = Component.translatable("youkaishomecoming.spell_editor.error.encode_failed");
		}
	}

	@Override
	public void onClose() {
		CertificationClientHandler.clearPendingQuote();
		if (minecraft != null) minecraft.setScreen(parentScreen);
	}

	private void startCertification() {
		var quote = CertificationClientHandler.getPendingQuote();
		if (quote == null || !definition.id.toString().equals(quote.spellId) || CertificationClientHandler.quoteWaiting()) {
			status = Component.translatable("youkaishomecoming.cert.screen.no_quote");
			return;
		}

		boolean freshSnapshotRequired = requiresFreshSnapshot();
		// Reuse the decorative card face across definition edits unless a washed draft requires a new photo.
		String safeId = dev.xkmc.youkaishomecoming.client.render.SpellCardTextureCache.toStorageKey(definition.id.toString());
		java.nio.file.Path file = Minecraft.getInstance().gameDirectory.toPath()
				.resolve("spell_snapshots").resolve(safeId + ".png");
		if (!freshSnapshotRequired && java.nio.file.Files.isRegularFile(file)) {
			try {
				byte[] snap = java.nio.file.Files.readAllBytes(file);
				dev.xkmc.youkaishomecoming.client.render.SpellCardTextureCache.saveLocalSnapshot(
						CertifiedSpellStorage.snapshotHash(snap), snap);
				YoukaisHomecoming.HANDLER.toServer(new CertificationStartRequestToServer(quote.quoteId, snap));
				CertificationClientHandler.clearPendingQuote();
				onClose();
				return;
			} catch (Exception ignored) {
			}
		}

		// 本地尚无快照，进入视口取景拍照流程
		if (parentScreen instanceof dev.xkmc.youkaishomecoming.content.spell.preview.SpellPreviewScreen previewScreen) {
			previewScreen.getViewport().setCardFrameGuideActive(true);
			byte[] snap = dev.xkmc.youkaishomecoming.content.spell.preview.SpellSnapshotRenderer.captureSnapshot(
					previewScreen.getScene(), previewScreen.getViewport(), 0);
			if (snap != null && snap.length > 0) {
				Minecraft.getInstance().setScreen(
						new SpellCardSnapshotConfirmScreen(previewScreen, snap, () -> {
							previewScreen.getViewport().setCardFrameGuideActive(false);
							saveConfirmedSnapshot(snap);
							YoukaisHomecoming.HANDLER.toServer(new CertificationStartRequestToServer(
									quote.quoteId, snap, freshSnapshotRequired));
							CertificationClientHandler.clearPendingQuote();
						}));
				return;
			}
		}

		// 兜底直接开始
		YoukaisHomecoming.HANDLER.toServer(new CertificationStartRequestToServer(quote.quoteId, new byte[0]));
		CertificationClientHandler.clearPendingQuote();
		onClose();
	}

	private boolean requiresFreshSnapshot() {
		var player = Minecraft.getInstance().player;
		if (player == null || definition == null || player.isCreative() || player.hasPermissions(2)) return false;
		var stack = SpellDraftContext.findDraft(player, definition.id);
		return !stack.isEmpty() && DynamicSpellItem.requiresCardFaceRefresh(stack);
	}

	private void saveConfirmedSnapshot(byte[] snapBytes) {
		if (snapBytes == null || snapBytes.length == 0 || definition == null) return;
		dev.xkmc.youkaishomecoming.client.render.SpellCardTextureCache.saveLocalSnapshot(
				definition.id.toString(), snapBytes);
		dev.xkmc.youkaishomecoming.client.render.SpellCardTextureCache.saveLocalSnapshot(
				CertifiedSpellStorage.snapshotHash(snapBytes), snapBytes);
	}

	@Override
	public void renderBackground(GuiGraphics gui) {
		// The dialog draws its own background; never invoke the vanilla blur path.
	}

	private int detailsBottom() { return height - 36; }

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		gui.fill(0, 0, width, height, 0xD0101010);
		var quote = CertificationClientHandler.getPendingQuote();
		var errors = CertificationClientHandler.quoteErrors();
		boolean waiting = CertificationClientHandler.quoteWaiting();
		requestButton.active = !waiting;
		startButton.active = !waiting && quote != null && definition.id.toString().equals(quote.spellId);
		if (waiting) status = Component.translatable(LANG + "quote_requested");
		else if (!errors.isEmpty()) status = Component.translatable(LANG + "quote_failed");
		else if (quote != null) status = Component.translatable(LANG + "quote_ready");
		gui.drawCenteredString(font, title, width / 2, 12, 0xFFFFFFFF);
		gui.drawCenteredString(font, status, width / 2, 108, errors.isEmpty() ? 0xFFFFFFAA : 0xFFFF8888);
		if (quote != cachedQuote || errors != cachedErrors || cachedWidth != width) {
			cachedQuote = quote; cachedErrors = errors; cachedWidth = width;
			java.util.List<Component> components = new java.util.ArrayList<>();
			if (!errors.isEmpty()) components.addAll(errors);
			else if (quote != null) addQuoteDetails(components, quote);
			else components.add(Component.translatable(LANG + "quote_hint"));
			java.util.List<net.minecraft.util.FormattedCharSequence> lines = new java.util.ArrayList<>();
			for (Component component : components) {
				lines.addAll(font.split(component, Math.max(40, width - 48)));
				lines.add(Component.empty().getVisualOrderText());
			}
			detailLines = java.util.List.copyOf(lines);
			contentHeight = detailLines.size() * (font.lineHeight + 2);
			detailScroll = 0;
		}
		int bottom = detailsBottom();
		int viewportHeight = Math.max(1, bottom - 126);
		detailScroll = Math.max(0, Math.min(detailScroll, Math.max(0, contentHeight - viewportHeight)));
		gui.enableScissor(16, 124, width - 16, Math.max(125, bottom));
		int y = 126 - detailScroll;
		for (var line : detailLines) {
			if (y + font.lineHeight >= 124 && y < bottom) gui.drawString(font, line, 24, y, 0xFFE0E0E0, false);
			y += font.lineHeight + 2;
		}
		gui.disableScissor();
		if (contentHeight > viewportHeight) {
			int thumb = Math.max(10, viewportHeight * viewportHeight / contentHeight);
			int at = 126 + (viewportHeight - thumb) * detailScroll / Math.max(1, contentHeight - viewportHeight);
			gui.fill(width - 17, 126, width - 15, bottom, 0xFF303038);
			gui.fill(width - 17, at, width - 15, at + thumb, 0xFFAAAAAA);
		}
		super.render(gui, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
		if (mouseY >= 124 && mouseY < detailsBottom()) {
			detailScroll -= (int) (delta * (font.lineHeight + 2) * 3);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, delta);
	}

	private void addQuoteDetails(java.util.List<Component> lines, CertificationQuoteToClient quote) {
		lines.add(Component.translatable(LANG + "start_payment", paymentText(quote.payments.getCompound("start"))));
		lines.add(quote.payments.contains("issue")
				? Component.translatable(LANG + "issue_payment", paymentText(quote.payments.getCompound("issue")))
				: Component.translatable(LANG + "issue_disabled"));
		lines.add(Component.translatable(LANG + "refund", String.format(Locale.ROOT, "%.0f%%", quote.refundRatio * 100)));
		lines.add(Component.translatable(LANG + "payment_override"));
		if (quote.payments.getBoolean("last_spell")) lines.add(Component.translatable(LANG + "last_spell_payment"));
		else lines.add(Component.translatable(LANG + "cast_payment", paymentText(quote.payments.getCompound("cast_stg")),
				paymentText(quote.payments.getCompound("cast_non_stg"))));
		lines.add(Component.translatable(LANG + "summary", quote.durationTicks, quote.spellHp, quote.rewardDurationTicks,
				String.format(Locale.ROOT, "%.2f", quote.durationTicks <= 0 ? 0 : quote.rewardDurationTicks / (double) quote.durationTicks),
				String.format(Locale.ROOT, "%.0f", quote.arenaHalfSize)));
		lines.add(Component.translatable(LANG + "nodes", quote.ordinaryNodes, quote.freeNodeCount,
				Math.max(0, quote.ordinaryNodes - quote.freeNodeCount), quote.nodeCostUnits,
				quote.experimentalNodes, quote.operatorOnlyNodes));
		lines.add(Component.translatable(LANG + "performance", formatBudget(quote.maxSpawnPerTick), formatBudget(quote.maxSpawnBudget),
				formatBudget(quote.peakAliveUpperBound), formatBudget(quote.maxPeakBudget)));
		lines.add(Component.translatable(LANG + "performance_work", formatBudget(quote.projectileTicks), formatBudget(quote.maxProjectileTicksBudget),
				formatBudget(quote.hookExecutionUpperBound), formatBudget(quote.maxHookExecutionsBudget)));
		lines.add(Component.translatable(LANG + "snapshot_hint"));
		lines.addAll(CertificationQuoteErrorToClient.decode(quote.details));
	}

	/** Provider amounts are in their own units: Bomb uses fifths, XP uses levels. */
	public static Component paymentText(net.minecraft.nbt.CompoundTag payment) {
		String provider = payment.getString("provider");
		long amount = payment.getLong("amount");
		return switch (provider) {
			case "youkaishomecoming:experience" -> Component.translatable(LANG + "payment.experience", amount);
			case "youkaishomecoming:bomb" -> Component.translatable(LANG + "payment.bomb", String.format(Locale.ROOT, "%.1f", amount / 5.0));
			case "youkaishomecoming:points" -> Component.translatable(LANG + "payment.points", amount);
			case "youkaishomecoming:life" -> Component.translatable(LANG + "payment.life", amount);
			default -> Component.translatable(LANG + "payment.custom", provider, amount, payment.getString("description"));
		};
	}

	private static String formatBudget(long value) {
		return String.format(Locale.ROOT, "%,d", value);
	}
}
