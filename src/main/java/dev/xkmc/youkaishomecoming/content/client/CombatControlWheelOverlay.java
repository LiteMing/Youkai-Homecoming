package dev.xkmc.youkaishomecoming.content.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/** Hold the wheel key, point at a manual combat flight preset, and release to select it. */
@OnlyIn(Dist.CLIENT)
public final class CombatControlWheelOverlay {

	public enum Preset {
		LEFT(MouseMovementMode.HORIZONTAL, "overhead", YHLangData.COMBAT_WHEEL_CLASSIC_H),
		RIGHT(MouseMovementMode.VERTICAL, "chase", YHLangData.COMBAT_WHEEL_CLASSIC_V),
		UP(MouseMovementMode.OFF, "overhead", YHLangData.COMBAT_WHEEL_CLASSIC_H),
		DOWN(MouseMovementMode.VERTICAL, "first_person", YHLangData.COMBAT_WHEEL_MODERN),
		CENTER(MouseMovementMode.OFF, "first_person", YHLangData.COMBAT_WHEEL_DEFAULT_CAMERA);

		private final MouseMovementMode mouse;
		private final ResourceLocation camera;
		private final YHLangData cameraLabel;

		Preset(MouseMovementMode mouse, String camera, YHLangData cameraLabel) {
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

	private static final float CURSOR_MAX_RADIUS = 44.0f;
	private static final float DEADZONE_RADIUS = 11.0f;
	private static final float CURSOR_SENSITIVITY = 0.28f;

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

		float cx = width * 0.5f;
		float cy = height * 0.5f;
		float ringRadius = 42.0f;

		graphics.flush();
		gui.setupOverlayRenderState(true, false);
		VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.guiOverlay());
		Matrix4f pose = graphics.pose().last().pose();

		SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, cx, cy, ringRadius + 10.0f, 0x9910141C);
		SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, cx, cy, ringRadius + 10.0f, 1.1f, 0x77DCE8F5);
		SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, cx, cy, DEADZONE_RADIUS, 0.9f, 0x55DCE8F5);
		float d = (ringRadius + 10.0f) * 0.5f;
		SpellTargetMarkerRenderer.drawSegment(buffer, pose, cx - d, cy - d, cx + d, cy + d, 0.8f, 0x44DCE8F5);
		SpellTargetMarkerRenderer.drawSegment(buffer, pose, cx + d, cy - d, cx - d, cy + d, 0.8f, 0x44DCE8F5);

		drawNode(buffer, pose, cx, cy - 29.0f, Preset.UP);
		drawNode(buffer, pose, cx - 30.0f, cy, Preset.LEFT);
		drawNode(buffer, pose, cx + 30.0f, cy, Preset.RIGHT);
		drawNode(buffer, pose, cx, cy + 29.0f, Preset.DOWN);
		drawNode(buffer, pose, cx, cy, Preset.CENTER);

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

	private static void drawNode(VertexConsumer buffer, Matrix4f pose, float x, float y, Preset preset) {
		if (hovered == preset) {
			SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, x, y, 7.0f, 0xE6F4CA64);
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 10.0f, 1.0f, 0xCCF4CA64);
		} else if (preset.active()) {
			SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, x, y, 4.5f, 0xCC7CE8FF);
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 7.0f, 0.9f, 0x88DCE8F5);
		} else {
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 5.0f, 1.0f, 0x88DCE8F5);
		}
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
