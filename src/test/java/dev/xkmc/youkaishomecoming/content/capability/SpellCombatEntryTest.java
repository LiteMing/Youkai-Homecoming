package dev.xkmc.youkaishomecoming.content.capability;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.tterrag.registrate.util.entry.RegistryEntry;
import dev.xkmc.l2library.capability.conditionals.ConditionalData;
import dev.xkmc.l2library.init.L2LibraryConfig;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.item.danmaku.SpellItemCost;
import dev.xkmc.youkaishomecoming.content.spell.action.DataDrivenTrailAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellActions;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellPermissionService;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellCardType;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDisplay;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellItemForm;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyProfile;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyModifiers;
import dev.xkmc.youkaishomecoming.content.spell.feedback.NoopFeedbackSink;
import dev.xkmc.youkaishomecoming.content.spell.item.PlayerHolder;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import dev.xkmc.youkaishomecoming.content.spell.item.ItemSpell;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuProxyEntity;
import dev.xkmc.youkaishomecoming.compat.touhoulittlemaid.fairy.SmallFairy;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiTargetContainer;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.ForgeRegistry;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import sun.misc.Unsafe;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Headless selection/payment regressions; does not start a Forge server or test packet delivery. */
public final class SpellCombatEntryTest {

	private static int checks;
	private static DynamicSpellItem item;

	public static void main(String[] args) throws Exception {
		if (args.length == 0) {
			runWithoutModRegistration();
			return;
		}
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		installEmptyModList();
		CommentedConfig config = CommentedConfig.inMemory();
		YHModConfig.COMMON_SPEC.correct(config);
		YHModConfig.COMMON_SPEC.setConfig(config);
		CommentedConfig libraryConfig = CommentedConfig.inMemory();
		L2LibraryConfig.COMMON_SPEC.correct(libraryConfig);
		L2LibraryConfig.COMMON_SPEC.setConfig(libraryConfig);
		L2LibraryConfig.COMMON.restoreFullHealthOnRespawn.set(false);
		ForgeRegistry<Item> items = (ForgeRegistry<Item>) ForgeRegistries.ITEMS;
		items.unfreeze();
		((MappedRegistry<Item>) BuiltInRegistries.ITEM).unfreeze();
		item = new DynamicSpellItem(new Item.Properties());
		items.register(new ResourceLocation("yh_test", "spell"), item);
		items.freeze();
		BuiltInRegistries.ITEM.freeze();
		testInventoryEligibility();
		testPaymentAndBrokenCards();
		testLastSpellEntry();
		testPermissionCastBoundary();
		testSourcePossessionAndCancellation();
		testProxySourceCancellation();
		testCreativeCombatDamage();
		System.out.println("SpellCombatEntryTest: " + checks + " checks passed");
	}

