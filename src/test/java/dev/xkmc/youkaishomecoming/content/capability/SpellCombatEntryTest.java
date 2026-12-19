package dev.xkmc.youkaishomecoming.content.capability;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tterrag.registrate.util.entry.RegistryEntry;
import dev.xkmc.l2library.capability.conditionals.ConditionalData;
import dev.xkmc.l2library.init.L2LibraryConfig;
import dev.xkmc.l2library.serial.config.PacketHandlerWithConfig;
import dev.xkmc.l2serial.network.SimplePacketBase;
import dev.xkmc.youkaishomecoming.compat.stg.StgCombatMode;
import dev.xkmc.youkaishomecoming.compat.stg.YHStgApi;
import dev.xkmc.youkaishomecoming.compat.stg.event.StgCombatEvent;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlService;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlRequestToServer;
import dev.xkmc.youkaishomecoming.compat.stg.control.ToggleKeyChordTest;
import dev.xkmc.youkaishomecoming.content.client.DanmakuClientState;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetHighlightClient;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetLockClient;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetMarkerProjection;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetMarkerRenderer;
import dev.xkmc.youkaishomecoming.compat.stg.YHStgClient;
import dev.xkmc.youkaishomecoming.content.item.danmaku.ISpellItem;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.item.danmaku.SpellItemCost;
import dev.xkmc.youkaishomecoming.content.item.danmaku.SpellItem;
import dev.xkmc.youkaishomecoming.content.spell.action.DataDrivenTrailAction;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellValidator;
import dev.xkmc.youkaishomecoming.content.spell.action.SetSpellHealthAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellActions;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellHealthPlan;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellPermissionService;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.definition.PhaseDefinition;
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
import dev.xkmc.youkaishomecoming.content.spell.payment.PointsPaymentProvider;
import dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuProxyEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.VirtualDanmakuHolder;
import dev.xkmc.youkaishomecoming.content.spell.art.FinishCardPaintingToServer;
import dev.xkmc.youkaishomecoming.content.spell.art.SpellCardArt;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntimeHost;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.BusBuilder;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.ForgeRegistry;
import org.joml.Matrix4f;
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
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Consumer;

/** Headless selection/payment regressions; does not start a Forge server or test packet delivery. */
public final class SpellCombatEntryTest {

	private static int checks;
	private static int nextEntityId = 100;
	private static DynamicSpellItem item;
	private static TestBombItem bombItem;
	private static SpellItem nativeSpell;

