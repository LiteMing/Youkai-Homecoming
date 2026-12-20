package dev.xkmc.youkaishomecoming.compat.stg.control;

import com.mojang.blaze3d.platform.InputConstants;
import dev.xkmc.youkaishomecoming.compat.stg.event.ClassicControlModeEvent;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetLockClient;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.glfw.GLFW;

import java.util.function.Supplier;

/** Client input projection for the temporary classic planar controls mode. */
@OnlyIn(Dist.CLIENT)
public final class ClassicControlClient {

	private static final float VANILLA_SPRINT_SPEED_MULTIPLIER = 1.3f;
	private static final String KEY_CATEGORY = "key.categories.youkaishomecoming";
	private static final KeyMapping FIRE_NON_SPELL = new KeyMapping(
			"key.youkaishomecoming.fire_non_spell",
			KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_UNKNOWN,
			KEY_CATEGORY
	);
	private static final KeyMapping CAST_NEXT_SPELL = new KeyMapping(
			"key.youkaishomecoming.cast_next_spell",
			KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_UNKNOWN,
			KEY_CATEGORY
	);
	private static boolean enabled;
	private static boolean nonSpellHeldSent;
	private static boolean lowSpeedSent;
	private static int focusRefresh;
	private static final ToggleKeyChord COMBAT_TOGGLE = new ToggleKeyChord();

	private ClassicControlClient() {
	}

