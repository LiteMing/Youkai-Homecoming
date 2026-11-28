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
		LEFT(-1, 0, MouseMovementMode.HORIZONTAL, "overhead", YHLangData.COMBAT_WHEEL_CLASSIC_H),
		RIGHT(1, 0, MouseMovementMode.VERTICAL, "chase", YHLangData.COMBAT_WHEEL_CLASSIC_V),
		UP(0, -1, MouseMovementMode.OFF, "overhead", YHLangData.COMBAT_WHEEL_CLASSIC_H),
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
	private static final int FRAME_RADIUS = 52;
	private static final int NODE_OFFSET = 32;
	private static final int LABEL_OFFSET = FRAME_RADIUS + 8;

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
		int labelWidth = 0;
		for (Preset preset : PRESETS) {
			labelWidth = Math.max(labelWidth, font.width(preset.cameraLabel.get()));
			labelWidth = Math.max(labelWidth, font.width(mouseLabel(preset.mouse)));
		}
		int halfWidth = LABEL_OFFSET + labelWidth + 8;
		int halfHeight = LABEL_OFFSET + 2 * font.lineHeight + 6;
		float scale = Math.min(1, Math.min(width * 0.5f / halfWidth, height * 0.5f / halfHeight));
		graphics.flush();
		gui.setupOverlayRenderState(true, false);
		graphics.pose().pushPose();
		graphics.pose().translate(width * 0.5, height * 0.5, 0);
		graphics.pose().scale(scale, scale, 1);

		VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.guiOverlay());
		Matrix4f pose = graphics.pose().last().pose();
		SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, 0, 0, FRAME_RADIUS, 0x9910141C);
		SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, 0, 0, FRAME_RADIUS, 1.1f, 0x77DCE8F5);
		float divider = FRAME_RADIUS * 0.5f;
		SpellTargetMarkerRenderer.drawSegment(buffer, pose, -divider, -divider, divider, divider, 0.8f, 0x44DCE8F5);
		SpellTargetMarkerRenderer.drawSegment(buffer, pose, divider, -divider, -divider, divider, 0.8f, 0x44DCE8F5);

		if (hovered != Preset.CENTER) {
			SpellTargetMarkerRenderer.drawSegment(buffer, pose, 0, 0, cursorX, cursorY, 1.0f, 0xCCF4CA64);
		}
		for (Preset preset : PRESETS) {
			drawNode(buffer, pose, preset);
		}
		if (hovered != Preset.CENTER) {
			SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, cursorX, cursorY, 2.5f, 0xFFF4CA64);
		}
		graphics.flush();
		for (Preset preset : PRESETS) {
			drawLabel(graphics, font, preset);
		}
		graphics.pose().popPose();
	}

	private static void drawNode(VertexConsumer buffer, Matrix4f pose, Preset preset) {
		float x = preset.column * NODE_OFFSET;
		float y = preset.row * NODE_OFFSET;
		if (hovered == preset) {
			SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, x, y, 7.0f, 0xE6F4CA64);
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 10.0f, 1.0f, 0xCCF4CA64);
		} else if (preset.active()) {
			SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, x, y, 4.5f, 0xCC7CE8FF);
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 7.0f, 0.9f, 0x88DCE8F5);
		} else {
			float radius = preset == Preset.CENTER ? DEADZONE_RADIUS : 5.0f;
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, radius, 1.0f, 0x88DCE8F5);
		}
	}

	private static void drawLabel(GuiGraphics graphics, Font font, Preset preset) {
		Component camera = preset.cameraLabel.get();
		int color = hovered == preset ? 0xFFF4CA64 : 0xFFE5EDF5;
		if (preset == Preset.CENTER) {
			graphics.drawString(font, camera, -font.width(camera) / 2, 13, color, true);
			return;
		}

		Component mouse = mouseLabel(preset.mouse);
		int mouseWidth = font.width(mouse);
		int cameraWidth = font.width(camera);
		int step = font.lineHeight + 2;
		int y = switch (preset) {
			case UP -> -LABEL_OFFSET - 2 * step;
			case DOWN -> LABEL_OFFSET;
			default -> -step;
		};
		graphics.drawString(font, mouse, labelX(preset, mouseWidth), y, color, true);
		graphics.drawString(font, camera, labelX(preset, cameraWidth), y + step, 0xFFB9C5D3, true);
	}

	private static int labelX(Preset preset, int textWidth) {
		return switch (preset) {
			case LEFT -> -LABEL_OFFSET - textWidth;
			case RIGHT -> LABEL_OFFSET;
			default -> -textWidth / 2;
		};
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