	/** Exercise real session admission/removal around two hits, without starting entity AI. */
	private static void testCreativeCombatDamage() throws Exception {
		Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		Unsafe unsafe = (Unsafe) unsafeField.get(null);
		Field beaten = YHEffects.class.getDeclaredField("BEATEN");
		unsafe.putObject(unsafe.staticFieldBase(beaten), unsafe.staticFieldOffset(beaten), allocate(TestEffectEntry.class));
		YHModConfig.COMMON.manualDanmakuCombat.set(true);
		for (boolean creative : new boolean[]{true, false}) {
			for (boolean combat : new boolean[]{true, false}) {
				TestPlayer player = player();
				player.setUUID(UUID.randomUUID());
				player.abilities.invulnerable = creative;
				player.abilities.instabuild = creative;
				player.onAddedToWorld();
				set(player.graze, "forcedDanmakuCombat", combat);
				set(player.graze, "statusInitialized", true);
				TestSessionLevel level = allocate(TestSessionLevel.class);
				TestSessionFairy fairy = allocate(TestSessionFairy.class);
				fairy.setUUID(UUID.randomUUID());
				fairy.health = 10;
				fairy.testLevel = level;
				player.testLevel = level;
				level.entities = Map.of(player.getUUID(), player, fairy.getUUID(), fairy);
				Field targets = YoukaiEntity.class.getDeclaredField("targets");
				targets.setAccessible(true);
				targets.set(fairy, new YoukaiTargetContainer(fairy, 4));
				String scenario = "creative=" + creative + ", combat=" + combat;
				check("vanilla creative targeting fixture: " + scenario, player.canBeSeenAsEnemy() != creative);
				for (int hit = 0; hit < 2; hit++) {
					check("player danmaku remains permitted: " + scenario, player.graze.shouldHurt(fairy));
					fairy.hurt(null, 8);
					Field sessions = GrazeCapability.class.getDeclaredField("sessions");
					sessions.setAccessible(true);
					@SuppressWarnings("unchecked")
					Map<UUID, GrazeCapability.CombatSession> active =
							(Map<UUID, GrazeCapability.CombatSession>) sessions.get(player.graze);
					active.values().removeIf(session -> session.shouldRemove(level, player));
				}
				check("consecutive damage accumulates instead of resetting to two HP: " + scenario, fairy.health == 0);
				check("only a valid new session resets health once: " + scenario,
						fairy.resets == (!creative && combat ? 1 : 0));
			}
		}
	}

	private static final class TestEffectEntry extends RegistryEntry<MobEffect> {
		private TestEffectEntry() { super(null, null); }
		@Override public MobEffect get() { return MobEffects.MOVEMENT_SLOWDOWN; }
	}

	private static final class TestSessionLevel extends ServerLevel {
		Map<UUID, Entity> entities;
		private TestSessionLevel() { super(null, null, null, null, null, null, null, false, 0, null, false, null); }
		@Override public Entity getEntity(UUID id) { return entities.get(id); }
	}

