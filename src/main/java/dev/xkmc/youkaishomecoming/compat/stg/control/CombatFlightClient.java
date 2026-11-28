package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.youkaishomecoming.compat.stg.event.CombatFlightCameraPresetEvent;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay;
import dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import org.jetbrains.annotations.Nullable;

public final class CombatFlightClient {

	@Nullable private static Boolean classicLayoutOverride;
	@Nullable private static ResourceLocation cameraPreset;
	@Nullable private static ResourceLocation effectiveCameraPreset;

	private CombatFlightClient() {}

	public static boolean isFlyingInCombat(@Nullable Player player) {
		return player instanceof LocalPlayer && player.getAbilities().flying && !player.onGround()
				&& PlayerRouteMotion.eligible(player) && GrazeCapability.HOLDER.get(player).isInDanmakuCombat();
	}

	public static boolean usesManualFlight(@Nullable Player player) {
		return isFlyingInCombat(player) && !PlayerRouteMotion.controls(player)
				&& !PlayerRouteMotion.spellOwnsMovement(player);
	}

	public static boolean isClassicLayout() {
		Minecraft mc = Minecraft.getInstance();
		if (classicLayoutOverride != null) return classicLayoutOverride;
		return mc != null && usesManualFlight(mc.player)
				? isClassicLayout(mc, mc.player.input) : ClassicControlClient.isEnabled();
	}

	private static boolean isClassicLayout(Minecraft mc, Input input) {
		if (classicLayoutOverride != null) return classicLayoutOverride;
		// Forge input flags also reflect camera scripts that consume WASD while panning.
		boolean wasdHeld = input.up || input.down || input.left || input.right;
		return CombatFlightMotion.usesClassicKeys(ClassicControlClient.isArrowHeld(mc), wasdHeld,
				ClassicControlClient.isClassicLiftHeld(mc), CombatMouseMovementClient.getFlightMode() != MouseMovementMode.OFF);
	}

	public static boolean hasKeyboardLayoutOverride() {
		return classicLayoutOverride != null;
	}

	public static void setClassicLayout(@Nullable Boolean classic) {
		classicLayoutOverride = classic;
	}

	static void applyKeyboardInput(Minecraft mc, Input input) {
		if (isClassicLayout(mc, input)) {
			ClassicControlClient.applyFlightInput(mc, input, classicLayoutOverride == null);
		}
	}

	@Nullable
	public static ResourceLocation cameraPreset() {
		return isFlyingInCombat(Minecraft.getInstance().player) ? cameraPreset : null;
	}

	public static void setCameraPreset(@Nullable ResourceLocation preset) {
		cameraPreset = preset;
		publishCameraPreset();
	}

	public static void applyPreset(MouseMovementMode mouse, @Nullable Boolean classic, @Nullable ResourceLocation camera) {
		classicLayoutOverride = classic;
		cameraPreset = camera;
		CombatMouseMovementClient.setFlightMode(mouse);
		publishCameraPreset();
	}

	public static void tick() {
		publishCameraPreset();
	}

	public static void reset() {
		classicLayoutOverride = null;
		cameraPreset = null;
		publishCameraPreset();
	}

	private static void publishCameraPreset() {
		ResourceLocation next = cameraPreset();
		if (java.util.Objects.equals(next, effectiveCameraPreset)) return;
		ResourceLocation previous = effectiveCameraPreset;
		effectiveCameraPreset = next;
		MinecraftForge.EVENT_BUS.post(new CombatFlightCameraPresetEvent(previous, next));
	}

	public static Vec3 consumeMovement(LocalPlayer player) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen != null || !mc.isWindowActive()) {
			CombatMouseMovementClient.clearAccumulatedInput();
			return Vec3.ZERO;
		}
		boolean classic = isClassicLayout(mc, player.input);
		boolean modifierHeld = classic ? ClassicControlClient.isFlightFocusKeyHeld(mc) : mc.options.keySprint.isDown();
		double tier = CombatFlightMotion.speedTier(classic, modifierHeld);
		int vertical = (player.input.jumping ? 1 : 0) - (player.input.shiftKeyDown ? 1 : 0);
		Vec3 forward = CombatMouseMovementClient.getCameraHorizontalForward(mc, player);
		boolean verticalArrows = classic && CombatMouseMovementClient.getFlightMode() == MouseMovementMode.VERTICAL;
		Vec3 keyboard = CombatFlightMotion.keyboardInput(forward, player.input.forwardImpulse, player.input.leftImpulse,
				vertical, verticalArrows);
		Vec3 mouse = Vec3.ZERO;
		if (CombatControlWheelOverlay.isOpen() || CombatControlWheelOverlay.isSelecting(player)) {
			CombatMouseMovementClient.clearAccumulatedInput();
		} else {
			mouse = CombatMouseMovementClient.consumeFlightInput(mc, player);
		}
		return CombatFlightMotion.displacement(keyboard.add(mouse), player.getAbilities().getFlyingSpeed(),
				YHModConfig.COMMON.combatFlightSpeedMultiplier.get(), tier);
	}
}