	public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
		event.register(FIRE_NON_SPELL);
		event.register(CAST_NEXT_SPELL);
	}

	public static void setEnabled(boolean value, int notice) {
		boolean previous = enabled;
		if (enabled && !value) {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft.player != null) minecraft.player.setSprinting(false);
		}
		enabled = value;
		// Keep the held edge across mode syncs so the next tick can send OFF.
		if (previous != value) {
			ClassicControlModeEvent event = new ClassicControlModeEvent(previous, value);
			MinecraftForge.EVENT_BUS.post(event);
			CombatMouseMovementClient.onClassicControlChanged(event);
		}
		showNotice(notice);
	}

	public static void requestClassicMode(boolean desired) {
		if (enabled != desired) {
			send(ClassicControlRequestToServer.TOGGLE_MODE);
		}
	}

	private static void showNotice(int notice) {
		if (!YHModConfig.CLIENT.combatControlNoticesEnabled.get()) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) return;
		Component message = switch (notice) {
			case ClassicControlSyncToClient.NOTICE_ENABLED -> YHLangData.CLASSIC_CONTROL_ENABLED.get(
					ControlKey.FORWARD.displayName(), ControlKey.BACKWARD.displayName(),
					ControlKey.LEFT.displayName(), ControlKey.RIGHT.displayName(),
					ControlKey.ASCEND.displayName(), ControlKey.DESCEND.displayName());
			case ClassicControlSyncToClient.NOTICE_DISABLED -> YHLangData.CLASSIC_CONTROL_DISABLED.get();
			default -> null;
		};
		if (message != null) minecraft.player.displayClientMessage(message, true);
	}

	/** Filter only routine notices; errors and PvP invitation/confirmation messages remain visible. */
	public static boolean isControlModeNotice(Component message) {
		if (!(message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents contents)) return false;
		String key = contents.getKey();
		return key.equals(YHLangData.STG_ENTER.key()) || key.equals(YHLangData.STG_EXIT.key())
				|| key.equals(YHLangData.CLASSIC_CONTROL_ENABLED.key()) || key.equals(YHLangData.CLASSIC_CONTROL_DISABLED.key())
				|| key.equals(YHLangData.COMBAT_MOUSE_MODE_OFF.key())
				|| key.equals(YHLangData.COMBAT_MOUSE_MODE_HORIZONTAL.key())
				|| key.equals(YHLangData.COMBAT_MOUSE_MODE_VERTICAL.key())
				|| key.equals(YHLangData.COMBAT_MOUSE_VERTICAL_GROUND_FALLBACK.key());
	}

	public static void handleKey(InputEvent.Key event) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.screen != null || !minecraft.isWindowActive()) {
			COMBAT_TOGGLE.reset();
			return;
		}
		ToggleKeyChord.Result combatToggle = COMBAT_TOGGLE.handle(event.getKey(), event.getAction(),
				ControlKey.COMBAT_TOGGLE.key().getValue(), ControlKey.COMBAT_MODIFIER.isDown(minecraft));
		if (combatToggle != ToggleKeyChord.Result.IGNORED) {
			ToggleKeyChord.consumeMappings(InputConstants.getKey(event.getKey(), event.getScanCode()),
					minecraft.options.keyMappings);
			if (combatToggle == ToggleKeyChord.Result.TRIGGERED) send(ClassicControlRequestToServer.TOGGLE_COMBAT);
			return;
		}
		if (event.getAction() != GLFW.GLFW_PRESS) return;
		boolean standardCastSent = false;
		while (CAST_NEXT_SPELL.consumeClick()) {
			CombatFlightCameraClient.notifyCombatAim(minecraft.player);
			SpellTargetLockClient.commitCastLock();
			send(ClassicControlRequestToServer.CAST_NEXT_SPELL);
			standardCastSent = true;
		}
		if (configuredSpellKeysEnabled() && !standardCastSent && ControlKey.CLASSIC_NEXT_SPELL.matches(event)) {
			CombatFlightCameraClient.notifyCombatAim(minecraft.player);
			SpellTargetLockClient.commitCastLock();
			send(ClassicControlRequestToServer.CAST_NEXT_SPELL);
		}
	}

	public static void tick() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null) {
			COMBAT_TOGGLE.reset();
			nonSpellHeldSent = false;
			lowSpeedSent = false;
			focusRefresh = 0;
			setEnabled(false, ClassicControlSyncToClient.NOTICE_NONE);
			return;
		}
		if (minecraft.screen != null || !minecraft.isWindowActive()) COMBAT_TOGGLE.reset();
		else COMBAT_TOGGLE.releaseIfUp(key -> InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key));
		boolean lowSpeed = isLowSpeedActive();
		if (lowSpeed != lowSpeedSent || lowSpeed && --focusRefresh <= 0) {
			lowSpeedSent = lowSpeed;
			focusRefresh = ClassicControlRequestToServer.FOCUS_REFRESH_TICKS;
			send(lowSpeed ? ClassicControlRequestToServer.FOCUS_ON
					: ClassicControlRequestToServer.FOCUS_OFF);
		}
		boolean held = minecraft.screen == null && minecraft.isWindowActive()
				&& (FIRE_NON_SPELL.isDown()
				|| configuredSpellKeysEnabled() && ControlKey.CLASSIC_NON_SPELL.isDown(minecraft));
		if (held == nonSpellHeldSent) return;
		nonSpellHeldSent = held;
		if (held) {
			CombatFlightCameraClient.notifyCombatAim(minecraft.player);
			SpellTargetLockClient.commitCastLock();
		}
		send(held ? ClassicControlRequestToServer.NON_SPELL_ON
				: ClassicControlRequestToServer.NON_SPELL_OFF);
	}

	private static boolean isLowSpeedActive() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.screen != null || !minecraft.isWindowActive()
				|| !ClassicControlService.canUseFocus(minecraft.player, enabled)) return false;
		if (CombatFlightClient.usesManualFlight(minecraft.player)) {
			return CombatFlightClient.isLowSpeed(minecraft, minecraft.player);
		}
		return isFocusHeld();
	}

	public static void applyMovement(MovementInputUpdateEvent event) {
		if (dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion.controls(event.getEntity())) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == event.getEntity() && CombatFlightClient.usesManualFlight(minecraft.player)) {
			if (minecraft.screen == null) CombatFlightClient.applyKeyboardInput(minecraft, event.getInput());
			return;
		}
		if (!enabled || minecraft.player == null || event.getEntity() != minecraft.player
				|| minecraft.screen != null) return;
		boolean focused = ControlKey.FOCUS.isDown(minecraft);
		float existingForward = event.getInput().forwardImpulse;
		float existingLeft = event.getInput().leftImpulse;
		if (focused && event.getInput().shiftKeyDown) {
			// KeyboardInput has already applied vanilla's sneak factor before Forge
			// publishes this event. Undo it so the configured value is the true
			// high-to-low speed ratio.
			existingForward /= 0.3f;
			existingLeft /= 0.3f;
		}
		float forward = clampInput(existingForward
				+ axis(minecraft, ControlKey.FORWARD, ControlKey.BACKWARD));
		float left = clampInput(existingLeft
				+ axis(minecraft, ControlKey.LEFT, ControlKey.RIGHT));
		float speedScale = focused
				? VANILLA_SPRINT_SPEED_MULTIPLIER * YHModConfig.CLIENT.classicControlLowSpeedMultiplier.get().floatValue()
				: 1;
		event.getInput().forwardImpulse = forward * speedScale;
		event.getInput().leftImpulse = left * speedScale;
		event.getInput().shiftKeyDown = ControlKey.DESCEND.isDown(minecraft);
		event.getInput().jumping |= ControlKey.ASCEND.isDown(minecraft);
		event.getEntity().setSprinting(!focused && Math.abs(forward) + Math.abs(left) > 0.01f);
	}

	public static boolean isFocusHeld() {
		Minecraft minecraft = Minecraft.getInstance();
		return enabled && minecraft.player != null && minecraft.screen == null
				&& ControlKey.FOCUS.isDown(minecraft);
	}

	public static boolean isDirectionalKeyHeld() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.player != null && minecraft.screen == null
				&& (enabled || CombatFlightClient.usesManualFlight(minecraft.player)) && isArrowHeld(minecraft);
	}

	static boolean isArrowHeld(Minecraft minecraft) {
		return ControlKey.FORWARD.isDown(minecraft) || ControlKey.BACKWARD.isDown(minecraft)
				|| ControlKey.LEFT.isDown(minecraft) || ControlKey.RIGHT.isDown(minecraft);
	}

	static boolean isClassicLiftHeld(Minecraft minecraft) {
		return ControlKey.ASCEND.isDown(minecraft) || ControlKey.DESCEND.isDown(minecraft);
	}

	static void applyFlightInput(Minecraft minecraft, Input input, boolean automatic) {
		input.forwardImpulse = axis(minecraft, ControlKey.FORWARD, ControlKey.BACKWARD);
		input.leftImpulse = axis(minecraft, ControlKey.LEFT, ControlKey.RIGHT);
		input.shiftKeyDown = ControlKey.DESCEND.isDown(minecraft);
		input.jumping = ControlKey.ASCEND.isDown(minecraft) || automatic && input.jumping && !isArrowHeld(minecraft);
	}

	public static boolean shouldRenderFocusHitbox() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.screen != null || minecraft.options.hideGui) return false;
		if (CombatFlightGlideClient.isBoosting()) return false;
		// Camera mods can detach the actual view while leaving CameraType at first person.
		var camera = minecraft.gameRenderer.getMainCamera();
		if (!camera.isDetached() && camera.getEntity() == minecraft.player) return false;
		if (CombatFlightClient.usesManualFlight(minecraft.player)) {
			return CombatFlightClient.isLowSpeed(minecraft, minecraft.player);
		}
		return isFocusHeld();
	}

	public static boolean isEnabled() {
		return enabled;
	}

	static boolean configuredSpellKeysEnabled() {
		Minecraft minecraft = Minecraft.getInstance();
		boolean classic = enabled;
		if (minecraft != null && CombatFlightClient.usesManualFlight(minecraft.player)) {
			classic = CombatFlightClient.hasKeyboardLayoutOverride()
					? CombatFlightClient.isClassicLayout() : enabled || isArrowHeld(minecraft);
		}
		return classic || !YHModConfig.CLIENT.classicControlSpellKeysOnlyInClassic.get();
	}

	static boolean isFlightFocusKeyHeld(Minecraft minecraft) {
		return ControlKey.FOCUS.isDown(minecraft);
	}

	public static Component combatToggleHint() {
		return YHLangData.STG_TOGGLE_KEY_TIP.get(
				ControlKey.COMBAT_MODIFIER.displayName(), ControlKey.COMBAT_TOGGLE.displayName());
	}

	public static Component duelConfirmHint(String opponent) {
		return YHLangData.PVP_DUEL_CONFIRM.get(opponent,
				ControlKey.COMBAT_MODIFIER.displayName(), ControlKey.COMBAT_TOGGLE.displayName());
	}

	private static float axis(Minecraft minecraft, ControlKey positiveKey, ControlKey negativeKey) {
		return (positiveKey.isDown(minecraft) ? 1 : 0) - (negativeKey.isDown(minecraft) ? 1 : 0);
	}

	private static float clampInput(float value) {
		return Math.max(-1, Math.min(1, value));
	}

	private static void send(int action) {
		YoukaisHomecoming.HANDLER.toServer(new ClassicControlRequestToServer(action));
	}

	private enum ControlKey {
		FORWARD(() -> YHModConfig.CLIENT.classicControlForwardKey),
		BACKWARD(() -> YHModConfig.CLIENT.classicControlBackwardKey),
		LEFT(() -> YHModConfig.CLIENT.classicControlLeftKey),
		RIGHT(() -> YHModConfig.CLIENT.classicControlRightKey),
		ASCEND(() -> YHModConfig.CLIENT.classicControlAscendKey),
		DESCEND(() -> YHModConfig.CLIENT.classicControlDescendKey),
		FOCUS(() -> YHModConfig.CLIENT.classicControlFocusKey),
		CLASSIC_NON_SPELL(() -> YHModConfig.CLIENT.classicControlNonSpellKey),
		CLASSIC_NEXT_SPELL(() -> YHModConfig.CLIENT.classicControlNextSpellKey),
		COMBAT_MODIFIER(() -> YHModConfig.CLIENT.danmakuCombatModifierKey),
		COMBAT_TOGGLE(() -> YHModConfig.CLIENT.danmakuCombatToggleKey);

		private final Supplier<ForgeConfigSpec.ConfigValue<String>> configuredKey;

		ControlKey(Supplier<ForgeConfigSpec.ConfigValue<String>> configuredKey) {
			this.configuredKey = configuredKey;
		}

		private InputConstants.Key key() {
			var config = configuredKey.get();
			try {
				InputConstants.Key key = InputConstants.getKey(config.get());
				if (key.getType() == InputConstants.Type.KEYSYM && key.getValue() != GLFW.GLFW_KEY_UNKNOWN) return key;
			} catch (IllegalArgumentException ignored) {
			}
			return InputConstants.getKey(config.getDefault());
		}

		private Component displayName() {
			return key().getDisplayName();
		}

		private boolean isDown(Minecraft minecraft) {
			return InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key().getValue());
		}

		private boolean matches(InputEvent.Key event) {
			return event.getKey() == key().getValue();
		}
	}
}
