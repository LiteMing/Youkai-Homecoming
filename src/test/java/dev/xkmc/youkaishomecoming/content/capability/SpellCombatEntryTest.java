package dev.xkmc.youkaishomecoming.content.capability;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.tterrag.registrate.util.entry.RegistryEntry;
import dev.xkmc.l2library.capability.conditionals.ConditionalData;
import dev.xkmc.l2library.init.L2LibraryConfig;
import dev.xkmc.l2library.serial.config.PacketHandlerWithConfig;
import dev.xkmc.l2serial.network.SimplePacketBase;
import dev.xkmc.youkaishomecoming.compat.stg.StgCombatMode;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlService;
import dev.xkmc.youkaishomecoming.content.client.DanmakuClientState;
import dev.xkmc.youkaishomecoming.content.item.danmaku.ISpellItem;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.item.danmaku.SpellItemCost;
import dev.xkmc.youkaishomecoming.content.spell.action.DataDrivenTrailAction;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellValidator;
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
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.registrate.YHAttributes;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import dev.xkmc.youkaishomecoming.init.registrate.YHSounds;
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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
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
import java.util.function.Predicate;

/** Headless selection/payment regressions; does not start a Forge server or test packet delivery. */
public final class SpellCombatEntryTest {

	private static int checks;
	private static int nextEntityId = 100;
	private static DynamicSpellItem item;
	private static TestBombItem bombItem;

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
		bombItem = new TestBombItem();
		items.register(new ResourceLocation("yh_test", "bomb"), bombItem);
		items.freeze();
		BuiltInRegistries.ITEM.freeze();
		if (Boolean.getBoolean("yh.test.classicSpellAimOnly")) {
			testClassicSpellAimTarget();
			System.out.println("ClassicSpellAimTargetTest: " + checks + " checks passed");
			return;
		}
		testInventoryEligibility();
		testPaymentAndBrokenCards();
		testLastSpellEntry();
		testPermissionCastBoundary();
		testSourcePossessionAndCancellation();
		testProxySourceCancellation();
		testCreativeCombatDamage();
		testHitCleanupAndActiveCards();
		testPvpLifeAndSound();
		testPvpConfirmationAndSelectedTargets();
		testPvpRosterAndLayout();
		testClassicSpellAimTarget();
		System.out.println("SpellCombatEntryTest: " + checks + " checks passed");
	}

	private static void testClassicSpellAimTarget() throws Exception {
		setStatic(YoukaisHomecoming.class, "HANDLER", allocate(TestPackets.class));
		setStatic(YHEffects.class, "BEATEN", allocate(TestEffectEntry.class));
		ClassicControlService.clearAll();
		TestPlayer player = player();
		TestSessionLevel level = (TestSessionLevel) player.testLevel;
		TestAimEnemy enemy = allocate(TestAimEnemy.class);
		enemy.testLevel = level;
		enemy.positionAt(new Vec3(GrazeHelper.SPELL_TARGET_RANGE, 0, 0));
		enemy.setUUID(UUID.randomUUID());
		level.entities = new java.util.HashMap<>(Map.of(enemy.getUUID(), enemy));
		check("modern mode rejects explicit aim", !ClassicControlService.setSpellAimTarget(player, enemy));
		set(player.graze, "forcedDanmakuCombat", true);
		ClassicControlService.setEnabled(player, true);
		check("classic accepts eligible enemy at the range boundary", ClassicControlService.setSpellAimTarget(player, enemy)
				&& ClassicControlService.getSpellAimTarget(player) == enemy);
		check("aiming does not add a selected damage target", !player.graze.isSelectedDanmakuTarget(enemy));
		check("spell entry and aim helper prioritize explicit lock", GrazeHelper.resolveSpellTarget(player) == enemy
				&& GrazeHelper.getAimTarget(player, Vec3.ZERO).equals(enemy.getEyePosition()));
		var proxy = allocate(DanmakuProxyEntity.class);
		Field owner = DanmakuProxyEntity.class.getDeclaredField("ownerPlayer");
		owner.setAccessible(true);
		owner.set(proxy, player);
		check("running dynamic proxy observes explicit lock", proxy.targetEntity() == enemy
				&& proxy.target().equals(enemy.getEyePosition()));
		var entityProxy = allocate(dev.xkmc.youkaishomecoming.content.entity.danmaku.EntitySpellProxyEntity.class);
		Field host = entityProxy.getClass().getDeclaredField("hostEntity");
		host.setAccessible(true);
		host.set(entityProxy, player);
		check("entity proxy with player host observes explicit lock", entityProxy.targetEntity() == enemy
				&& entityProxy.target().equals(enemy.getEyePosition()));
		check("null releases both proxy focus overrides", ClassicControlService.setSpellAimTarget(player, null)
				&& proxy.targetEntity() == null && entityProxy.targetEntity() == null);
		enemy.positionAt(new Vec3(GrazeHelper.SPELL_TARGET_RANGE + 0.01, 0, 0));
		check("range overflow is rejected", !ClassicControlService.setSpellAimTarget(player, enemy));
		enemy.positionAt(Vec3.ZERO);
		ClassicControlService.setSpellAimTarget(player, enemy);
		enemy.dead = true;
		check("dead target is discarded on access", ClassicControlService.getSpellAimTarget(player) == null);
		enemy.dead = false;
		enemy.ally = true;
		check("target-side alliance is respected", !ClassicControlService.setSpellAimTarget(player, enemy));
		enemy.ally = false;
		enemy.unpickable = true;
		check("unpickable target is rejected", !ClassicControlService.setSpellAimTarget(player, enemy));
		enemy.unpickable = false;
		ClassicControlService.setSpellAimTarget(player, enemy);
		level.entities.clear();
		check("unloaded target is discarded", ClassicControlService.getSpellAimTarget(player) == null);
		level.entities.put(enemy.getUUID(), enemy);
		enemy.testLevel = allocate(TestSessionLevel.class);
		check("cross-dimension target is rejected", !ClassicControlService.setSpellAimTarget(player, enemy));
		enemy.testLevel = level;
		check("self is rejected", !ClassicControlService.setSpellAimTarget(player, player));
		TestPlayer opponent = player();
		opponent.testLevel = level;
		level.entities.put(opponent.getUUID(), opponent);
		check("PvP without readiness is rejected", !ClassicControlService.setSpellAimTarget(player, opponent));
		set(opponent.graze, "forcedDanmakuCombat", true);
		check("ready PvP target remains eligible", ClassicControlService.setSpellAimTarget(player, opponent));
		ClassicControlService.setEnabled(player, false);
		check("mode exit clears focus", ClassicControlService.getSpellAimTarget(player) == null);
		ClassicControlService.setEnabled(player, true);
		ClassicControlService.setSpellAimTarget(player, enemy);
		ClassicControlService.reset(player);
		check("reset clears focus", ClassicControlService.getSpellAimTarget(player) == null);
		ClassicControlService.setEnabled(player, true);
		ClassicControlService.setSpellAimTarget(player, enemy);
		set(player.graze, "forcedDanmakuCombat", false);
		ClassicControlService.tick(player);
		check("combat exit clears classic focus", !ClassicControlService.isEnabled(player)
				&& ClassicControlService.getSpellAimTarget(player) == null);
		ClassicControlService.clearAll();
	}

	private static final class TestAimEnemy extends net.minecraft.world.entity.monster.Zombie {
		ServerLevel testLevel;
		Vec3 testPosition;
		boolean dead, ally, unpickable;
		private TestAimEnemy() { super(null, null); }
		void positionAt(Vec3 value) throws Exception {
			testPosition = value;
			Field position = Entity.class.getDeclaredField("position");
			position.setAccessible(true);
			position.set(this, value);
		}
		@Override public Level level() { return testLevel; }
		@Override public Vec3 position() { return testPosition; }
		@Override public boolean isAlive() { return !dead; }
		@Override public boolean isPickable() { return !unpickable; }
		@Override public boolean isAlliedTo(Entity entity) { return ally; }
	}

	private static void testHitCleanupAndActiveCards() throws Exception {
		TestPlayer player = player();
		player.operator = true;
		ItemStack source = card(SpellCardType.NORMAL, true);
		ItemStack nonSpell = card(SpellCardType.NON_SPELL, true);
		player.inventory.items.set(0, source);
		player.inventory.items.set(1, nonSpell);
		TestCardProxy spell = allocate(TestCardProxy.class);
		spell.player = player;
		SpellContainer.trackProxy(player, spell, GrazeHelper.spellCardKey(source));
		TestNonSpellProxy attack = allocate(TestNonSpellProxy.class);
		SpellContainer.trackProxy(player, attack, GrazeHelper.spellCardKey(nonSpell));
		SpellContainer.bindSourceCard(player, nonSpell, false);
		player.graze.setActiveNonSpellCard(GrazeHelper.spellCardKey(nonSpell));
		check("active spell card has a synced identity", DanmakuClientState.isActiveCard(player, source));
		check("enabled non-spell has a synced identity", DanmakuClientState.isActiveCard(player, nonSpell));
		ItemStack different = card(SpellCardType.NORMAL, true);
		different.getOrCreateTag().putString(CertifiedSpellValidator.TAG_CERTIFICATE_ID, "different-card");
		check("unrelated card is not active", !DanmakuClientState.isActiveCard(player, different));
		SpellContainer.clearCombatOnHit(player);
		check("hit cleanup still ends ordinary spell cards", spell.reason == DanmakuProxyEntity.EndReason.EXTERNAL_ABORT);
		check("hit cleanup clears the ordinary card activation", !DanmakuClientState.isActiveCard(player, source));
		check("hit cleanup preserves non-spell generation", attack.isGenerating());
		check("hit cleanup erases emitted non-spell output", attack.erases == 1);
		check("hit cleanup preserves non-spell activation", DanmakuClientState.isActiveCard(player, nonSpell));
		player.conditional.tick();
		check("non-spell remains enabled on the next scheduled tick", attack.isGenerating());
		player.inventory.items.set(1, ItemStack.EMPTY);
		player.conditional.tick();
		check("source loss still stops the non-spell", !attack.isGenerating());
		check("source loss removes activation", !DanmakuClientState.isActiveCard(player, nonSpell));
	}

	/** Real hit/Life logic; networking and registered attributes/sounds use headless fixtures. */
	private static void testPvpLifeAndSound() throws Exception {
		setStatic(YoukaisHomecoming.class, "HANDLER", allocate(TestPackets.class));
		setStatic(YHSounds.class, "MISS", allocate(TestSoundEntry.class));
		setStatic(YHAttributes.class, "INITIAL_RESOURCE", allocate(TestAttributeEntry.class));
		TestPlayer attacker = player();
		TestPlayer target = player();
		// PvP confirmation requires both players to have explicitly entered the
		// ready state; use one headless level so the service sees a valid pair.
		target.testLevel = attacker.testLevel;
		set(attacker.graze, "forcedDanmakuCombat", true);
		target.inventory.items.set(0, new ItemStack(bombItem));
		set(target.graze, "statusInitialized", true);
		set(target.graze, "forcedDanmakuCombat", true);
		target.graze.setLife(10);
		target.graze.setBomb(10);
		check("default combat mode is auto", target.graze.getStgCombatMode() == StgCombatMode.AUTO);
		check("fixture has a usable automatic Bomb", GrazeHelper.tryCastBombSpell(target));
		bombItem.casts = 0;
		TestNonSpellProxy attack = allocate(TestNonSpellProxy.class);
		SpellContainer.trackProxy(attacker, attack, "spell:attack");
		check("PvP hit consumes Life", target.graze.performDanmakuHit(attacker, 1) == GrazeCapability.HitType.LIFE
				&& target.graze.getLife() == 5);
		check("auto PvP does not trigger automatic Bomb", bombItem.casts == 0);
		TestPackets packets = (TestPackets) YoukaisHomecoming.HANDLER;
		check("Life loss uses one tracking-and-self fanout without a duplicate private packet",
				packets.trackingBursts == 1 && packets.privateBursts == 0 && packets.lastVictim == target.getId());
		check("Life loss confirms to attacker with a higher pitch", attacker.sounds == 1 && attacker.lastPitch > 1);
		check("Life loss preserves attacker non-spell", attack.isGenerating() && attack.erases == 1);
		check("i-frames do not consume another Life", target.graze.performDanmakuHit(attacker, 1) == GrazeCapability.HitType.INVUL
				&& target.graze.getLife() == 5);
		check("i-frames do not repeat the explosion", packets.trackingBursts == 1 && packets.privateBursts == 0);
		check("i-frames do not repeat attacker confirmation", attacker.sounds == 1 && attack.erases == 1);
		set(target.graze, "invul", 0);
		set(target.graze, "weak", 0);
		check("another hit can consume the next Life", target.graze.performDanmakuHit(attacker, 1) == GrazeCapability.HitType.LIFE
				&& target.graze.getLife() == 0 && attacker.sounds == 2 && attack.isGenerating());
		set(target.graze, "invul", 0);
		set(target.graze, "weak", 0);
		target.graze.setLife(5);
		check("spell-bar break uses the same attacker confirmation", target.graze.breakSpellCardForCombat("spell:shield", attacker)
				== GrazeCapability.HitType.LIFE && target.graze.getLife() == 0 && attacker.sounds == 3);
		check("normal hits and spell break share one burst per Life loss", packets.trackingBursts == 3 && packets.privateBursts == 0);
		check("PvP hit leaves auto selection unchanged", target.graze.getStgCombatMode() == StgCombatMode.AUTO);
		check("auto command resolves to the context-sensitive mode", StgCombatMode.fromName("auto") == StgCombatMode.AUTO);
		check("auto is included in command completion", StgCombatMode.commandNames().contains("auto"));
		for (StgCombatMode mode : StgCombatMode.values()) {
			check("mode persists: " + mode, StgCombatMode.fromSerialized(mode.name()) == mode);
			for (boolean pvp : new boolean[]{false, true}) {
				TestPlayer defender = player();
				defender.testLevel = attacker.testLevel;
				defender.inventory.items.set(0, new ItemStack(bombItem));
				set(defender.graze, "statusInitialized", true);
				set(defender.graze, "forcedDanmakuCombat", true);
				defender.graze.setLife(10);
				defender.graze.setBomb(10);
				defender.graze.setStgCombatMode(mode);
				bombItem.casts = 0;
				boolean autoBomb = mode == StgCombatMode.NOVICE_AUTO_BOMB || mode == StgCombatMode.AUTO && !pvp;
				int soundsBefore = attacker.sounds;
				int burstsBefore = packets.trackingBursts;
				check("hit obeys mode: " + mode + ", pvp=" + pvp,
						defender.graze.performDanmakuHit(pvp ? attacker : null, 1)
								== (autoBomb ? GrazeCapability.HitType.BOMB : GrazeCapability.HitType.LIFE));
				check("resources and cast follow mode: " + mode + ", pvp=" + pvp,
						bombItem.casts == (autoBomb ? 1 : 0) && defender.graze.getLife() == (autoBomb ? 10 : 5));
				check("only actual Life loss explodes: " + mode + ", pvp=" + pvp,
						packets.trackingBursts == burstsBefore + (autoBomb ? 0 : 1));
				check("only actual PvP Life loss confirms: " + mode + ", pvp=" + pvp,
						attacker.sounds == soundsBefore + (pvp && !autoBomb ? 1 : 0));
			}
		}
	}

	private static void testPvpConfirmationAndSelectedTargets() throws Exception {
		TestPlayer a = player();
		TestPlayer b = player();
		a.operator = b.operator = true;
		b.testLevel = a.testLevel;
		TestSessionLevel level = (TestSessionLevel) a.testLevel;
		level.entities = Map.of(a.getUUID(), a, b.getUUID(), b);
		a.inventory.items.set(0, card(SpellCardType.NON_SPELL, true));
		b.inventory.items.set(0, card(SpellCardType.NORMAL, true));
		set(a.graze, "resourcesPrimed", true);
		set(b.graze, "resourcesPrimed", true);
		a.graze.setLife(10);
		a.graze.setBomb(10);
		check("idle players cannot deal player danmaku damage", !a.graze.shouldHurt(b));
		check("a stray hit cannot enter an unconfirmed player", !b.graze.prepareDanmakuHitContext(a)
				&& !a.graze.hasPlayerOpponent(b.getUUID()) && !b.graze.isInDanmakuCombat());
		int xp = a.experienceLevel;
		a.getCooldowns().addCooldown(item, 20);
		var coolingClick = new net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract(
				a, InteractionHand.MAIN_HAND, b);
		PvpDuelService.interact(coolingClick);
		check("nearby clicks respect vanilla item cooldown", coolingClick.isCanceled()
				&& !PvpDuelService.handleCombatToggle(b) && !a.graze.isInDanmakuCombat());
		a.getCooldowns().removeCooldown(item);
		var inviteClick = new net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract(
				a, InteractionHand.MAIN_HAND, b);
		PvpDuelService.interact(inviteClick);
		check("unready entity click consumes the explicit target without a look ray", inviteClick.isCanceled()
				&& inviteClick.getCancellationResult().consumesAction());
		check("invitation neither casts nor charges", !SpellContainer.hasActiveSpellCard(a)
				&& a.experienceLevel == xp && a.graze.getLife() == 10 && a.graze.getBomb() == 10
				&& !a.getCooldowns().isOnCooldown(item));
		check("invitation alone does not enable either player", !a.graze.isInDanmakuCombat()
				&& !b.graze.isInDanmakuCombat() && !PvpDuelService.canFight(a, b));
		check("recipient hears an invitation", b.sounds == 1);
		check("non-spell-only player may invite", !GrazeHelper.hasSpellCard(a));
		check("reciprocal card entry confirms its explicit clicked target", item.useOnEntity(b, InteractionHand.MAIN_HAND, a)
				.getResult().consumesAction()
				&& PvpDuelService.canFight(a, b) && a.graze.hasPlayerOpponent(b.getUUID())
				&& b.graze.hasPlayerOpponent(a.getUUID()));
		check("confirmation does not also cast", !SpellContainer.hasActiveSpellCard(a)
				&& !SpellContainer.hasActiveSpellCard(b));
		check("confirmed players pass collision and final damage gates",
				GrazeHelper.isUntargetedPlayerSpellTarget(a, b) && a.graze.shouldHurt(b));
		a.graze.clearCombatState(false);
		b.graze.clearCombatState(false);
		check("leaving combat removes consent", !PvpDuelService.canFight(a, b));
		b.inventory.items.set(0, card(SpellCardType.NON_SPELL, true));
		PvpDuelService.handleCardUse(a, b);
		check("combat shortcut accepts the pending invitation", GrazeHelper.tryToggleManualCombat(b)
				&& PvpDuelService.canFight(a, b));
		a.graze.clearCombatState(false);
		b.graze.clearCombatState(false);
		a.inventory.items.set(0, card(SpellCardType.NORMAL, true));
		b.inventory.items.set(0, card(SpellCardType.NORMAL, true));
		check("both explicit combat toggles preserve fast PvP", GrazeHelper.tryToggleManualCombat(a)
				&& GrazeHelper.tryToggleManualCombat(b) && !PvpDuelService.handleCardUse(a, b));
		a.graze.clearCombatState(false);
		b.graze.clearCombatState(false);
		PvpDuelService.handleCardUse(a, b);
		b.testPosition = new Vec3(YHModConfig.COMMON.pvpDuelInviteRange.get() + 1, 0, 0);
		PvpDuelService.tick(new net.minecraftforge.event.TickEvent.ServerTickEvent(
				net.minecraftforge.event.TickEvent.Phase.END, () -> true, null));
		check("distance cancels pending consent", !PvpDuelService.handleCombatToggle(b)
				&& !PvpDuelService.canFight(a, b));
		b.testPosition = Vec3.ZERO;
		PvpDuelService.handleCardUse(a, b);
		level.time += YHModConfig.COMMON.pvpDuelInviteTicks.get();
		PvpDuelService.tick(new net.minecraftforge.event.TickEvent.ServerTickEvent(
				net.minecraftforge.event.TickEvent.Phase.END, () -> true, null));
		check("timeout cancels pending consent", !PvpDuelService.handleCombatToggle(b));
		PvpDuelService.handleCardUse(a, b);
		PvpDuelService.clear(a);
		check("disconnect cleanup removes both pending sides", !PvpDuelService.handleCombatToggle(b));
		PvpDuelService.handleCardUse(a, b);
		b.testLevel = allocate(TestSessionLevel.class);
		PvpDuelService.tick(new net.minecraftforge.event.TickEvent.ServerTickEvent(
				net.minecraftforge.event.TickEvent.Phase.END, () -> true, null));
		check("dimension change invalidates pending consent", !PvpDuelService.handleCombatToggle(a));
		b.testLevel = level;
		TestPassive passive = allocate(TestPassive.class);
		passive.testLevel = level;
		passive.alive = true;
		passive.setUUID(UUID.randomUUID());
		passive.setBoundingBox(new AABB(0, 0, 0, 1, 1, 1));
		check("passive mob is not a default spell target", !GrazeHelper.isValidPlayerSpellTarget(a, passive)
				&& !GrazeHelper.isUntargetedPlayerSpellTarget(a, passive));
		a.graze.selectDanmakuTarget(passive);
		check("selection enables aimed and untargeted spells", GrazeHelper.isValidPlayerSpellTarget(a, passive)
				&& GrazeHelper.isUntargetedPlayerSpellTarget(a, passive));
		var candidate = new dev.xkmc.fastprojectileapi.collision.EntityInfo(a, passive);
		check("selection reaches actual player spell collision", dev.xkmc.youkaishomecoming.content.entity.danmaku.IYHDanmaku
				.canPlayerSpellHit(null, candidate, true, null) && a.graze.shouldHurt(passive));
		check("selection is private and does not create a Life session", !b.graze.isSelectedDanmakuTarget(passive)
				&& !a.graze.isInDanmakuCombat());
		passive.alive = false;
		check("dead selected targets immediately stop qualifying", !a.graze.isSelectedDanmakuTarget(passive));
		passive.alive = true;
		a.graze.clearCombatState(false);
		check("combat exit clears selected targets", !GrazeHelper.isUntargetedPlayerSpellTarget(a, passive));
	}

	private static void testPvpRosterAndLayout() throws Exception {
		TestPlayer viewer = player();
		viewer.inventory.items.set(0, card(SpellCardType.NON_SPELL, true));
		set(viewer.graze, "resourcesPrimed", true);
		check("non-spell-only Shift+F works without an invitation", GrazeHelper.tryToggleManualCombat(viewer)
				&& viewer.graze.isForcedDanmakuCombat() && !GrazeHelper.hasSpellCard(viewer));
		check("non-spell-only Shift+F can exit again", GrazeHelper.tryToggleManualCombat(viewer)
				&& !viewer.graze.isInDanmakuCombat());

		TestPlayer enemy = player(), third = player(), ally = player(), enemyAlly = player(), unrelated = player();
		var blue = new net.minecraft.world.scores.PlayerTeam(new net.minecraft.world.scores.Scoreboard(), "blue");
		var red = new net.minecraft.world.scores.PlayerTeam(new net.minecraft.world.scores.Scoreboard(), "red");
		var green = new net.minecraft.world.scores.PlayerTeam(new net.minecraft.world.scores.Scoreboard(), "green");
		viewer.team = ally.team = unrelated.team = blue;
		enemy.team = enemyAlly.team = red;
		third.team = green;
		var all = List.of(viewer, enemy, third, ally, enemyAlly, unrelated);
		var level = (TestSessionLevel) viewer.testLevel;
		level.entities = new java.util.HashMap<>();
		for (var participant : all) {
			participant.testLevel = level;
			level.entities.put(participant.getUUID(), participant);
			set(participant.graze, "statusInitialized", true);
			set(participant.graze, "forcedDanmakuCombat", true);
		}
		GrazeHelper.enterPvpSpellDuel(viewer, enemy);
		GrazeHelper.enterPvpSpellDuel(enemy, third);
		GrazeHelper.enterPvpSpellDuel(enemy, ally);
		GrazeHelper.enterPvpSpellDuel(viewer, enemyAlly);
		check("three teams may fight concurrently", PvpDuelService.canFight(viewer, third)
				&& PvpDuelService.canFight(enemy, third) && !PvpDuelService.canFight(viewer, ally));
		TestPackets packets = (TestPackets) YoukaisHomecoming.HANDLER;
		packets.statuses = new java.util.ArrayList<>();
		var sync = GrazeCapability.class.getDeclaredMethod("syncPvpOpponentStatus", ServerLevel.class);
		sync.setAccessible(true);
		sync.invoke(viewer.graze, level);
		check("HUD includes five related players but not an unrelated combat-ready teammate", packets.statuses.size() == 5
				&& packets.statuses.stream().noneMatch(p -> p.entityId == unrelated.getId()));
		check("HUD classifies self and same-team participant on the right", packets.statuses.stream().filter(p -> p.allied).count() == 2
				&& packets.statuses.stream().anyMatch(p -> p.entityId == viewer.getId() && p.allied)
				&& packets.statuses.stream().anyMatch(p -> p.entityId == ally.getId() && p.allied));
		check("HUD retains both enemy team identities", packets.statuses.stream().filter(p -> !p.allied)
				.map(p -> p.teamId).distinct().count() == 2);
		ally.graze.clearCombatState(false);
		packets.statuses.clear();
		sync.invoke(viewer.graze, level);
		check("leaving participant is explicitly removed", packets.statuses.stream()
				.anyMatch(p -> p.entityId == ally.getId() && !p.active));
		for (int width : new int[]{320, 640, 960}) {
			var solo = PvpDanmakuStatusOverlay.panelLayout(width, 240, 1);
			var many = PvpDanmakuStatusOverlay.panelLayout(width, 240, 24);
			check("symmetric columns preserve a central view at width " + width,
					2 * (many.margin() + many.width()) <= width - 64);
			check("crowded HUD is compact and stays above the hotbar at width " + width,
					many.compact() && many.bottom(24) < 200 && !solo.compact());
		}
		packets.statuses = null;
	}

	private static final class TestPassive extends net.minecraft.world.entity.animal.Cow {
		ServerLevel testLevel;
		boolean alive;
		private TestPassive() { super(null, null); }
		@Override public Level level() { return testLevel; }
		@Override public boolean isAlive() { return alive; }
		@Override public boolean isAlliedTo(Entity entity) { return false; }
		@Override public boolean canBeHitByProjectile() { return true; }
		@Override public Vec3 getDeltaMovement() { return Vec3.ZERO; }
	}

	private static final class TestPackets extends PacketHandlerWithConfig {
		private TestPackets() { super(null, 0); }
		int trackingBursts, privateBursts, lastVictim;
		List<PvpDanmakuStatusToClient> statuses;
		@Override public void toClientPlayer(SimplePacketBase packet, ServerPlayer player) {
			if (packet instanceof GrazeHelper.GrazeToClient hit && hit.type == 2) {
				privateBursts++;
				lastVictim = hit.entityId;
			}
			if (statuses != null && packet instanceof PvpDanmakuStatusToClient status) statuses.add(status);
		}
		@Override public void toTrackingPlayers(SimplePacketBase packet, Entity entity) {
			if (packet instanceof GrazeHelper.GrazeToClient hit && hit.type == 2) {
				trackingBursts++;
				lastVictim = hit.entityId;
			}
		}
	}

	private static final class TestSoundEntry extends RegistryEntry<SoundEvent> {
		private TestSoundEntry() { super(null, null); }
		@Override public SoundEvent get() { return SoundEvent.createVariableRangeEvent(new ResourceLocation("youkaishomecoming", "miss")); }
	}

	private static final class TestAttributeEntry extends RegistryEntry<Attribute> {
		private TestAttributeEntry() { super(null, null); }
		@Override public Attribute get() { return Attributes.MAX_HEALTH; }
	}

	private static final class TestBombItem extends Item implements ISpellItem {
		int casts;
		TestBombItem() { super(new Item.Properties()); }
		@Override public boolean castSpell(ItemStack stack, net.minecraft.world.entity.player.Player player, boolean consume, boolean cooldown) {
			casts++;
			return true;
		}
	}

	private static void setStatic(Class<?> owner, String name, Object value) throws Exception {
		Class.forName(owner.getName(), true, owner.getClassLoader());
		Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		Unsafe unsafe = (Unsafe) unsafeField.get(null);
		Field field = owner.getDeclaredField(name);
		unsafe.putObject(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), value);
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
		player.setId(nextEntityId++);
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
		long time;
		private TestSessionLevel() { super(null, null, null, null, null, null, null, false, 0, null, false, null); }
		@Override public Entity getEntity(UUID id) { return entities.get(id); }
		@Override public long getGameTime() { return time; }
		@Override public <T extends Entity> List<T> getEntitiesOfClass(Class<T> type, AABB box, Predicate<? super T> predicate) {
			return List.of();
		}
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
		check("non-spell is not selected as a Bomb spell card", !GrazeHelper.hasSpellCard(player));
		check("cast-ready non-spell qualifies for combat", GrazeHelper.hasCombatCard(player));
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
		int erases;
		private TestNonSpellProxy() { super(null, null); }
		@Override public SpellCardType cardType() { return SpellCardType.NON_SPELL; }
		@Override public void eraseAllDanmaku(net.minecraft.world.entity.player.Player player) { erases++; }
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
		player.testLevel = allocate(TestSessionLevel.class);
		player.graze = new TestGraze();
		player.graze.player = player;
		player.conditional = new ConditionalData();
		player.conditional.player = player;
		player.experienceLevel = 1000;
		player.setUUID(UUID.randomUUID());
		player.setId(nextEntityId++);
		player.cooldowns = new ItemCooldowns();
		player.testPosition = Vec3.ZERO;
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
		ItemCooldowns cooldowns;
		int sounds;
		float lastPitch;
		Vec3 testPosition;
		net.minecraft.world.scores.PlayerTeam team;
		private TestPlayer() { super(null, null, null); }
		@Override public Inventory getInventory() { return inventory; }
		@Override public Abilities getAbilities() { return abilities; }
		@Override public Level level() { return testLevel; }
		@Override public ServerLevel serverLevel() { return testLevel; }
		@Override public Component getDisplayName() { return Component.literal("test-player"); }
		@Override public ItemStack getItemInHand(InteractionHand hand) {
			return hand == InteractionHand.MAIN_HAND ? inventory.items.get(0) : inventory.offhand.get(0);
		}
		@Override public void displayClientMessage(Component text, boolean actionBar) { lastMessage = text; }
		@Override public boolean hasPermissions(int level) { return operator; }
		@Override public boolean isAlive() { return true; }
		@Override public boolean isSpectator() { return false; }
		@Override public boolean isShiftKeyDown() { return false; }
		@Override public boolean hasEffect(MobEffect effect) { return false; }
		@Override public ItemCooldowns getCooldowns() { return cooldowns; }
		@Override public double getAttributeValue(Attribute attribute) { return 0; }
		@Override public Vec3 position() { return testPosition; }
		@Override public net.minecraft.core.BlockPos blockPosition() { return net.minecraft.core.BlockPos.containing(testPosition); }
		@Override public double distanceToSqr(Entity entity) { return position().distanceToSqr(entity.position()); }
		@Override public boolean isAlliedTo(Entity entity) {
			return entity == this || entity instanceof TestPlayer other && team != null && team.isAlliedTo(other.team);
		}
		@Override public net.minecraft.world.scores.PlayerTeam getTeam() { return team; }
		@Override public com.mojang.authlib.GameProfile getGameProfile() {
			return new com.mojang.authlib.GameProfile(getUUID(), "test-" + getId());
		}
		@Override public boolean canHarmPlayer(net.minecraft.world.entity.player.Player other) { return true; }
		@Override public void playNotifySound(SoundEvent sound, SoundSource category, float volume, float pitch) {
			sounds++;
			lastPitch = pitch;
		}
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
								|| name.equals("dev.xkmc.youkaishomecoming.init.registrate.YHSounds")
								|| name.equals("dev.xkmc.youkaishomecoming.init.registrate.YHAttributes")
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
