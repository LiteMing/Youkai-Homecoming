package dev.xkmc.youkaishomecoming.events;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.xkmc.l2damagetracker.contents.curios.AttrTooltip;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightCameraClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatMouseMovementClient;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetHighlightClient;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetLockClient;
import dev.xkmc.youkaishomecoming.content.entity.youkai.CombatProgress;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.effect.BeatenEffect;
import dev.xkmc.youkaishomecoming.content.item.curio.hat.TouhouHatItem;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.item.danmaku.ISpellItem;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellPermissionService;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import dev.xkmc.youkaishomecoming.content.spell.client.CameraShakeManager;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.ModList;

@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = YoukaisHomecoming.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ClientEventHandlers {

	@SubscribeEvent
	public static void onControlNotice(net.minecraftforge.client.event.ClientChatReceivedEvent.System event) {
		if (!dev.xkmc.youkaishomecoming.init.data.YHModConfig.CLIENT.combatControlNoticesEnabled.get()
				&& ClassicControlClient.isControlModeNotice(event.getMessage())) event.setCanceled(true);
	}

	private static float oTilt, tilt;
	private static float combatFovBonus;
	private static boolean beatenPoseForced;

	@SubscribeEvent
	public static void onRenderTick(TickEvent.RenderTickEvent event) {
		if (event.phase == TickEvent.Phase.START) {
			CombatFlightGlideClient.frame();
		}
	}

	@SubscribeEvent
	public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
		if (CombatFlightCameraClient.handleMouseButton(event.getButton(), event.getAction())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
		if (CombatFlightCameraClient.handleMouseScroll(event.getScrollDelta())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onCameraAngles(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles event) {
		float rollTilt = CombatFlightGlideClient.getCameraRollTilt();
		if (Math.abs(rollTilt) > 0.01f) {
			event.setRoll(event.getRoll() + rollTilt);
		}
	}

	@SubscribeEvent
	public static void onFovModifier(net.minecraftforge.client.event.ComputeFovModifierEvent event) {
		if (!dev.xkmc.youkaishomecoming.init.data.YHModConfig.CLIENT.combatFlightSpeedFovEnabled.get()) {
			combatFovBonus = 0.0f;
			return;
		}
		float access = Minecraft.getInstance().options.fovEffectScale().get().floatValue();
		float target = 0.0f;
		if (event.getPlayer() instanceof net.minecraft.client.player.LocalPlayer lp
				&& CombatFlightClient.isActiveInCombat(lp)) {
			if (CombatFlightGlideClient.isBoosting()) {
				target = dev.xkmc.youkaishomecoming.init.data.YHModConfig.CLIENT.combatFlightBoostFovBonus.get().floatValue() * access;
			} else if (CombatFlightClient.isOmnidirectionalSprintActive(lp)) {
				float desiredFloor = 1.0f + 0.15f * access;
				target = Math.max(0.0f, desiredFloor - event.getNewFovModifier());
			}
		}
		combatFovBonus = Mth.lerp(0.22f, combatFovBonus, target);
		if (Math.abs(combatFovBonus) > 0.001f) {
			event.setNewFovModifier(event.getNewFovModifier() + combatFovBonus);
		}
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		oTilt = tilt;
		float lv = drunkLevel();
		tilt = Mth.lerp(0.03f, tilt, lv);
		if (event.phase == TickEvent.Phase.END) {
			ClassicControlClient.tick();
			CombatControlWheelOverlay.tick();
			CombatFlightClient.tick();
			SpellTargetLockClient.tick();
			CombatFlightClient.updateMouseFlightAim();
			CombatMouseMovementClient.tickEnd();
			SpellTargetHighlightClient.tick();
			if (Minecraft.getInstance().level == null) CameraShakeManager.clear();
			else CameraShakeManager.tick();
			syncBeatenPose();
			if (ModList.get().isLoaded("exposure")) {
				dev.xkmc.youkaishomecoming.compat.exposure.DanmakuPhotoOverlay.tick();
			}
		}
	}

	@SubscribeEvent
	public static void onRenderHand(net.minecraftforge.client.event.RenderHandEvent event) {
		if (CombatFlightCameraClient.isDetachedCameraActive()) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.screen != null) return;
		if ((event.isAttack() || event.isUseItem()) && CombatFlightCameraClient.isBuiltInCameraActive()) {
			CombatFlightCameraClient.notifyCombatAim(mc.player);
		}
		if (!event.isUseItem()) return;
		Player player = mc.player;
		if (!SpellTargetLockClient.isCombatActive(player, mc)) return;
		var stack = player.getItemInHand(event.getHand());
		if (GrazeHelper.isSpellStack(stack) || stack.getItem() instanceof ISpellItem) {
			SpellTargetLockClient.commitCastLock();
		}
	}

	@SubscribeEvent
	public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		SpellTargetHighlightClient.reset();
		SpellTargetLockClient.reset();
		CombatControlWheelOverlay.reset();
		CombatFlightClient.reset();
		CombatMouseMovementClient.reset();
		combatFovBonus = 0.0f;
		dev.xkmc.youkaishomecoming.content.capability.PvpDuelInviteClientState.clear();
		dev.xkmc.youkaishomecoming.compat.ysm.YsmProjectileRenderBridge.clear();
	}

	@SubscribeEvent
	public static void onClientLevelUnload(LevelEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			SpellTargetHighlightClient.clearTarget();
			SpellTargetLockClient.reset();
			CombatControlWheelOverlay.reset();
			CombatFlightClient.reset();
			CombatMouseMovementClient.reset();
			dev.xkmc.youkaishomecoming.content.capability.PvpDuelInviteClientState.clear();
			dev.xkmc.youkaishomecoming.compat.ysm.YsmProjectileRenderBridge.clear();
		}
	}

	private static void syncBeatenPose() {
		var player = Minecraft.getInstance().player;
		if (player == null) {
			beatenPoseForced = false;
			return;
		}
		if (BeatenEffect.shouldForcePlayerCrawl(player)) {
			player.setForcedPose(Pose.SWIMMING);
			beatenPoseForced = true;
		} else if (beatenPoseForced) {
			player.setForcedPose(null);
			beatenPoseForced = false;
		}
	}

	@SubscribeEvent
	public static void onInput(MovementInputUpdateEvent event) {
		if (event.getEntity() == Minecraft.getInstance().player) {
			CombatFlightCameraClient.handlePanInput(event.getInput());
		}
		ClassicControlClient.applyMovement(event);
		if (oTilt > 0.01) {
			float t = oTilt;
			float time = event.getEntity().tickCount;
			float movement = t * t * Mth.sin((float) (time / 60 * Math.PI * 2));
			float opt = Minecraft.getInstance().options.fovEffectScale().get().floatValue();
			float scale = Math.abs(event.getInput().forwardImpulse) + 0.3f;
			float val = event.getInput().leftImpulse + (1.5f - opt) * movement * scale * 2;
			event.getInput().leftImpulse = Mth.clamp(val, -1, 1);
		}
	}

	@SubscribeEvent
	public static void onTooltip(ItemTooltipEvent event) {
		if (event.getItemStack().getItem() instanceof ISpellItem
				&& Minecraft.getInstance().player != null) {
			var stack = event.getItemStack();
			int level = GrazeCapability.HOLDER.get(Minecraft.getInstance().player).getSpellPermissionLevel();
			if (level == 0) {
				event.getToolTip().add(YHLangData.SPELL_PERMISSION_FORBIDDEN.get());
			} else if (stack.getItem() instanceof DynamicSpellItem) {
				var definition = DynamicSpellItem.getSpellDefinition(stack);
				if (definition != null && SpellPermissionService.hasUnavailableCapabilities(definition, level)) {
					event.getToolTip().add(YHLangData.SPELL_PERMISSION_LIMITED.get());
				}
			}
		}
		if (GrazeHelper.isManualCombatMode() && GrazeHelper.isSpellStack(event.getItemStack())) {
			event.getToolTip().add(ClassicControlClient.combatToggleHint());
		}
		if (event.getItemStack().getItem() instanceof TouhouHatItem hat) {
			AttrTooltip.modifyTooltip(event.getToolTip(), hat.getAttributeModifiersForDisplay(), false);
		}
	}

	private static float drunkLevel() {
		var cam = Minecraft.getInstance().getCameraEntity();
		if (!(cam instanceof Player player)) return 0;
		var ins = player.getEffect(YHEffects.DRUNK.get());
		if (ins == null) return 0;
		return Mth.clamp(ins.getAmplifier() * 0.25f, 0, 1);
	}

	public static void drunkView(PoseStack pose, float pTick) {
		var cam = Minecraft.getInstance().getCameraEntity();
		if (!(cam instanceof Player player)) return;
		float t = Mth.lerp(pTick, oTilt, tilt);
		if (t < 0.01) return;
		float time = pTick + player.tickCount;
		float angle = t * t * 45 * Mth.sin((float) (time / 60 * Math.PI * 2));
		float opt = Minecraft.getInstance().options.fovEffectScale().get().floatValue();
		pose.mulPose(Axis.ZP.rotationDegrees(angle * opt));
	}

	public static void setProgress(int id, CombatProgress progress) {
		var level = Minecraft.getInstance().level;
		if (level == null) return;
		if (level.getEntity(id) instanceof YoukaiEntity e) {
			e.combatProgress.loadFrom(progress);
		}
	}

	public static void setSpellState(int entityId,
									 @org.jetbrains.annotations.Nullable ResourceLocation spellId,
									 @org.jetbrains.annotations.Nullable ResourceLocation phaseId,
									 int phaseTick,
									 boolean inDanmakuCombat,
									 int spellMaxHealth, int spellElapsedTicks, int spellDurationTicks) {
		setSpellState(entityId, spellId, phaseId, phaseTick, inDanmakuCombat,
				spellMaxHealth, spellElapsedTicks, spellDurationTicks, spellMaxHealth, 0, 1,
				spellMaxHealth > 0 ? new int[]{spellMaxHealth} : new int[0]);
	}

	public static void setSpellState(int entityId,
									 @org.jetbrains.annotations.Nullable ResourceLocation spellId,
									 @org.jetbrains.annotations.Nullable ResourceLocation phaseId,
									 int phaseTick,
									 boolean inDanmakuCombat,
									 int spellMaxHealth, int spellElapsedTicks, int spellDurationTicks,
									 int spellHealthTotal, int spellHealthCompleted, int spellHealthSegmentCount,
									 int[] spellHealthSegments) {
		var level = Minecraft.getInstance().level;
		if (level == null) return;
		if (level.getEntity(entityId) instanceof YoukaiEntity e) {
			e.clientSpellId = spellId;
			e.clientPhaseId = phaseId;
			e.clientPhaseTick = phaseTick;
			e.clientInDanmakuCombat = inDanmakuCombat;
			e.clientSpellMaxHealth = Math.max(0, spellMaxHealth);
			e.clientSpellElapsedTicks = Math.max(0, spellElapsedTicks);
			e.clientSpellDurationTicks = Math.max(0, spellDurationTicks);
			e.clientSpellHealthTotal = Math.max(0, spellHealthTotal);
			e.clientSpellHealthCompleted = Math.max(0, spellHealthCompleted);
			e.clientSpellHealthSegmentCount = Math.max(0, spellHealthSegmentCount);
			e.clientSpellHealthSegments = spellHealthSegments == null ? new int[0] : spellHealthSegments.clone();
			var player = Minecraft.getInstance().player;
			e.clientSpellStateReceivedTick = player == null ? 0 : player.tickCount;
		}
	}
}
