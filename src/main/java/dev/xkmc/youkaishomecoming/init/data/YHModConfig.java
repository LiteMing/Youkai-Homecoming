package dev.xkmc.youkaishomecoming.init.data;

import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellAnalysisLimits;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellTitleStyle.GradientDirection;
import net.minecraftforge.common.ForgeConfigSpec;
import dev.xkmc.youkaishomecoming.content.entity.goal.CompanionFlightMath.*;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import org.apache.commons.lang3.tuple.Pair;

public class YHModConfig {

	public static class Client {

		public final ForgeConfigSpec.BooleanValue shaderEmissionCompatibility;
		public final ForgeConfigSpec.BooleanValue spellTargetHighlightEnabled;
		public final ForgeConfigSpec.BooleanValue laserRenderAdditive;
		public final ForgeConfigSpec.BooleanValue laserRenderInverted;
		public final ForgeConfigSpec.DoubleValue laserTransparency;
		public final ForgeConfigSpec.BooleanValue adaptiveProjectileMesh;
		public final ForgeConfigSpec.IntValue giantSphereBaseSegments;
		public final ForgeConfigSpec.IntValue giantSphereBaseRings;
		public final ForgeConfigSpec.IntValue laserCylinderBaseSegments;
		public final ForgeConfigSpec.DoubleValue farDanmakuFading;
		public final ForgeConfigSpec.DoubleValue selfDanmakuFading;
		public final ForgeConfigSpec.DoubleValue fadingStart;
		public final ForgeConfigSpec.DoubleValue fadingEnd;
		public final ForgeConfigSpec.IntValue powerInfoXAnchor;
		public final ForgeConfigSpec.IntValue powerInfoXOffset;
		public final ForgeConfigSpec.IntValue powerInfoYAnchor;
		public final ForgeConfigSpec.IntValue powerInfoYOffset;
		public final ForgeConfigSpec.BooleanValue activeSpellHudEnabled;
		public final ForgeConfigSpec.IntValue activeSpellHudXAnchor;
		public final ForgeConfigSpec.IntValue activeSpellHudXOffset;
		public final ForgeConfigSpec.IntValue activeSpellHudYAnchor;
		public final ForgeConfigSpec.IntValue activeSpellHudYOffset;
		public final ForgeConfigSpec.DoubleValue activeSpellHudScale;
		public final ForgeConfigSpec.DoubleValue spellTitleScale;
		public final ForgeConfigSpec.DoubleValue spellTitleDockStart;
		public final ForgeConfigSpec.DoubleValue spellTitleBackgroundScale;
		public final ForgeConfigSpec.DoubleValue spellTitleBackgroundX;
		public final ForgeConfigSpec.DoubleValue spellTitleBackgroundY;
		public final ForgeConfigSpec.IntValue spellTitleGradientStart;
		public final ForgeConfigSpec.IntValue spellTitleGradientEnd;
		public final ForgeConfigSpec.EnumValue<GradientDirection> spellTitleGradientDirection;
		public final ForgeConfigSpec.BooleanValue combatStatusHudEnabled;
		public final ForgeConfigSpec.BooleanValue combatControlNoticesEnabled;
		public final ForgeConfigSpec.BooleanValue combatStatusControlMode, combatStatusAutoDodge, combatStatusRoute;
		public final ForgeConfigSpec.IntValue combatStatusHudXAnchor;
		public final ForgeConfigSpec.IntValue combatStatusHudXOffset;
		public final ForgeConfigSpec.IntValue combatStatusHudYAnchor;
		public final ForgeConfigSpec.IntValue combatStatusHudYOffset;
		public final ForgeConfigSpec.DoubleValue combatStatusHudScale;
		public final ForgeConfigSpec.BooleanValue spellCardTotemAnimation;
		public final ForgeConfigSpec.BooleanValue feedbackCameraShakeEnabled;
		public final ForgeConfigSpec.DoubleValue feedbackCameraShakeScale;
		public final ForgeConfigSpec.ConfigValue<String> classicControlForwardKey;
		public final ForgeConfigSpec.ConfigValue<String> classicControlBackwardKey;
		public final ForgeConfigSpec.ConfigValue<String> classicControlLeftKey;
		public final ForgeConfigSpec.ConfigValue<String> classicControlRightKey;
		public final ForgeConfigSpec.ConfigValue<String> classicControlAscendKey;
		public final ForgeConfigSpec.ConfigValue<String> classicControlDescendKey;
		public final ForgeConfigSpec.ConfigValue<String> classicControlFocusKey;
		public final ForgeConfigSpec.BooleanValue classicControlSpellKeysOnlyInClassic;
		public final ForgeConfigSpec.ConfigValue<String> classicControlNonSpellKey;
		public final ForgeConfigSpec.ConfigValue<String> classicControlNextSpellKey;
		public final ForgeConfigSpec.ConfigValue<String> danmakuCombatModifierKey;
		public final ForgeConfigSpec.ConfigValue<String> danmakuCombatToggleKey;
		public final ForgeConfigSpec.ConfigValue<String> autoDodgePilotControlKey;
		public final ForgeConfigSpec.DoubleValue classicControlLowSpeedMultiplier;
		public final ForgeConfigSpec.DoubleValue previewBlockTargetX;
		public final ForgeConfigSpec.DoubleValue previewBlockTargetY;
		public final ForgeConfigSpec.DoubleValue previewBlockTargetZ;
		public final ForgeConfigSpec.DoubleValue previewBlockTargetWidth;
		public final ForgeConfigSpec.DoubleValue previewBlockTargetHeight;
		public final ForgeConfigSpec.DoubleValue previewBlockTargetDepth;

		// Exposure compat: photo overlay display
		public final ForgeConfigSpec.DoubleValue photoOverlayAlpha;
		public final ForgeConfigSpec.DoubleValue photoOverlayScale;
		public final ForgeConfigSpec.IntValue photoOverlayCorner;
		public final ForgeConfigSpec.IntValue photoOverlayDuration;

		// Combat targeting reticle & mouse movement
		public final ForgeConfigSpec.BooleanValue combatReticleEnabled;
		public final ForgeConfigSpec.BooleanValue combatReplaceVanillaCrosshair;
		public final ForgeConfigSpec.DoubleValue combatLockBoxScale;
		public final ForgeConfigSpec.ConfigValue<String> combatMarkerColor;
		public final ForgeConfigSpec.ConfigValue<String> combatLockColor;
		public final ForgeConfigSpec.BooleanValue combatShowTargetDistance;
		public final ForgeConfigSpec.BooleanValue combatShowOffscreenIndicators;
		public final ForgeConfigSpec.IntValue combatMarkerEdgePadding;
		public final ForgeConfigSpec.BooleanValue combatClassicAutoHorizontalMouse;
		public final ForgeConfigSpec.BooleanValue combatMouseYieldOnMiddleButton;
		public final ForgeConfigSpec.DoubleValue combatMouseSensitivity;
		public final ForgeConfigSpec.DoubleValue combatMouseGroundSpeedMultiplier;
		public final ForgeConfigSpec.DoubleValue combatMouseGroundMovementScale;
		public final ForgeConfigSpec.DoubleValue combatMouseFlyingSpeedMultiplier;
		public final ForgeConfigSpec.DoubleValue combatMouseFlyingMovementScale;
		public final ForgeConfigSpec.EnumValue<dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.ControlStyle> combatMouseControlStyle;
		public final ForgeConfigSpec.BooleanValue combatMouseSphericalVertical;
		public final ForgeConfigSpec.BooleanValue combatMouseMaintainLockDistance;

		// Built-in 3D combat flight dynamic camera & decoupled facing
		public final ForgeConfigSpec.BooleanValue combatFlightDynamicCameraEnabled;
		public final ForgeConfigSpec.DoubleValue combatFlightCameraDistance;
		public final ForgeConfigSpec.DoubleValue combatFlightCameraVerticalOffset;
		public final ForgeConfigSpec.DoubleValue combatFlightCameraLateralStrength;
		public final ForgeConfigSpec.DoubleValue combatFlightCameraLateralMax;
		public final ForgeConfigSpec.DoubleValue combatFlightCameraVerticalStrength;
		public final ForgeConfigSpec.DoubleValue combatFlightCameraVerticalMax;
		public final ForgeConfigSpec.DoubleValue combatFlightCameraDepthStrength;
		public final ForgeConfigSpec.DoubleValue combatFlightCameraDepthMax;
		public final ForgeConfigSpec.BooleanValue combatFlightPitchMovementEnabled;
		public final ForgeConfigSpec.BooleanValue combatFlightDecoupleFacing;
		public final ForgeConfigSpec.DoubleValue combatFlightEntityTurnSpeed;
		public final ForgeConfigSpec.DoubleValue combatFlightRollCameraTilt;
		public final ForgeConfigSpec.BooleanValue combatFlightSpeedFovEnabled;
		public final ForgeConfigSpec.DoubleValue combatFlightBoostFovBonus;

