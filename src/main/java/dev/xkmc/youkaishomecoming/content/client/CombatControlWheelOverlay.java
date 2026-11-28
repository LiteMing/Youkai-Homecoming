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
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Hold the wheel key, point at a manual combat flight preset, and release to select it.
 */
@OnlyIn(Dist.CLIENT)
public final class CombatControlWheelOverlay {

	private enum Quadrant {
		NONE(null, null, false, null),
		FIRST_PERSON(YHLangData.COMBAT_WHEEL_MODERN, MouseMovementMode.OFF, false, "first_person"),
		OVERHEAD(YHLangData.COMBAT_WHEEL_CLASSIC_H, MouseMovementMode.HORIZONTAL, true, "overhead"),
		CHASE(YHLangData.COMBAT_WHEEL_CLASSIC_V, MouseMovementMode.VERTICAL, false, "chase");

		final YHLangData label;
		final MouseMovementMode mouse;
		final boolean classic;
		final ResourceLocation camera;

		Quadrant(YHLangData label, MouseMovementMode mouse, boolean classic, String camera) {
			this.label = label;
			this.mouse = mouse;
			this.classic = classic;
			this.camera = camera == null ? null : new ResourceLocation("youkaishomecoming", camera);
		}

		boolean active() {
			return camera.equals(CombatFlightClient.cameraPreset())
					&& classic == CombatFlightClient.isClassicLayout()
					&& mouse == CombatMouseMovementClient.getFlightMode();
		}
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

	public static boolean isSelecting(Player player) {
		Minecraft mc = Minecraft.getInstance();
		return CombatFlightClient.usesManualFlight(player) && mc.screen == null && !mc.isPaused()
				&& mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed() && WHEEL_KEY.isDown();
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
		boolean allowed = CombatFlightClient.usesManualFlight(mc.player)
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
				CombatFlightClient.applyPreset(selected.mouse, selected.classic, selected.camera);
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
			return y < 0 ? Quadrant.FIRST_PERSON : Quadrant.NONE;
		}
		return x < 0 ? Quadrant.OVERHEAD : Quadrant.CHASE;
	}

	public static void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
		if (!open) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui || mc.screen != null || !CombatFlightClient.usesManualFlight(mc.player)) return;

		float cx = width * 0.5f;
		float cy = height * 0.5f;
		float ringRadius = 42.0f;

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

		drawNode(buffer, pose, cx, cy - 29.0f, hovered == Quadrant.FIRST_PERSON, Quadrant.FIRST_PERSON.active());
		drawNode(buffer, pose, cx - 30.0f, cy, hovered == Quadrant.OVERHEAD, Quadrant.OVERHEAD.active());
		drawNode(buffer, pose, cx + 30.0f, cy, hovered == Quadrant.CHASE, Quadrant.CHASE.active());

		// Flick indicator line + cursor micro-diamond
		float clen = (float) Math.hypot(cursorX, cursorY);
		if (clen > 2.0f) {
			SpellTargetMarkerRenderer.drawSegment(buffer, pose, cx, cy, cx + cursorX, cy + cursorY, 1.0f, 0xCCF4CA64);
		}
		SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, cx + cursorX, cy + cursorY, 2.5f, 0xFFF4CA64);

		graphics.flush();

		Font font = gui.getFont();
		drawCenteredLabel(graphics, font, Quadrant.FIRST_PERSON.label.get(), cx, cy - ringRadius - 20.0f,
				hovered == Quadrant.FIRST_PERSON);
		drawSideLabel(graphics, font, Quadrant.OVERHEAD.label.get(), cx - ringRadius - 16.0f, cy - 3.5f,
				true, hovered == Quadrant.OVERHEAD);
		drawSideLabel(graphics, font, Quadrant.CHASE.label.get(), cx + ringRadius + 16.0f, cy - 3.5f,
				false, hovered == Quadrant.CHASE);
		MouseMovementMode mouse = hovered == Quadrant.NONE ? CombatMouseMovementClient.getFlightMode() : hovered.mouse;
		boolean classic = hovered == Quadrant.NONE ? CombatFlightClient.isClassicLayout() : hovered.classic;
		drawCenteredLabel(graphics, font, flightModeLabel(mouse, classic), cx, cy + ringRadius + 14.0f, hovered != Quadrant.NONE);
	}

	public static Component flightModeLabel(MouseMovementMode mouse, boolean classic) {
		return YHLangData.COMBAT_WHEEL_FLIGHT_SUMMARY.get(switch (mouse) {
			case OFF -> YHLangData.COMBAT_WHEEL_MOUSE_LOOK.get();
			case HORIZONTAL -> YHLangData.COMBAT_WHEEL_MOUSE_HORIZONTAL.get();
			case VERTICAL -> YHLangData.COMBAT_WHEEL_MOUSE_VERTICAL.get();
		}, classic ? YHLangData.COMBAT_WHEEL_LAYOUT_CLASSIC.get() : Component.literal("WASD"));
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