	public static void main(String[] args) throws Exception {
		if (args.length == 0) {
			runWithoutModRegistration(SpellCombatEntryTest.class);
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
		nativeSpell = new SpellItem(new Item.Properties(), TestItemSpell::new, false, () -> Items.PAPER);
		items.register(new ResourceLocation("yh_test", "native_spell"), nativeSpell);
		items.freeze();
		BuiltInRegistries.ITEM.freeze();
		if (Boolean.getBoolean("yh.test.targetHighlightOnly")) {
			testTargetHighlight();
			System.out.println("SpellTargetHighlightTest: " + checks + " checks passed");
			return;
		}
		if (Boolean.getBoolean("yh.test.spellKeyInputOnly")) {
			ToggleKeyChordTest.main(new String[]{"loaded"});
			testSpellKeyActions();
			testFocusInput();
			System.out.println("SpellKeyActionsTest: " + checks + " checks passed");
			return;
		}
		if (Boolean.getBoolean("yh.test.classicSpellAimOnly")) {
			testClassicSpellAimTarget();
			testOngoingCombatTargetTransfer();
			testHeldCardAimTarget();
			testNeutralHeldCardAimTarget();
			System.out.println("ClassicSpellAimTargetTest: " + checks + " checks passed");
			return;
		}
		testInventoryEligibility();
		testPaymentAndBrokenCards();
		testCertificationPoints();
		testSurvivalSettlement();
		testSurvivalCancellation();
		testPlayerHealthSegments();
		testLastSpellEntry();
		testPermissionCastBoundary();
		testSourcePossessionAndCancellation();
		testProxySourceCancellation();
		testCreativeCombatDamage();
		testHitCleanupAndActiveCards();
		testPvpLifeAndSound();
		testCombatPerceptionEvents();
		testPaintedCardBinding();
		testPvpConfirmationAndSelectedTargets();
		testPvpRosterAndLayout();
		testClassicSpellAimTarget();
		testOngoingCombatTargetTransfer();
		testHeldCardAimTarget();
		testNeutralHeldCardAimTarget();
		System.out.println("SpellCombatEntryTest: " + checks + " checks passed");
	}

	private static void testTargetHighlight() throws Exception {
		setStatic(YHEffects.class, "BEATEN", allocate(TestEffectEntry.class));
		CommentedConfig clientConfig = CommentedConfig.inMemory();
		YHModConfig.CLIENT_SPEC.correct(clientConfig);
		YHModConfig.CLIENT_SPEC.setConfig(clientConfig);
		check("target highlight defaults on", YHStgClient.isTargetHighlightEnabled());
		YHStgClient.setTargetHighlightEnabled(false);
		check("client API can suppress highlight", !YHStgClient.isTargetHighlightEnabled());
		YHStgClient.setTargetHighlightEnabled(true);
		check("client API can release suppression", YHStgClient.isTargetHighlightEnabled());
		YHModConfig.CLIENT.spellTargetHighlightEnabled.set(false);
		check("client configuration remains the master switch", !YHStgClient.isTargetHighlightEnabled());
		YHModConfig.CLIENT.spellTargetHighlightEnabled.set(true);
		YHStgClient.setTargetHighlightEnabled(false);
		SpellTargetHighlightClient.reset();
		check("disconnect resets the script gate", YHStgClient.isTargetHighlightEnabled());

		TestPlayer player = player();
		player.graze.setSpellPermissionOverride(4);
		ItemStack heldNonSpell = card(SpellCardType.NON_SPELL, false);
		player.inventory.items.set(0, heldNonSpell);
		check("held card outside danmaku combat cannot highlight", !SpellTargetHighlightClient.canHighlightTarget(player));
		set(player.graze, "forcedDanmakuCombat", true);
		check("main-hand card in danmaku combat can highlight", SpellTargetHighlightClient.canHighlightTarget(player));
		player.inventory.items.set(0, new ItemStack(Items.STONE));
		player.inventory.items.set(9, heldNonSpell);
		check("backpack card in danmaku combat cannot highlight", !SpellTargetHighlightClient.canHighlightTarget(player));
		player.inventory.items.set(9, ItemStack.EMPTY);
		set(player.graze, "playerSpellActive", true);
		check("active output without a held card cannot highlight", !SpellTargetHighlightClient.canHighlightTarget(player));
		set(player.graze, "playerSpellActive", false);
		player.inventory.offhand.set(0, heldNonSpell);
		check("offhand card in danmaku combat can highlight", SpellTargetHighlightClient.canHighlightTarget(player));
		set(player.graze, "forcedDanmakuCombat", false);
		check("leaving danmaku combat hides highlight with a card still held", !SpellTargetHighlightClient.canHighlightTarget(player));
		player.inventory.offhand.set(0, ItemStack.EMPTY);
		player.inventory.items.set(0, ItemStack.EMPTY);
		check("no player cannot attack", !DanmakuClientState.canUseSpellAttacks(null));
		check("empty inventory cannot start spell attacks", !DanmakuClientState.canUseSpellAttacks(player));
		player.inventory.items.set(0, new ItemStack(Items.STONE));
		player.inventory.items.set(9, card(SpellCardType.NORMAL, false));
		check("unfinished ordinary drafts cannot start spell attacks", !DanmakuClientState.canUseSpellAttacks(player));
		player.inventory.items.set(9, card(SpellCardType.NORMAL, true));
		check("usable backpack card works while holding stone", DanmakuClientState.canUseSpellAttacks(player));
		player.experienceLevel = 0;
		check("unaffordable ordinary spell does not qualify", !DanmakuClientState.canUseSpellAttacks(player));
		player.experienceLevel = 1000;
		player.cooldowns.addCooldown(item, 20);
		check("cooling ordinary spell does not qualify", !DanmakuClientState.canUseSpellAttacks(player));
		player.inventory.offhand.set(0, new ItemStack(bombItem));
		check("a later ready card qualifies past a cooling card", DanmakuClientState.canUseSpellAttacks(player));
		player.inventory.offhand.set(0, ItemStack.EMPTY);
		player.inventory.items.set(9, card(SpellCardType.NON_SPELL, false));
		player.experienceLevel = 0;
		check("draft non-spell can fire without XP or an item cooldown", DanmakuClientState.canUseSpellAttacks(player));
		player.graze.setSpellPermissionOverride(0);
		check("forbidden casting hides the mark", !DanmakuClientState.canUseSpellAttacks(player));
		player.graze.setSpellPermissionOverride(4);
		player.spectator = true;
		check("spectators do not qualify", !DanmakuClientState.canUseSpellAttacks(player));
		player.spectator = false;
		player.dead = true;
		check("dead players do not qualify", !DanmakuClientState.canUseSpellAttacks(player));
		player.dead = false;
		player.beaten = true;
		check("beaten players do not qualify", !DanmakuClientState.canUseSpellAttacks(player));
		player.beaten = false;
		player.inventory.items.set(9, ItemStack.EMPTY);
		set(player.graze, "playerSpellActive", true);
		check("running spell keeps attack readiness after spending its source or resource", DanmakuClientState.canUseSpellAttacks(player));
		set(player.graze, "playerSpellActive", false);
		check("ending output without another card clears attack readiness", !DanmakuClientState.canUseSpellAttacks(player));
		player.graze.setActiveNonSpellCard("yh_test:active_non_spell");
		check("running non-spell keeps tracking without a fresh cast-ready stack", DanmakuClientState.canUseSpellAttacks(player));
		player.graze.clearActiveNonSpellCard();

		TestPassive neutral = passive((TestSessionLevel) player.testLevel, new Vec3(0, 0, 6));
		check("aimed neutral mob is highlightable", SpellTargetHighlightClient.isEligibleTarget(player, neutral));
		YHStgClient.setTargetHighlightEnabled(false);
		check("aim ray still finds neutral mob with highlight disabled", SpellTargetHighlightClient.findAimedTarget(player) == neutral);
		YHStgClient.setTargetHighlightEnabled(true);
		check("highlight does not grant damage-target selection", !player.graze.isSelectedDanmakuTarget(neutral));
		neutral.ally = true;
		check("target-side alliance is respected", !SpellTargetHighlightClient.isEligibleTarget(player, neutral));
		neutral.ally = false;
		player.alliedEntity = neutral;
		check("player-side alliance is respected", !SpellTargetHighlightClient.isEligibleTarget(player, neutral));
		player.alliedEntity = null;
		neutral.unpickable = true;
		check("unpickable targets cannot highlight", !SpellTargetHighlightClient.isEligibleTarget(player, neutral));
		neutral.unpickable = false;
		neutral.alive = false;
		check("dead targets cannot highlight", !SpellTargetHighlightClient.isEligibleTarget(player, neutral));
		neutral.alive = true;
		neutral.positionAt(new Vec3(0, 0, GrazeHelper.SPELL_TARGET_RANGE + 1));
		check("out-of-range targets cannot highlight", !SpellTargetHighlightClient.isEligibleTarget(player, neutral));
		neutral.positionAt(new Vec3(0, 0, 6));
		neutral.testLevel = allocate(TestSessionLevel.class);
		check("dimension changes invalidate the target", !SpellTargetHighlightClient.isEligibleTarget(player, neutral));
		check("self is never highlighted", !SpellTargetHighlightClient.isEligibleTarget(player, player));

		TestAimShooter shooter = allocate(TestAimShooter.class);
		shooter.testLevel = player.testLevel;
		shooter.setOwner(player);
		check("own shooter cannot highlight", !SpellTargetHighlightClient.isEligibleTarget(player, shooter));
		TestAimProxy ownProxy = allocate(TestAimProxy.class);
		ownProxy.testLevel = player.testLevel;
		ownProxy.owner = player;
		shooter.setOwner(ownProxy);
		check("own shooter through the player's spell proxy cannot highlight",
				!SpellTargetHighlightClient.isEligibleTarget(player, shooter));
		check("YH suppresses its target mark on own proxy-fired shooters",
				SpellTargetHighlightClient.isForbiddenSpellTarget(player, shooter));
		check("spell proxies cannot be marked as targets", !GrazeHelper.isValidPlayerSpellTarget(player, ownProxy));
		check("YH suppresses its target mark on spell proxies", SpellTargetHighlightClient.isForbiddenSpellTarget(player, ownProxy));
		player.graze.selectDanmakuTarget(ownProxy);
		check("spell proxies are rejected by the persistent target marker", !player.graze.isSelectedDanmakuTarget(ownProxy));
		TestPlayer opponent = player();
		shooter.setOwner(opponent);
		player.alliedEntity = opponent;
		check("allied shooter's owner cannot bypass friendship", !SpellTargetHighlightClient.isEligibleTarget(player, shooter));
		player.alliedEntity = null;
		check("enemy shooter can highlight", SpellTargetHighlightClient.isEligibleTarget(player, shooter));
		check("target cycle shares the YH shooter eligibility rule",
				dev.xkmc.youkaishomecoming.content.client.SpellTargetLockClient.isEligibleTarget(player, shooter));
		var center = dev.xkmc.youkaishomecoming.content.client.SpellTargetMarkerProjection.project(
				new Vec3(0, 0, -1), new org.joml.Matrix4f(), new org.joml.Matrix4f(), 200, 100, 20);
		check("target marker projects the screen center", center != null && !center.offscreen() && center.x() == 100 && center.y() == 50);
		var edge = dev.xkmc.youkaishomecoming.content.client.SpellTargetMarkerProjection.project(
				new Vec3(2, 0, -1), new org.joml.Matrix4f(), new org.joml.Matrix4f(), 200, 100, 20);
		check("offscreen target marker clamps to the screen edge", edge != null && edge.offscreen() && edge.x() == 180 && edge.y() == 50 && edge.directionX() > 0);
		var nearEdge = SpellTargetMarkerProjection.project(
				new Vec3(0, 0.85, -1), new Matrix4f(), new Matrix4f(), 200, 100, 24);
		check("indicator padding does not shrink the lock box",
				nearEdge != null && !nearEdge.offscreen()
						&& SpellTargetMarkerRenderer.isInsideLockBox(nearEdge.x() - 100, nearEdge.y() - 50, 45));
		check("a target just beyond the drawn bevel is outside the lock box",
				SpellTargetMarkerRenderer.isInsideLockBox(86, 86, 100)
						&& !SpellTargetMarkerRenderer.isInsideLockBox(87, 86, 100));
		var offsetAim = SpellTargetMarkerProjection.projectAim(
				new Vec3(0.5, 0.3, -1), new Matrix4f(), new Matrix4f(), 200, 100);
		var offsetTarget = SpellTargetMarkerProjection.project(
				new Vec3(0.5, 0.3, -1), new Matrix4f(), new Matrix4f(), 200, 100, 20);
		check("visual aim projects through the world camera", offsetAim != null && !offsetAim.offscreen()
				&& offsetAim.x() == 150 && offsetAim.y() == 35);
		check("the shifted box accepts targets around the shifted reticle",
				offsetTarget != null && !offsetTarget.offscreen()
						&& SpellTargetMarkerRenderer.isInsideLockBox(offsetTarget.x() - offsetAim.x(), offsetTarget.y() - offsetAim.y(), 15)
						&& !SpellTargetMarkerRenderer.isInsideLockBox(offsetTarget.x() - 100, offsetTarget.y() - 50, 15));
		var edgeAim = SpellTargetMarkerProjection.projectAim(
				new Vec3(2, 0.2, -1), new Matrix4f(), new Matrix4f(), 200, 100);
		check("offscreen aim has an indicator at the nearest edge",
				edgeAim != null && edgeAim.offscreen() && edgeAim.x() == 190 && edgeAim.y() == 40
						&& edgeAim.directionX() == 1 && edgeAim.directionY() == 0);
		check("aim behind the camera does not create a lock box",
				SpellTargetMarkerProjection.projectAim(new Vec3(0, 0, 5), new Matrix4f(),
						new Matrix4f().perspective((float) (Math.PI / 2), 2, 0.1f, 100), 200, 100) == null);

		List<float[]> vertices = new ArrayList<>();
		VertexConsumer output = (VertexConsumer) Proxy.newProxyInstance(SpellCombatEntryTest.class.getClassLoader(),
				new Class<?>[]{VertexConsumer.class}, (proxy, method, args) -> {
					if (method.getName().equals("vertex") && args[0] instanceof Matrix4f) {
						vertices.add(new float[]{(float) args[1], (float) args[2]});
					}
					return method.getReturnType() == VertexConsumer.class ? proxy : null;
				});
		SpellTargetMarkerRenderer.drawSegment(output, new Matrix4f(), 10, 5, 40, 5, 1, -1);
		check("reticle segment is front-facing in the GUI coordinate system",
				vertices.size() == 4 && winding(vertices) < 0);
	}

	private static float winding(List<float[]> vertices) {
		float[] a = vertices.get(0), b = vertices.get(1), c = vertices.get(2);
		return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
	}

	private static void testSpellKeyActions() throws Exception {
		setStatic(YoukaisHomecoming.class, "HANDLER", allocate(TestPackets.class));
		setStatic(YHEffects.class, "BEATEN", allocate(TestEffectEntry.class));
		TestPlayer player = player();
		player.graze.setSpellPermissionOverride(4);
		TestPassive aimed = passive((TestSessionLevel) player.testLevel, new Vec3(0, 0, 6));
		player.inventory.items.set(0, new ItemStack(bombItem));
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.CAST_NEXT_SPELL);
		check("X casts outside combat and classic mode", bombItem.casts == 1
				&& !player.graze.isInDanmakuCombat() && !ClassicControlService.isEnabled(player));
		check("ordinary X keeps survival payment and cooldown", bombItem.consume && bombItem.cooldown);
		check("ordinary X does not invoke Bomb erasure", player.graze.manualErases == 0);
		check("ordinary X explicitly selects an aimed neutral mob before casting",
				player.graze.isSelectedDanmakuTarget(aimed) && GrazeHelper.isValidPlayerSpellTarget(player, aimed)
				&& GrazeHelper.isUntargetedPlayerSpellTarget(player, aimed));
		player.cooldowns.addCooldown(bombItem, 20);
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.CAST_NEXT_SPELL);
		check("X respects cooldown", bombItem.casts == 1);
		player.cooldowns.removeCooldown(bombItem);
		player.graze.setSpellPermissionOverride(0);
		TestPassive forbidden = passive((TestSessionLevel) player.testLevel, new Vec3(0, 0, 6));
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.CAST_NEXT_SPELL);
		check("X respects permission zero", bombItem.casts == 1);
		check("forbidden X does not mark a neutral mob", !player.graze.isSelectedDanmakuTarget(forbidden));
		player.graze.setSpellPermissionOverride(4);
		player.abilities.instabuild = true;
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.CAST_NEXT_SPELL);
		check("creative X uses the normal free cast", bombItem.casts == 2 && !bombItem.consume);
		player.abilities.instabuild = false;
		player.spectator = true;
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.CAST_NEXT_SPELL);
		check("spectator cannot cast", bombItem.casts == 2);
		player.spectator = false;
		player.dead = true;
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.CAST_NEXT_SPELL);
		check("dead player cannot cast", bombItem.casts == 2);
		player.dead = false;
		set(player.graze, "forcedDanmakuCombat", true);
		player.graze.setBomb(100);
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.CAST_NEXT_SPELL);
		check("combat X still uses the manual Bomb path", bombItem.casts == 3 && player.graze.manualErases == 1);
		set(player.graze, "forcedDanmakuCombat", false);
		player.inventory.items.set(0, card(SpellCardType.NON_SPELL, true));
		player.graze.setSpellPermissionOverride(0);
		forbidden = passive((TestSessionLevel) player.testLevel, new Vec3(0, 0, 6));
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.NON_SPELL_ON);
		check("ordinary Z respects the real non-spell permission gate",
				player.graze.getActiveNonSpellCardKey() == null && player.lastMessage.getContents() instanceof TranslatableContents message
				&& message.getKey().equals("youkaishomecoming.tooltip.spell_permission_forbidden"));
		check("forbidden Z does not mark a neutral mob", !player.graze.isSelectedDanmakuTarget(forbidden));
		player.graze.setSpellPermissionOverride(4);
		ForgeRegistry<Item> items = (ForgeRegistry<Item>) ForgeRegistries.ITEMS;
		items.unfreeze();
		((MappedRegistry<Item>) BuiltInRegistries.ITEM).unfreeze();
		var heldItem = new TestHeldNonSpellItem();
		items.register(new ResourceLocation("yh_test", "held_non_spell"), heldItem);
		items.freeze();
		BuiltInRegistries.ITEM.freeze();
		ItemStack held = DynamicSpellItem.createStack(heldItem,
				DynamicSpellItem.getSpellId(player.inventory.items.get(0)), false);
		player.inventory.items.set(0, held);
		player.cooldowns.addCooldown(heldItem, 20);
		TestPassive nonSpellTarget = passive((TestSessionLevel) player.testLevel, new Vec3(0, 0, 6));
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.NON_SPELL_ON);
		check("ordinary Z starts held non-spell without item cooldown", heldItem.casts == 1
				&& player.graze.isNonSpellActive(GrazeHelper.spellCardKey(held)));
		check("Z preserves survival payment and disables item cooldown", heldItem.consume && !heldItem.cooldown);
		check("ordinary Z explicitly selects an aimed neutral mob",
				player.graze.isSelectedDanmakuTarget(nonSpellTarget)
				&& GrazeHelper.isValidPlayerSpellTarget(player, nonSpellTarget));
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.NON_SPELL_ON);
		check("duplicate ON does not toggle off or restart", heldItem.casts == 1);
		var proxy = allocate(TestNonSpellProxy.class);
		SpellContainer.trackProxy(player, proxy, GrazeHelper.spellCardKey(held));
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.NON_SPELL_OFF);
		check("ordinary Z release clears its active marker", player.graze.getActiveNonSpellCardKey() == null);
		check("ordinary Z release stops generation and preserves emitted danmaku", !proxy.isGenerating() && !proxy.isRemoved());
		player.abilities.instabuild = true;
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.NON_SPELL_ON);
		check("creative Z uses free held fire", heldItem.casts == 2 && !heldItem.consume);
		player.spectator = true;
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.NON_SPELL_OFF);
		check("OFF remains available after eligibility changes", player.graze.getActiveNonSpellCardKey() == null);
		ClassicControlService.handleInput(player, ClassicControlRequestToServer.NON_SPELL_ON);
		check("spectator cannot start Z", heldItem.casts == 2);
	}

	private static final class TestHeldNonSpellItem extends DynamicSpellItem {
		int casts;
		boolean consume, cooldown;
		TestHeldNonSpellItem() { super(new Item.Properties()); }
		@Override public boolean castSpell(ItemStack stack, Player player, boolean consume, boolean cooldown) {
			casts++;
			this.consume = consume;
			this.cooldown = cooldown;
			GrazeCapability.HOLDER.get(player).setActiveNonSpellCard(GrazeHelper.spellCardKey(stack));
			return true;
		}
	}

	private static void testFocusInput() throws Exception {
		var player = player();
		var other = player();
		var level = (TestSessionLevel) player.testLevel;
		player.abilities.flying = true;
		int press = ClassicControlRequestToServer.FOCUS_ON;
		int release = ClassicControlRequestToServer.FOCUS_OFF;
		ClassicControlService.handleInput(player, press);
		check("focus ignored outside combat", !ClassicControlService.isLowSpeed(player));
		set(player.graze, "forcedDanmakuCombat", true);
		ClassicControlService.handleInput(player, press);
		check("focus belongs to the active caster", ClassicControlService.isLowSpeed(player) && !ClassicControlService.isLowSpeed(other));
		var holder = new dev.xkmc.youkaishomecoming.content.spell.item.PlayerHolder(player, Vec3.ZERO, null, null);
		var callback = new dev.xkmc.youkaishomecoming.content.spell.action.TrailCardHolder(holder, Vec3.ZERO, Vec3.ZERO);
		var ctx = new SpellContext(callback, null, null,
				dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyModifiers.DEFAULT);
		check("callback reads the original caster's current focus", ctx.casterLowSpeed());
		level.time += 20;
		ClassicControlService.handleInput(player, press);
		level.time += 20;
		check("a held key renews focus before it expires", ctx.casterLowSpeed());
		level.time += 10;
		check("a dropped release does not leave stale focus", !ctx.casterLowSpeed());
		ClassicControlService.handleInput(player, press);
		ClassicControlService.handleInput(player, release);
		check("release clears focus immediately", !ctx.casterLowSpeed());
		ClassicControlService.handleInput(player, press);
		player.beaten = true;
		check("defeat clears focus before the next spell action", !ctx.casterLowSpeed());
		player.beaten = false;
		ClassicControlService.handleInput(player, press);
		set(player.graze, "forcedDanmakuCombat", false);
		check("leaving combat clears focus", !ctx.casterLowSpeed());
		set(player.graze, "forcedDanmakuCombat", true);
		ClassicControlService.handleInput(player, press);
		other.setUUID(player.getUUID());
		check("a replacement player cannot inherit focus", !ClassicControlService.isLowSpeed(other) && ctx.casterLowSpeed());
		ClassicControlService.clearAll();
		check("server shutdown clears held focus", !ctx.casterLowSpeed());
	}

	private static void testClassicSpellAimTarget() throws Exception {
		setStatic(YoukaisHomecoming.class, "HANDLER", allocate(TestPackets.class));
		setStatic(YHEffects.class, "BEATEN", allocate(TestEffectEntry.class));
		ClassicControlService.clearAll();
		TestPlayer player = player();
		player.graze.setSpellPermissionOverride(4);
		TestSessionLevel level = (TestSessionLevel) player.testLevel;
		TestAimEnemy enemy = allocate(TestAimEnemy.class);
		enemy.testLevel = level;
		enemy.positionAt(new Vec3(GrazeHelper.SPELL_TARGET_RANGE, 0, 0));
		enemy.setUUID(UUID.randomUUID());
		level.entities = new java.util.HashMap<>(Map.of(enemy.getUUID(), enemy));
		check("modern mode rejects explicit aim", !ClassicControlService.setSpellAimTarget(player, enemy));
		check("non-combat rejects player lock target",
				!ClassicControlService.setPlayerLockTarget(player, enemy)
						&& ClassicControlService.getPlayerLockTarget(player) == null
						&& ClassicControlService.getSpellAimTarget(player) == null);
		set(player.graze, "forcedDanmakuCombat", true);
		check("combat modern mode accepts player lock target via shared YH rules",
				ClassicControlService.setPlayerLockTarget(player, enemy)
						&& ClassicControlService.getPlayerLockTarget(player) == enemy
						&& ClassicControlService.getSpellAimTarget(player) == enemy);
		check("combat lock can be released without changing classic mode",
				ClassicControlService.setPlayerLockTarget(player, null)
						&& ClassicControlService.getPlayerLockTarget(player) == null
						&& ClassicControlService.getSpellAimTarget(player) == null);
		check("chamfered lock box includes center and clips 45-degree corner",
				dev.xkmc.youkaishomecoming.content.client.SpellTargetMarkerRenderer.isInsideLockBox(0f, 0f, 100f)
						&& dev.xkmc.youkaishomecoming.content.client.SpellTargetMarkerRenderer.isInsideLockBox(80f, 80f, 100f)
						&& !dev.xkmc.youkaishomecoming.content.client.SpellTargetMarkerRenderer.isInsideLockBox(95f, 95f, 100f)
						&& !dev.xkmc.youkaishomecoming.content.client.SpellTargetMarkerRenderer.isInsideLockBox(105f, 0f, 100f));
		check("mouse movement mode enum parses and cycles cleanly",
				dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.fromName("horizontal") == dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.HORIZONTAL
						&& dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.fromName("VERTICAL") == dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.VERTICAL
						&& dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.fromName("top_down") == dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.HORIZONTAL
						&& dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.fromName("none_val") == null
						&& dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.OFF.next() == dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.HORIZONTAL
						&& dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.HORIZONTAL.next() == dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.VERTICAL
						&& dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.VERTICAL.next() == dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.OFF);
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

	private static void testHeldCardAimTarget() throws Exception {
		ClassicControlService.clearAll();
		TestPlayer player = player();
		player.graze.setSpellPermissionOverride(4);
		TestSessionLevel level = (TestSessionLevel) player.testLevel;
		ItemStack stack = card(SpellCardType.NON_SPELL, true);
		player.inventory.items.set(0, stack);
		TestAimEnemy first = allocate(TestAimEnemy.class), second = allocate(TestAimEnemy.class);
		first.testLevel = second.testLevel = level;
		first.setUUID(UUID.randomUUID());
		second.setUUID(UUID.randomUUID());
		first.positionAt(new Vec3(0, 0, 6));
		second.positionAt(new Vec3(6, 0, 0));
		level.entities = new java.util.HashMap<>(Map.of(first.getUUID(), first, second.getUUID(), second));
		item.inventoryTick(stack, level, player, 0, true);
		check("held-card aim requires running output", ClassicControlService.getSpellAimTarget(player) == null);
		TestNonSpellProxy attack = allocate(TestNonSpellProxy.class);
		Field owner = DanmakuProxyEntity.class.getDeclaredField("ownerPlayer");
		owner.setAccessible(true);
		owner.set(attack, player);
		SpellContainer.trackProxy(player, attack, GrazeHelper.spellCardKey(stack));
		item.inventoryTick(stack, level, player, 0, true);
		check("modern non-spell acquires held-card ray target", ClassicControlService.getSpellAimTarget(player) == first);
		var shooter = allocate(dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity.class);
		shooter.setOwner(player);
		check("existing player shooter observes held-card aim", shooter.targetEntity() == first);
		player.setYRot(-90);
		player.setYHeadRot(-90);
		item.inventoryTick(stack, level, player, 0, true);
		check("running non-spell switches to new highlighted enemy", ClassicControlService.getSpellAimTarget(player) == second
				&& attack.targetEntity() == second && attack.target().equals(second.getEyePosition()));
		check("existing shooter follows changed held-card aim", shooter.targetEntity() == second);
		player.setYRot(180);
		player.setYHeadRot(180);
		item.inventoryTick(stack, level, player, 0, true);
		check("looking away preserves last held-card lock", ClassicControlService.getSpellAimTarget(player) == second);
		player.setYRot(0);
		player.setYHeadRot(0);
		first.ally = true;
		item.inventoryTick(stack, level, player, 0, true);
		check("highlighted ally cannot replace enemy lock", ClassicControlService.getSpellAimTarget(player) == second);
		first.ally = false;
		set(player.graze, "forcedDanmakuCombat", true);
		ClassicControlService.setEnabled(player, true);
		ClassicControlService.setSpellAimTarget(player, first);
		check("explicit classic focus keeps priority over card aim", ClassicControlService.getSpellAimTarget(player) == first);
		ClassicControlService.setSpellAimTarget(player, null);
		check("releasing explicit focus restores held-card aim", ClassicControlService.getSpellAimTarget(player) == second);
		ClassicControlService.setEnabled(player, false);
		attack.stopGenerationPreserveDanmaku();
		check("draining non-spell does not retain card aim", ClassicControlService.getSpellAimTarget(player) == null);
		TestCardProxy spell = allocate(TestCardProxy.class);
		spell.player = player;
		owner.set(spell, player);
		SpellContainer.trackProxy(player, spell, "yh_test:held_spell");
		item.inventoryTick(stack, level, player, 0, false);
		check("unselected card does not change lock", ClassicControlService.getSpellAimTarget(player) == null);
		item.inventoryTick(stack, level, player, 0, true);
		check("running spell also acquires held-card aim", ClassicControlService.getSpellAimTarget(player) == first
				&& spell.targetEntity() == first && spell.target().equals(first.getEyePosition()));
		ClassicControlService.reset(player);
		check("reset clears held-card aim", ClassicControlService.getSpellAimTarget(player) == null);
		ClassicControlService.clearAll();
	}

	private static void testOngoingCombatTargetTransfer() throws Exception {
		TestPlayer player = player();
		player.graze.setSpellPermissionOverride(4);
		set(player.graze, "forcedDanmakuCombat", true);
		var level = (TestSessionLevel) player.testLevel;
		TestAimEnemy previous = allocate(TestAimEnemy.class), candidate = allocate(TestAimEnemy.class);
		previous.testLevel = candidate.testLevel = level;
		previous.positionAt(new Vec3(0, 0, 6));
		candidate.positionAt(new Vec3(3, 0, 8));
		previous.setUUID(UUID.randomUUID());
		candidate.setUUID(UUID.randomUUID());
		level.entities = Map.of(previous.getUUID(), previous, candidate.getUUID(), candidate);
		var select = SpellTargetLockClient.class.getDeclaredMethod("selectOngoingTarget", Player.class, GrazeCapability.class);
		select.setAccessible(true);
		Field current = SpellTargetLockClient.class.getDeclaredField("lockedTarget");
		Field inBox = SpellTargetLockClient.class.getDeclaredField("lockedInBox");
		Field pinned = SpellTargetLockClient.class.getDeclaredField("manuallyPinned");
		for (Field field : List.of(current, inBox, pinned)) field.setAccessible(true);
		player.visibleTarget = candidate;
		current.set(null, previous);
		setStatic(SpellTargetLockClient.class, "preLockTarget", candidate);
		try {
			check("idle modern mode leaves the candidate in pre-lock",
					select.invoke(null, player, player.graze) == null);
			player.graze.setActiveNonSpellCard("yh_test:held_or_toggled");
			inBox.setBoolean(null, true);
			check("held or toggled non-spell retains a valid lock in the box",
					select.invoke(null, player, player.graze) == previous);
			inBox.setBoolean(null, false);
			check("ongoing non-spell acquires an in-box target when the old one leaves",
					select.invoke(null, player, player.graze) == candidate);
			pinned.setBoolean(null, true);
			check("explicit offscreen pin is retained while valid",
					select.invoke(null, player, player.graze) == previous);
			ClassicControlService.setPlayerLockTarget(player, previous);
			previous.beaten = true;
			check("beaten target loses client eligibility and the server lock",
					!SpellTargetHighlightClient.isEligibleTarget(player, previous)
							&& !ClassicControlService.setPlayerLockTarget(player, previous)
							&& ClassicControlService.getPlayerLockTarget(player) == null);
			check("ongoing non-spell transfers even when a defeated target had been pinned",
					select.invoke(null, player, player.graze) == candidate);
			var attack = allocate(TestNonSpellProxy.class);
			Field owner = DanmakuProxyEntity.class.getDeclaredField("ownerPlayer");
			owner.setAccessible(true);
			owner.set(attack, player);
			check("running non-spell uses the confirmed replacement target",
					ClassicControlService.setPlayerLockTarget(player, candidate) && attack.targetEntity() == candidate);
			player.graze.clearActiveNonSpellCard();
			set(player.graze, "playerSpellActive", true);
			var spell = allocate(TestCardProxy.class);
			owner.set(spell, player);
			check("running spell uses the same replacement and continues to acquire it",
					select.invoke(null, player, player.graze) == candidate && spell.targetEntity() == candidate);
			candidate.beaten = true;
			check("no replacement is acquired when the in-box candidate is also beaten",
					select.invoke(null, player, player.graze) == null);
			candidate.beaten = false;
			check("recovering restores target eligibility", SpellTargetLockClient.isEligibleTarget(player, candidate));
		} finally {
			current.set(null, null);
			inBox.setBoolean(null, false);
			pinned.setBoolean(null, false);
			setStatic(SpellTargetLockClient.class, "preLockTarget", null);
			ClassicControlService.clearAll();
		}

		TestSessionFairy fairy = allocate(TestSessionFairy.class);
		fairy.health = 10;
		fairy.beaten = true;
		fairy.setUUID(UUID.randomUUID());
		player.graze.initSession(fairy);
		check("session admission rejects a defeated youkai before touching its target list",
				!player.graze.isInSession(fairy.getUUID()) && !player.graze.shouldHurt(fairy));
		TestPlayer defeated = player();
		defeated.beaten = true;
		defeated.graze.setForcedDanmakuCombat(true, true);
		check("beaten player cannot start forced combat", !defeated.graze.isInDanmakuCombat());
	}

	private static TestPassive passive(TestSessionLevel level, Vec3 position) throws Exception {
		TestPassive target = allocate(TestPassive.class);
		target.testLevel = level;
		target.alive = true;
		target.setUUID(UUID.randomUUID());
		target.positionAt(position);
		level.entities = new java.util.HashMap<>(Map.of(target.getUUID(), target));
		return target;
	}

	private static void testNeutralHeldCardAimTarget() throws Exception {
		ClassicControlService.clearAll();
		TestPlayer player = player();
		player.graze.setSpellPermissionOverride(4);
		TestSessionLevel level = (TestSessionLevel) player.testLevel;
		ItemStack stack = card(SpellCardType.NON_SPELL, true);
		player.inventory.items.set(0, stack);
		TestPassive target = passive(level, new Vec3(0, 0, 6));
		item.inventoryTick(stack, level, player, 0, true);
		check("merely holding a card does not mark neutral mobs", !player.graze.isSelectedDanmakuTarget(target));
		var attack = allocate(TestNonSpellProxy.class);
		Field owner = DanmakuProxyEntity.class.getDeclaredField("ownerPlayer");
		owner.setAccessible(true);
		owner.set(attack, player);
		SpellContainer.trackProxy(player, attack, GrazeHelper.spellCardKey(stack));
		item.inventoryTick(stack, level, player, 0, true);
		check("active non-spell locks an unselected neutral mob", ClassicControlService.getSpellAimTarget(player) == target);
		check("neutral lock reaches the running proxy", attack.targetEntity() == target
				&& attack.target().equals(target.getEyePosition()));
		check("neutral lock also enables collision and final damage", GrazeHelper.isUntargetedPlayerSpellTarget(player, target)
				&& player.graze.shouldHurt(target));
		var shooter = allocate(dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity.class);
		shooter.setOwner(player);
		check("existing Shooter observes the neutral lock", shooter.targetEntity() == target);
		TestPassive next = passive(level, new Vec3(6, 0, 0));
		level.entities.put(target.getUUID(), target);
		player.setYRot(-90);
		player.setYHeadRot(-90);
		item.inventoryTick(stack, level, player, 0, true);
		check("active non-spell switches to a new neutral mob", ClassicControlService.getSpellAimTarget(player) == next
				&& shooter.targetEntity() == next);
		player.setYRot(0);
		player.setYHeadRot(0);
		TestPassive ally = passive(level, new Vec3(0, 0, 5));
		ally.ally = true;
		level.entities.put(next.getUUID(), next);
		item.inventoryTick(stack, level, player, 0, true);
		check("target-side ally cannot be marked or replace lock", !player.graze.isSelectedDanmakuTarget(ally)
				&& ClassicControlService.getSpellAimTarget(player) == next);
		ally.ally = false;
		player.alliedEntity = ally;
		item.inventoryTick(stack, level, player, 0, true);
		check("player-side ally cannot be marked", !player.graze.isSelectedDanmakuTarget(ally));
		player.alliedEntity = null;
		ally.unpickable = true;
		item.inventoryTick(stack, level, player, 0, true);
		check("unpickable neutral cannot be marked", !player.graze.isSelectedDanmakuTarget(ally));
		ally.unpickable = false;
		ally.alive = false;
		item.inventoryTick(stack, level, player, 0, true);
		check("dead neutral cannot be locked", ClassicControlService.getSpellAimTarget(player) == next);
		ally.alive = true;
		// Exercise denial before output cleanup; the public setter aborts all proxies immediately.
		set(player.graze, "spellPermissionOverride", 0);
		item.inventoryTick(stack, level, player, 0, true);
		check("permission zero cannot mark a new neutral mob", !player.graze.isSelectedDanmakuTarget(ally));
		player.graze.setSpellPermissionOverride(4);
		ally.testLevel = allocate(TestSessionLevel.class);
		item.inventoryTick(stack, level, player, 0, true);
		check("cross-dimension neutral cannot replace the lock", ClassicControlService.getSpellAimTarget(player) == next);
		ally.testLevel = level;
		ally.positionAt(new Vec3(0, 0, GrazeHelper.SPELL_TARGET_RANGE + 2));
		item.inventoryTick(stack, level, player, 0, true);
		check("out-of-range neutral cannot be marked", !player.graze.isSelectedDanmakuTarget(ally));
		TestPlayer opponent = player();
		opponent.testLevel = level;
		opponent.testPosition = new Vec3(0, 0, 4);
		opponent.setBoundingBox(new AABB(-0.3, 0, 3.7, 0.3, 1.8, 4.3));
		level.entities = new java.util.HashMap<>(Map.of(opponent.getUUID(), opponent, next.getUUID(), next));
		item.inventoryTick(stack, level, player, 0, true);
		check("aim cannot bypass PvP consent", ClassicControlService.getSpellAimTarget(player) == next
				&& !player.graze.hasPlayerOpponent(opponent.getUUID()));
		TestAimShooter ownShooter = allocate(TestAimShooter.class);
		ownShooter.testLevel = level;
		ownShooter.setUUID(UUID.randomUUID());
		ownShooter.setOwner(player);
		ownShooter.setBoundingBox(new AABB(-0.3, 0, 4.7, 0.3, 1.8, 5.3));
		level.entities = new java.util.HashMap<>(Map.of(ownShooter.getUUID(), ownShooter, next.getUUID(), next));
		item.inventoryTick(stack, level, player, 0, true);
		check("own Shooter cannot be marked or locked", !player.graze.isSelectedDanmakuTarget(ownShooter)
				&& ClassicControlService.getSpellAimTarget(player) == next);
		ownShooter.setOwner(opponent);
		player.alliedEntity = opponent;
		item.inventoryTick(stack, level, player, 0, true);
		check("allied owner's Shooter cannot be marked", !player.graze.isSelectedDanmakuTarget(ownShooter));
		player.alliedEntity = null;
		attack.stopGenerationPreserveDanmaku();
		check("stopping non-spell clears neutral lock", ClassicControlService.getSpellAimTarget(player) == null);
		var spell = allocate(TestCardProxy.class);
		spell.player = player;
		owner.set(spell, player);
		SpellContainer.trackProxy(player, spell, "yh_test:neutral_spell");
		TestPassive spellTarget = passive(level, new Vec3(0, 0, 7));
		item.inventoryTick(stack, level, player, 0, true);
		check("active spell can also select a fresh neutral mob", ClassicControlService.getSpellAimTarget(player) == spellTarget
				&& spell.targetEntity() == spellTarget);
		var proxy = allocate(TestNonSpellProxy.class);
		proxy.setBoundingBox(new AABB(-0.3, 0, 1.7, 0.3, 1.8, 2.3));
		proxy.setUUID(UUID.randomUUID());
		level.entities.put(proxy.getUUID(), proxy);
		item.inventoryTick(stack, level, player, 0, true);
		check("invisible spell proxy cannot intercept the aim ray", ClassicControlService.getSpellAimTarget(player) == spellTarget);
		ClassicControlService.reset(player);
		check("reset clears the neutral lock", ClassicControlService.getSpellAimTarget(player) == null);
		ClassicControlService.clearAll();
	}

	private static final class TestAimShooter extends dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity {
		ServerLevel testLevel;
		private TestAimShooter() { super(null, null); }
		@Override public Level level() { return testLevel; }
		@Override public Vec3 position() { return new Vec3(0, 0, 5); }
		@Override public boolean isAlive() { return true; }
		@Override public boolean isPickable() { return true; }
		@Override public boolean hasEffect(MobEffect effect) { return false; }
		@Override public boolean isAlliedTo(Entity entity) { return false; }
	}

	private static final class TestAimProxy extends TestNonSpellProxy {
		TestPlayer owner;
		ServerLevel testLevel;
		private TestAimProxy() { super(); }
		@Override public Level level() { return testLevel; }
		@Override public boolean isAlive() { return true; }
		@Override public boolean isOwnedBy(Player player) { return player == owner; }
	}

	private static final class TestAimEnemy extends net.minecraft.world.entity.monster.Zombie {
		ServerLevel testLevel;
		Vec3 testPosition;
		boolean dead, ally, unpickable, beaten;
		private TestAimEnemy() { super(null, null); }
		void positionAt(Vec3 value) throws Exception {
			testPosition = value;
			Field position = Entity.class.getDeclaredField("position");
			position.setAccessible(true);
			position.set(this, value);
			setBoundingBox(new AABB(value.x - 0.3, value.y - 0.3, value.z - 0.3,
					value.x + 0.3, value.y + 1.8, value.z + 0.3));
		}
		@Override public Level level() { return testLevel; }
		@Override public Vec3 position() { return testPosition; }
		@Override public boolean isAlive() { return !dead; }
		@Override public boolean isPickable() { return !unpickable; }
		@Override public boolean hasEffect(MobEffect effect) { return beaten && effect == YHEffects.BEATEN.get(); }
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
		target.operator = true;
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
		ItemStack nonSpell = card(SpellCardType.NON_SPELL, true);
		target.inventory.items.set(1, nonSpell);
		String nonSpellKey = GrazeHelper.spellCardKey(nonSpell);
		TestTickingNonSpellProxy sustained = allocate(TestTickingNonSpellProxy.class);
		sustained.testLevel = target.testLevel;
		var runtime = new SpellRuntime(DynamicSpellItem.getSpellDefinition(nonSpell)) {
			@Override
			public void tick(SpellRuntimeHost host) {
				sustained.castTicks++;
			}
		};
		for (var entry : Map.of("ownerPlayer", target, "targetCache", attacker, "runtime", runtime,
				"danmakuHolder", new VirtualDanmakuHolder(), "maxDuration", 10).entrySet()) {
			Field field = DanmakuProxyEntity.class.getDeclaredField(entry.getKey());
			field.setAccessible(true);
			field.set(sustained, entry.getValue());
		}
		SpellContainer.trackProxy(target, sustained, nonSpellKey);
		SpellContainer.bindSourceCard(target, nonSpell, false);
		target.graze.setActiveNonSpellCard(nonSpellKey);
		sustained.tick();
		check("right-click non-spell ticks before a miss", sustained.castTicks == 1);
		check("PvP hit consumes Life", target.graze.performDanmakuHit(attacker, 1) == GrazeCapability.HitType.LIFE
				&& target.graze.getLife() == 5);
		target.conditional.tick();
		check("miss clears victim output but leaves the non-spell enabled", sustained.erases == 1
				&& sustained.isGenerating() && DanmakuClientState.isActiveCard(target, nonSpell));
		for (int i = 0; i < 12; i++) sustained.tick();
		check("a weak victim's non-spell does not tick or use up its cast duration", sustained.castTicks == 1
				&& sustained.isGenerating());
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
		sustained.tick();
		check("the same runtime resumes on the first tick after weakness", sustained.castTicks == 2
				&& sustained.isGenerating());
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
		level.server = allocate(TestCollisionServer.class);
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
		boolean alive, ally, unpickable;
		Vec3 testPosition;
		private TestPassive() { super(null, null); }
		void positionAt(Vec3 value) throws Exception {
			testPosition = value;
			Field position = Entity.class.getDeclaredField("position");
			position.setAccessible(true);
			position.set(this, value);
			setBoundingBox(new AABB(value.x - 0.3, value.y - 0.3, value.z - 0.3,
					value.x + 0.3, value.y + 1.8, value.z + 0.3));
		}
		@Override public Level level() { return testLevel; }
		@Override public Vec3 position() { return testPosition == null ? Vec3.ZERO : testPosition; }
		@Override public boolean isAlive() { return alive; }
		@Override public boolean isPickable() { return !unpickable; }
		@Override public boolean hasEffect(MobEffect effect) { return false; }
		@Override public boolean isAlliedTo(Entity entity) { return ally; }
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
		boolean consume, cooldown;
		TestBombItem() { super(new Item.Properties()); }
		@Override public boolean castSpell(ItemStack stack, net.minecraft.world.entity.player.Player player, boolean consume, boolean cooldown) {
			casts++;
			this.consume = consume;
			this.cooldown = cooldown;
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

	private static void testCombatPerceptionEvents() throws Exception {
		TestPlayer player = player();
		player.graze.setSpellPermissionOverride(4);
		var level = (TestSessionLevel) player.testLevel;
		TestSessionFairy fairy = allocate(TestSessionFairy.class);
		fairy.setUUID(UUID.randomUUID());
		fairy.testLevel = level;
		fairy.health = 10;
		fairy.setBoundingBox(new AABB(0, 0, 0, 1, 1, 1));
		Field position = Entity.class.getDeclaredField("position");
		position.setAccessible(true);
		position.set(fairy, Vec3.ZERO);
		Field targets = YoukaiEntity.class.getDeclaredField("targets");
		targets.setAccessible(true);
		targets.set(fairy, new YoukaiTargetContainer(fairy, 4));
		level.entities = Map.of(player.getUUID(), player, fairy.getUUID(), fairy);
		player.onAddedToWorld();
		set(player.graze, "statusInitialized", true);
		set(player.graze, "forcedDanmakuCombat", true);
		setStatic(YHAttributes.class, "INITIAL_POWER", allocate(TestAttributeEntry.class));
		level.gameRules = new GameRules();
		level.gameRules.getRule(GameRules.RULE_SHOWDEATHMESSAGES).set(false, null);

		List<StgCombatEvent.SessionStart> starts = new ArrayList<>();
		List<StgCombatEvent.SpellDeclared> declarations = new ArrayList<>();
		List<StgCombatEvent.Beaten> beaten = new ArrayList<>();
		Consumer<StgCombatEvent.SessionStart> started = starts::add;
		Consumer<StgCombatEvent.SpellDeclared> declared = declarations::add;
		Consumer<StgCombatEvent.Beaten> settled = event -> {
			check("settlement event sees the defeated side already beaten",
					event.getDefeated().hasEffect(YHEffects.BEATEN.get()));
			check("settlement event sees the session cleared", !player.graze.isInSession(fairy.getUUID()));
			beaten.add(event);
		};
		// The headless runner skips Forge's event class transformer. Initialize
		// the listener lists with real instances before registering typed listeners.
		new net.minecraftforge.event.entity.EntityEvent(player).getListenerList();
		new net.minecraftforge.event.entity.living.LivingEvent(player).getListenerList();
		new net.minecraftforge.event.entity.player.PlayerEvent(player).getListenerList();
		new StgCombatEvent.SessionStart(player, fairy, List.of(), List.of()).getListenerList();
		new StgCombatEvent.SpellDeclared(player, fairy, Component.empty(), List.of(), List.of()).getListenerList();
		new StgCombatEvent.Beaten(player, fairy, player, List.of(), List.of()).getListenerList();
		IEventBus previous = MinecraftForge.EVENT_BUS;
		IEventBus bus = BusBuilder.builder().build();
		bus.addListener(EventPriority.NORMAL, false, StgCombatEvent.SessionStart.class, started);
		bus.addListener(EventPriority.NORMAL, false, StgCombatEvent.SpellDeclared.class, declared);
		bus.addListener(EventPriority.NORMAL, false, StgCombatEvent.Beaten.class, settled);
		setStatic(MinecraftForge.class, "EVENT_BUS", bus);
		try {
			ItemStack stack = new ItemStack(nativeSpell).setHoverName(Component.literal("Test card"));
			check("the native lock selects the real encounter target", ClassicControlService.setPlayerLockTarget(player, fairy));
			player.graze.setBomb(0);
			check("an unpaid cast may open a session but has no declaration", !YHStgApi.castSpell(player, stack)
					&& starts.size() == 1
					&& starts.get(0).getCause() == StgCombatEvent.StartCause.SPELL_TARGET
					&& starts.get(0).getOpponent() == fairy && declarations.isEmpty());
			player.graze.setBomb(5);
			check("native cast declares the actual card and opponent before any projectile tick",
					YHStgApi.castSpell(player, stack) && starts.size() == 1 && declarations.size() == 1
					&& declarations.get(0).getSpellName().getString().equals("Test card")
					&& declarations.get(0).getOpponent() == fairy);
			player.graze.stopSession(fairy.getUUID());
			check("ordinary exit has no beaten event", beaten.isEmpty());
			player.graze.shouldHurt(fairy);
			player.graze.shouldHurt(fairy);
			check("consecutive player hits create one combat entry", starts.size() == 2
					&& starts.get(1).getCause() == StgCombatEvent.StartCause.PLAYER_DANMAKU);
			fairy.allowBeaten = false;
			check("an NPC not allowed to enter beaten emits no settlement fact",
					!GrazeHelper.tryDanmakuDefeat(player, fairy, null) && beaten.isEmpty());
			fairy.setTargetAndInitSession(player);
			check("native NPC entry immediately reports the confirmed opponent", starts.size() == 3
					&& starts.get(2).getCause() == StgCombatEvent.StartCause.UNSPECIFIED
					&& starts.get(2).getOpponent() == fairy);
			fairy.allowBeaten = true;
			check("NPC defeat emits exactly one confirmed settlement", GrazeHelper.tryDanmakuDefeat(player, fairy, null)
					&& beaten.size() == 1 && beaten.get(0).getDefeated() == fairy
					&& beaten.get(0).getFinalSource() == player);
			fairy.beaten = false;
			player.graze.initSession(fairy);
			player.graze.defeat(fairy);
			check("player defeat identifies the last source and pre-clear opponents", beaten.size() == 2
					&& beaten.get(1).getDefeated() == player && beaten.get(1).getFinalSource() == fairy
					&& beaten.get(1).getOpponents().equals(List.of(fairy)));
		} finally {
			ClassicControlService.clearAll();
			setStatic(MinecraftForge.class, "EVENT_BUS", previous);
		}
	}

	private static final class TestSessionLevel extends ServerLevel {
		Map<UUID, Entity> entities;
		net.minecraft.server.MinecraftServer server;
		long time;
		GameRules gameRules;
		private TestSessionLevel() { super(null, null, null, null, null, null, null, false, 0, null, false, null); }
		@Override public net.minecraft.server.MinecraftServer getServer() { return server; }
		@Override public Entity getEntity(UUID id) { return entities.get(id); }
		@Override public long getGameTime() { return time; }
		@Override public GameRules getGameRules() { return gameRules; }
		@Override public List<Entity> getEntities(Entity except, AABB box, Predicate<? super Entity> predicate) {
			if (entities == null) return List.of();
			return entities.values().stream().filter(entity -> entity != except
					&& entity.getBoundingBox().intersects(box) && predicate.test(entity)).toList();
		}
		@Override public <T extends Entity> List<T> getEntitiesOfClass(Class<T> type, AABB box, Predicate<? super T> predicate) {
			return List.of();
		}
	}

	private static final class TestCollisionServer extends net.minecraft.server.dedicated.DedicatedServer {
		private TestCollisionServer() { super(null, null, null, null, null, null, null, null); }
		@Override public boolean isSameThread() { return true; }
	}

	private static final class TestSessionFairy extends SmallFairy {
		TestSessionLevel testLevel;
		float health;
		boolean beaten;
		boolean allowBeaten;
		int resets;
		private TestSessionFairy() { super(null, null); }
		@Override public boolean isSleeping() { return false; }
		@Override public Level level() { return testLevel; }
		@Override public boolean isAlive() { return health > 0; }
		@Override public boolean hasEffect(MobEffect effect) { return beaten && effect == YHEffects.BEATEN.get(); }
		@Override public MobEffectInstance getEffect(MobEffect effect) { return null; }
	@Override public boolean addEffect(MobEffectInstance effect, Entity source) { return beaten = effect.getEffect() == YHEffects.BEATEN.get(); }
		@Override public boolean isBeaten() { return beaten; }
		@Override public boolean canEnterBeatenState() { return allowBeaten; }
		@Override public void beginDanmakuDefeat() { beaten = true; }
		@Override public void setCombatProgress(float value) { health = value; }
		@Override public double getAttributeValue(Attribute attribute) { return 10; }
		@Override public void dropDanmakuDefeatLoot(Player winner, net.minecraft.world.damagesource.DamageSource source) {}
		@Override public int eraseAllDanmakuAndCount(Player target) { return 0; }
		@Override public void resetTarget(Player target) { targets.remove(target.getUUID()); }
		@Override public LivingEntity getTarget() { return null; }
		@Override public boolean shouldIgnore(LivingEntity entity) { return false; }
		@Override public boolean isAlliedTo(Entity entity) { return entity == this; }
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

	private static void testSurvivalSettlement() throws Exception {
		for (var reason : List.of(DanmakuProxyEntity.EndReason.TIMEOUT, DanmakuProxyEntity.EndReason.PLAYER_CANCEL,
				DanmakuProxyEntity.EndReason.SPELL_BREAK)) {
			var player = player();
			var cap = player.graze;
			set(cap, "forcedDanmakuCombat", true);
			cap.setLife(5);
			cap.setBomb(0);
			var proxy = allocate(TestTimedProxy.class);
			proxy.bindCardKey("test:survival");
			check("empty Bomb cannot spend Life", !SpellItemCost.tryPayCertifiedUnits(player, 100, SpellCardType.TIMEOUT_SPELL)
					&& cap.getLife() == 5 && !cap.isSpellCardUnavailable(proxy.cardKey()));
			cap.setBomb(15);
			check("declaration pays one Bomb", SpellItemCost.tryPayCertifiedUnits(player, 100, SpellCardType.TIMEOUT_SPELL)
					&& cap.getBomb() == 10);
			SpellContainer.onProxyEnded(player, proxy, reason);
			SpellContainer.onProxyEnded(player, proxy, reason);
			check("single end penalty and combat lock " + reason, cap.getLife() == 5 && cap.getBomb() == 5
					&& cap.isSpellCardUnavailable(proxy.cardKey()) && !cap.isSpellCardUnavailable("test:other"));
			proxy.bindCardKey("test:empty");
			cap.setBomb(0);
			SpellContainer.onProxyEnded(player, proxy, reason);
			check("zero Bomb never takes Life", cap.getBomb() == 0 && cap.getLife() == 5 && cap.isSpellCardUnavailable(proxy.cardKey()));
		}
	}

	private static void testSurvivalCancellation() throws Exception {
		setStatic(YHEffects.class, "BEATEN", allocate(TestEffectEntry.class));
		var card = card(SpellCardType.TIMEOUT_SPELL, true);
		var reissue = card.copy();
		card.getOrCreateTag().putString(CertifiedSpellValidator.TAG_CERTIFICATE_ID, UUID.randomUUID().toString());
		reissue.getOrCreateTag().putString(CertifiedSpellValidator.TAG_CERTIFICATE_ID, UUID.randomUUID().toString());
		String key = GrazeHelper.spellCardKey(card);
		String other = GrazeHelper.spellCardKey(reissue);
		for (boolean combat : new boolean[]{true, false}) {
			for (boolean cancel : new boolean[]{true, false}) {
				var player = player();
				var cap = player.graze;
				set(cap, "resourcesPrimed", true);
				cap.setForcedDanmakuCombat(combat);
				check("fixture enters the requested combat mode", cap.isInDanmakuCombat() == combat);
				cap.setLife(10);
				cap.setBomb(7);
				var proxy = allocate(TestTimedProxy.class);
				proxy.attach(player);
				SpellContainer.trackProxy(player, proxy, key);
				if (cancel) {
					check("manual cancel reaches the active proxy", SpellContainer.forceCloseActiveSpell(player, other));
				} else {
					SpellContainer.clearActiveSpellCards(player);
				}
				check("removed spell cannot be canceled again", !SpellContainer.forceCloseActiveSpell(player, other));
				boolean charged = combat && cancel;
				check("only manual combat cancellation spends one Bomb", cap.getLife() == 10 && cap.getBomb() == (charged ? 2 : 7));
				check("only the active certificate is locked", cap.isSpellCardUnavailable(key) == charged && !cap.isSpellCardUnavailable(other));
				cap.setForcedDanmakuCombat(false);
				cap.setForcedDanmakuCombat(true);
				check("next combat releases both certificates", cap.isInDanmakuCombat() && !cap.isSpellCardUnavailable(key)
						&& !cap.isSpellCardUnavailable(other));
			}
		}
	}

	private static void testPlayerHealthSegments() throws Exception {
		var first = new ResourceLocation("yh_test", "start");
		var next = new ResourceLocation("yh_test", "next");
		for (var type : List.of(SpellCardType.TIMEOUT_SPELL, SpellCardType.NORMAL)) {
			var player = player();
			player.connection = allocate(TestConnection.class);
			player.graze.setSpellPermissionOverride(1);
			set(player.graze, "forcedDanmakuCombat", true);
			player.graze.setLife(10);
			player.graze.setBomb(10);
			boolean survival = type == SpellCardType.TIMEOUT_SPELL;
			var edge = new SpellActions.ForcePhase(next, false);
			var startHealth = new SetSpellHealthAction(SetSpellHealthAction.Mode.SET, NumberProvider.constant(10),
					NumberProvider.constant(20), Optional.ofNullable(survival ? edge : null), Optional.ofNullable(survival ? null : edge));
			var endHealth = new SetSpellHealthAction(SetSpellHealthAction.Mode.SET, NumberProvider.constant(13), NumberProvider.constant(180));
			var definition = new SpellDefinition(first, new SpellDisplay("Segments", "", Optional.empty(), Optional.empty()),
					new SpellItemForm(false, 0, false, Optional.empty(), false, 0, 0, type, false), first, Map.of(
					first, new PhaseDefinition(first, List.of(startHealth), List.of(), List.of(), List.of(), List.of()),
					next, new PhaseDefinition(next, List.of(endHealth), List.of(), List.of(), List.of(), List.of())), DifficultyProfile.DEFAULT);
			var plan = SpellHealthPlan.analyze(definition, id -> null);
			var proxy = allocate(TestBarProxy.class);
			proxy.attach(player);
			var runtime = SpellRuntime.forPlayerCast(plan.rootDefinition(), plan, true);
			proxy.setSpellRuntime(runtime);
			SpellContainer.trackProxy(player, proxy, "test:bar");
			SpellContainer.startSpellBar(player, plan.totalHealth(), proxy.cardKey(), Component.literal("Segments"));
			runtime.enterCurrentPhase(proxy);
			SpellContainer.consumeSpellBarHit(player, null, 3);
			check("first segment took damage", SpellContainer.activeSpellStatus(player).health() == 7);
			if (survival) {
				for (int i = 0; i < 20; i++) runtime.tick(proxy);
			} else {
				SpellContainer.consumeSpellBarHit(player, null, 99);
			}
			var status = SpellContainer.activeSpellStatus(player);
			check("second segment starts full without spill or carry", status.health() == 13 && status.maxHealth() == 13
					&& status.completedHealth() == 10 && status.durationTicks() == 180 && status.elapsedTicks() == 0);
			SpellContainer.consumeSpellBarHit(player, null, 2.5f);
			proxy.syncSpellState();
			SpellContainer.consumeSpellBarHit(player, null, 0.5f);
			check("sync preserves fractional damage", SpellContainer.activeSpellStatus(player).health() == 10);
			if (survival) {
				check("breaking a timed bar spends Bomb", SpellContainer.consumeSpellBarHit(player, null, 10) == GrazeCapability.HitType.BOMB);
				check("breaking a timed bar settles once", !SpellContainer.hasActiveSpellBar(player) && player.graze.getLife() == 10
						&& player.graze.getBomb() == 5 && player.graze.isSpellCardUnavailable(proxy.cardKey()));
			} else {
				SpellContainer.clearActiveSpellCards(player);
				check("external cleanup is free", !SpellContainer.hasActiveSpellBar(player) && player.graze.getLife() == 10
						&& player.graze.getBomb() == 10 && !player.graze.isSpellCardUnavailable(proxy.cardKey()));
			}
		}
	}

	private static final class TestConnection extends net.minecraft.server.network.ServerGamePacketListenerImpl {
		TestConnection() { super(null, null, null); }
		@Override public void send(net.minecraft.network.protocol.Packet<?> packet) {}
	}

	private static class TestBarProxy extends DanmakuProxyEntity {
		TestPlayer player;
		TestBarProxy() { super(null, null); }
		void attach(TestPlayer player) throws ReflectiveOperationException {
			this.player = player;
			var owner = DanmakuProxyEntity.class.getDeclaredField("ownerPlayer");
			owner.setAccessible(true);
			owner.set(this, player);
		}
		@Override public SpellCardType cardType() { return getSpellRuntime().getDefinition().itemForm.cardType(); }
		@Override public boolean isCertifiedCard() { return true; }
		@Override public Level level() { return player.level(); }
		@Override public float getHealth() { return 20; }
		@Override public double getAttributeValue(Attribute attribute) { return 20; }
		@Override public LivingEntity targetEntity() { return null; }
		@Override public int activeDanmakuCount() { return 0; }
		@Override public void eraseAllDanmaku(net.minecraft.world.entity.player.Player player) {}
		@Override public void remove(RemovalReason reason) { SpellContainer.onProxyRemoved(player, this); }
	}

	private static final class TestTimedProxy extends TestBarProxy {
		@Override public SpellCardType cardType() { return SpellCardType.TIMEOUT_SPELL; }
	}

	private static void testCertificationPoints() throws Exception {
		var player = player();
		var provider = new PointsPaymentProvider();
		var quote = provider.quote(player, 100, SpellCostContext.CERTIFICATION_START);
		YHStgApi.setPointsRaw(player, 9);
		check("nine points cannot cover ten", !provider.tryPay(player, quote).success() && YHStgApi.getPointsRaw(player) == 9);
		YHStgApi.setPointsRaw(player, 10);
		var payment = provider.tryPay(player, quote);
		check("ten progress points pay the entry", payment.success() && payment.receipt().amount() == 10
				&& YHStgApi.getPointsRaw(player) == 0);
		provider.refund(player, payment.receipt());
		check("point refund preserves the public display scale", YHStgApi.getPointsRaw(player) == 10 && YHStgApi.getPoints(player) == 0.1);
		var config = YHModConfig.COMMON.certificationStartPaymentProvider;
		var previous = config.get();
		try {
			config.set(provider.id().toString());
			set(player.graze, "certificationCombat", true);
			player.graze.setCertificationCombat(false);
			player.graze.clearCombatState(false);
			check("billing in points preserves the refund on exit and logout", YHStgApi.getPointsRaw(player) == 10);
		} finally {
			config.set(previous);
		}
		set(player.graze, "certificationCombat", true);
		player.graze.setCertificationCombat(false);
		check("default billing retains the normal progress reset", YHStgApi.getPointsRaw(player) == 0);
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

	private static void testPaintedCardBinding() {
		ItemStack card = card(SpellCardType.NORMAL, true);
		String key = GrazeHelper.spellCardKey(card);
		var original = card.copy();
		byte[] pixels = new byte[SpellCardArt.PIXEL_BYTES];
		Arrays.fill(pixels, (byte) 0xBE);
		check("invalid artwork cannot bind", !SpellCardArt.bind(card, new byte[12]) && ItemStack.matches(original, card));
		check("valid artwork binds to the original card", SpellCardArt.bind(card, pixels)
				&& key.equals(GrazeHelper.spellCardKey(card)));
		check("painted face survives item save and reload",
				Arrays.equals(pixels, SpellCardArt.pixels(ItemStack.of(card.save(new net.minecraft.nbt.CompoundTag())))));
		var firstFace = SpellCardArt.id(card);
		check("repainting changes the face reference only", SpellCardArt.bind(card, pixels)
				&& !firstFace.equals(SpellCardArt.id(card)) && key.equals(GrazeHelper.spellCardKey(card)));
		SpellCardArt.copy(card, original);
		check("a draft's face can follow the certification reward", ItemStack.matches(card, original));
		var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
		var token = UUID.randomUUID();
		try {
			new FinishCardPaintingToServer(token, pixels).write(buffer);
			check("a full canvas fits the serverbound payload with room for the channel discriminator",
					buffer.readableBytes() < 32_760);
			var packet = new FinishCardPaintingToServer(buffer);
			packet.write(buffer);
			check("the painted face packet round trips", token.equals(buffer.readUUID())
					&& Arrays.equals(pixels, buffer.readByteArray(SpellCardArt.PIXEL_BYTES)));
		} finally {
			buffer.release();
		}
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

	private static class TestNonSpellProxy extends DanmakuProxyEntity {
		int erases;
		protected TestNonSpellProxy() { super(null, null); }
		@Override public SpellCardType cardType() { return SpellCardType.NON_SPELL; }
		@Override public void eraseAllDanmaku(net.minecraft.world.entity.player.Player player) { erases++; }
	}

	private static final class TestTickingNonSpellProxy extends TestNonSpellProxy {
		ServerLevel testLevel;
		int castTicks;

		@Override public Level level() { return testLevel; }
		@Override public void baseTick() {}
		@Override public void moveTo(Vec3 position) {}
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
		Field position = Entity.class.getDeclaredField("position");
		position.setAccessible(true);
		position.set(player, Vec3.ZERO);
		player.setBoundingBox(new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3));
		return player;
	}

	private static final class TestPlayer extends ServerPlayer {
		Inventory inventory;
		Abilities abilities;
		ServerLevel testLevel;
		TestGraze graze;
		ConditionalData conditional;
		boolean operator;
		boolean spectator, dead, beaten;
		Entity alliedEntity;
		Entity visibleTarget;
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
		@Override public ItemStack getMainHandItem() { return getItemInHand(InteractionHand.MAIN_HAND); }
		@Override public ItemStack getOffhandItem() { return getItemInHand(InteractionHand.OFF_HAND); }
		@Override public void displayClientMessage(Component text, boolean actionBar) { lastMessage = text; }
		@Override public boolean hasPermissions(int level) { return operator; }
		@Override public boolean isAlive() { return !dead; }
		@Override public boolean isSpectator() { return spectator; }
		@Override public boolean isSleeping() { return false; }
		@Override public boolean isFallFlying() { return false; }
		@Override public boolean isInWaterOrBubble() { return false; }
		@Override public boolean isInLava() { return false; }
		@Override public boolean hasLineOfSight(Entity entity) { return entity == visibleTarget; }
		@Override public boolean isShiftKeyDown() { return false; }
		@Override public boolean hasEffect(MobEffect effect) { return beaten && effect == YHEffects.BEATEN.get(); }
		@Override public boolean addEffect(MobEffectInstance effect, Entity source) {
			if (effect.getEffect() != YHEffects.BEATEN.get()) return false;
			beaten = true;
			return true;
		}
		@Override public ItemCooldowns getCooldowns() { return cooldowns; }
		@Override public double getAttributeValue(Attribute attribute) { return 0; }
		@Override public Vec3 position() { return testPosition; }
		@Override public net.minecraft.core.BlockPos blockPosition() { return net.minecraft.core.BlockPos.containing(testPosition); }
		@Override public double distanceToSqr(Entity entity) { return position().distanceToSqr(entity.position()); }
		@Override public boolean isAlliedTo(Entity entity) {
			return entity == this || entity == alliedEntity
					|| entity instanceof TestPlayer other && team != null && team.isAlliedTo(other.team);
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
		int manualErases;
		@Override public int eraseActiveDanmaku(double radius, boolean sessionsOnly) {
			manualErases++;
			return super.eraseActiveDanmaku(radius, sessionsOnly);
		}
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
	public static void runWithoutModRegistration(Class<?> test) throws Exception {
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
			loader.loadClass(test.getName()).getMethod("main", String[].class)
					.invoke(null, (Object) new String[]{"loaded"});
		} finally {
			Thread.currentThread().setContextClassLoader(previous);
		}
	}
}