		Client(ForgeConfigSpec.Builder builder) {
			spellTargetHighlightEnabled = builder.comment("Highlight the aimed living target while a usable spell/non-spell is carried in either hand, inventory or Curios, or spell output is active. Client-only; does not change targeting or PvP consent.")
					.translation("config.youkaishomecoming.client.spellTargetHighlightEnabled")
					.define("spellTargetHighlightEnabled", true);
			shaderEmissionCompatibility = builder.comment("Export spell-circle, native danmaku and laser emission to compatible shader packs. Disabling keeps normal rendering and skips supplemental emission passes.")
					.translation("config.youkaishomecoming.client.shaderEmissionCompatibility")
					.define("shaderEmissionCompatibility", true);
			laserRenderAdditive = builder.comment("Whether laser rendering uses additive blending (brighter)")
					.translation("config.youkaishomecoming.client.laserRenderAdditive")
					.define("laserRenderAdditive", true);
			laserRenderInverted = builder.comment("Whether to invert the laser rendering blend mode")
					.translation("config.youkaishomecoming.client.laserRenderInverted")
					.define("laserRenderInverted", true);
			laserTransparency = builder.comment("Transparency of laser rendering.")
					.translation("config.youkaishomecoming.client.laserTransparency")
					.defineInRange("laserTransparency", 0.5, 0, 1);
			adaptiveProjectileMesh = builder.comment("Adapt giant sphere and cylinder laser mesh detail to projectile visual size.")
					.translation("config.youkaishomecoming.client.adaptiveProjectileMesh")
					.define("adaptiveProjectileMesh", true);
			giantSphereBaseSegments = builder.comment("Base longitude segments for giant sphere danmaku when adaptive mesh is enabled.")
					.translation("config.youkaishomecoming.client.giantSphereBaseSegments")
					.defineInRange("giantSphereBaseSegments", 16, 8, 32);
			giantSphereBaseRings = builder.comment("Base latitude rings for giant sphere danmaku when adaptive mesh is enabled.")
					.translation("config.youkaishomecoming.client.giantSphereBaseRings")
					.defineInRange("giantSphereBaseRings", 8, 4, 16);
			laserCylinderBaseSegments = builder.comment("Base side count for cylindrical laser rendering when adaptive mesh is enabled.")
					.translation("config.youkaishomecoming.client.laserCylinderBaseSegments")
					.defineInRange("laserCylinderBaseSegments", 12, 4, 24);
			farDanmakuFading = builder.comment("Fade factor for distant danmaku.")
					.translation("config.youkaishomecoming.client.farDanmakuFading")
					.defineInRange("farDanmakuFading", 0.5d, 0, 1);
			selfDanmakuFading = builder.comment("Fade factor for self danmaku.")
					.translation("config.youkaishomecoming.client.selfDanmakuFading")
					.defineInRange("selfDanmakuFading", 0.5d, 0, 1);
			fadingStart = builder.comment("Distance where distant danmaku fading begins.")
					.translation("config.youkaishomecoming.client.fadingStart")
					.defineInRange("fadingStart", 8d, 0, 128);
			fadingEnd = builder.comment("Distance where distant danmaku fading completes.")
					.translation("config.youkaishomecoming.client.fadingEnd")
					.defineInRange("fadingEnd", 64d, 0, 128);
			powerInfoXAnchor = builder.comment("Horizontal anchor of the power info overlay.")
					.translation("config.youkaishomecoming.client.powerInfoXAnchor")
					.defineInRange("powerInfoXAnchor", 1, -1, 1);
			powerInfoXOffset = builder.comment("Horizontal offset of the power info overlay.")
					.translation("config.youkaishomecoming.client.powerInfoXOffset")
					.defineInRange("powerInfoXOffset", -8, -1000, 1000);
			powerInfoYAnchor = builder.comment("Vertical anchor of the power info overlay.")
					.translation("config.youkaishomecoming.client.powerInfoYAnchor")
					.defineInRange("powerInfoYAnchor", 0, -1, 1);
			powerInfoYOffset = builder.comment("Vertical offset of the power info overlay.")
					.translation("config.youkaishomecoming.client.powerInfoYOffset")
					.defineInRange("powerInfoYOffset", 0, -1000, 1000);

			builder.translation("config.youkaishomecoming.client.hud").push("hud");
			{
				builder.translation("config.youkaishomecoming.client.hud.active_spell").push("active_spell");
				{
					activeSpellHudEnabled = builder.comment("Show active spell card names on the HUD.")
							.translation("config.youkaishomecoming.client.hud.active_spell.enabled")
							.define("enabled", true);
					activeSpellHudXAnchor = builder.comment("Horizontal anchor: -1 left, 0 center, 1 right.")
							.translation("config.youkaishomecoming.client.hud.active_spell.xAnchor")
							.defineInRange("xAnchor", 1, -1, 1);
					activeSpellHudXOffset = builder.comment("Horizontal pixel offset from the anchor.")
							.translation("config.youkaishomecoming.client.hud.active_spell.xOffset")
							.defineInRange("xOffset", -8, -2000, 2000);
					activeSpellHudYAnchor = builder.comment("Vertical anchor: -1 top, 0 center, 1 bottom.")
							.translation("config.youkaishomecoming.client.hud.active_spell.yAnchor")
							.defineInRange("yAnchor", -1, -1, 1);
					activeSpellHudYOffset = builder.comment("Vertical pixel offset from the anchor.")
							.translation("config.youkaishomecoming.client.hud.active_spell.yOffset")
							.defineInRange("yOffset", 8, -2000, 2000);
					activeSpellHudScale = builder.comment("Font and panel scale.")
							.translation("config.youkaishomecoming.client.hud.active_spell.scale")
							.defineInRange("scale", 1.0, 0.5, 3.0);
				}
				builder.pop();

				builder.translation("config.youkaishomecoming.client.hud.spell_title").push("spell_title");
				{
					spellTitleScale = builder.comment("Spell title font scale during its introduction.")
							.translation("config.youkaishomecoming.client.hud.spell_title.scale")
							.defineInRange("scale", 1.6, 0.5, 3.0);
					spellTitleDockStart = builder.comment("Fraction of show_spell_title duration when movement into the active spell HUD begins.")
							.translation("config.youkaishomecoming.client.hud.spell_title.dockStart")
							.defineInRange("dockStart", 0.68, 0.2, 0.9);
					spellTitleBackgroundScale = builder.comment("Default background image scale; spell presentation fields can override it.")
							.translation("config.youkaishomecoming.client.hud.spell_title.backgroundScale")
							.defineInRange("backgroundScale", 1.0, 0.05, 8.0);
					spellTitleBackgroundX = builder.comment("Default background image horizontal offset in GUI pixels.")
							.translation("config.youkaishomecoming.client.hud.spell_title.backgroundX")
							.defineInRange("backgroundX", 0.0, -4096, 4096);
					spellTitleBackgroundY = builder.comment("Default background image vertical offset in GUI pixels.")
							.translation("config.youkaishomecoming.client.hud.spell_title.backgroundY")
							.defineInRange("backgroundY", 0.0, -4096, 4096);
					spellTitleGradientStart = builder.comment("Default start color of the title background gradient (ARGB).").translation("config.youkaishomecoming.client.hud.spell_title.gradientStart")
							.defineInRange("gradientStart", 0xC0224F96, Integer.MIN_VALUE, Integer.MAX_VALUE);
					spellTitleGradientEnd = builder.comment("Default end color of the title background gradient (ARGB).").translation("config.youkaishomecoming.client.hud.spell_title.gradientEnd")
							.defineInRange("gradientEnd", 0x00224F96, Integer.MIN_VALUE, Integer.MAX_VALUE);
					spellTitleGradientDirection = builder.comment("Direction from the start color to the end color; spell presentation fields can override it.")
							.translation("config.youkaishomecoming.client.hud.spell_title.gradientDirection")
							.defineEnum("gradientDirection", GradientDirection.LEFT_TO_RIGHT);
				}
				builder.pop();

				builder.translation("config.youkaishomecoming.client.hud.combat_status").push("combat_status");
				{
					combatStatusHudEnabled = builder.comment("Show Auto Dodge and control mode status on the HUD.")
							.translation("config.youkaishomecoming.client.hud.combat_status.enabled")
							.define("enabled", true);
					combatControlNoticesEnabled = builder.comment("Show routine STG and classic/modern mode notices. Does not hide errors or duel invitations.")
							.translation("config.youkaishomecoming.client.hud.combat_status.controlNotices")
							.define("controlNotices", false);
					combatStatusControlMode = builder.translation("config.youkaishomecoming.client.hud.combat_status.controlMode").define("controlMode", true);
					combatStatusAutoDodge = builder.translation("config.youkaishomecoming.client.hud.combat_status.autoDodge").define("autoDodge", true);
					combatStatusRoute = builder.translation("config.youkaishomecoming.client.hud.combat_status.route").define("route", true);
					combatStatusHudXAnchor = builder.comment("Horizontal anchor: -1 left, 0 center, 1 right.")
							.translation("config.youkaishomecoming.client.hud.combat_status.xAnchor")
							.defineInRange("xAnchor", -1, -1, 1);
					combatStatusHudXOffset = builder.comment("Horizontal pixel offset from the anchor.")
							.translation("config.youkaishomecoming.client.hud.combat_status.xOffset")
							.defineInRange("xOffset", 8, -2000, 2000);
					combatStatusHudYAnchor = builder.comment("Vertical anchor: -1 top, 0 center, 1 bottom.")
							.translation("config.youkaishomecoming.client.hud.combat_status.yAnchor")
							.defineInRange("yAnchor", 1, -1, 1);
					combatStatusHudYOffset = builder.comment("Vertical pixel offset from the anchor.")
							.translation("config.youkaishomecoming.client.hud.combat_status.yOffset")
							.defineInRange("yOffset", -37, -2000, 2000);
					combatStatusHudScale = builder.comment("Font and panel scale.")
							.translation("config.youkaishomecoming.client.hud.combat_status.scale")
							.defineInRange("scale", 1.0, 0.5, 3.0);
				}
				builder.pop();
			}
			builder.pop();

			spellCardTotemAnimation = builder.comment("Play totem of undying activation animation when casting a spell card.")
					.translation("config.youkaishomecoming.client.spellCardTotemAnimation")
					.define("spellCardTotemAnimation", true);
			feedbackCameraShakeEnabled = builder.comment("Enable client-side camera shake for spell feedback and defeat visuals.")
					.translation("config.youkaishomecoming.client.feedbackCameraShakeEnabled")
					.define("feedbackCameraShakeEnabled", true);
			feedbackCameraShakeScale = builder.comment("Client multiplier for all camera shake (0 disables it).")
					.translation("config.youkaishomecoming.client.feedbackCameraShakeScale")
					.defineInRange("feedbackCameraShakeScale", 1.0, 0.0, 1.0);
			builder.translation("config.youkaishomecoming.client.keys").push("keys");
			{
				danmakuCombatModifierKey = builder.comment("Serialized Minecraft keyboard key held with the combat toggle key to enter or leave manual danmaku combat.")
						.translation("config.youkaishomecoming.client.danmakuCombatModifierKey")
						.define("danmakuCombatModifierKey", "key.keyboard.left.shift");
				danmakuCombatToggleKey = builder.comment("Serialized Minecraft keyboard key pressed with the combat modifier key. Entering requires a cast-ready spell card in the hands, inventory, or Curios.")
						.translation("config.youkaishomecoming.client.danmakuCombatToggleKey")
						.define("danmakuCombatToggleKey", "key.keyboard.f");
				autoDodgePilotControlKey = builder.comment("Serialized Minecraft keyboard key used for assisted Auto Dodge pilot control.")
						.translation("config.youkaishomecoming.client.autoDodgePilotControlKey")
						.define("autoDodgePilotControlKey", "key.keyboard.left.control");
				classicControlForwardKey = builder.comment("Serialized Minecraft keyboard key used to move forward in classic controls.")
						.translation("config.youkaishomecoming.client.classicControlForwardKey")
						.define("classicControlForwardKey", "key.keyboard.up");
				classicControlBackwardKey = builder.comment("Serialized Minecraft keyboard key used to move backward in classic controls.")
						.translation("config.youkaishomecoming.client.classicControlBackwardKey")
						.define("classicControlBackwardKey", "key.keyboard.down");
				classicControlLeftKey = builder.comment("Serialized Minecraft keyboard key used to move left in classic controls.")
						.translation("config.youkaishomecoming.client.classicControlLeftKey")
						.define("classicControlLeftKey", "key.keyboard.left");
				classicControlRightKey = builder.comment("Serialized Minecraft keyboard key used to move right in classic controls.")
						.translation("config.youkaishomecoming.client.classicControlRightKey")
						.define("classicControlRightKey", "key.keyboard.right");
				classicControlAscendKey = builder.comment("Serialized Minecraft keyboard key used to jump or ascend in classic controls.")
						.translation("config.youkaishomecoming.client.classicControlAscendKey")
						.define("classicControlAscendKey", "key.keyboard.right.shift");
				classicControlDescendKey = builder.comment("Serialized Minecraft keyboard key used to sneak or descend in classic controls.")
						.translation("config.youkaishomecoming.client.classicControlDescendKey")
						.define("classicControlDescendKey", "key.keyboard.right.control");
				classicControlFocusKey = builder.comment("Serialized Minecraft keyboard key used for focus and low-speed movement.")
						.translation("config.youkaishomecoming.client.classicControlFocusKey")
						.define("classicControlFocusKey", "key.keyboard.left.shift");
				classicControlSpellKeysOnlyInClassic = builder.comment("Restrict the configured non-spell and next-spell keys (default Z/X) to classic controls. When false, they also work outside classic controls and danmaku combat.")
						.translation("config.youkaishomecoming.client.classicControlSpellKeysOnlyInClassic")
						.define("classicControlSpellKeysOnlyInClassic", false);
				classicControlNonSpellKey = builder.comment("Serialized Minecraft keyboard key used to hold-fire a non-spell. Subject to classicControlSpellKeysOnlyInClassic.")
						.translation("config.youkaishomecoming.client.classicControlNonSpellKey")
						.define("classicControlNonSpellKey", "key.keyboard.z");
				classicControlNextSpellKey = builder.comment("Serialized Minecraft keyboard key used to cast the next spell. Subject to classicControlSpellKeysOnlyInClassic.")
						.translation("config.youkaishomecoming.client.classicControlNextSpellKey")
						.define("classicControlNextSpellKey", "key.keyboard.x");
			}
			builder.pop();
			classicControlLowSpeedMultiplier = builder.comment("Fraction of vanilla sprint speed while holding the focus key in classic controls.")
					.translation("config.youkaishomecoming.client.classicControlLowSpeedMultiplier")
					.defineInRange("classicControlLowSpeedMultiplier", 0.5, 0.0, 1.0);

			builder.translation("config.youkaishomecoming.client.preview").push("preview");
			{
				previewBlockTargetX = builder.comment("Default preview block target bottom-center X position")
						.translation("config.youkaishomecoming.client.preview.blockTargetX")
						.defineInRange("blockTargetX", 0.0, -128.0, 128.0);
				previewBlockTargetY = builder.comment("Default preview block target bottom-center Y position")
						.translation("config.youkaishomecoming.client.preview.blockTargetY")
						.defineInRange("blockTargetY", -25.0, -128.0, 128.0);
				previewBlockTargetZ = builder.comment("Default preview block target bottom-center Z position")
						.translation("config.youkaishomecoming.client.preview.blockTargetZ")
						.defineInRange("blockTargetZ", -16.0, -128.0, 128.0);
				previewBlockTargetWidth = builder.comment("Default preview block target width")
						.translation("config.youkaishomecoming.client.preview.blockTargetWidth")
						.defineInRange("blockTargetWidth", 50.0, 0.05, 128.0);
				previewBlockTargetHeight = builder.comment("Default preview block target height")
						.translation("config.youkaishomecoming.client.preview.blockTargetHeight")
						.defineInRange("blockTargetHeight", 50.0, 0.05, 128.0);
				previewBlockTargetDepth = builder.comment("Default preview block target depth")
						.translation("config.youkaishomecoming.client.preview.blockTargetDepth")
						.defineInRange("blockTargetDepth", 64.0, 0.05, 128.0);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.client.exposure_compat").push("exposure_compat");
			{
				photoOverlayAlpha = builder.comment("Opacity of the photo thumbnail overlay (0=invisible, 1=opaque)")
						.translation("config.youkaishomecoming.client.exposure_compat.photoOverlayAlpha")
						.defineInRange("photoOverlayAlpha", 0.85, 0, 1);
				photoOverlayScale = builder.comment("Scale of the photo thumbnail overlay")
						.translation("config.youkaishomecoming.client.exposure_compat.photoOverlayScale")
						.defineInRange("photoOverlayScale", 0.25, 0.1, 1.0);
				photoOverlayCorner = builder.comment("Corner for photo overlay: 0=top-left, 1=top-right, 2=bottom-left, 3=bottom-right")
						.translation("config.youkaishomecoming.client.exposure_compat.photoOverlayCorner")
						.defineInRange("photoOverlayCorner", 0, 0, 3);
				photoOverlayDuration = builder.comment("Duration (ticks) to display the photo overlay")
						.translation("config.youkaishomecoming.client.exposure_compat.photoOverlayDuration")
						.defineInRange("photoOverlayDuration", 80, 20, 600);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.client.combat_targeting").push("combat_targeting");
			{
				combatReticleEnabled = builder.comment("Show minimalist diamond target markers and tactical lock-on reticle during danmaku combat.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatReticleEnabled")
						.define("combatReticleEnabled", true);
				combatReplaceVanillaCrosshair = builder.comment("Hide the vanilla crosshair during danmaku combat while the custom combat reticle is active.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatReplaceVanillaCrosshair")
						.define("combatReplaceVanillaCrosshair", true);
				combatLockBoxScale = builder.comment("Half-size of the tactical missile lock box relative to the shorter screen dimension.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatLockBoxScale")
						.defineInRange("combatLockBoxScale", 0.24, 0.10, 0.45);
				combatMarkerColor = builder.comment("Candidate diamond marker color in #AARRGGBB format.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMarkerColor")
						.define("combatMarkerColor", "#B8DCE8F5");
				combatLockColor = builder.comment("Locked target solid diamond accent color in #AARRGGBB format.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatLockColor")
						.define("combatLockColor", "#F2F4CA64");
				combatShowTargetDistance = builder.comment("Display a compact distance readout next to the locked combat target.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatShowTargetDistance")
						.define("combatShowTargetDistance", true);
				combatShowOffscreenIndicators = builder.comment("Show minimalist screen-edge chevrons for offscreen combat targets.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatShowOffscreenIndicators")
						.define("combatShowOffscreenIndicators", true);
				combatMarkerEdgePadding = builder.comment("Inset padding in GUI pixels for offscreen target edge chevrons.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMarkerEdgePadding")
						.defineInRange("combatMarkerEdgePadding", 24, 8, 128);
				combatClassicAutoHorizontalMouse = builder.comment("Automatically enable horizontal-plane mouse movement when entering classic controls (combines with keyboard arrows/WASD).")
						.translation("config.youkaishomecoming.client.combat_targeting.combatClassicAutoHorizontalMouse")
						.define("combatClassicAutoHorizontalMouse", true);
				combatMouseYieldOnMiddleButton = builder.comment("Pause mouse displacement while holding Middle Mouse so external camera mods (such as CMDCam) can adjust the camera.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMouseYieldOnMiddleButton")
						.define("combatMouseYieldOnMiddleButton", true);
				combatMouseSensitivity = builder.comment("Mouse displacement sensitivity during combat mouse movement.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMouseSensitivity")
						.defineInRange("combatMouseSensitivity", 0.18, 0.01, 1.0);
				combatMouseGroundSpeedMultiplier = builder.comment("Maximum per-tick ground mouse movement speed multiplier relative to base flying speed.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMouseGroundSpeedMultiplier")
						.defineInRange("combatMouseGroundSpeedMultiplier", 2.0, 0.1, 10.0);
				combatMouseGroundMovementScale = builder.comment("Scale factor for ground mouse displacement.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMouseGroundMovementScale")
						.defineInRange("combatMouseGroundMovementScale", 2.2, 0.1, 10.0);
				combatMouseFlyingSpeedMultiplier = builder.comment("Maximum per-tick flying/floating mouse movement speed multiplier.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMouseFlyingSpeedMultiplier")
						.defineInRange("combatMouseFlyingSpeedMultiplier", 4.0, 0.1, 20.0);
				combatMouseFlyingMovementScale = builder.comment("Scale factor for flying/floating mouse displacement.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMouseFlyingMovementScale")
						.defineInRange("combatMouseFlyingMovementScale", 1.0, 0.1, 10.0);
				combatMouseControlStyle = builder.comment("Flying/floating mouse movement feel: NATIVE = zero-inertia displacement, SMOOTH_LEGACY = velocity accumulation.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMouseControlStyle")
						.defineEnum("combatMouseControlStyle", dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode.ControlStyle.NATIVE);
				combatMouseSphericalVertical = builder.comment("In vertical mouse mode with a locked target, move along a sphere around the target instead of flat screen axes.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMouseSphericalVertical")
						.define("combatMouseSphericalVertical", false);
				combatMouseMaintainLockDistance = builder.comment("In vertical mouse mode without WASD/arrow input, gently maintain straight-line distance to the locked target.")
						.translation("config.youkaishomecoming.client.combat_targeting.combatMouseMaintainLockDistance")
						.define("combatMouseMaintainLockDistance", true);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.client.combat_flight_camera").push("combat_flight_camera");
			{
				combatFlightDynamicCameraEnabled = builder.comment("Automatically enter YH's built-in dynamic third-person combat flight camera while flying in danmaku combat.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.enabled")
						.define("enabled", true);
				combatFlightCameraDistance = builder.comment("Base rear distance in blocks for the built-in dynamic combat flight camera.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.distance")
						.defineInRange("distance", 4.0, 2.0, 10.0);
				combatFlightCameraVerticalOffset = builder.comment("Camera-local upward focus offset in blocks so the player rests in the lower-center of the screen when stationary.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.verticalOffset")
						.defineInRange("verticalOffset", 0.65, -1.0, 3.0);
				combatFlightCameraLateralStrength = builder.comment("Velocity-proportional lateral camera lag multiplier during rapid side-to-side maneuvers.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.lateralStrength")
						.defineInRange("lateralStrength", 1.35, 0.0, 4.0);
				combatFlightCameraLateralMax = builder.comment("Maximum lateral dynamic camera lag offset in blocks.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.lateralMax")
						.defineInRange("lateralMax", 1.15, 0.0, 3.0);
				combatFlightCameraVerticalStrength = builder.comment("Velocity-proportional vertical camera lag multiplier during climbs and dives.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.verticalStrength")
						.defineInRange("verticalStrength", 0.75, 0.0, 3.0);
				combatFlightCameraVerticalMax = builder.comment("Maximum vertical dynamic camera lag offset in blocks.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.verticalMax")
						.defineInRange("verticalMax", 0.65, 0.0, 2.0);
				combatFlightCameraDepthStrength = builder.comment("Velocity-proportional forward/backward camera distance lag multiplier.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.depthStrength")
						.defineInRange("depthStrength", 1.20, 0.0, 4.0);
				combatFlightCameraDepthMax = builder.comment("Maximum dynamic rear camera distance extension in blocks.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.depthMax")
						.defineInRange("depthMax", 1.10, 0.0, 3.0);
				combatFlightPitchMovementEnabled = builder.comment("Allow W/S combat flight movement to follow camera pitch (changing Y altitude) in addition to Space/Shift.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.pitchMovementEnabled")
						.define("pitchMovementEnabled", true);
				combatFlightDecoupleFacing = builder.comment("Decouple player entity facing from the built-in combat flight camera during free flight; attacks and casts snap toward the camera aim.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.decoupleFacing")
						.define("decoupleFacing", true);
				combatFlightEntityTurnSpeed = builder.comment("Entity turning speed in degrees per second during decoupled free-flight maneuvering.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.entityTurnSpeed")
						.defineInRange("entityTurnSpeed", 720.0, 90.0, 2160.0);
				combatFlightRollCameraTilt = builder.comment("Maximum camera roll banking angle in degrees during combat barrel-roll maneuvers (0 disables tilt).")
						.translation("config.youkaishomecoming.client.combat_flight_camera.rollCameraTilt")
						.defineInRange("rollCameraTilt", 14.0, 0.0, 45.0);
				combatFlightSpeedFovEnabled = builder.comment("Enable omnidirectional sprint FOV feedback when flying at high speed in any direction and during boost.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.speedFovEnabled")
						.define("speedFovEnabled", true);
				combatFlightBoostFovBonus = builder.comment("Additional FOV multiplier bonus during Route 2 powered glide boost.")
						.translation("config.youkaishomecoming.client.combat_flight_camera.boostFovBonus")
						.defineInRange("boostFovBonus", 0.14, 0.0, 0.5);
			}
			builder.pop();
		}

	}

	public static class Common {
		public final ForgeConfigSpec.DoubleValue flightCruiseSpeed, flightMaxSpeed, flightMaxAcceleration;
		public final ForgeConfigSpec.IntValue playerFlightControlTimeoutTicks;
		public final ForgeConfigSpec.DoubleValue flightLookAhead, flightArrivalRadius, flightTargetDistance, flightDistanceSpeedFactor;
		public final ForgeConfigSpec.DoubleValue flightCombatHeight, flightCombatTurnAngle, flightCombatReplanDistance;
		public final ForgeConfigSpec.IntValue flightCombatReplanTicks;
		public final ForgeConfigSpec.DoubleValue flightCombatMaxSpeed;
		public final ForgeConfigSpec.DoubleValue flightCombatMaxAcceleration, flightCombatTargetDistance, flightCombatDistanceSpeedFactor;
		public final ForgeConfigSpec.DoubleValue flightCombatClearance;
		public final ForgeConfigSpec.DoubleValue flightAvoidanceClearance, flightAvoidanceMaxOffset, flightAvoidanceWallRun, flightAvoidanceVerticalCost;
		public final ForgeConfigSpec.IntValue flightAvoidanceCandidates, flightAvoidanceQueriesPerTick, flightAvoidanceWorldBudget, flightAvoidanceQueryLimit;
		public final ForgeConfigSpec.BooleanValue flightDefaultLegacyCombatAi;
		public final ForgeConfigSpec.IntValue flightCombatSearchMaxNodes;
		public final ForgeConfigSpec.IntValue actorChunkRadius, actorChunkMaxHeld, actorChunkHandoffReserve, actorChunkNewPerTick, actorChunkCombatGraceTicks;
		public final ForgeConfigSpec.DoubleValue actorChunkAheadBlocks, actorChunkCombatRangeFactor;
		public final ForgeConfigSpec.IntValue flightCombatPredictionTicks, flightCombatSearchNodes, flightCombatPathHorizon, flightCombatObstacleRetryTicks;
        public final ForgeConfigSpec.EnumValue<TargetMode> companionTargetMode;
        public final ForgeConfigSpec.DoubleValue companionOffsetX, companionOffsetY, companionOffsetZ, companionMaxSpeed;
        public final ForgeConfigSpec.IntValue companionUpdateIntervalTicks;
        public final ForgeConfigSpec.EnumValue<MovementMode> companionMovementMode;
		public final ForgeConfigSpec.EnumValue<FacingMode> companionFacingMode;
		public final ForgeConfigSpec.BooleanValue companionAutomaticSlots;
		public final ForgeConfigSpec.DoubleValue companionSlotSpacing;
		public final ForgeConfigSpec.IntValue companionPlannerSearchNodes, companionPlannerHorizon, companionPlannerReplanTicks;
		public final ForgeConfigSpec.BooleanValue spellMarketEnabled;
		public final ForgeConfigSpec.BooleanValue spellAiGenerationEnabled;
		public final ForgeConfigSpec.ConfigValue<String> spellAiHeaderPrompt;
		public final ForgeConfigSpec.IntValue spellAiMaxOutputTokens;
		public final ForgeConfigSpec.IntValue spellAiMaxRevisions;
		public final ForgeConfigSpec.ConfigValue<String> spellMarketUrl;
		public final ForgeConfigSpec.BooleanValue spellMarketAutoSyncEnabled;
		public final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> spellMarketAutoSyncTags;
		public final ForgeConfigSpec.IntValue spellMarketPollMinutes;
		public final ForgeConfigSpec.IntValue spellMarketMaxSpellsPerTag;
		public final ForgeConfigSpec.DoubleValue feedbackMaxCameraIntensity;
		public final ForgeConfigSpec.IntValue feedbackMaxCameraDurationTicks;
		public final ForgeConfigSpec.DoubleValue feedbackMaxSoundVolume;
		public final ForgeConfigSpec.DoubleValue feedbackMaxRadius;
		public final ForgeConfigSpec.IntValue feedbackMaxCuesPerContext;
		public final ForgeConfigSpec.IntValue feedbackMaxCuesPerObserverTick;

		// Certification analysis hard limits (SpellAnalyzer CERTIFICATION profile, Phase 0)
		public final ForgeConfigSpec.DoubleValue certificationBudgetMultiplier;
		public final ForgeConfigSpec.IntValue spellDraftFreeNodeCount;
		public final ForgeConfigSpec.DoubleValue spellDraftBudgetMultiplier;
		public final ForgeConfigSpec.LongValue spellDraftExcessNodeCostUnits;
		public final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> spellCapabilityPolicies;
		public final ForgeConfigSpec.BooleanValue spellPermissionCardProgression;
		public final ForgeConfigSpec.IntValue lastSpellCooldownTicks;
		public final ForgeConfigSpec.DoubleValue timeoutSpellBombCostMultiplier;
		public final ForgeConfigSpec.DoubleValue timeoutSpellXpCostMultiplier;

		// Certification gameplay (Phase 2)
		public final ForgeConfigSpec.BooleanValue certificationEnabled;
		public final ForgeConfigSpec.IntValue certificationCountdownTicks;
		public final ForgeConfigSpec.DoubleValue certificationMaxDisplacementPerTick;
		public final ForgeConfigSpec.BooleanValue certificationEnemyRandomMovementEnabled;
		public final ForgeConfigSpec.IntValue certificationEnemyWaypointMinTicks;
		public final ForgeConfigSpec.IntValue certificationEnemyWaypointMaxTicks;
		public final ForgeConfigSpec.DoubleValue certificationEnemyMaxSpeed;
		public final ForgeConfigSpec.DoubleValue certificationEnemyAcceleration;
		public final ForgeConfigSpec.DoubleValue certificationEnemyBoundaryMargin;
		public final ForgeConfigSpec.DoubleValue certificationEnemyMinimumTravelDistance;
		public final ForgeConfigSpec.IntValue certificationMaxConcurrentTrials;
		public final ForgeConfigSpec.LongValue certificationStartCostUnits;
		public final ForgeConfigSpec.DoubleValue certificationRefundOnFailure;
		public final ForgeConfigSpec.ConfigValue<String> certificationStartPaymentProvider;
		public final ForgeConfigSpec.BooleanValue certificationIssueFeeEnabled;
		public final ForgeConfigSpec.BooleanValue certificationPublicRendering;
		public final ForgeConfigSpec.IntValue certificationRewardOwnerLockTicks;
		public final ForgeConfigSpec.BooleanValue certificationRewardNeverDespawn;
		public final ForgeConfigSpec.DoubleValue certificationFixedArenaHalfSize;

		public final ForgeConfigSpec.IntValue youkaifyingTime;
		public final ForgeConfigSpec.DoubleValue youkaifyingChance;
		public final ForgeConfigSpec.IntValue youkaifyingConfusionTime;
		public final ForgeConfigSpec.IntValue youkaifyingThreshold;
		public final ForgeConfigSpec.IntValue youkaifiedDuration;
		public final ForgeConfigSpec.IntValue youkaifiedProlongation;

		public final ForgeConfigSpec.DoubleValue breathingHealingFactor;
		public final ForgeConfigSpec.IntValue teaHealingPeriod;
		public final ForgeConfigSpec.IntValue udumbaraDuration;
		public final ForgeConfigSpec.IntValue udumbaraHealingPeriod;
		public final ForgeConfigSpec.IntValue udumbaraFullMoonReduction;
		public final ForgeConfigSpec.IntValue higiHealingPeriod;
		public final ForgeConfigSpec.DoubleValue fairyHealingFactor;

		public final ForgeConfigSpec.IntValue frogEatCountForHat;
		public final ForgeConfigSpec.IntValue frogEatRaiderVillagerSightRange;
		public final ForgeConfigSpec.IntValue frogEatRaiderVillagerNoSightRange;
		public final ForgeConfigSpec.BooleanValue koishiAttackEnable;
		public final ForgeConfigSpec.IntValue koishiAttackCoolDown;
		public final ForgeConfigSpec.DoubleValue koishiAttackChance;
		public final ForgeConfigSpec.IntValue koishiAttackDamage;
		public final ForgeConfigSpec.IntValue koishiAttackBlockCount;

		public final ForgeConfigSpec.DoubleValue danmakuMinPHPDamage;
		public final ForgeConfigSpec.DoubleValue danmakuPlayerPHPDamage;
		public final ForgeConfigSpec.DoubleValue danmakuHealOnHitTarget;
		public final ForgeConfigSpec.BooleanValue bossDanmakuDefeatOutsideCombat;
		public final ForgeConfigSpec.IntValue playerDanmakuCooldown;
		public final ForgeConfigSpec.IntValue playerLaserCooldown;
		public final ForgeConfigSpec.IntValue playerSpellCooldown;
		public final ForgeConfigSpec.IntValue playerLaserDuration;
		public final ForgeConfigSpec.IntValue spellBombCost;
		public final ForgeConfigSpec.IntValue spellXpCost;
		public final ForgeConfigSpec.BooleanValue lifePaymentEnabled;
		public final ForgeConfigSpec.BooleanValue invulFrameForDanmaku;
		public final ForgeConfigSpec.EnumValue<dev.xkmc.youkaishomecoming.content.entity.boss.BossDanmakuBucket.Mode> bossDanmakuSettlementMode;
		public final ForgeConfigSpec.IntValue bossDanmakuBucketMinIntervalTicks;
		public final ForgeConfigSpec.DoubleValue bossDanmakuBucketBurstSeconds;
		public final ForgeConfigSpec.DoubleValue bossDanmakuBucketOverflowRatio;
		public final ForgeConfigSpec.DoubleValue bossDanmakuBucketPowerScale;
		public final ForgeConfigSpec.IntValue danmakuBuffCostTicks;

		public final ForgeConfigSpec.BooleanValue rumiaNaturalSpawn;
		public final ForgeConfigSpec.BooleanValue exRumiaConversion;
		public final ForgeConfigSpec.BooleanValue rumiaDamageCap;
		public final ForgeConfigSpec.BooleanValue rumiaNoTargetHealing;
		public final ForgeConfigSpec.BooleanValue rumiaHairbandDrop;

		public final ForgeConfigSpec.BooleanValue reimuSummonFlesh;
		public final ForgeConfigSpec.BooleanValue reimuSummonKill;
		public final ForgeConfigSpec.BooleanValue reimuSummonMoney;
		public final ForgeConfigSpec.IntValue reimuSummonCost;
		public final ForgeConfigSpec.BooleanValue reimuHairbandFlightEnable;
		public final ForgeConfigSpec.BooleanValue reimuExtraDamageCoolDown;
		public final ForgeConfigSpec.BooleanValue reimuDamageReduction;
		public final ForgeConfigSpec.BooleanValue canReimuTeleportToOtherDimension;

		public final ForgeConfigSpec.BooleanValue cirnoSpawn;
		public final ForgeConfigSpec.DoubleValue cirnoFairyDrop;
		public final ForgeConfigSpec.BooleanValue fairyAttackYoukaified;
		public final ForgeConfigSpec.DoubleValue fairySummonReinforcement;

		public final ForgeConfigSpec.BooleanValue useLegacySpellCards;
		public final ForgeConfigSpec.DoubleValue marisaMirrorOrbitRadius, marisaMirrorOrbitSpeed, marisaMirrorAimSpeed;

		public final ForgeConfigSpec.BooleanValue smallFairyReplacement;
		public final ForgeConfigSpec.BooleanValue smallFairyCanBeBeaten;
		public final ForgeConfigSpec.DoubleValue smallFairySummonReinforcement;
		public final ForgeConfigSpec.DoubleValue smallFairySummonStrongFairy;
		public final ForgeConfigSpec.IntValue smallFairyStrength;

		// 0.28: bounded, server-authored model presentation requests.
		public final ForgeConfigSpec.IntValue modelClipMaxTicks;
		public final ForgeConfigSpec.DoubleValue modelPresentationWalkSpeed;
		public final ForgeConfigSpec.IntValue spellCardPresentationTicks;

		public final ForgeConfigSpec.IntValue danmakuMaxResource;
		public final ForgeConfigSpec.IntValue danmakuMaxPower;
		public final ForgeConfigSpec.DoubleValue danmakuPowerBonus;
		public final ForgeConfigSpec.DoubleValue grazeEffectiveness;
		public final ForgeConfigSpec.IntValue missInvulTime;
		public final ForgeConfigSpec.IntValue spellHealthInvulTime;
		public final ForgeConfigSpec.IntValue spellDeclarationInvulnerabilityTicks;
		public final ForgeConfigSpec.IntValue danmakuProtectionDefaultTicks;
		public final ForgeConfigSpec.IntValue floatingMaxAmplifier;
		public final ForgeConfigSpec.DoubleValue floatingBaseHeight;
		public final ForgeConfigSpec.DoubleValue floatingVerticalDamping;
		public final ForgeConfigSpec.DoubleValue floatingAirControl;
		public final ForgeConfigSpec.DoubleValue floatingJumpDrag;

		public final ForgeConfigSpec.DoubleValue maxPowerLossOnMiss;
		public final ForgeConfigSpec.IntValue initialResource;
		public final ForgeConfigSpec.IntValue initialPower;
		public final ForgeConfigSpec.IntValue beatenDurationTicks;
		public final ForgeConfigSpec.BooleanValue manualDanmakuCombat;
		public final ForgeConfigSpec.DoubleValue combatFlightSpeedMultiplier;
		public final ForgeConfigSpec.BooleanValue combatFlightPoweredGlideEnabled;
		public final ForgeConfigSpec.DoubleValue combatFlightBoostConstantVelocity;
		public final ForgeConfigSpec.DoubleValue combatFlightBoostTargetSpeed;
		public final ForgeConfigSpec.DoubleValue combatFlightBoostFriction;
		public final ForgeConfigSpec.DoubleValue combatFlightBoostStrafeScale;
		public final ForgeConfigSpec.DoubleValue combatFlightRollImpulse;
		public final ForgeConfigSpec.IntValue combatFlightRollCooldownTicks;
		public final ForgeConfigSpec.IntValue combatFlightRollProtectionTicks;
		public final ForgeConfigSpec.IntValue combatFlightRollDurationTicks;
		public final ForgeConfigSpec.DoubleValue pvpDuelInviteRange;
		public final ForgeConfigSpec.IntValue pvpDuelInviteTicks;
		public final ForgeConfigSpec.DoubleValue spellCirclePlayerFadeStartLife;
		public final ForgeConfigSpec.DoubleValue spellCirclePlayerFadeEndLife;
		public final ForgeConfigSpec.DoubleValue spellCirclePlayerMinAlpha;
		public final ForgeConfigSpec.DoubleValue spellCirclePlayerRenderAlphaCutoff;
		public final ForgeConfigSpec.IntValue spellCircleMaxResourceSubCircles;

		// Exposure compat
		public final ForgeConfigSpec.IntValue exposureCameraCooldown;
		public final ForgeConfigSpec.BooleanValue exposureDeactivateAfterShot;
		public final ForgeConfigSpec.IntValue spellReplicaRequiredDanmaku;

		// Shared autonomous dodge — COMMON / youkaishomecoming-common.toml
		public final ForgeConfigSpec.BooleanValue autoDodgeEnabled;
		public final ForgeConfigSpec.DoubleValue autoDodgeBaseSpeed;
		public final ForgeConfigSpec.DoubleValue autoDodgeSpeedPerTier;
		public final ForgeConfigSpec.DoubleValue autoDodgeBaseScanRadius;
		public final ForgeConfigSpec.DoubleValue autoDodgeScanRadiusPerTier;
		public final ForgeConfigSpec.DoubleValue autoDodgeControlWeight;
		public final ForgeConfigSpec.DoubleValue previewPilotArenaHalf;
		public final ForgeConfigSpec.BooleanValue youkaiAutoDodgeEnabled;
		public final ForgeConfigSpec.IntValue youkaiAutoDodgeTickInterval;
		public final ForgeConfigSpec.DoubleValue youkaiAutoDodgeScanRadius;
		public final ForgeConfigSpec.DoubleValue youkaiAutoDodgeHighSpeed;
		public final ForgeConfigSpec.DoubleValue youkaiAutoDodgeLowSpeed;
		public final ForgeConfigSpec.DoubleValue youkaiAutoDodgeMaxSpeed;
		public final ForgeConfigSpec.IntValue youkaiAutoDodgeThreatTopK;
		public final ForgeConfigSpec.IntValue youkaiAutoDodgePredictHorizon;
		public final ForgeConfigSpec.DoubleValue youkaiAutoDodgeWallClearanceRadius;
		public final ForgeConfigSpec.DoubleValue youkaiAutoDodgeWallClearanceGain;
		public final ForgeConfigSpec.DoubleValue youkaiAutoDodgeWallClearanceDangerDist;
		public final ForgeConfigSpec.DoubleValue youkaiAutoDodgeWallClearanceSafeDist;

		Common(ForgeConfigSpec.Builder builder) {
			builder.translation("config.youkaishomecoming.common.flight_control").push("flight_control");
			flightCruiseSpeed = builder.translation("config.youkaishomecoming.common.flight_control.cruiseSpeed").defineInRange("cruiseSpeed", 0.35, 0.01, 4.0);
			playerFlightControlTimeoutTicks = builder.comment("Client motion lease for server-authorized player routes; expires if route packets stop.")
					.translation("config.youkaishomecoming.common.flight_control.playerControlTimeoutTicks")
					.defineInRange("playerControlTimeoutTicks", 20, 5, 200);
			flightMaxSpeed = builder.translation("config.youkaishomecoming.common.flight_control.maxSpeed").defineInRange("maxSpeed", 0.85, 0.01, 4.0);
			flightMaxAcceleration = builder.translation("config.youkaishomecoming.common.flight_control.maxAcceleration").defineInRange("maxAcceleration", 0.05, 0.001, 4.0);
			flightLookAhead = builder.translation("config.youkaishomecoming.common.flight_control.lookAhead").defineInRange("lookAhead", 4.0, 0.1, 128.0);
			flightArrivalRadius = builder.translation("config.youkaishomecoming.common.flight_control.arrivalRadius").defineInRange("arrivalRadius", 1.0, 0.01, 32.0);
			flightTargetDistance = builder.translation("config.youkaishomecoming.common.flight_control.targetDistance").defineInRange("targetDistance", 16.0, 0.1, 256.0);
			flightDistanceSpeedFactor = builder.translation("config.youkaishomecoming.common.flight_control.distanceSpeedFactor").defineInRange("distanceSpeedFactor", 0.04, 0.0, 4.0);
			flightCombatHeight = builder.translation("config.youkaishomecoming.common.flight_control.combatHeight").defineInRange("combatHeight", 3.0, -64.0, 64.0);
			flightCombatTurnAngle = builder.translation("config.youkaishomecoming.common.flight_control.combatTurnAngle").defineInRange("combatTurnAngle", 60.0, 5.0, 120.0);
			flightCombatReplanDistance = builder.translation("config.youkaishomecoming.common.flight_control.combatReplanDistance").defineInRange("combatReplanDistance", 8.0, 1.0, 128.0);
			flightCombatReplanTicks = builder.translation("config.youkaishomecoming.common.flight_control.combatReplanTicks").defineInRange("combatReplanTicks", 40, 5, 400);
			flightCombatMaxSpeed = builder.translation("config.youkaishomecoming.common.flight_control.combatMaxSpeed").defineInRange("combatMaxSpeed", 3.2, 0.01, 4.0);
			flightCombatMaxAcceleration = builder.translation("config.youkaishomecoming.common.flight_control.combatMaxAcceleration").defineInRange("combatMaxAcceleration", 0.2, 0.001, 4.0);
			flightCombatTargetDistance = builder.translation("config.youkaishomecoming.common.flight_control.combatTargetDistance").defineInRange("combatTargetDistance", 32.0, 0.1, 256.0);
			flightCombatDistanceSpeedFactor = builder.translation("config.youkaishomecoming.common.flight_control.combatDistanceSpeedFactor").defineInRange("combatDistanceSpeedFactor", 0.12, 0.0, 4.0);
			flightCombatClearance = builder.translation("config.youkaishomecoming.common.flight_control.combatClearance").defineInRange("combatClearance", 2.0, 0.0, 8.0);
			flightCombatPredictionTicks = builder.translation("config.youkaishomecoming.common.flight_control.combatPredictionTicks").defineInRange("combatPredictionTicks", 10, 0, 40);
			flightCombatSearchNodes = builder.translation("config.youkaishomecoming.common.flight_control.combatSearchNodes").defineInRange("combatSearchNodes", 512, 32, 4096);
			flightCombatSearchMaxNodes = builder.translation("config.youkaishomecoming.common.flight_control.combatSearchMaxNodes").defineInRange("combatSearchMaxNodes", 4096, 32, 32768);
			flightCombatPathHorizon = builder.translation("config.youkaishomecoming.common.flight_control.combatPathHorizon").defineInRange("combatPathHorizon", 48, 8, 96);
			flightCombatObstacleRetryTicks = builder.translation("config.youkaishomecoming.common.flight_control.combatObstacleRetryTicks").defineInRange("combatObstacleRetryTicks", 10, 2, 100);
			flightAvoidanceClearance = builder.translation("config.youkaishomecoming.common.flight_control.avoidanceClearance").defineInRange("avoidanceClearance", 1.0, 0.0, 8.0);
			flightAvoidanceMaxOffset = builder.translation("config.youkaishomecoming.common.flight_control.avoidanceMaxOffset").defineInRange("avoidanceMaxOffset", 8.0, 1.0, 32.0);
			flightAvoidanceWallRun = builder.translation("config.youkaishomecoming.common.flight_control.avoidanceWallRun").defineInRange("avoidanceWallRun", 3.0, 0.0, 32.0);
			flightAvoidanceVerticalCost = builder.translation("config.youkaishomecoming.common.flight_control.avoidanceVerticalCost").defineInRange("avoidanceVerticalCost", 2.0, 0.0, 16.0);
			flightAvoidanceQueryLimit = builder.translation("config.youkaishomecoming.common.flight_control.avoidanceQueryLimit").defineInRange("avoidanceQueryLimit", 4096, 128, 262144);
			flightAvoidanceCandidates = builder.translation("config.youkaishomecoming.common.flight_control.avoidanceCandidates").defineInRange("avoidanceCandidates", 48, 4, 256);
			flightAvoidanceQueriesPerTick = builder.translation("config.youkaishomecoming.common.flight_control.avoidanceQueriesPerTick").defineInRange("avoidanceQueriesPerTick", 512, 64, 8192);
			flightAvoidanceWorldBudget = builder.translation("config.youkaishomecoming.common.flight_control.avoidanceWorldBudget").defineInRange("avoidanceWorldBudget", 16384, 4096, 262144);
			flightDefaultLegacyCombatAi = builder.comment("When true, Boss/General Youkai default to legacy combat AI (hover & hold position unless moved by spell cards or explicit YHFlight routes) instead of automatic free-flight orbiting.")
					.translation("config.youkaishomecoming.common.flight_control.defaultLegacyCombatAi")
					.define("defaultLegacyCombatAi", false);
			builder.pop();
			builder.translation("config.youkaishomecoming.common.actor_chunks").push("actor_chunks");
			actorChunkRadius = builder.translation("config.youkaishomecoming.common.actor_chunks.radius").defineInRange("radius", 1, 0, 2);
			actorChunkAheadBlocks = builder.translation("config.youkaishomecoming.common.actor_chunks.aheadBlocks").defineInRange("aheadBlocks", 24.0, 0.0, 64.0);
			actorChunkMaxHeld = builder.translation("config.youkaishomecoming.common.actor_chunks.maxHeld").defineInRange("maxHeld", 16, 4, 128);
			actorChunkHandoffReserve = builder.translation("config.youkaishomecoming.common.actor_chunks.handoffReserve").defineInRange("handoffReserve", 9, 4, 25);
			actorChunkNewPerTick = builder.translation("config.youkaishomecoming.common.actor_chunks.newPerTick").defineInRange("newPerTick", 2, 1, 16);
			actorChunkCombatGraceTicks = builder.translation("config.youkaishomecoming.common.actor_chunks.combatGraceTicks").defineInRange("combatGraceTicks", 60, 0, 1200);
			actorChunkCombatRangeFactor = builder.translation("config.youkaishomecoming.common.actor_chunks.combatRangeFactor").defineInRange("combatRangeFactor", 1.5, 0.1, 4.0);
			builder.pop();
            builder.translation("config.youkaishomecoming.common.companion_flight").push("companion_flight");
            companionTargetMode = builder.comment("Default target frame. Absolute targets require per-entity coordinates and dimension.")
                    .translation("config.youkaishomecoming.common.companion_flight.targetMode")
                    .defineEnum("targetMode", TargetMode.LEGACY, TargetMode.LEGACY, TargetMode.PLAYER_LOCAL, TargetMode.PLAYER_WORLD);
            companionOffsetX = builder.translation("config.youkaishomecoming.common.companion_flight.offsetX").defineInRange("offsetX", 0.0, -128, 128);
            companionOffsetY = builder.translation("config.youkaishomecoming.common.companion_flight.offsetY").defineInRange("offsetY", 1.6, -128, 128);
            companionOffsetZ = builder.translation("config.youkaishomecoming.common.companion_flight.offsetZ").defineInRange("offsetZ", 0.0, -128, 128);
            companionMaxSpeed = builder.comment("Maximum steering velocity in blocks per tick; position locking ignores this cap.")
                    .translation("config.youkaishomecoming.common.companion_flight.maxSpeed").defineInRange("maxSpeed", 0.85, 0.01, 4.0);
            companionUpdateIntervalTicks = builder.comment("Target position and facing sampling interval in server ticks.")
                    .translation("config.youkaishomecoming.common.companion_flight.updateIntervalTicks").defineInRange("updateIntervalTicks", 1, 1, 200);
            companionMovementMode = builder.translation("config.youkaishomecoming.common.companion_flight.movementMode").defineEnum("movementMode", MovementMode.STEER);
            companionFacingMode = builder.translation("config.youkaishomecoming.common.companion_flight.facingMode").defineEnum("facingMode", FacingMode.TRAVEL);
			companionAutomaticSlots = builder.comment("Assign stable formation slots only for the default daily follow target.")
					.define("automaticSlots", true);
			companionSlotSpacing = builder.defineInRange("slotSpacing", 2.4, 1.0, 8.0);
			companionPlannerSearchNodes = builder.comment("Maximum flying path nodes visited by a blocked daily companion route.")
					.defineInRange("plannerSearchNodes", 96, 32, 512);
			companionPlannerHorizon = builder.comment("Maximum local route horizon in blocks before the route is refreshed.")
					.defineInRange("plannerHorizon", 12, 4, 32);
			companionPlannerReplanTicks = builder.comment("Minimum ticks between blocked-route searches.")
					.defineInRange("plannerReplanTicks", 10, 2, 40);
            builder.pop();
			builder.translation("config.youkaishomecoming.common.spell_ai").push("spell_ai");
			{
				spellAiGenerationEnabled = builder.comment("Enable the editor AI spell generation button and server requests")
						.translation("config.youkaishomecoming.common.spell_ai.enabled")
						.define("enabled", false);
				spellAiHeaderPrompt = builder.comment("Optional administrator header/system prompt prepended to YH spell generation requests")
						.translation("config.youkaishomecoming.common.spell_ai.headerPrompt")
						.define("headerPrompt", "");
				spellAiMaxOutputTokens = builder.comment("AI spell output token baseline; lower purpose limits are raised to this value, higher explicit LLM Core purpose limits are retained")
						.translation("config.youkaishomecoming.common.spell_ai.maxOutputTokens")
						.defineInRange("maxOutputTokens", 10_000, 1, 1_000_000);
				spellAiMaxRevisions = builder.comment("Maximum automatic JSON repair requests after the first draft; 0 delivers the first draft with checker feedback")
						.translation("config.youkaishomecoming.common.spell_ai.maxRevisions")
						.defineInRange("maxRevisions", 2, 0, 5);
			}
			builder.pop();
			builder.translation("config.youkaishomecoming.common.spell_market").push("spell_market");
			{
				spellMarketEnabled = builder.comment("Enable spell market browsing and server synchronization")
						.translation("config.youkaishomecoming.common.spell_market.enabled")
						.define("enabled", true);
				spellMarketUrl = builder.comment("Spell market API URL. Automatic imports require HTTPS")
						.translation("config.youkaishomecoming.common.spell_market.url")
						.define("url", "http://149.13.91.92/api/v1");
				spellMarketAutoSyncEnabled = builder.comment("Periodically synchronize configured exact tags")
						.translation("config.youkaishomecoming.common.spell_market.auto_sync_enabled")
						.define("auto_sync_enabled", false);
				spellMarketAutoSyncTags = builder.comment("Exact market tags synchronized by the dedicated server")
						.translation("config.youkaishomecoming.common.spell_market.auto_sync_tags")
						.defineListAllowEmpty("auto_sync_tags", java.util.List.of(), o -> o instanceof String s && !s.isBlank());
				spellMarketPollMinutes = builder.comment("Minimum interval between automatic synchronizations")
						.translation("config.youkaishomecoming.common.spell_market.poll_minutes")
						.defineInRange("poll_minutes", 30, 5, 1440);
				spellMarketMaxSpellsPerTag = builder.comment("Maximum number of managed spells imported for one tag")
						.translation("config.youkaishomecoming.common.spell_market.max_spells_per_tag")
						.defineInRange("max_spells_per_tag", 64, 1, 256);
			}
			builder.pop();
			builder.translation("config.youkaishomecoming.common.feedback").push("feedback");
			{
				feedbackMaxCameraIntensity = builder.comment("Server cap for one camera shake cue intensity")
						.translation("config.youkaishomecoming.common.feedback.maxCameraIntensity")
						.defineInRange("maxCameraIntensity", 2.0, 0.0, 10.0);
				feedbackMaxCameraDurationTicks = builder.comment("Server cap for one camera shake cue duration")
						.translation("config.youkaishomecoming.common.feedback.maxCameraDurationTicks")
						.defineInRange("maxCameraDurationTicks", 40, 1, 100);
				feedbackMaxSoundVolume = builder.comment("Server cap for one spell sound cue volume")
						.translation("config.youkaishomecoming.common.feedback.maxSoundVolume")
						.defineInRange("maxSoundVolume", 4.0, 0.0, 32.0);
				feedbackMaxRadius = builder.comment("Server cap for feedback cue radius in blocks")
						.translation("config.youkaishomecoming.common.feedback.maxRadius")
						.defineInRange("maxRadius", 32.0, 1.0, 128.0);
				feedbackMaxCuesPerContext = builder.comment("Maximum feedback cues emitted by one action context")
						.translation("config.youkaishomecoming.common.feedback.maxCuesPerContext")
						.defineInRange("maxCuesPerContext", 32, 1, 256);
				feedbackMaxCuesPerObserverTick = builder.comment("Maximum merged feedback cues sent to one observer per server tick")
						.translation("config.youkaishomecoming.common.feedback.maxCuesPerObserverTick")
						.defineInRange("maxCuesPerObserverTick", 64, 1, 256);
			}
			builder.pop();
			builder.translation("config.youkaishomecoming.common.certification").push("certification");
			{
				certificationBudgetMultiplier = builder.comment(
						"Multiplier for all certification performance budgets (1.0 = spawn 100000/tick, peak 1000000, projectile-ticks 10000000000, hooks 10000000)")
						.translation("config.youkaishomecoming.common.certification.budgetMultiplier")
						.defineInRange("budgetMultiplier", 1.0, 0.05, 100.0);
				spellDraftFreeNodeCount = builder.comment("Ordinary action and hook nodes included without additional cast cost")
						.translation("config.youkaishomecoming.common.certification.draftFreeNodeCount")
						.defineInRange("draftFreeNodeCount", dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftBudget.DEFAULT_FREE_NODE_COUNT, 0, 4096);
				spellDraftBudgetMultiplier = builder.comment(
						"Multiplier for all new blank-card performance budgets (spawn/tick uses the tier and caster-power formula; 1.0 keeps peak 10000, projectile-ticks 100000000, hooks 1000000)")
						.translation("config.youkaishomecoming.common.certification.draftBudgetMultiplier")
						.defineInRange("draftBudgetMultiplier", 1.0, 0.05, 100.0);
				spellDraftExcessNodeCostUnits = builder.comment("Additional cast-cost units per ordinary node above the card's free allowance")
						.translation("config.youkaishomecoming.common.certification.draftExcessNodeCostUnits")
						.defineInRange("draftExcessNodeCostUnits", dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftBudget.DEFAULT_EXCESS_NODE_COST_UNITS, 0L, 1_000_000L);
				spellCapabilityPolicies = builder.comment(
						"Capability policy overrides, one entry per line as capability_id=allow|experimental|op_only|deny")
						.translation("config.youkaishomecoming.common.certification.capabilityPolicies")
						.defineListAllowEmpty("capabilityPolicies", java.util.List.of(), value -> value instanceof String s
								&& s.length() <= 128 && s.contains("="));
				spellPermissionCardProgression = builder.comment(
						"Default spell permissions: 1=base, Tier 6 or higher unlocks 2=hook, Tier 12 unlocks 3=experimental, operators default to 4; manual player overrides always take precedence")
						.translation("config.youkaishomecoming.common.certification.spellPermissionCardProgression")
						.define("spellPermissionCardProgression", true);
				lastSpellCooldownTicks = builder.comment("Player-shared Last Spell cooldown in ticks")
						.translation("config.youkaishomecoming.common.certification.lastSpellCooldownTicks")
						.defineInRange("lastSpellCooldownTicks", 3600, 0, 72000);
				timeoutSpellBombCostMultiplier = builder.comment("Timeout Spell Bomb-cost multiplier")
						.translation("config.youkaishomecoming.common.certification.timeoutSpellBombCostMultiplier")
						.defineInRange("timeoutSpellBombCostMultiplier", 0.25, 0.01, 100.0);
				timeoutSpellXpCostMultiplier = builder.comment("Timeout Spell XP-cost multiplier")
						.translation("config.youkaishomecoming.common.certification.timeoutSpellXpCostMultiplier")
						.defineInRange("timeoutSpellXpCostMultiplier", 1.0, 0.01, 100.0);
				certificationEnabled = builder.comment("Master switch for the survival spell certification system")
						.translation("config.youkaishomecoming.common.certification.enabled")
						.define("enabled", true);
				certificationCountdownTicks = builder.comment("PREPARE countdown ticks before ACTIVE begins")
						.translation("config.youkaishomecoming.common.certification.countdownTicks")
						.defineInRange("countdownTicks", 100, 20, 600);
				certificationMaxDisplacementPerTick = builder.comment("Max allowed player displacement per tick in blocks (illegal move / teleport protection)")
						.translation("config.youkaishomecoming.common.certification.maxDisplacementPerTick")
						.defineInRange("maxDisplacementPerTick", 8.0, 1.0, 64.0);
				certificationEnemyRandomMovementEnabled = builder.comment("Enable server-authoritative bounded random waypoint movement for the certification enemy")
						.translation("config.youkaishomecoming.common.certification.enemyRandomMovementEnabled")
						.define("enemyRandomMovementEnabled", true);
				certificationEnemyWaypointMinTicks = builder.comment("Minimum dwell ticks per waypoint")
						.translation("config.youkaishomecoming.common.certification.enemyWaypointMinTicks")
						.defineInRange("enemyWaypointMinTicks", 40, 5, 600);
				certificationEnemyWaypointMaxTicks = builder.comment("Maximum dwell ticks per waypoint")
						.translation("config.youkaishomecoming.common.certification.enemyWaypointMaxTicks")
						.defineInRange("enemyWaypointMaxTicks", 120, 10, 1200);
				certificationEnemyMaxSpeed = builder.comment("Certification enemy max speed in blocks/tick")
						.translation("config.youkaishomecoming.common.certification.enemyMaxSpeed")
						.defineInRange("enemyMaxSpeed", 0.5, 0.05, 4.0);
				certificationEnemyAcceleration = builder.comment("Certification enemy acceleration lerp factor (0..1 per tick)")
						.translation("config.youkaishomecoming.common.certification.enemyAcceleration")
						.defineInRange("enemyAcceleration", 0.05, 0.01, 1.0);
				certificationEnemyBoundaryMargin = builder.comment("Waypoint safety margin from the arena walls in blocks")
						.translation("config.youkaishomecoming.common.certification.enemyBoundaryMargin")
						.defineInRange("enemyBoundaryMargin", 2.0, 0.0, 16.0);
				certificationEnemyMinimumTravelDistance = builder.comment("Minimum distance between consecutive waypoints in blocks")
						.translation("config.youkaishomecoming.common.certification.enemyMinimumTravelDistance")
						.defineInRange("enemyMinimumTravelDistance", 6.0, 0.0, 32.0);
				certificationMaxConcurrentTrials = builder.comment("Server-wide maximum concurrent certification trials")
						.translation("config.youkaishomecoming.common.certification.maxConcurrentTrials")
						.defineInRange("maxConcurrentTrials", 3, 1, 64);
				certificationStartCostUnits = builder.comment("Base certification start fee in abstract cost units")
						.translation("config.youkaishomecoming.common.certification.startCostUnits")
						.defineInRange("startCostUnits", 100L, 0L, 1_000_000L);
				certificationRefundOnFailure = builder.comment("Refund ratio of the start fee for normal No-Hit failure and manual abort (SYSTEM_ERROR always refunds in full)")
						.translation("config.youkaishomecoming.common.certification.refundOnFailure")
						.defineInRange("refundOnFailure", 0.5, 0.0, 1.0);
				certificationStartPaymentProvider = builder.comment("Payment provider id for the certification start fee")
						.translation("config.youkaishomecoming.common.certification.startPaymentProvider")
						.define("startPaymentProvider", "youkaishomecoming:experience");
				certificationIssueFeeEnabled = builder.comment("Whether the certified spell issuance fee is deducted on success (otherwise free)")
						.translation("config.youkaishomecoming.common.certification.issueFeeEnabled")
						.define("issueFeeEnabled", false);
				certificationPublicRendering = builder.comment("Whether other players can spectate certification trials")
						.translation("config.youkaishomecoming.common.certification.publicRendering")
						.define("publicRendering", true);
				certificationRewardOwnerLockTicks = builder.comment("Ticks the reward item stays locked to the creator")
						.translation("config.youkaishomecoming.common.certification.rewardOwnerLockTicks")
						.defineInRange("rewardOwnerLockTicks", 600, 0, 12000);
				certificationRewardNeverDespawn = builder.comment("Certified spell reward items never despawn naturally")
						.translation("config.youkaishomecoming.common.certification.rewardNeverDespawn")
						.define("rewardNeverDespawn", true);
				certificationFixedArenaHalfSize = builder.comment("Fixed certification arena half size in blocks (always used, UI selection ignored)")
						.translation("config.youkaishomecoming.common.certification.fixedArenaHalfSize")
						.defineInRange("fixedArenaHalfSize", 64.0, 8.0, 256.0);
			}
			builder.pop();
			builder.translation("config.youkaishomecoming.common.youkaifying_effect").push("youkaifying_effect");
			{
				youkaifyingChance = builder.comment("Chance for flesh food to add Youkaifying effect for the first time")
						.translation("config.youkaishomecoming.common.youkaifying_effect.youkaifyingChance")
						.defineInRange("youkaifyingChance", 0.2, 0, 1);
				youkaifyingConfusionTime = builder.comment("Confusion time when flesh food to add Youkaifying effect for the first time")
						.translation("config.youkaishomecoming.common.youkaifying_effect.youkaifyingConfusionTime")
						.defineInRange("youkaifyingConfusionTime", 200, 0, 1000000);
				youkaifyingTime = builder.comment("Time for flesh food to add Youkaifying effect")
						.translation("config.youkaishomecoming.common.youkaifying_effect.youkaifyingTime")
						.defineInRange("youkaifyingTime", 1200, 0, 1000000);
				youkaifyingThreshold = builder.comment("Threshold for Youkaifying effect to turn into Youkaified effect")
						.translation("config.youkaishomecoming.common.youkaifying_effect.youkaifyingThreshold")
						.defineInRange("youkaifyingThreshold", 6000, 0, 1000000);
				youkaifiedDuration = builder.comment("Youkaified duration once reached")
						.translation("config.youkaishomecoming.common.youkaifying_effect.youkaifiedDuration")
						.defineInRange("youkaifiedDuration", 24000, 0, 1000000);
				youkaifiedProlongation = builder.comment("Time for flesh food to add Youkaified effect")
						.translation("config.youkaishomecoming.common.youkaifying_effect.youkaifiedProlongation")
						.defineInRange("youkaifiedProlongation", 6000, 0, 1000000);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.food_effect").push("food_effect");
			{
				breathingHealingFactor = builder.comment("Breathing Healing Factor")
						.translation("config.youkaishomecoming.common.food_effect.breathingHealingFactor")
						.defineInRange("breathingHealingFactor", 1.5, 1, 100);
				teaHealingPeriod = builder.comment("Tea Healing Interval")
						.translation("config.youkaishomecoming.common.food_effect.teaHealingPeriod")
						.defineInRange("teaHealingPeriod", 60, 0, 10000);
				udumbaraHealingPeriod = builder.comment("Udumbara effect Healing Interval")
						.translation("config.youkaishomecoming.common.food_effect.udumbaraHealingPeriod")
						.defineInRange("udumbaraHealingPeriod", 60, 0, 10000);
				udumbaraDuration = builder.comment("Udumbara flowering duration")
						.translation("config.youkaishomecoming.common.food_effect.udumbaraDuration")
						.defineInRange("udumbaraDuration", 200, 0, 100000);
				udumbaraFullMoonReduction = builder.comment("Udumbara full moon damage reduction")
						.translation("config.youkaishomecoming.common.food_effect.udumbaraFullMoonReduction")
						.defineInRange("udumbaraFullMoonReduction", 4, 0, 100);
				higiHealingPeriod = builder.comment("Higi Healing Interval")
						.translation("config.youkaishomecoming.common.food_effect.higiHealingPeriod")
						.defineInRange("higiHealingPeriod", 60, 0, 10000);
				fairyHealingFactor = builder.comment("Fairy Healing Factor")
						.translation("config.youkaishomecoming.common.food_effect.fairyHealingFactor")
						.defineInRange("fairyHealingFactor", 2d, 1, 100);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.suwako_hat").push("suwako_hat");
			{
				frogEatCountForHat = builder.comment("Number of raiders with different types frogs need to eat in front of villager to drop Suwako hat")
						.translation("config.youkaishomecoming.common.suwako_hat.frogEatCountForHat")
						.defineInRange("frogEatCountForHat", 3, 1, 10);
				frogEatRaiderVillagerSightRange = builder.comment("Range for villagers with direct sight when frog eat raiders")
						.translation("config.youkaishomecoming.common.suwako_hat.frogEatRaiderVillagerSightRange")
						.defineInRange("frogEatRaiderVillagerSightRange", 20, 1, 64);
				frogEatRaiderVillagerNoSightRange = builder.comment("Range for villagers without direct sight when frog eat raiders")
						.translation("config.youkaishomecoming.common.suwako_hat.frogEatRaiderVillagerNoSightRange")
						.defineInRange("frogEatRaiderVillagerNoSightRange", 10, 1, 64);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.koishi_attack").push("koishi_attack");
			{
				koishiAttackEnable = builder.comment("Enable koishi attack when player has youkaifying or youkaified effect")
						.translation("config.youkaishomecoming.common.koishi_attack.koishiAttackEnable")
						.define("koishiAttackEnable", true);
				koishiAttackCoolDown = builder.comment("Time in ticks for minimum time between koishi attacks")
						.translation("config.youkaishomecoming.common.koishi_attack.koishiAttackCoolDown")
						.defineInRange("koishiAttackCoolDown", 6000, 1, 1000000);
				koishiAttackChance = builder.comment("Chance every tick to do koishi attack")
						.translation("config.youkaishomecoming.common.koishi_attack.koishiAttackChance")
						.defineInRange("koishiAttackChance", 0.001, 0, 1);
				koishiAttackDamage = builder.comment("Koishi attack damage")
						.translation("config.youkaishomecoming.common.koishi_attack.koishiAttackDamage")
						.defineInRange("koishiAttackDamage", 100, 0, 100000000);
				koishiAttackBlockCount = builder.comment("Number of times player needs to consecutively block Koishi attack to get hat")
						.translation("config.youkaishomecoming.common.koishi_attack.koishiAttackBlockCount")
						.defineInRange("koishiAttackBlockCount", 3, 0, 100);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.danmaku_battle").push("danmaku_battle");
			{
				danmakuMinPHPDamage = builder.comment("Minimum damage youkai danmaku will deal against non-player")
						.translation("config.youkaishomecoming.common.danmaku_battle.danmakuMinPHPDamage")
						.defineInRange("danmakuMinPHPDamage", 0.02, 0, 1);
				danmakuPlayerPHPDamage = builder.comment("Minimum damage youkai danmaku will deal against player")
						.translation("config.youkaishomecoming.common.danmaku_battle.danmakuPlayerPHPDamage")
						.defineInRange("danmakuPlayerPHPDamage", 0.1, 0, 1);
				danmakuHealOnHitTarget = builder.comment("When danmaku hits target, heal youkai health by percentage of max health")
						.translation("config.youkaishomecoming.common.danmaku_battle.danmakuHealOnHitTarget")
						.defineInRange("danmakuHealOnHitTarget", 0.2, 0, 1);
				bossDanmakuDefeatOutsideCombat = builder.comment("When a player outside danmaku combat is hit by boss danmaku, apply the Beaten effect")
						.translation("config.youkaishomecoming.common.danmaku_battle.bossDanmakuDefeatOutsideCombat")
						.define("bossDanmakuDefeatOutsideCombat", true);
				playerDanmakuCooldown = builder.comment("Player item cooldown for using danmaku")
						.translation("config.youkaishomecoming.common.danmaku_battle.playerDanmakuCooldown")
						.defineInRange("playerDanmakuCooldown", 20, 5, 1000);
				playerLaserCooldown = builder.comment("Player item cooldown for using laser")
						.translation("config.youkaishomecoming.common.danmaku_battle.playerLaserCooldown")
						.defineInRange("playerLaserCooldown", 80, 5, 1000);
				playerSpellCooldown = builder.comment("Player item cooldown for using spellcard; advances after danmaku combat")
						.translation("config.youkaishomecoming.common.danmaku_battle.playerSpellCooldown")
						.defineInRange("playerSpellCooldown", 60, 5, 1000);
				spellBombCost = builder.comment("Bomb cost to cast a spellcard inside STG danmaku combat")
						.translation("config.youkaishomecoming.common.danmaku_battle.spellBombCost")
						.defineInRange("spellBombCost", 1, 0, 20);
				spellXpCost = builder.comment("XP levels cost to cast a spellcard outside STG danmaku combat")
						.translation("config.youkaishomecoming.common.danmaku_battle.spellXpCost")
						.defineInRange("spellXpCost", 5, 0, 100);
				lifePaymentEnabled = builder.comment("Allow the life payment provider (high-cost overload casting). Never deducted silently by default")
						.translation("config.youkaishomecoming.common.danmaku_battle.lifePaymentEnabled")
						.define("lifePaymentEnabled", false);
				playerLaserDuration = builder.comment("Player laser duration")
						.translation("config.youkaishomecoming.common.danmaku_battle.playerLaserDuration")
						.defineInRange("playerLaserDuration", 100, 5, 1000);
			invulFrameForDanmaku = builder.comment("Enable danmaku damage invulnerability frame against non-player non-youkai mobs.")
					.comment("It's always enabled against player and youkais")
					.translation("config.youkaishomecoming.common.danmaku_battle.invulFrameForDanmaku")
					.define("invulFrameForDanmaku", true);
			bossDanmakuSettlementMode = builder.comment("Boss danmaku settlement: SOFT_DECAY_BUCKET (Power-scaled hits with soft overflow decay) or LEGACY_COOLDOWN (existing cooldowns and single-hit cap).")
					.translation("config.youkaishomecoming.common.danmaku_battle.bossDanmakuSettlementMode")
					.defineEnum("bossDanmakuSettlementMode",
							dev.xkmc.youkaishomecoming.content.entity.boss.BossDanmakuBucket.Mode.LEGACY_COOLDOWN);
			bossDanmakuBucketMinIntervalTicks = builder.comment("Minimum tick interval between danmaku hits on a Boss in SOFT_DECAY_BUCKET mode (0 = no additional interval).")
					.translation("config.youkaishomecoming.common.danmaku_battle.bossDanmakuBucketMinIntervalTicks")
					.defineInRange("bossDanmakuBucketMinIntervalTicks", 2, 0, 20);
			bossDanmakuBucketBurstSeconds = builder.comment("Burst capacity of the Boss danmaku DPS token bucket, measured in seconds of steady-state DPS.")
					.translation("config.youkaishomecoming.common.danmaku_battle.bossDanmakuBucketBurstSeconds")
					.defineInRange("bossDanmakuBucketBurstSeconds", 1.5, 0.25, 10.0);
			bossDanmakuBucketOverflowRatio = builder.comment("Soft-decay damage ratio applied to incoming Boss danmaku damage exceeding currently available bucket tokens (0.0 = strict hard cap, 0.20 = 20% soft decay).")
					.translation("config.youkaishomecoming.common.danmaku_battle.bossDanmakuBucketOverflowRatio")
					.defineInRange("bossDanmakuBucketOverflowRatio", 0.20, 0.0, 1.0);
			bossDanmakuBucketPowerScale = builder.comment("Additional Boss danmaku DPS budget multiplier per 1.0 player Power (0.25 = 1.0x at 0P, 2.0x at 4P).")
					.translation("config.youkaishomecoming.common.danmaku_battle.bossDanmakuBucketPowerScale")
					.defineInRange("bossDanmakuBucketPowerScale", 0.25, 0.0, 2.0);
				danmakuBuffCostTicks = builder.comment("Buff duration (ticks) consumed per danmaku/laser shot when player has youkaified/fairy effect.")
					.comment("Set to 0 to disable buff consumption. Hat bonus bypasses this cost.")
					.translation("config.youkaishomecoming.common.danmaku_battle.danmakuBuffCostTicks")
					.defineInRange("danmakuBuffCostTicks", 40, 0, 10000);
				danmakuMaxResource = builder.comment("Max resource obtainable from danmaku battle")
						.translation("config.youkaishomecoming.common.danmaku_battle.danmakuMaxResource")
						.defineInRange("danmakuMaxResource", 10, 4, 20);
				danmakuMaxPower = builder.comment("Max Power player can obtain from grazing")
						.translation("config.youkaishomecoming.common.danmaku_battle.danmakuMaxPower")
						.defineInRange("danmakuMaxPower", 4, 1, 20);
				danmakuPowerBonus = builder.comment("Danmaku damage each level of power increase")
						.translation("config.youkaishomecoming.common.danmaku_battle.danmakuPowerBonus")
						.defineInRange("danmakuPowerBonus", 0.25, 0, 1);
				grazeEffectiveness = builder.comment("Multiplier for grazing")
						.translation("config.youkaishomecoming.common.danmaku_battle.grazeEffectiveness")
						.defineInRange("grazeEffectiveness", 1d, 0, 10);
				missInvulTime = builder.comment("Danmaku invulnerability and disabled time when you take a hit")
						.translation("config.youkaishomecoming.common.danmaku_battle.missInvulTime")
						.defineInRange("missInvulTime", 60, 10, 100);
				spellHealthInvulTime = builder.comment("Hit interval while an active spell health bar absorbs danmaku")
						.translation("config.youkaishomecoming.common.danmaku_battle.spellHealthInvulTime")
						.defineInRange("spellHealthInvulTime", 5, 1, 100);
				spellDeclarationInvulnerabilityTicks = builder.comment("Default duration when adding a boss invulnerability action in the spell editor. Existing nodes keep their explicit duration.")
						.translation("config.youkaishomecoming.common.danmaku_battle.spellDeclarationInvulnerabilityTicks")
						.defineInRange("spellDeclarationInvulnerabilityTicks", 100, 0, Integer.MAX_VALUE);
				danmakuProtectionDefaultTicks = builder.comment("Default duration of a new danmaku protection editor node.")
						.translation("config.youkaishomecoming.common.danmaku_battle.danmakuProtectionDefaultTicks")
						.defineInRange("danmakuProtectionDefaultTicks", 4, 0, Integer.MAX_VALUE);
				floatingBaseHeight = builder.comment("Level I surface-relative floating distance, in blocks.")
						.translation("config.youkaishomecoming.common.danmaku_battle.floatingBaseHeight")
						.defineInRange("floatingBaseHeight", 2d, 0.25, 16);
				floatingMaxAmplifier = builder.comment("Maximum floating amplifier; each level doubles height.")
						.translation("config.youkaishomecoming.common.danmaku_battle.floatingMaxAmplifier")
						.defineInRange("floatingMaxAmplifier", 3, 0, 6);
				floatingVerticalDamping = builder.comment("Floating vertical damping coefficient.")
						.translation("config.youkaishomecoming.common.danmaku_battle.floatingVerticalDamping")
						.defineInRange("floatingVerticalDamping", 0.1d, 0, 1);
				floatingAirControl = builder.comment("Minimum airborne acceleration as a fraction of movement speed.")
						.translation("config.youkaishomecoming.common.danmaku_battle.floatingAirControl")
						.defineInRange("floatingAirControl", 0.3d, 0, 2);
				floatingJumpDrag = builder.comment("Downward velocity multiplier while holding logical jump.")
						.translation("config.youkaishomecoming.common.danmaku_battle.floatingJumpDrag")
						.defineInRange("floatingJumpDrag", 0.8d, 0, 1);
				maxPowerLossOnMiss = builder.comment("Maximum loss of power when you take a hit")
						.translation("config.youkaishomecoming.common.danmaku_battle.maxPowerLossOnMiss")
						.defineInRange("maxPowerLossOnMiss", 1d, 0, 10);
				initialResource = builder.comment("Initial life and bomb when you initiate a danmaku battle")
						.comment("Also is the amount of bomb you get when you lose a life")
						.translation("config.youkaishomecoming.common.danmaku_battle.initialResource")
						.defineInRange("initialResource", 2, 0, 10);
				initialPower = builder.comment("Initial power when you initiate a danmaku battle")
						.translation("config.youkaishomecoming.common.danmaku_battle.initialPower")
						.defineInRange("initialPower", 1, 0, 10);
				beatenDurationTicks = builder.comment("Duration in ticks of the Beaten effect applied on danmaku defeat")
						.comment("1500 ticks = 75 seconds")
						.translation("config.youkaishomecoming.common.danmaku_battle.beatenDurationTicks")
						.defineInRange("beatenDurationTicks", 1500, 1, 1000000);
				manualDanmakuCombat = builder.comment("When true (default), players must enable STG combat manually (Shift+RMB spell card)")
						.comment("and are not auto-entered by enemy danmaku. When false, enables automatic PvE entry. PvP always requires mutual consent.")
						.translation("config.youkaishomecoming.common.danmaku_battle.manualDanmakuCombat")
						.define("manualDanmakuCombat", true);
				combatFlightSpeedMultiplier = builder.comment("Manual combat flight cruise speed relative to vanilla sprint flight. The low tier uses half the cruise speed.")
						.translation("config.youkaishomecoming.common.danmaku_battle.combatFlightSpeedMultiplier")
						.defineInRange("combatFlightSpeedMultiplier", 1.0, 0.1, 4.0);
				combatFlightPoweredGlideEnabled = builder.comment("Enable built-in Route 2 powered glide boost and barrel-roll evade during danmaku combat flight (keeps isFallFlying() pose while replacing vanilla elytra physics).")
						.translation("config.youkaishomecoming.common.danmaku_battle.combatFlightPoweredGlideEnabled")
						.define("combatFlightPoweredGlideEnabled", true);
				combatFlightBoostConstantVelocity = builder.comment("Base per-tick forward thrust added during powered combat glide boost.")
						.translation("config.youkaishomecoming.common.danmaku_battle.combatFlightBoostConstantVelocity")
						.defineInRange("combatFlightBoostConstantVelocity", 0.1, 0.0, 1.0);
				combatFlightBoostTargetSpeed = builder.comment("Target cruise velocity in blocks/tick interpolated into during powered combat glide boost.")
						.translation("config.youkaishomecoming.common.danmaku_battle.combatFlightBoostTargetSpeed")
						.defineInRange("combatFlightBoostTargetSpeed", 1.5, 0.2, 4.0);
				combatFlightBoostFriction = builder.comment("Velocity blending factor per tick during powered combat glide boost (higher = crisper turns).")
						.translation("config.youkaishomecoming.common.danmaku_battle.combatFlightBoostFriction")
						.defineInRange("combatFlightBoostFriction", 0.5, 0.05, 1.0);
				combatFlightBoostStrafeScale = builder.comment("Lateral strafe and vertical trim thrust scale while holding A/D/Space/Shift during boost.")
						.translation("config.youkaishomecoming.common.danmaku_battle.combatFlightBoostStrafeScale")
						.defineInRange("combatFlightBoostStrafeScale", 0.65, 0.0, 3.0);
				combatFlightRollImpulse = builder.comment("Default burst impulse in blocks/tick for combat barrel-roll evades.")
						.translation("config.youkaishomecoming.common.danmaku_battle.combatFlightRollImpulse")
						.defineInRange("combatFlightRollImpulse", 1.35, 0.1, 8.0);
				combatFlightRollCooldownTicks = builder.comment("Default cooldown in ticks between combat barrel-roll evades.")
						.translation("config.youkaishomecoming.common.danmaku_battle.combatFlightRollCooldownTicks")
						.defineInRange("combatFlightRollCooldownTicks", 10, 1, 200);
				combatFlightRollProtectionTicks = builder.comment("Default danmaku protection ticks granted on a combat barrel-roll evade.")
						.translation("config.youkaishomecoming.common.danmaku_battle.combatFlightRollProtectionTicks")
						.defineInRange("combatFlightRollProtectionTicks", 8, 0, 100);
				combatFlightRollDurationTicks = builder.comment("Default duration in ticks of a combat barrel-roll animation/state.")
						.translation("config.youkaishomecoming.common.danmaku_battle.combatFlightRollDurationTicks")
						.defineInRange("combatFlightRollDurationTicks", 9, 2, 40);

				pvpDuelInviteRange = builder.comment("Maximum distance between players while confirming a PvP danmaku duel")
						.translation("config.youkaishomecoming.common.danmaku_battle.pvpDuelInviteRange")
						.defineInRange("pvpDuelInviteRange", 64.0, 1.0, 64.0);
				pvpDuelInviteTicks = builder.comment("Pending PvP duel confirmation lifetime in ticks; 600 ticks = 30 seconds")
						.translation("config.youkaishomecoming.common.danmaku_battle.pvpDuelInviteTicks")
						.defineInRange("pvpDuelInviteTicks", 600, 20, 72000);
				spellCirclePlayerFadeStartLife = builder.comment("Player STG spell circle starts fading below this life (2.8 default; disabled during certification)")
						.translation("config.youkaishomecoming.common.danmaku_battle.spellCirclePlayerFadeStartLife")
						.defineInRange("spellCirclePlayerFadeStartLife", 2.8, 0.5, 20.0);
				spellCirclePlayerFadeEndLife = builder.comment("Player STG spell circle fade reaches its minimum alpha at this life")
						.translation("config.youkaishomecoming.common.danmaku_battle.spellCirclePlayerFadeEndLife")
						.defineInRange("spellCirclePlayerFadeEndLife", 0.0, 0.0, 20.0);
				spellCirclePlayerMinAlpha = builder.comment("Player STG spell circle global alpha floor when life is at 0")
						.translation("config.youkaishomecoming.common.danmaku_battle.spellCirclePlayerMinAlpha")
						.defineInRange("spellCirclePlayerMinAlpha", 0.15, 0.0, 1.0);
				spellCirclePlayerRenderAlphaCutoff = builder.comment("Do not render the player STG spell circle below this global alpha")
						.translation("config.youkaishomecoming.common.danmaku_battle.spellCirclePlayerRenderAlphaCutoff")
						.defineInRange("spellCirclePlayerRenderAlphaCutoff", 0.01, 0.0, 1.0);
				spellCircleMaxResourceSubCircles = builder.comment("Max resource sub-circle slots rendered on the player STG spell circle")
						.translation("config.youkaishomecoming.common.danmaku_battle.spellCircleMaxResourceSubCircles")
						.defineInRange("spellCircleMaxResourceSubCircles", 8, 1, 32);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.rumia").push("rumia");
			{
				rumiaNaturalSpawn = builder.comment("If Rumia would spawn naturally around her nest if the first one goes too far. Does not affect structure spawn")
						.translation("config.youkaishomecoming.common.rumia.rumiaNaturalSpawn")
						.define("rumiaNaturalSpawn", true);
				exRumiaConversion = builder.comment("Enable Ex Rumia conversion when Rumia takes too high damage in one hit")
						.translation("config.youkaishomecoming.common.rumia.exRumiaConversion")
						.define("exRumiaConversion", true);
				rumiaDamageCap = builder.comment("Allow Rumia to cap incoming damage at a factor of max health")
						.translation("config.youkaishomecoming.common.rumia.rumiaDamageCap")
						.define("rumiaDamageCap", true);
				rumiaNoTargetHealing = builder.comment("Enable Rumia healing when having no target")
						.translation("config.youkaishomecoming.common.rumia.rumiaNoTargetHealing")
						.define("rumiaNoTargetHealing", true);
				rumiaHairbandDrop = builder.comment("Enable Ex Rumia hairband drop")
						.translation("config.youkaishomecoming.common.rumia.rumiaHairbandDrop")
						.define("rumiaHairbandDrop", true);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.reimu").push("reimu");
			{
				reimuSummonFlesh = builder.comment("Summon Reimu when player eats flesh in front of villagers")
						.translation("config.youkaishomecoming.common.reimu.reimuSummonFlesh")
						.define("reimuSummonFlesh", true);
				reimuSummonKill = builder.comment("Summon Reimu when player with youkaified/fying effect kills villager in front of other villagers")
						.translation("config.youkaishomecoming.common.reimu.reimuSummonKill")
						.define("reimuSummonKill", true);
				reimuSummonMoney = builder.comment("Summon Reimu when player throws emerald or gold into donation box")
						.translation("config.youkaishomecoming.common.reimu.reimuSummonMoney")
						.define("reimuSummonMoney", true);
				reimuSummonCost = builder.comment("Cost of emerald/gold to summon Reimu")
						.translation("config.youkaishomecoming.common.reimu.reimuSummonCost")
						.defineInRange("reimuSummonCost", 8, 1, 100000);
				reimuHairbandFlightEnable = builder.comment("Enable creative flight on Reimu hairband")
						.translation("config.youkaishomecoming.common.reimu.reimuHairbandFlightEnable")
						.define("reimuHairbandFlightEnable", true);
				reimuExtraDamageCoolDown = builder.comment("Enable non-danmaku extra damage cooldown on Reimu")
						.translation("config.youkaishomecoming.common.reimu.reimuExtraDamageCoolDown")
						.define("reimuExtraDamageCoolDown", true);
				reimuDamageReduction = builder.comment("Enable non-danmaku damage reduction on Reimu")
						.translation("config.youkaishomecoming.common.reimu.reimuDamageReduction")
						.define("reimuDamageReduction", true);
				canReimuTeleportToOtherDimension = builder.comment("If Reimu can be teleported to other dimension")
						.translation("config.youkaishomecoming.common.reimu.canReimuTeleportToOtherDimension")
						.define("canReimuTeleportToOtherDimension", false);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.cirno").push("cirno");
			{
				cirnoSpawn = builder.comment("Toggle for Cirno natural spawns")
						.translation("config.youkaishomecoming.common.cirno.cirnoSpawn")
						.define("cirnoSpawn", true);
				cirnoFairyDrop = builder.comment("Chance for fairy ice crystal to drop")
						.translation("config.youkaishomecoming.common.cirno.cirnoFairyDrop")
						.defineInRange("cirnoFairyDrop", 0.03, 0, 1);
				fairyAttackYoukaified = builder.comment("Fairies will actively attack players with youkaifying/ed effects")
						.translation("config.youkaishomecoming.common.cirno.fairyAttackYoukaified")
						.define("fairyAttackYoukaified", true);
				fairySummonReinforcement = builder.comment("Chance for fairies to summon other fairies when killed by non-danmaku damage")
						.translation("config.youkaishomecoming.common.cirno.fairySummonReinforcement")
						.defineInRange("fairySummonReinforcement", 0.5, 0, 1);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.marisa_spell").push("marisa_spell");
			{
				marisaMirrorOrbitRadius = builder.comment("Double Spark shooter orbit radius around its caster, in blocks.")
						.translation("config.youkaishomecoming.common.marisa_spell.mirrorOrbitRadius")
						.defineInRange("mirrorOrbitRadius", 6.0, 0.5, 32.0);
				marisaMirrorOrbitSpeed = builder.comment("Double Spark shooter orbit angular speed in radians per tick; orbit direction is chosen once per cast.")
						.translation("config.youkaishomecoming.common.marisa_spell.mirrorOrbitSpeed")
						.defineInRange("mirrorOrbitSpeed", 0.02, 0.001, 0.5);
				marisaMirrorAimSpeed = builder.comment("Maximum 3D aim change in radians per tick. A new random direction is selected only after reaching the previous direction.")
						.translation("config.youkaishomecoming.common.marisa_spell.mirrorAimSpeed")
						.defineInRange("mirrorAimSpeed", 0.02, 0.001, 0.5);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.spell_migration").push("spell_migration");
			{
				useLegacySpellCards = builder.comment("Fallback to legacy Java SpellCard classes instead of data-driven migrated versions.")
						.comment("Read at startup — restart required to apply.")
						.translation("config.youkaishomecoming.common.spell_migration.useLegacySpellCards")
						.define("useLegacySpellCards", false);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.model_presentation").push("model_presentation");
			{
				modelClipMaxTicks = builder.comment("Maximum spell-side exact model clip duration, in ticks.").defineInRange("clipMaxTicks", 72000, 1, Integer.MAX_VALUE);
				modelPresentationWalkSpeed = builder.comment("Minimum horizontal blocks per tick for the model WALK signal; presentation only.")
						.translation("config.youkaishomecoming.common.model_presentation.walkSpeed")
						.defineInRange("walkSpeed", 0.05, 0.0, 1.0);
				spellCardPresentationTicks = builder.comment("Default duration of the floating spell-card presentation, in ticks.")
						.translation("config.youkaishomecoming.common.model_presentation.spellCardPresentationTicks")
						.defineInRange("spellCardPresentationTicks", 40, 1, 1200);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.touhou_little_maid").push("touhou_little_maid");
			{
				smallFairyReplacement = builder.comment("Replace Fairies from Touhou Little Maid with a neutral fairy")
						.translation("config.youkaishomecoming.common.touhou_little_maid.smallFairyReplacement")
						.define("smallFairyReplacement", false);
				smallFairyCanBeBeaten = builder.comment("Allow small fairies to enter the Beaten state instead of dying")
						.translation("config.youkaishomecoming.common.touhou_little_maid.smallFairyCanBeBeaten")
						.define("smallFairyCanBeBeaten", false);
				smallFairySummonReinforcement = builder.comment("Chance for small fairies to summon other fairies when killed by non-danmaku damage")
						.translation("config.youkaishomecoming.common.touhou_little_maid.smallFairySummonReinforcement")
						.defineInRange("smallFairySummonReinforcement", 0.25, 0, 1);
				smallFairySummonStrongFairy = builder.comment("Chance for small fairies to summon stronger fairies when they are set to summon reinforcements")
						.translation("config.youkaishomecoming.common.touhou_little_maid.smallFairySummonStrongFairy")
						.defineInRange("smallFairySummonStrongFairy", 0.1, 0, 1);
				smallFairyStrength = builder.comment("Small Fairy spellcard strength")
						.translation("config.youkaishomecoming.common.touhou_little_maid.smallFairyStrength")
						.defineInRange("smallFairyStrength", 2, 0, 4);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.exposure_compat").push("exposure_compat");
			{
				exposureCameraCooldown = builder.comment("Cooldown (ticks) applied to camera after photographing danmaku")
						.translation("config.youkaishomecoming.common.exposure_compat.exposureCameraCooldown")
						.defineInRange("exposureCameraCooldown", 40, 0, 600);
				exposureDeactivateAfterShot = builder.comment("Whether to exit viewfinder after photographing danmaku")
						.translation("config.youkaishomecoming.common.exposure_compat.exposureDeactivateAfterShot")
						.define("exposureDeactivateAfterShot", true);
				spellReplicaRequiredDanmaku = builder.comment("Captured danmaku needed to complete one replica film")
						.translation("config.youkaishomecoming.common.exposure_compat.spellReplicaRequiredDanmaku")
						.defineInRange("spellReplicaRequiredDanmaku", 500, 1, 100000);
			}
			builder.pop();

			builder.translation("config.youkaishomecoming.common.auto_dodge").push("auto_dodge");
			{
				builder.comment("Autonomous dodge shared by preview, players and live youkai entities.",
						"Player movement is local-client authoritative; keep client values aligned on multiplayer.");
				autoDodgeEnabled = builder.comment("Master switch for player auto-dodge buff logic")
						.translation("config.youkaishomecoming.common.auto_dodge.enabled")
						.define("enabled", true);
				autoDodgeBaseSpeed = builder.comment("Maximum movement speed of Auto Dodge I")
						.translation("config.youkaishomecoming.common.auto_dodge.baseSpeed")
						.defineInRange("baseSpeed", 0.30, 0.05, 2.0);
				autoDodgeSpeedPerTier = builder.comment("Movement speed added by each Auto Dodge level")
						.translation("config.youkaishomecoming.common.auto_dodge.speedPerTier")
						.defineInRange("speedPerTier", 0.10, 0.0, 1.0);
				autoDodgeBaseScanRadius = builder.comment("Threat scan radius of Auto Dodge I")
						.translation("config.youkaishomecoming.common.auto_dodge.baseScanRadius")
						.defineInRange("baseScanRadius", 12.0, 4.0, 48.0);
				autoDodgeScanRadiusPerTier = builder.comment("Threat scan radius added by each Auto Dodge level")
						.translation("config.youkaishomecoming.common.auto_dodge.scanRadiusPerTier")
						.defineInRange("scanRadiusPerTier", 4.0, 0.0, 24.0);
				autoDodgeControlWeight = builder.comment("Weight of Control-assisted movement relative to automatic navigation and anchor return")
						.translation("config.youkaishomecoming.common.auto_dodge.controlWeight")
						.defineInRange("controlWeight", 2.5, 1.0, 5.0);
				previewPilotArenaHalf = builder.comment("Preview pilot arena half-size in blocks")
						.translation("config.youkaishomecoming.common.auto_dodge.previewArenaHalfSize")
						.defineInRange("previewArenaHalfSize", 12.0, 2.0, 64.0);

				builder.comment("Server-side autonomous dodge for live YoukaiEntity instances.");
			youkaiAutoDodgeEnabled = builder.comment("Enable native combat flight dodge advice; other youkai require the Auto Dodge effect")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiEnabled")
						.define("youkaiEnabled", true);
				youkaiAutoDodgeTickInterval = builder.comment("Ticks between full youkai threat scans; flight holds a correction, standalone pilots hold velocity")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiTickInterval")
						.defineInRange("youkaiTickInterval", 2, 1, 20);
				youkaiAutoDodgeScanRadius = builder.comment("Youkai threat scan radius in blocks")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiScanRadius")
						.defineInRange("youkaiScanRadius", 16.0, 4.0, 48.0);
				youkaiAutoDodgeHighSpeed = builder.comment("Youkai pilot high speed")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiHighSpeed")
						.defineInRange("youkaiHighSpeed", 0.3, 0.05, 2.0);
				youkaiAutoDodgeLowSpeed = builder.comment("Youkai pilot low speed")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiLowSpeed")
						.defineInRange("youkaiLowSpeed", 0.14, 0.02, 1.0);
				youkaiAutoDodgeMaxSpeed = builder.comment("Hard cap for pilot-applied youkai velocity")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiMaxSpeed")
						.defineInRange("youkaiMaxSpeed", 0.5, 0.05, 2.0);
				youkaiAutoDodgeThreatTopK = builder.comment("Max threats retained per youkai scan")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiThreatTopK")
						.defineInRange("youkaiThreatTopK", 32, 4, 128);
				youkaiAutoDodgePredictHorizon = builder.comment("Youkai prediction horizon in ticks")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiPredictHorizon")
						.defineInRange("youkaiPredictHorizon", 8, 2, 30);
				youkaiAutoDodgeWallClearanceRadius = builder.comment("Youkai soft wall-clearance probe radius (0 = off)")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiWallClearanceRadius")
						.defineInRange("youkaiWallClearanceRadius", 1.5, 0.0, 8.0);
				youkaiAutoDodgeWallClearanceGain = builder.comment("Youkai soft wall-repulsion gain")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiWallClearanceGain")
						.defineInRange("youkaiWallClearanceGain", 0.75, 0.0, 10.0);
				youkaiAutoDodgeWallClearanceDangerDist = builder.comment("Youkai threat clearance below which wall bias is disabled")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiWallClearanceDangerDist")
						.defineInRange("youkaiWallClearanceDangerDist", 0.85, 0.05, 8.0);
				youkaiAutoDodgeWallClearanceSafeDist = builder.comment("Youkai threat clearance at which full wall bias is applied")
						.translation("config.youkaishomecoming.common.auto_dodge.youkaiWallClearanceSafeDist")
						.defineInRange("youkaiWallClearanceSafeDist", 2.5, 0.1, 16.0);
			}
			builder.pop();
		}

	}

	public static final ForgeConfigSpec CLIENT_SPEC;
	public static final Client CLIENT;

	public static final ForgeConfigSpec COMMON_SPEC;
	public static final Common COMMON;

	static {
		final Pair<Client, ForgeConfigSpec> client = new ForgeConfigSpec.Builder().configure(Client::new);
		CLIENT_SPEC = client.getRight();
		CLIENT = client.getLeft();

		final Pair<Common, ForgeConfigSpec> common = new ForgeConfigSpec.Builder().configure(Common::new);
		COMMON_SPEC = common.getRight();
		COMMON = common.getLeft();
	}

	/**
	 * Registers any relevant listeners for config
	 */
	public static void init() {
		ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC);
		ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, COMMON_SPEC);
	}


}
