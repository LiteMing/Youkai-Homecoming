package dev.xkmc.youkaishomecoming.content.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatMouseMovementClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/** Hold the wheel key, point at a manual combat flight preset, and release to select it. */
@OnlyIn(Dist.CLIENT)
public final class CombatControlWheelOverlay {

	public enum Preset {
		LEFT(-1, 0, MouseMovementMode.HORIZONTAL, "overhead", YHLangData.COMBAT_WHEEL_CLASSIC_H),
		RIGHT(1, 0, MouseMovementMode.VERTICAL, "chase", YHLangData.COMBAT_WHEEL_CLASSIC_V),
		UP(0, -1, MouseMovementMode.OFF, "chase", YHLangData.COMBAT_WHEEL_CLASSIC_V),
		DOWN(0, 1, MouseMovementMode.VERTICAL, "first_person", YHLangData.COMBAT_WHEEL_MODERN),
		CENTER(0, 0, MouseMovementMode.OFF, "first_person", YHLangData.COMBAT_WHEEL_DEFAULT_CAMERA);

		private final int column;
		private final int row;
		private final MouseMovementMode mouse;
		private final ResourceLocation camera;
		private final YHLangData cameraLabel;

		Preset(int column, int row, MouseMovementMode mouse, String camera, YHLangData cameraLabel) {
			this.column = column;
			this.row = row;
			this.mouse = mouse;
			this.camera = new ResourceLocation("youkaishomecoming", camera);
			this.cameraLabel = cameraLabel;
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
			GLFW.GLFW_KEY_LEFT_ALT,
			"key.categories.youkaishomecoming"
	);

	private static final Preset[] PRESETS = Preset.values();
	private static final float CURSOR_MAX_RADIUS = 44.0f;
	private static final float DEADZONE_RADIUS = 11.0f;
	private static final float CURSOR_SENSITIVITY = 0.28f;
	private static final int BUTTON_GAP = 6;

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

	public static boolean isSelecting(Player player) {
		return allowed(Minecraft.getInstance(), player) && WHEEL_KEY.isDown();
	}

	private static boolean allowed(Minecraft mc, Player player) {
		return CombatFlightClient.usesManualFlight(player) && mc.screen == null && !mc.isPaused()
				&& !mc.options.hideGui && mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed();
	}

	public static boolean handleMouseDelta(double deltaX, double deltaY) {
		Minecraft mc = Minecraft.getInstance();
		if (!open) {
			if (!isSelecting(mc.player)) return false;
			open = true;
		}
		if (!WHEEL_KEY.isDown()) return true;
		cursorX += (float) (deltaX * CURSOR_SENSITIVITY);
		// MouseHandler applies look inversion before calling this hook.
		cursorY += (float) ((mc.options.invertYMouse().get() ? -deltaY : deltaY) * CURSOR_SENSITIVITY);
		float length = (float) Math.hypot(cursorX, cursorY);
		if (length > CURSOR_MAX_RADIUS) {
			cursorX = cursorX / length * CURSOR_MAX_RADIUS;
			cursorY = cursorY / length * CURSOR_MAX_RADIUS;
		}
		hovered = presetAt(cursorX, cursorY);
		return true;
	}

	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		boolean allowed = allowed(mc, mc.player);
		boolean down = allowed && WHEEL_KEY.isDown();
		if (down) {
			open = true;
		} else if (open) {
			Preset selected = hovered;
			reset();
			if (allowed) CombatFlightClient.applyPreset(selected.mouse, null, selected.camera);
		}
	}

	public static void reset() {
		open = false;
		cursorX = 0f;
		cursorY = 0f;
		hovered = Preset.CENTER;
	}

	public static Preset presetAt(float x, float y) {
		if (Math.hypot(x, y) < DEADZONE_RADIUS) return Preset.CENTER;
		if (Math.abs(y) >= Math.abs(x)) return y < 0 ? Preset.UP : Preset.DOWN;
		return x < 0 ? Preset.LEFT : Preset.RIGHT;
	}

	public static void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
		if (!open) return;
		Minecraft mc = Minecraft.getInstance();
		if (!allowed(mc, mc.player)) return;
		Font font = gui.getFont();
		int buttonWidth = 0;
		for (Preset preset : PRESETS) {
			int labelWidth = Math.max(font.width(mouseLabel(preset.mouse)), font.width(preset.cameraLabel.get()));
			buttonWidth = Math.max(buttonWidth, labelWidth + 20);
		}
		buttonWidth = (buttonWidth + 1) & ~1;
		int buttonHeight = 2 * font.lineHeight + 10;
		int menuWidth = 3 * buttonWidth + 2 * BUTTON_GAP;
		int menuHeight = 3 * buttonHeight + 2 * BUTTON_GAP;
		float scale = Math.min(1, Math.min((width - 12f) / menuWidth, (height - 12f) / menuHeight));
		graphics.pose().pushPose();
		graphics.pose().translate(width * 0.5, height * 0.5, 0);
		graphics.pose().scale(scale, scale, 1);
		gui.setupOverlayRenderState(true, false);
		for (Preset preset : PRESETS) {
			drawButton(graphics, font, preset, buttonWidth, buttonHeight);
		}
		graphics.pose().popPose();
	}

	private static void drawButton(GuiGraphics graphics, Font font, Preset preset, int width, int height) {
		int centerX = preset.column * (width + BUTTON_GAP);
		int centerY = preset.row * (height + BUTTON_GAP);
		int x = centerX - width / 2;
		int y = centerY - height / 2;
		boolean selected = hovered == preset;
		boolean active = preset.active();
		int border = selected ? 0xF0F4CA64 : active ? 0xCC7CE8FF : 0x80697888;
		int foreground = selected ? 0xFFFFD77B : 0xFFE5EDF5;
		graphics.fill(x, y, x + width, y + height, selected ? 0xE62A2419 : 0xDF10141C);
		graphics.renderOutline(x, y, width, height, border);
		if (active) {
			var buffer = graphics.bufferSource().getBuffer(RenderType.guiOverlay());
			SpellTargetMarkerRenderer.drawSolidDiamond(buffer, graphics.pose().last().pose(),
					x + 5, y + 5, 2.0f, 0xFF7CE8FF);
			graphics.flush();
		}
		Component mouse = mouseLabel(preset.mouse);
		Component camera = preset.cameraLabel.get();
		graphics.drawString(font, mouse, centerX - font.width(mouse) / 2, y + 4, foreground, false);
		graphics.drawString(font, camera, centerX - font.width(camera) / 2, y + 6 + font.lineHeight, 0xFFB9C5D3, false);
	}

	public static Component flightModeLabel(MouseMovementMode mouse) {
		if (!CombatFlightClient.hasKeyboardLayoutOverride()) return mouseLabel(mouse);
		Component layout = CombatFlightClient.isClassicLayout()
				? YHLangData.COMBAT_WHEEL_LAYOUT_CLASSIC.get() : Component.literal("WASD");
		return YHLangData.COMBAT_WHEEL_FLIGHT_SUMMARY.get(mouseLabel(mouse), layout);
	}

	private static Component mouseLabel(MouseMovementMode mouse) {
		return switch (mouse) {
			case OFF -> YHLangData.COMBAT_WHEEL_MOUSE_LOOK.get();
			case HORIZONTAL -> YHLangData.COMBAT_WHEEL_MOUSE_HORIZONTAL.get();
			case VERTICAL -> YHLangData.COMBAT_WHEEL_MOUSE_VERTICAL.get();
		};
	}
}
