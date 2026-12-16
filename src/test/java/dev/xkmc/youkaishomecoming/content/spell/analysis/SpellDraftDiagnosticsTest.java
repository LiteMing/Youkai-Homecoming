package dev.xkmc.youkaishomecoming.content.spell.analysis;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.youkaishomecoming.client.screen.CertificationScreen;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.item.danmaku.SpellItemCost;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.action.*;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationQuote;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationService;
import dev.xkmc.youkaishomecoming.content.spell.certification.network.*;
import dev.xkmc.youkaishomecoming.content.spell.definition.*;
import dev.xkmc.youkaishomecoming.content.spell.registry.SpellItemAutoRegister;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.content.spell.payment.*;
import dev.xkmc.youkaishomecoming.content.spell.preview.*;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import io.netty.buffer.Unpooled;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.ForgeRegistry;
import sun.misc.Unsafe;

import java.util.*;

/** Actual user JSON, grant/policy projection, native packets and fee units; no game launch. */
public final class SpellDraftDiagnosticsTest {

	private static final String JSON = """
			{"entry_phase":"starfallmark:4895/main","phases":{"starfallmark:4895/main":{
			"on_exit":[{"type":"clear_screen"}],"on_damage":[{"type":"clear_screen"}],
			"id":"starfallmark:4895/main","on_enter":[{"health":1.0,"type":"spellcard_init"}],
			"on_tick":[{"condition":{"interval":20,"type":"tick_interval"},"if_true":[{
			"body":[],"aim_mode":"direction_to_target","count":4.0,"speed":0.12,"type":"spawn_shooter"}],
			"type":"conditional"}]}},"id":"starfallmark:4895","display":{"name":"4895"}}
			""";
	private static final String PHASE = "spell/starfallmark:4895/phase/starfallmark:4895/main";
	private static int checks;
	private static DynamicSpellItem item;

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(SpellDraftDiagnosticsTest.class, args)) return;
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		var config = CommentedConfig.inMemory();
		YHModConfig.COMMON_SPEC.correct(config);
		YHModConfig.COMMON_SPEC.setConfig(config);
		var definition = parse();
		grantAndPermission(definition);
		pathsAndPerformance();
		wireAndQuoteLifecycle(definition);
		delayedEditorSnapshots(definition);
		payments(definition);
		heldDraft(definition);
		builtinExamples();
		System.out.println("SpellDraftDiagnosticsTest: " + checks + " checks passed; no in-game acceptance");
	}

	private static void builtinExamples() {
		SpellItemAutoRegister.registerExamples();
		var nonSpell = SpellRegistry.getDefault(SpellItemAutoRegister.EXAMPLE_NON_SPELL);
		check(nonSpell != null && nonSpell.itemForm.generate() && nonSpell.itemForm.cardType() == SpellCardType.NON_SPELL,
				"the starter non-spell survives registry encoding");
		for (int power = 0; power <= 4; power++) {
			NonSpellValidator.validateForPlayer(nonSpell, SpellCardRank.LESSER_WISDOM, power, 0);
		}
		var spell = SpellRegistry.getDefault(SpellItemAutoRegister.EXAMPLE_SPELL);
		check(spell != null && spell.itemForm.generate() && spell.itemForm.cardType() == SpellCardType.NORMAL,
				"the starter spell survives registry encoding");
		check(SpellHealthPlan.analyze(spell, SpellRegistry::get).totalDurationTicks() == spell.itemForm.duration(),
				"the starter card declares its actual duration");
		var intro = spell.getPhase(spell.entryPhase).onEnter;
		check(intro.stream().anyMatch(ShowSpellTitleAction.class::isInstance)
						&& intro.stream().anyMatch(ShowSpellCardAction.class::isInstance),
				"the starter spell has both declaration cues");
	}

	private static SpellDefinition parse() {
		return SpellDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(JSON)).getOrThrow(false, s -> { });
	}

	private static SpellDraftContext context(int permission, SpellDraftBudget budget,
			Map<SpellCapability, SpellCapabilityPolicy> policies) {
		return new SpellDraftContext(true, budget, SpellCardRank.LESSER_WISDOM, permission, 2,
				SpellAnalysisLimits.certificationDefaults(), policies);
	}

	private static SpellDraftDiagnostics.Report inspect(SpellDefinition definition, SpellDraftContext context) {
		return SpellDraftDiagnostics.inspect(definition, context, id -> id.equals(definition.id) ? definition : null);
	}

	private static String key(Component component) { return ((TranslatableContents) component.getContents()).getKey(); }
	private static boolean has(SpellDraftDiagnostics.Report report, String suffix) {
		return report.findings().stream().anyMatch(f -> key(f.message()).equals(SpellDraftDiagnostics.LANG + suffix));
	}

	private static void grantAndPermission(SpellDefinition definition) {
		var policies = new EnumMap<>(SpellCapabilityPolicies.defaultCertification());
		// Real servers may classify shooters as ordinary; reproduce that without changing local policies.
		policies.put(SpellCapability.EXPERIMENTAL_FIRE, SpellCapabilityPolicy.ALLOW);
		var base = SpellCardRank.LESSER_WISDOM.createBudget();
		var report = inspect(definition, context(1, base, policies));
		check(report.blocked(), "the supplied card lacks the damage-hook grant");
		var damage = report.findings().stream().filter(f -> key(f.message()).endsWith(".grant")).findFirst().orElseThrow();
		Object[] arguments = ((TranslatableContents) damage.message().getContents()).getArgs();
		check(damage.path().equals(PHASE + "/on_damage"), "damage hook points to its actual section");
		check(arguments[2].equals(1) && arguments[3].equals(0), "show required 1 and granted 0");
		check(report.findings().stream().noneMatch(f -> f.path().equals(PHASE + "/on_exit/0")), "ordinary clear_screen is not blamed");
		check(has(report, "permission"), "permission warning is independent of base grants");
		check(SpellHealthPlan.analyze(definition, id -> null).totalDurationTicks() == 100, "omitted timeout retains the real Codec default");
		var granted = new SpellDraftBudget(10, 128, 10_000, 100_000_000, 1_000_000, 0, 0, 0, 1, 0, 0, 0);
		report = inspect(definition, context(1, granted, policies));
		check(!report.blocked() && has(report, "permission"), "grant fixes admission without granting player permission");
		check(!has(inspect(definition, context(3, granted, policies)), "permission"), "EXP permission resolves the runtime warning");
		check(has(inspect(definition, context(0, granted, policies)), "casting_forbidden"), "permission zero has an explicit cast warning");
		check(SpecialNodeCounter.summarize(List.of(definition), policies::get).experimentalNodes() == 1,
				"server override makes shooter ordinary while preserving damage-hook accounting");
		check(SpecialNodeCounter.summarize(definition).experimentalNodes() == 2, "local defaults have not been mutated by the snapshot");
		var restored = SpellDraftContext.load(context(1, granted, policies).save());
		check(restored.equals(context(1, granted, policies)), "all limits, policy overrides, grants and permission survive NBT");
		policies.put(SpellCapability.EXPERIMENTAL_FIRE, SpellCapabilityPolicy.OP_ONLY);
		report = inspect(definition, context(1, granted, policies));
		check(has(report, "operator") && has(report, "permission"), "OP admission and player permission are both explained");
		policies.put(SpellCapability.CLEAR_SCREEN, SpellCapabilityPolicy.DENY);
		check(has(inspect(definition, context(4, granted, policies)), "denied"), "server DENY overrides permission four");
	}

	private static void pathsAndPerformance() throws Exception {
		var definition = parse();
		definition.phases.get(definition.entryPhase).onDamage.clear();
		var policies = new EnumMap<>(SpellCapabilityPolicies.defaultCertification());
		policies.put(SpellCapability.EXPERIMENTAL_FIRE, SpellCapabilityPolicy.ALLOW);
		var tiny = new SpellDraftBudget(1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0);
		var report = inspect(definition, context(4, tiny, policies));
		String emitter = PHASE + "/on_tick/0/if_true/0";
		check(report.at(emitter).stream().anyMatch(f -> key(f.message()).endsWith(".metric")), "performance total attaches to nested emitter");
		check(report.at(PHASE + "/on_tick/0").stream().anyMatch(SpellDraftDiagnostics.Finding::blocking), "collapsed parent inherits child diagnostics");
		check(has(report, "node_cost"), "excess ordinary nodes explain additional cost");
		check(report.findings().stream().filter(f -> key(f.message()).endsWith(".node_cost")).noneMatch(SpellDraftDiagnostics.Finding::blocking),
				"ordinary free allowance is a fee rather than an admission limit");
		var exact = new SpellDraftDiagnostics.Report(List.of(new SpellDraftDiagnostics.Finding(true, emitter, Component.literal("test"))));
		check(exact.at(PHASE + "/on_tick/0/if_true/1").isEmpty(), "sibling nodes do not inherit another sibling's problem");
		var panel = new ActionListPanel((a, b) -> { }, a -> { }, () -> { }, () -> definition);
		panel.setPhase(definition.phases.get(definition.entryPhase));
		check(panel.diagnosticPath(ActionListPanel.ActionPath.topLevel("tick", 0).child("true", 0)).equals(emitter),
				"editor and server use identical conditional paths");
		check(panel.diagnosticPath(ActionListPanel.ActionPath.topLevel("tick", 2).child("onExpiry", 1))
				.equals(PHASE + "/on_tick/2/on_expiry/1"), "callback paths use canonical snake_case names");
		var phase = definition.phases.get(definition.entryPhase);
		phase.onTick.clear();
		phase.onTick.add(new DelayAction(NumberProvider.constant(20), List.of(phase.onEnter.get(0))));
		report = inspect(definition, context(4, SpellDraftBudget.defaults(), policies));
		check(report.findings().stream().anyMatch(f -> key(f.message()).endsWith(".placement")
				&& f.path().equals(PHASE + "/on_tick/0/body/0")), "deferred initializer points to real child, not a synthetic event path");
		phase.onTick.set(0, new SpellActions.DisabledAction(phase.onTick.get(0)));
		check(!has(inspect(definition, context(4, SpellDraftBudget.defaults(), policies)), "placement"), "disabled initializer retains prior placement semantics");
	}

	private static void wireAndQuoteLifecycle(SpellDefinition definition) {
		var report = inspect(definition, context(1, SpellDraftBudget.defaults(), SpellCapabilityPolicies.defaultCertification()));
		long first = CertificationClientHandler.beginQuoteRequest(definition.id.toString());
		var error = roundTrip(new CertificationQuoteErrorToClient(definition.id.toString(), first, report));
		check(error.details.equals(CertificationQuoteErrorToClient.encode(report)), "localized components and paths survive the real packet codec");
		check(!CertificationQuoteErrorToClient.decode(error.details).isEmpty(), "failed quote has screen-readable details");
		var contextPacket = roundTrip(new SpellDraftContextToClient(definition.id.toString(), first,
				context(1, SpellDraftBudget.defaults(), SpellCapabilityPolicies.defaultCertification()).save()));
		check(SpellDraftContext.load(contextPacket.data).permission() == 1 && contextPacket.requestId == first, "read-only snapshot packet round-trip");
		var request = roundTrip(SpellEditorSyncToServer.quote(definition, first));
		check(request.action == SpellEditorSyncToServer.Action.QUOTE && request.quoteRequestId == first, "current edits and request identity travel together");
		check(request.definitionJson.contains("spawn_shooter"), "quote uses current draft content, not stale registry text");
		var fragment = roundTrip(SpellEditorSyncToServer.chunk(request, 9, 0, 2, "part"));
		check(fragment.quoteRequestId == first && fragment.action == request.action, "chunking preserves quote identity");
		var success = new CertificationQuoteToClient();
		success.spellId = definition.id.toString(); success.requestId = first; success.quoteId = "first";
		CertificationClientHandler.acceptQuote(success);
		check(CertificationClientHandler.getPendingQuote() == success, "matching quote enables a trial");
		long second = CertificationClientHandler.beginQuoteRequest(definition.id.toString());
		check(CertificationClientHandler.getPendingQuote() == null, "new request immediately invalidates the old quote");
		CertificationClientHandler.acceptQuote(success);
		check(CertificationClientHandler.getPendingQuote() == null && CertificationClientHandler.quoteWaiting(), "old success cannot answer the new request");
		error.requestId = second;
		CertificationClientHandler.acceptQuoteError(error);
		check(!CertificationClientHandler.quoteWaiting() && !CertificationClientHandler.quoteErrors().isEmpty()
				&& CertificationClientHandler.getPendingQuote() == null, "rejection stops waiting and never reuses the old quote");
		success.requestId = second;
		CertificationClientHandler.acceptQuote(success);
		check(CertificationClientHandler.getPendingQuote() == null, "duplicate late reply cannot replace a completed rejection");
		CertificationClientHandler.beginQuoteRequest("other:card");
		CertificationClientHandler.acceptQuoteError(error);
		check(CertificationClientHandler.quoteWaiting(), "another card's rejection cannot overwrite the active request");
		CertificationClientHandler.clearPendingQuote();
		List<SpellDraftDiagnostics.Finding> many = new ArrayList<>();
		for (int i = 0; i < 150; i++) many.add(new SpellDraftDiagnostics.Finding(i == 149, "path/" + i, Component.literal("reason")));
		var bounded = CertificationQuoteErrorToClient.encode(new SpellDraftDiagnostics.Report(many));
		check(bounded.getList("findings", 10).size() == 128 && bounded.getInt("total") == 150, "network report is bounded and retains omitted count");
		check(bounded.getList("findings", 10).getCompound(0).getBoolean("blocking"), "blockers are retained before warnings");
	}

	private static void payments(SpellDefinition definition) {
		var plan = SpellHealthPlan.analyze(definition, id -> null);
		var analysis = SpellAnalyzer.analyzePreview(definition, SpellAnalysisLimits.certificationDefaults().withCertificationWindow(100));
		var budget = SpellDraftBudget.defaults();
		var quote = new CertificationQuote("test", "hash", 100, 16, 100, 0, 100, 100, 1, 0, budget,
				SpecialNodeCounter.summarize(definition), false, plan, analysis, 128, 0);
		var packet = roundTrip(new CertificationQuoteToClient(null, definition.id.toString(), 100, quote, SpellDraftDiagnostics.Report.EMPTY));
		check(packet.payments.getCompound("start").getLong("amount") == 5, "server start quote uses five experience levels");
		check(!packet.payments.contains("issue"), "disabled issuance has no hidden minimum payment");
		check(packet.payments.getCompound("cast_stg").getLong("amount") == 5, "one Bomb is five raw fifths");
		Object bomb = ((TranslatableContents) CertificationScreen.paymentText(packet.payments.getCompound("cast_stg")).getContents()).getArgs()[0];
		check(bomb.equals("1.0"), "UI displays fifths as full Bomb units");
		check(key(CertificationScreen.paymentText(packet.payments.getCompound("start"))).endsWith("payment.experience"), "UI names experience levels explicitly");
		check(packet.refundRatio == .5 && (long) (5 * packet.refundRatio) == 2, "refund display matches integer resource rounding");
		var free = new CertificationQuote("free", "hash", 100, 16, 0, 0, 100, 100, 1, 0, budget,
				SpecialNodeCounter.summarize(definition), false, plan, analysis, 128, 0);
		var freeStart = roundTrip(new CertificationQuoteToClient(null, definition.id.toString(), 102, free,
				SpellDraftDiagnostics.Report.EMPTY)).payments.getCompound("start");
		check(freeStart.contains("amount") && freeStart.getLong("amount") == 0,
				"a zero start fee is explicitly quoted as zero XP");
		YHModConfig.COMMON.timeoutSpellXpCostMultiplier.set(2.0);
		YHModConfig.COMMON.timeoutSpellBombCostMultiplier.set(3.0);
		check(SpellItemCost.certifiedUnitsForContext(200, SpellCardType.TIMEOUT_SPELL, SpellCostContext.SPELL_CAST_STG) == 300,
				"timeout quote shares the real cast multiplier conversion");
		check(SpellItemCost.certifiedUnitsForContext(200, SpellCardType.TIMEOUT_SPELL, SpellCostContext.SPELL_CAST_NON_STG) == 200,
				"stored XP-scale cost is not multiplied twice");
		YHModConfig.COMMON.certificationStartPaymentProvider.set("youkaishomecoming:points");
		packet = roundTrip(new CertificationQuoteToClient(null, definition.id.toString(), 101, quote, SpellDraftDiagnostics.Report.EMPTY));
		check(packet.payments.getCompound("start").getString("provider").equals("youkaishomecoming:points"), "server provider override is sent rather than guessed on the client");
		check(key(CertificationScreen.paymentText(packet.payments.getCompound("start"))).endsWith("payment.points"), "non-XP provider is not mislabeled as experience");
	}

	private static void delayedEditorSnapshots(SpellDefinition definition) throws Exception {
		var client = new SpellDraftDiagnosticsClient();
		set(client, "spellId", definition.id);
		set(client, "firstRequestId", 10L);
		set(client, "requestId", 12L);
		var apply = SpellDraftDiagnosticsClient.class.getDeclaredMethod("apply", SpellDraftContextToClient.class);
		apply.setAccessible(true);
		CompoundTag permissionThree = context(3, SpellDraftBudget.defaults(), SpellCapabilityPolicies.defaultCertification()).save();
		apply.invoke(client, new SpellDraftContextToClient(definition.id.toString(), 11, permissionThree));
		check(client.ready(), "a delayed response remains usable after the next refresh has been sent");
		var contextField = SpellDraftDiagnosticsClient.class.getDeclaredField("context"); contextField.setAccessible(true);
		CompoundTag permissionOne = context(1, SpellDraftBudget.defaults(), SpellCapabilityPolicies.defaultCertification()).save();
		apply.invoke(client, new SpellDraftContextToClient(definition.id.toString(), 10, permissionOne));
		check(((SpellDraftContext) contextField.get(client)).permission() == 3, "an older snapshot cannot replace a newer applied snapshot");
		apply.invoke(client, new SpellDraftContextToClient("other:card", 12, permissionOne));
		check(((SpellDraftContext) contextField.get(client)).permission() == 3, "snapshot must belong to the current spell");
		var replacement = new SpellDraftDiagnosticsClient();
		set(replacement, "spellId", definition.id); set(replacement, "firstRequestId", 20L); set(replacement, "requestId", 20L);
		apply.invoke(replacement, new SpellDraftContextToClient(definition.id.toString(), 11, permissionThree));
		check(!replacement.ready(), "response from an earlier screen cannot initialize a later screen");
	}

	private static void set(Object owner, String name, Object value) throws Exception {
		var field = owner.getClass().getDeclaredField(name); field.setAccessible(true); field.set(owner, value);
	}

	private static void heldDraft(SpellDefinition definition) throws Exception {
		var items = (ForgeRegistry<Item>) ForgeRegistries.ITEMS;
		items.unfreeze(); ((MappedRegistry<Item>) BuiltInRegistries.ITEM).unfreeze();
		item = new DynamicSpellItem(new Item.Properties());
		items.register(new ResourceLocation("yh_test", "diagnostic_draft"), item);
		items.freeze(); BuiltInRegistries.ITEM.freeze();
		var field = Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
		var player = (TestPlayer) ((Unsafe) field.get(null)).allocateInstance(TestPlayer.class);
		player.inventory = new Inventory(player);
		ItemStack inventory = DynamicSpellItem.createStack(item, definition.id);
		ItemStack held = DynamicSpellItem.createStack(item, definition.id);
		DynamicSpellItem.setRank(held, SpellCardRank.GREATER_VIRTUE);
		player.inventory.setItem(0, inventory); player.main = held; player.off = ItemStack.EMPTY;
		check(SpellDraftContext.findDraft(player, definition.id) == held, "held matching base beats inventory order");
		check(CertificationService.findUnfinishedDraft(player, definition.id) == held, "actual certification selects the same base as editor diagnostics");
		var consume = CertificationService.class.getDeclaredMethod("consumeDraft", ServerPlayer.class, ResourceLocation.class, SpellDraftBudget.class);
		consume.setAccessible(true);
		ItemStack consumed = (ItemStack) consume.invoke(null, player, definition.id, DynamicSpellItem.getDraftBudget(held));
		check(consumed.getCount() == 1 && held.isEmpty() && inventory.getCount() == 1, "trial consumes only the selected matching base");
		player.inventory.clearContent(); player.main = new ItemStack(item);
		check(SpellDraftContext.findDraft(player, definition.id).isEmpty(), "unbound base is not a consumable matching card");
		check(SpellDraftContext.findAuthoringDraft(player, definition.id) == player.main, "new drafts still preview against their actual blank base");
	}

	private static final class TestPlayer extends ServerPlayer {
		Inventory inventory;
		ItemStack main, off;
		private TestPlayer() { super(null, null, new GameProfile(UUID.randomUUID(), "DraftTest")); }
		@Override public Inventory getInventory() { return inventory; }
		@Override public Iterable<ItemStack> getHandSlots() { return List.of(main, off); }
	}

	@SuppressWarnings("unchecked")
	private static <T extends SerialPacketBase> T roundTrip(T packet) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try { packet.write(buffer); return SerialPacketBase.serial((Class<T>) packet.getClass(), buffer); }
		finally { buffer.release(); }
	}

	private static void check(boolean value, String label) {
		if (!value) throw new AssertionError(label);
		checks++;
	}
}
