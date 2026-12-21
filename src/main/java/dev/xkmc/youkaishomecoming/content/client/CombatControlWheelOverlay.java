package dev.xkmc.youkaishomecoming.content.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightCameraClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatMouseMovementClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode;
import dev.xkmc.youkaishomecoming.content.client.DiamondWheel.Slot;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Dedicated danmaku-combat camera preset switch (default F5).
 * Short tap toggles between the built-in dynamic third-person flight camera and first person.
 * Holding the key (or dragging the mouse while held) opens the five-slot preset wheel.
 */
@OnlyIn(Dist.CLIENT)
public final class CombatControlWheelOverlay {

	public enum Preset {
		LEFT(MouseMovementMode.HORIZONTAL, "overhead", YHLangData.COMBAT_WHEEL_CLASSIC_H),
		RIGHT(MouseMovementMode.VERTICAL, "chase", YHLangData.COMBAT_WHEEL_CLASSIC_V),
		UP(MouseMovementMode.OFF, "overhead", YHLangData.COMBAT_WHEEL_CLASSIC_H),
		DOWN(MouseMovementMode.OFF, "first_person", YHLangData.COMBAT_WHEEL_MODERN),
		CENTER(MouseMovementMode.OFF, "dynamic", YHLangData.COMBAT_WHEEL_DEFAULT_CAMERA);

		private final MouseMovementMode mouse;
		private final ResourceLocation camera;
		private final YHLangData cameraLabel;

		Preset(MouseMovementMode mouse, String camera, YHLangData cameraLabel) {
			this.mouse = mouse;
			this.camera = new ResourceLocation("youkaishomecoming", camera);
			this.cameraLabel = cameraLabel;
		}

		public MouseMovementMode mouseMode() {
			return mouse;
		}

		public ResourceLocation cameraPreset() {
			return camera;
		}

		private boolean active() {
			return camera.equals(CombatFlightClient.cameraPreset())
					&& mouse == CombatMouseMovementClient.getFlightMode();
		}
	}

	private static final KeyMapping WHEEL_KEY = new KeyMapping(
			"key.youkaishomecoming.combat_control_wheel",
			KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_F5,
			"key.categories.youkaishomecoming"
	);

	private static final float CURSOR_MAX_RADIUS = 44.0f;
	private static final float CURSOR_SENSITIVITY = 0.28f;
	private static final long HOLD_OPEN_NANOS = 180_000_000L;
	private static final float DRAG_OPEN_RADIUS = 8.0f;

	private static boolean keyHeld;
	private static long pressStartedNanos;
	private static boolean open;
	private static float cursorX;
	private static float cursorY;
	private static Preset hovered = Preset.CENTER;

	private CombatControlWheelOverlay() {}