	private static final class TestSessionFairy extends SmallFairy {
		TestSessionLevel testLevel;
		float health;
		int resets;
		private TestSessionFairy() { super(null, null); }
		@Override public Level level() { return testLevel; }
		@Override public boolean isAlive() { return health > 0; }
		@Override public LivingEntity getTarget() { return null; }
		@Override public boolean shouldIgnore(LivingEntity entity) { return false; }
		@Override public boolean canAttack(LivingEntity entity) { return entity.canBeSeenAsEnemy(); }
		@Override public void resetCombatProgressForDanmakuSession() { health = 10; resets++; }
		@Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float damage) {
			health = Math.max(0, health - damage);
			return true;
		}
	}

	private static void testInventoryEligibility() throws Exception {
		TestPlayer player = player();
		ItemStack nonSpell = card(SpellCardType.NON_SPELL, false);
		ItemStack normal = card(SpellCardType.NORMAL, true);
		ItemStack draft = card(SpellCardType.NORMAL, false);
		check("empty inventory cannot qualify", !GrazeHelper.hasSpellCard(player));
		player.inventory.items.set(0, new ItemStack(Items.STONE));
		check("ordinary items cannot qualify", !GrazeHelper.hasSpellCard(player));
		player.inventory.items.set(0, nonSpell);
		check("non-spell fixture really is cast-ready", item.isCastReady(nonSpell));
		check("cast-ready non-spell alone cannot qualify", !GrazeHelper.hasSpellCard(player));
		check("non-spell still works as an ordinary attack", GrazeHelper.findNonSpell(player) == nonSpell);
		player.inventory.items.set(9, normal);
		check("non-spell plus normal card qualifies", GrazeHelper.hasSpellCard(player));
		check("Bomb skips the earlier non-spell", GrazeHelper.findSpellCard(player) == normal);
		player.inventory.items.set(9, ItemStack.EMPTY);
		player.inventory.items.set(0, draft);
		check("unfinished normal card cannot qualify", !GrazeHelper.hasSpellCard(player));
		player.inventory.offhand.set(0, normal);
		check("usable offhand card qualifies past a draft", GrazeHelper.hasSpellCard(player));
		check("offhand and inventory selection share the same gate", GrazeHelper.findSpellCard(player) == normal);
		player.inventory.items.set(0, normal);
		ItemStack timeout = card(SpellCardType.TIMEOUT_SPELL, true);
		player.inventory.offhand.set(0, timeout);
		check("mainhand precedes offhand", GrazeHelper.findSpellCard(player) == normal);
		player.inventory.items.set(0, ItemStack.EMPTY);
		check("timeout spell also qualifies", GrazeHelper.hasSpellCard(player) && GrazeHelper.findSpellCard(player) == timeout);
	}

	private static void testPaymentAndBrokenCards() throws Exception {
		TestPlayer player = player();
		ItemStack normal = card(SpellCardType.NORMAL, true);
		player.inventory.items.set(0, normal);
		player.experienceLevel = 0;
		check("zero XP does not block combat entry", GrazeHelper.hasSpellCard(player));
		check("entry preflight ignores the out-of-combat XP price",
				SpellItemCost.canAffordCombatEntry(player, normal));
		check("Bomb also skips the unaffordable card", GrazeHelper.findSpellCard(player).isEmpty());
		player.experienceLevel = 1000;
		check("XP still controls an actual out-of-combat cast selection", GrazeHelper.findSpellCard(player) == normal);
		check("entry and selection only quote and do not spend XP", player.experienceLevel == 1000);
		set(player.graze, "forcedDanmakuCombat", true);
		player.graze.setBomb(0);
		check("manual combat without an opponent keeps free entry eligibility", GrazeHelper.hasSpellCard(player));
		set(player.graze, "playerOpponents", new java.util.LinkedHashSet<>(List.of(java.util.UUID.randomUUID())));
		check("combat qualification uses Bomb rather than XP", !GrazeHelper.hasSpellCard(player));
		player.graze.setBomb(100);
		check("affordable combat card remains available", GrazeHelper.hasSpellCard(player));
		player.graze.disableSpellCardForCombat(GrazeHelper.spellCardKey(normal));
		check("broken combat card no longer qualifies", !GrazeHelper.hasSpellCard(player));
		check("Bomb shares the broken-card exclusion", GrazeHelper.findSpellCard(player).isEmpty());
		player.inventory.offhand.set(0, card(SpellCardType.NON_SPELL, false));
		check("non-spell cannot replace a broken card's qualification", !GrazeHelper.hasSpellCard(player));
		player.inventory.items.set(9, card(SpellCardType.TIMEOUT_SPELL, true));
		check("another usable real card restores qualification", GrazeHelper.hasSpellCard(player));
	}

	private static void testLastSpellEntry() throws Exception {
		TestPlayer player = player();
		ItemStack last = card(SpellCardType.LAST_SPELL, true);
		player.inventory.items.set(0, last);
		player.experienceLevel = 0;
		check("last spell can qualify for a new combat without XP", GrazeHelper.hasSpellCard(player));
		check("entry eligibility does not allow out-of-combat casting", !SpellItemCost.canAfford(player, last));
		check("Bomb still cannot select a last spell outside combat", GrazeHelper.findSpellCard(player).isEmpty());
		set(player.graze, "lastSpellCooldownTicks", 20);
		check("last-spell cooldown also blocks entry", !GrazeHelper.hasSpellCard(player));
		set(player.graze, "lastSpellCooldownTicks", 0);
		set(player.graze, "forcedDanmakuCombat", true);
		check("ready last spell is usable inside combat", GrazeHelper.hasSpellCard(player) && GrazeHelper.findSpellCard(player) == last);
		set(player.graze, "lastSpellUsedThisCombat", true);
		check("used last spell cannot keep combat qualified", !GrazeHelper.hasSpellCard(player));
		set(player.graze, "forcedDanmakuCombat", false);
		check("previous combat use does not block the next combat", GrazeHelper.hasSpellCard(player));
	}

	private static void testPermissionCastBoundary() throws Exception {
		TestPlayer player = player();
		player.operator = true;
		player.graze.setSpellPermissionOverride(0);
		check("manual forbid overrides operator status", !SpellPermissionService.canCast(player));
		for (SpellCardType type : List.of(SpellCardType.NORMAL, SpellCardType.NON_SPELL,
				SpellCardType.TIMEOUT_SPELL, SpellCardType.LAST_SPELL)) {
			ItemStack stack = card(type, true);
			int experience = player.experienceLevel;
			int count = stack.getCount();
			check("forbidden " + type + " cast returns before payment and entity creation", !item.castSpell(stack, player, true, true));
			check("forbidden cast preserves resources", player.experienceLevel == experience && stack.getCount() == count);
			check("forbidden cast explains the permission", player.lastMessage.getContents() instanceof TranslatableContents message
					&& message.getKey().equals("youkaishomecoming.tooltip.spell_permission_forbidden"));
		}
		check("built-in spell gate also forbids casting", GrazeHelper.forbidSpellCardWithMessage(player));
		SpellContainer.castSpell(player, () -> { throw new AssertionError("forbidden direct cast constructed a spell"); }, null, null);
		check("forbidden direct supplier cast has no active spell", !SpellContainer.hasActiveSpell(player));
		player.graze.setSpellPermissionOverride(2);
		SpellDefinition definition = DynamicSpellItem.getSpellDefinition(card(SpellCardType.NON_SPELL, true));
		var runtime = new SpellRuntime(definition);
		runtime.setPermissionLevel(2);
		var holder = new PlayerHolder(player, Vec3.ZERO, null, null);
		var ctx = new SpellContext(holder, definition, runtime, DifficultyModifiers.DEFAULT, null, NoopFeedbackSink.INSTANCE);
		var actions = List.of(new SpellActions.SetVariable("fired", 1));
		ctx.executeList(List.copyOf(actions));
		check("player grant applies to an existing context", runtime.getVariable("fired") == 1);
		var callback = new DataDrivenTrailAction(List.of(new SpellActions.SetVariable("hook", 1)), runtime, definition);
		player.graze.setSpellPermissionOverride(1);
		callback.execute(holder, Vec3.ZERO, new Vec3(0, 0, 1));
		check("already emitted callback observes hook revocation", runtime.getVariable("hook") == 0);
		player.graze.setSpellPermissionOverride(2);
		callback.execute(holder, Vec3.ZERO, new Vec3(0, 0, 1));
		check("already emitted callback observes hook grant", runtime.getVariable("hook") == 1);
		player.graze.setSpellPermissionOverride(0);
		runtime.setVariable("fired", 0);
		ctx.executeList(List.copyOf(actions));
		check("old runtime cannot keep its captured permission after forbid", runtime.getVariable("fired") == 0);
	}

	private static ItemStack card(SpellCardType type, boolean complete) {
		ResourceLocation id = new ResourceLocation("yh_test", type.getSerializedName() + (complete ? "_complete" : "_draft"));
		SpellDefinition definition = new SpellDefinition(id,
				new SpellDisplay("Fixture", "", Optional.empty(), Optional.empty()),
				SpellItemForm.NONE.withCardType(type), id, Map.of(), DifficultyProfile.DEFAULT);
		SpellRegistry.register(definition);
		ItemStack stack = DynamicSpellItem.createStack(item, id, false);
		DynamicSpellItem.setComplete(stack, complete);
		return stack;
	}

	private static void testSourcePossessionAndCancellation() throws Exception {
		TestPlayer player = player();
		player.operator = true;
		ItemStack source = card(SpellCardType.NORMAL, true);
		String key = GrazeHelper.spellCardKey(source);
		player.inventory.items.set(0, source);
		check("source in hand is retained", GrazeHelper.hasSpellSourceCard(player, key));
		player.inventory.items.set(0, ItemStack.EMPTY);
		player.inventory.items.set(20, source);
		check("moving source to backpack retains it", GrazeHelper.hasSpellSourceCard(player, key));
		player.inventory.items.set(20, ItemStack.EMPTY);
		player.inventory.offhand.set(0, source);
		check("source in offhand is retained", GrazeHelper.hasSpellSourceCard(player, key));
		player.inventory.offhand.set(0, ItemStack.EMPTY);
		var chest = new SimpleContainer(27);
		player.containerMenu = ChestMenu.threeRows(1, player.inventory, chest);
		player.containerMenu.setCarried(source);
		check("cursor drag retains source", GrazeHelper.hasSpellSourceCard(player, key));
		player.containerMenu.setCarried(ItemStack.EMPTY);
		chest.setItem(0, source);
		check("a card in the open chest is no longer owned", !GrazeHelper.hasSpellSourceCard(player, key));
		player.inventory.items.set(0, source.copy());
		check("same identity replacement retains source", GrazeHelper.hasSpellSourceCard(player, key));
		ItemStack other = card(SpellCardType.TIMEOUT_SPELL, true);
		player.inventory.items.set(0, other);
		check("an unrelated card cannot sustain the cast", !GrazeHelper.hasSpellSourceCard(player, key));

		player.inventory.items.set(0, source);
		TestItemSpell running = new TestItemSpell();
		SpellContainer.castSpell(player, () -> running, null, key);
		SpellContainer.bindSourceCard(player, source, false);
		SpellContainer state = player.conditional.data.values().stream()
				.filter(SpellContainer.class::isInstance).map(SpellContainer.class::cast).findFirst().orElseThrow();
		var nonSpellProxy = allocate(TestNonSpellProxy.class);
		SpellContainer.trackProxy(player, nonSpellProxy, "spell:non_spell_fixture");
		SpellContainer.onProxyRemoved(player, nonSpellProxy);
		player.conditional.tick();
		check("non-spell removal leaves legacy source binding active", running.ticks == 1 && SpellContainer.hasActiveSpell(player));
		check("nested lookup sees the ticking legacy spell", running.visibleDuringTick);
		check("nested lookup retains the original token", player.conditional.data.containsValue(state));
		set(player.graze, "forcedDanmakuCombat", true);
		player.inventory.items.set(0, ItemStack.EMPTY);
		player.conditional.tick();
		check("loss cancels before another legacy emission", running.ticks == 1 && !SpellContainer.hasActiveSpell(player));
		check("loss applies the manual cancel combat consequence", player.graze.isSpellCardUnavailable(key));

		TestPlayer consumed = player();
		consumed.operator = true;
		TestItemSpell singleUse = new TestItemSpell();
		SpellContainer.castSpell(consumed, () -> singleUse, null, key);
		SpellContainer.bindSourceCard(consumed, source, true);
		consumed.conditional.tick();
		check("normal single-use consumption does not cancel", singleUse.ticks == 1 && SpellContainer.hasActiveSpell(consumed));
	}

	private static void testProxySourceCancellation() throws Exception {
		TestPlayer player = player();
		player.operator = true;
		ItemStack source = card(SpellCardType.NORMAL, true);
		ItemStack nonSpell = card(SpellCardType.NON_SPELL, true);
		player.inventory.items.set(0, source);
		player.inventory.items.set(1, nonSpell);
		var proxy = allocate(TestCardProxy.class);
		proxy.player = player;
		SpellContainer.trackProxy(player, proxy, GrazeHelper.spellCardKey(source));
		SpellContainer.bindSourceCard(player, source, false);
		var nonSpellProxy = allocate(TestNonSpellProxy.class);
		SpellContainer.trackProxy(player, nonSpellProxy, GrazeHelper.spellCardKey(nonSpell));
		SpellContainer.bindSourceCard(player, nonSpell, false);
		player.graze.setActiveNonSpellCard(GrazeHelper.spellCardKey(nonSpell));
		var original = player.conditional.data.values().stream()
				.filter(SpellContainer.class::isInstance).findFirst().orElseThrow();
		player.conditional.tick();
		check("held dynamic spell survives scheduled tick", proxy.reason == null && SpellContainer.hasActiveSpellCard(player));
		player.inventory.items.set(0, ItemStack.EMPTY);
		player.conditional.tick();
		check("lost dynamic spell uses manual cancel reason", proxy.reason == DanmakuProxyEntity.EndReason.PLAYER_CANCEL);
		check("lost dynamic spell clears active card", !SpellContainer.hasActiveSpellCard(player));
		check("nested proxy removal retains the original token", player.conditional.data.containsValue(original));
		check("spell cancellation preserves unrelated non-spell", nonSpellProxy.isGenerating() && SpellContainer.hasActiveSpell(player));
		player.inventory.items.set(1, ItemStack.EMPTY);
		player.conditional.tick();
		check("lost non-spell stops generation", !nonSpellProxy.isGenerating() && !SpellContainer.hasActiveSpell(player));
		check("lost non-spell preserves draining proxy", !nonSpellProxy.isRemoved() && player.conditional.data.containsValue(original));
		check("lost non-spell clears its active marker", player.graze.getActiveNonSpellCardKey() == null);
	}

	private static final class TestItemSpell extends ItemSpell {
		int ticks;
		boolean visibleDuringTick;
		@Override public void start(net.minecraft.world.entity.player.Player player,
				net.minecraft.world.entity.LivingEntity target) {}
		@Override public boolean tick(net.minecraft.world.entity.player.Player player) {
			visibleDuringTick = SpellContainer.isActiveItemSpell(player, this);
			ticks++;
			return false;
		}
	}

	private static final class TestNonSpellProxy extends DanmakuProxyEntity {
		private TestNonSpellProxy() { super(null, null); }
		@Override public SpellCardType cardType() { return SpellCardType.NON_SPELL; }
	}

	private static final class TestCardProxy extends DanmakuProxyEntity {
		TestPlayer player;
		EndReason reason;
		private TestCardProxy() { super(null, null); }
		@Override public SpellCardType cardType() { return SpellCardType.NORMAL; }
		@Override public void cleanup(EndReason reason) {
			this.reason = reason;
			SpellContainer.onProxyRemoved(player, this);
		}
	}

	private static TestPlayer player() throws Exception {
		TestPlayer player = allocate(TestPlayer.class);
		player.inventory = new Inventory(player);
		player.abilities = new Abilities();
		player.testLevel = allocate(ServerLevel.class);
		player.graze = new TestGraze();
		player.graze.player = player;
		player.conditional = new ConditionalData();
		player.conditional.player = player;
		player.experienceLevel = 1000;
		return player;
	}

	private static final class TestPlayer extends ServerPlayer {
		Inventory inventory;
		Abilities abilities;
		ServerLevel testLevel;
		TestGraze graze;
		ConditionalData conditional;
		boolean operator;
		Component lastMessage;
		private TestPlayer() { super(null, null, null); }
		@Override public Inventory getInventory() { return inventory; }
		@Override public Abilities getAbilities() { return abilities; }
		@Override public Level level() { return testLevel; }
		@Override public ItemStack getItemInHand(InteractionHand hand) {
			return hand == InteractionHand.MAIN_HAND ? inventory.items.get(0) : inventory.offhand.get(0);
		}
		@Override public void displayClientMessage(Component text, boolean actionBar) { lastMessage = text; }
		@Override public boolean hasPermissions(int level) { return operator; }
		@Override public boolean isAlive() { return true; }
		@Override public boolean isSpectator() { return false; }
		@Override public boolean hasEffect(MobEffect effect) { return false; }
		@Override public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
			if (capability == GrazeCapability.CAPABILITY) return LazyOptional.of(() -> graze).cast();
			if (capability == ConditionalData.CAPABILITY) return LazyOptional.of(() -> conditional).cast();
			return LazyOptional.empty();
		}
	}

	private static final class TestGraze extends GrazeCapability {
		@Override public void sync() {}
	}

	private static void installEmptyModList() throws Exception {
		ModList empty = allocate(ModList.class);
		for (Field field : ModList.class.getDeclaredFields()) {
			field.setAccessible(true);
			if (Modifier.isStatic(field.getModifiers())) {
				if (field.getType() == ModList.class) field.set(null, empty);
			} else if (field.getType() == Map.class) field.set(empty, Map.of());
			else if (field.getType() == List.class) field.set(empty, List.of());
		}
	}

	private static void set(GrazeCapability target, String name, Object value) throws Exception {
		Field field = GrazeCapability.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	@SuppressWarnings("unchecked")
	private static <T> T allocate(Class<T> type) throws Exception {
		Field field = Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return (T) ((Unsafe) field.get(null)).allocateInstance(type);
	}

	private static void check(String label, boolean condition) {
		if (!condition) throw new AssertionError(label);
		checks++;
	}

	/** Forge normally rewrites token lookups to the same named capability lookup at load time. */
	@SuppressWarnings("unchecked")
	public static <T> Capability<T> capability(CapabilityToken<T> token) {
		try {
			String type = ((ParameterizedType) token.getClass().getGenericSuperclass())
					.getActualTypeArguments()[0].getTypeName().replace('.', '/');
			var get = CapabilityManager.class.getDeclaredMethod("get", String.class, boolean.class);
			get.setAccessible(true);
			return (Capability<T>) get.invoke(CapabilityManager.INSTANCE, type, false);
		} catch (ReflectiveOperationException error) {
			throw new AssertionError(error);
		}
	}

	/** Supply Forge's capability-token type names and omit mod entrypoint registration. */
	private static void runWithoutModRegistration() throws Exception {
		URL[] urls = Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator)).map(path -> {
			try { return Path.of(path).toUri().toURL(); }
			catch (IOException error) { throw new IllegalArgumentException(error); }
		}).toArray(URL[]::new);
		ClassLoader previous = Thread.currentThread().getContextClassLoader();
		try (var loader = new URLClassLoader(urls, previous) {
			@Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
				if (!name.startsWith("dev.xkmc.")
						&& !name.equals("com.tterrag.registrate.util.entry.RegistryEntry"))
					return super.loadClass(name, resolve);
				synchronized (getClassLoadingLock(name)) {
					Class<?> loaded = findLoadedClass(name);
					if (loaded == null) loaded = findClass(name);
					if (resolve) resolveClass(loaded);
					return loaded;
				}
			}
			@Override protected Class<?> findClass(String name) throws ClassNotFoundException {
				try (var input = getResourceAsStream(name.replace('.', '/') + ".class")) {
					if (input == null) throw new ClassNotFoundException(name);
					byte[] original = input.readAllBytes();
					ClassReader reader = new ClassReader(original);
						boolean entrypoint = name.equals("dev.xkmc.youkaishomecoming.init.YoukaisHomecoming")
								|| name.equals("dev.xkmc.l2library.init.L2Library")
								|| name.equals("dev.xkmc.youkaishomecoming.init.registrate.YHEffects")
								|| name.equals("com.tterrag.registrate.util.entry.RegistryEntry");
					ClassWriter writer = new ClassWriter(0);
					reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
						@Override public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
							if (entrypoint && method.equals("<clinit>")) return null;
							return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, method, descriptor, signature, exceptions)) {
								@Override public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
									if (opcode == Opcodes.INVOKESTATIC && owner.equals("net/minecraftforge/common/capabilities/CapabilityManager")
											&& name.equals("get")) {
										owner = "dev/xkmc/youkaishomecoming/content/capability/SpellCombatEntryTest";
										name = "capability";
									}
									super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
								}
							};
						}
					}, 0);
					byte[] bytes = writer.toByteArray();
					return defineClass(name, bytes, 0, bytes.length);
				} catch (IOException error) { throw new ClassNotFoundException(name, error); }
			}
		}) {
			Thread.currentThread().setContextClassLoader(loader);
			loader.loadClass(SpellCombatEntryTest.class.getName()).getMethod("main", String[].class)
					.invoke(null, (Object) new String[]{"loaded"});
		} finally {
			Thread.currentThread().setContextClassLoader(previous);
		}
	}
}
