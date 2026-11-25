package dev.xkmc.youkaishomecoming.content.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatMouseMovementClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Lightweight, non-pausing, zero-blur 4-way quick-switch diamond overlay for danmaku combat controls.
 * Hold Left Alt (remappable), flick mouse toward a quadrant, and release to switch immediately.
 */
@OnlyIn(Dist.CLIENT)
public final class CombatControlWheelOverlay {

	private enum Quadrant {
		NONE,
		TOP_MODERN,
		LEFT_CLASSIC_HORIZONTAL,
		RIGHT_CLASSIC_VERTICAL,
		BOTTOM_TOGGLE_MOUSE
	}

	private static final String KEY_CATEGORY = "key.categories.youkaishomecoming";
	private static final KeyMapping WHEEL_KEY = new KeyMapping(
			"key.youkaishomecoming.combat_control_wheel",
			KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_LEFT_ALT,
			KEY_CATEGORY
	);

	private static final float CURSOR_MAX_RADIUS = 44.0f;
	private static final float DEADZONE_RADIUS = 11.0f;
	private static final float CURSOR_SENSITIVITY = 0.28f;

	private static boolean open;
	private static float cursorX;
	private static float cursorY;
	private static Quadrant hovered = Quadrant.NONE;

	private CombatControlWheelOverlay() {
	}