	public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
		event.register(WHEEL_KEY);
	}

	public static boolean isOpen() {
		return open;
	}

	public static boolean isSelecting(@Nullable Player player) {
		Minecraft mc = Minecraft.getInstance();
		return allowed(mc, player) && isWheelKeyDown(mc);
	}

	/**
	 * True when vanilla F5 perspective cycling should be suppressed so combat flight camera
	 * presets own the key exclusively.
	 */
	public static boolean capturesPerspectiveKey(@Nullable Minecraft mc) {
		if (mc == null || !allowed(mc, mc.player)) return false;
		return WHEEL_KEY.getKey().equals(mc.options.keyTogglePerspective.getKey());
	}

	private static boolean allowed(Minecraft mc, @Nullable Player player) {
		return CombatFlightClient.isActiveInCombat(player) && mc.screen == null && !mc.isPaused()
				&& !mc.options.hideGui && mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed()
				&& !isCmdCamFollowChord(mc);
	}

	private static boolean isWheelKeyDown(Minecraft mc) {
		if (isCmdCamFollowChord(mc)) return false;
		if (WHEEL_KEY.isDown()) return true;
		if (mc.getWindow() == null || !WHEEL_KEY.isConflictContextAndModifierActive()) return false;
		InputConstants.Key binding = WHEEL_KEY.getKey();
		int code = binding.getValue();
		if (code == GLFW.GLFW_KEY_UNKNOWN) return false;
		long handle = mc.getWindow().getWindow();
		if (binding.getType() == InputConstants.Type.KEYSYM) {
			return InputConstants.isKeyDown(handle, code);
		}
		if (binding.getType() == InputConstants.Type.MOUSE) {
			return GLFW.glfwGetMouseButton(handle, code) == GLFW.GLFW_PRESS;
		}
		return false;
	}

	/** CMDCam owns physical Shift+F5. YH must not consume the same chord. */
	private static boolean isCmdCamFollowChord(@Nullable Minecraft mc) {
		if (mc == null || mc.getWindow() == null) return false;
		InputConstants.Key binding = WHEEL_KEY.getKey();
		if (binding.getType() != InputConstants.Type.KEYSYM
				|| binding.getValue() != GLFW.GLFW_KEY_F5) return false;
		long window = mc.getWindow().getWindow();
		return InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_SHIFT)
				|| InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_SHIFT);
	}

	public static boolean handleMouseDelta(double deltaX, double deltaY) {
		Minecraft mc = Minecraft.getInstance();
		if (!keyHeld) {
			if (!isSelecting(mc.player)) return false;
			beginHold();
		}
		if (!isWheelKeyDown(mc)) return open;
		cursorX += (float) (deltaX * CURSOR_SENSITIVITY);
		// MouseHandler applies look inversion before calling this hook.
		cursorY += (float) ((mc.options.invertYMouse().get() ? -deltaY : deltaY) * CURSOR_SENSITIVITY);
		float length = (float) Math.hypot(cursorX, cursorY);
		if (length > CURSOR_MAX_RADIUS) {
			cursorX = cursorX / length * CURSOR_MAX_RADIUS;
			cursorY = cursorY / length * CURSOR_MAX_RADIUS;
		}
		if (!open && (length >= DRAG_OPEN_RADIUS || Util.getNanos() - pressStartedNanos >= HOLD_OPEN_NANOS)) {
			open = true;
		}
		hovered = presetAt(cursorX, cursorY);
		return true;
	}

	private static void beginHold() {
		keyHeld = true;
		pressStartedNanos = Util.getNanos();
		open = false;
		cursorX = 0f;
		cursorY = 0f;
		hovered = Preset.CENTER;
	}

	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		boolean allowed = allowed(mc, mc.player);
		boolean down = allowed && isWheelKeyDown(mc);
		boolean clicked = false;
		while (WHEEL_KEY.consumeClick()) {
			clicked = true;
		}
		if (down) {
			if (!keyHeld) {
				beginHold();
			} else if (!open && Util.getNanos() - pressStartedNanos >= HOLD_OPEN_NANOS) {
				open = true;
			}
		} else if (keyHeld) {
			boolean wasOpen = open;
			Preset selected = hovered;
			reset();
			if (allowed) {
				if (wasOpen) {
					select(Slot.valueOf(selected.name()));
				} else {
					select(nextQuickToggleSlot(activeSlot()));
				}
			}
		} else if (allowed && clicked) {
			// Preserve a short tap whose press and release both happened between two client ticks.
			select(nextQuickToggleSlot(activeSlot()));
		}
	}

	/** Short-tap F5 toggles between the built-in dynamic camera (CENTER) and first person (DOWN). */
	public static Slot nextQuickToggleSlot(@Nullable Slot current) {
		return current == Slot.CENTER ? Slot.DOWN : Slot.CENTER;
	}

	public static void reset() {
		keyHeld = false;
		pressStartedNanos = 0L;
		open = false;
		cursorX = 0f;
		cursorY = 0f;
		hovered = Preset.CENTER;
	}

	public static Preset presetAt(float x, float y) {
		return Preset.valueOf(DiamondWheel.slotAt(x, y, DiamondWheel.CENTER_RADIUS).name());
	}

	@Nullable
	public static Slot activeSlot() {
		Minecraft mc = Minecraft.getInstance();
		if (!CombatFlightClient.isActiveInCombat(mc.player)) return null;
		for (Preset preset : Preset.values()) {
			if (preset.active()) return Slot.valueOf(preset.name());
		}
		if (CombatFlightClient.cameraPreset() == null && CombatMouseMovementClient.getFlightMode() == MouseMovementMode.OFF) {
			if (CombatFlightCameraClient.isBuiltInCameraActive() || CombatFlightCameraClient.wantsBuiltInCamera(mc)) {
				return Slot.CENTER;
			}
			var camera = mc.gameRenderer.getMainCamera();
			if (mc.options.getCameraType().isFirstPerson() && !camera.isDetached() && camera.getEntity() == mc.player) {
				return Slot.DOWN;
			}
		}
		return null;
	}

	public static boolean select(Slot slot) {
		if (slot == null || !CombatFlightClient.isActiveInCombat(Minecraft.getInstance().player)) return false;
		var preset = Preset.valueOf(slot.name());
		CombatFlightClient.applyPreset(preset.mouse, null, preset.camera);
		return true;
	}

	public static void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
		if (!open) return;
		Minecraft mc = Minecraft.getInstance();
		if (!allowed(mc, mc.player)) return;

		float cx = width * 0.5f;
		float cy = height * 0.5f;
		float ringRadius = 42.0f;

		graphics.flush();
		gui.setupOverlayRenderState(true, false);
		VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.guiOverlay());
		Matrix4f pose = graphics.pose().last().pose();

		DiamondWheel.drawFrame(buffer, pose, cx, cy, 1);
		Slot active = activeSlot();
		for (Slot slot : Slot.values()) {
			DiamondWheel.drawSlot(buffer, pose, cx, cy, 1, slot, hovered.name().equals(slot.name()), slot == active);
		}

		if (Math.hypot(cursorX, cursorY) > 2.0f) {
			SpellTargetMarkerRenderer.drawSegment(buffer, pose, cx, cy, cx + cursorX, cy + cursorY, 1.0f, 0xCCF4CA64);
		}
		SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, cx + cursorX, cy + cursorY, 2.5f, 0xFFF4CA64);

		graphics.flush();

		Font font = gui.getFont();
		drawCenteredLabel(graphics, font, Preset.UP.cameraLabel.get(), cx, cy - ringRadius - 20.0f, hovered == Preset.UP);
		drawSideLabel(graphics, font, Preset.LEFT.cameraLabel.get(), cx - ringRadius - 16.0f, cy - 3.5f, true, hovered == Preset.LEFT);
		drawSideLabel(graphics, font, Preset.RIGHT.cameraLabel.get(), cx + ringRadius + 16.0f, cy - 3.5f, false, hovered == Preset.RIGHT);
		drawCenteredLabel(graphics, font, Preset.DOWN.cameraLabel.get(), cx, cy + ringRadius + 14.0f, hovered == Preset.DOWN);
		Component preview = YHLangData.COMBAT_WHEEL_FLIGHT_SUMMARY.get(mouseLabel(hovered.mouse), hovered.cameraLabel.get());
		drawCenteredLabel(graphics, font, preview, cx, cy + ringRadius + 18.0f + font.lineHeight, true);
	}

	private static void drawCenteredLabel(GuiGraphics graphics, Font font, Component text, float x, float y, boolean selected) {
		drawLabel(graphics, font, text, x - font.width(text) * 0.5f, y, selected);
	}

	private static void drawSideLabel(GuiGraphics graphics, Font font, Component text, float anchorX, float y,
									  boolean alignRight, boolean selected) {
		drawLabel(graphics, font, text, alignRight ? anchorX - font.width(text) : anchorX, y, selected);
	}

	private static void drawLabel(GuiGraphics graphics, Font font, Component text, float x, float y, boolean selected) {
		int w = font.width(text);
		graphics.fill((int) (x - 4), (int) (y - 2), (int) (x + w + 4), (int) (y + font.lineHeight + 2),
				selected ? 0xCC1A1E2A : 0x8810141C);
		graphics.drawString(font, text, Mth.floor(x), Mth.floor(y), selected ? 0xFFF4CA64 : 0xCCDCE8F5, true);
	}

	private static Component mouseLabel(MouseMovementMode mouse) {
		return switch (mouse) {
			case OFF -> YHLangData.COMBAT_WHEEL_MOUSE_LOOK.get();
			case HORIZONTAL -> YHLangData.COMBAT_WHEEL_MOUSE_HORIZONTAL.get();
			case VERTICAL -> YHLangData.COMBAT_WHEEL_MOUSE_VERTICAL.get();
		};
	}
}