	public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
		event.register(WHEEL_KEY);
	}

	public static boolean isOpen() {
		return open;
	}

	public static boolean handleMouseDelta(double deltaX, double deltaY) {
		if (!open) return false;
		Minecraft mc = Minecraft.getInstance();
		double dy = mc.options.invertYMouse().get() ? -deltaY : deltaY;
		cursorX += (float) (deltaX * CURSOR_SENSITIVITY);
		cursorY += (float) (dy * CURSOR_SENSITIVITY);
		float len = (float) Math.hypot(cursorX, cursorY);
		if (len > CURSOR_MAX_RADIUS) {
			cursorX = cursorX / len * CURSOR_MAX_RADIUS;
			cursorY = cursorY / len * CURSOR_MAX_RADIUS;
		}
		hovered = resolveQuadrant(cursorX, cursorY);
		return true;
	}

	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		boolean allowed = SpellTargetLockClient.isCombatActive(mc.player, mc)
				&& mc.screen == null && !mc.isPaused() && mc.isWindowActive()
				&& mc.mouseHandler.isMouseGrabbed();
		boolean down = allowed && WHEEL_KEY.isDown();

		if (down && !open) {
			open = true;
			cursorX = 0f;
			cursorY = 0f;
			hovered = Quadrant.NONE;
		} else if (!down && open) {
			Quadrant selected = hovered;
			open = false;
			cursorX = 0f;
			cursorY = 0f;
			hovered = Quadrant.NONE;
			if (allowed && selected != Quadrant.NONE) {
				applySelection(selected);
			}
		}
	}

	public static void reset() {
		open = false;
		cursorX = 0f;
		cursorY = 0f;
		hovered = Quadrant.NONE;
	}

	private static Quadrant resolveQuadrant(float x, float y) {
		if (Math.hypot(x, y) < DEADZONE_RADIUS) return Quadrant.NONE;
		if (Math.abs(y) >= Math.abs(x)) {
			return y < 0 ? Quadrant.TOP_MODERN : Quadrant.BOTTOM_TOGGLE_MOUSE;
		}
		return x < 0 ? Quadrant.LEFT_CLASSIC_HORIZONTAL : Quadrant.RIGHT_CLASSIC_VERTICAL;
	}

	private static void applySelection(Quadrant choice) {
		switch (choice) {
			case TOP_MODERN -> {
				CombatMouseMovementClient.setPendingClassicMode(null);
				if (ClassicControlClient.isEnabled()) {
					ClassicControlClient.requestClassicMode(false);
				}
				CombatMouseMovementClient.setMode(MouseMovementMode.OFF, true);
			}
			case LEFT_CLASSIC_HORIZONTAL -> {
				if (ClassicControlClient.isEnabled()) {
					CombatMouseMovementClient.setMode(MouseMovementMode.HORIZONTAL, true);
				} else {
					CombatMouseMovementClient.setPendingClassicMode(MouseMovementMode.HORIZONTAL);
					ClassicControlClient.requestClassicMode(true);
				}
			}
			case RIGHT_CLASSIC_VERTICAL -> {
				if (ClassicControlClient.isEnabled()) {
					CombatMouseMovementClient.setMode(MouseMovementMode.VERTICAL, true);
				} else {
					CombatMouseMovementClient.setPendingClassicMode(MouseMovementMode.VERTICAL);
					ClassicControlClient.requestClassicMode(true);
				}
			}
			case BOTTOM_TOGGLE_MOUSE -> CombatMouseMovementClient.toggleOnOff(true);
			default -> {
			}
		}
	}

	public static void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
		if (!open) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui || mc.screen != null || !SpellTargetLockClient.isCombatActive(mc.player, mc)) return;

		float cx = width * 0.5f;
		float cy = height * 0.5f;
		float ringRadius = 52.0f;

		graphics.flush();
		gui.setupOverlayRenderState(true, false);
		VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.guiOverlay());
		Matrix4f pose = graphics.pose().last().pose();

		// Subtle flat dark diamond backing (no full-screen blur or dim)
		SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, cx, cy, ringRadius + 10.0f, 0x9910141C);
		SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, cx, cy, ringRadius + 10.0f, 1.1f, 0x77DCE8F5);
		SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, cx, cy, DEADZONE_RADIUS, 0.9f, 0x55DCE8F5);

		// Diagonal quadrant dividers
		float d = (ringRadius + 10.0f) * 0.5f;
		SpellTargetMarkerRenderer.drawSegment(buffer, pose, cx - d, cy - d, cx + d, cy + d, 0.8f, 0x44DCE8F5);
		SpellTargetMarkerRenderer.drawSegment(buffer, pose, cx + d, cy - d, cx - d, cy + d, 0.8f, 0x44DCE8F5);

		// 4 quadrant nodes
		drawNode(buffer, pose, cx, cy - 33.0f, hovered == Quadrant.TOP_MODERN, !ClassicControlClient.isEnabled());
		drawNode(buffer, pose, cx - 35.0f, cy, hovered == Quadrant.LEFT_CLASSIC_HORIZONTAL,
				ClassicControlClient.isEnabled() && CombatMouseMovementClient.getRequestedMode() == MouseMovementMode.HORIZONTAL);
		drawNode(buffer, pose, cx + 35.0f, cy, hovered == Quadrant.RIGHT_CLASSIC_VERTICAL,
				ClassicControlClient.isEnabled() && CombatMouseMovementClient.getRequestedMode() == MouseMovementMode.VERTICAL);
		drawNode(buffer, pose, cx, cy + 33.0f, hovered == Quadrant.BOTTOM_TOGGLE_MOUSE,
				CombatMouseMovementClient.getRequestedMode() != MouseMovementMode.OFF);

		// Flick indicator line + cursor micro-diamond
		float clen = (float) Math.hypot(cursorX, cursorY);
		if (clen > 2.0f) {
			SpellTargetMarkerRenderer.drawSegment(buffer, pose, cx, cy, cx + cursorX, cy + cursorY, 1.0f, 0xCCF4CA64);
		}
		SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, cx + cursorX, cy + cursorY, 2.5f, 0xFFF4CA64);

		graphics.flush();

		Font font = gui.getFont();
		drawCenteredLabel(graphics, font, YHLangData.COMBAT_WHEEL_MODERN.get(), cx, cy - ringRadius - 20.0f,
				hovered == Quadrant.TOP_MODERN);
		drawSideLabel(graphics, font, YHLangData.COMBAT_WHEEL_CLASSIC_H.get(), cx - ringRadius - 16.0f, cy - 3.5f,
				true, hovered == Quadrant.LEFT_CLASSIC_HORIZONTAL);
		drawSideLabel(graphics, font, YHLangData.COMBAT_WHEEL_CLASSIC_V.get(), cx + ringRadius + 16.0f, cy - 3.5f,
				false, hovered == Quadrant.RIGHT_CLASSIC_VERTICAL);
		drawCenteredLabel(graphics, font, YHLangData.COMBAT_WHEEL_TOGGLE_MOUSE.get(), cx, cy + ringRadius + 14.0f,
				hovered == Quadrant.BOTTOM_TOGGLE_MOUSE);
	}

	private static void drawNode(VertexConsumer buffer, Matrix4f pose, float x, float y, boolean selected, boolean active) {
		if (selected) {
			SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, x, y, 7.0f, 0xE6F4CA64);
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 10.0f, 1.0f, 0xCCF4CA64);
		} else if (active) {
			SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, x, y, 4.5f, 0xCC7CE8FF);
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 7.0f, 0.9f, 0x88DCE8F5);
		} else {
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 5.0f, 1.0f, 0x88DCE8F5);
		}
	}

	private static void drawCenteredLabel(GuiGraphics graphics, Font font, Component text, float x, float y, boolean selected) {
		int color = selected ? 0xFFF4CA64 : 0xCCDCE8F5;
		int w = font.width(text);
		graphics.fill((int) (x - w * 0.5f - 4), (int) (y - 2), (int) (x + w * 0.5f + 4), (int) (y + font.lineHeight + 2),
				selected ? 0xCC1A1E2A : 0x8810141C);
		graphics.drawString(font, text, Mth.floor(x - w * 0.5f), Mth.floor(y), color, true);
	}

	private static void drawSideLabel(GuiGraphics graphics, Font font, Component text, float anchorX, float y,
									  boolean alignRight, boolean selected) {
		int color = selected ? 0xFFF4CA64 : 0xCCDCE8F5;
		int w = font.width(text);
		float drawX = alignRight ? anchorX - w : anchorX;
		graphics.fill((int) (drawX - 4), (int) (y - 2), (int) (drawX + w + 4), (int) (y + font.lineHeight + 2),
				selected ? 0xCC1A1E2A : 0x8810141C);
		graphics.drawString(font, text, Mth.floor(drawX), Mth.floor(y), color, true);
	}
}
