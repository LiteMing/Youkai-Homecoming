package dev.xkmc.youkaishomecoming.content.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.Locale;

/** Screen-space geometry shared by menus and HUD indicators. */
public final class DiamondWheel {

	public enum Slot {
		LEFT(-30, 0), RIGHT(30, 0), UP(0, -29), DOWN(0, 29), CENTER(0, 0);

		final int x;
		final int y;

		Slot(int x, int y) {
			this.x = x;
			this.y = y;
		}

		@Nullable
		public static Slot parse(@Nullable String name) {
			if (name == null) return null;
			try {
				return valueOf(name.toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException ignored) {
				return null;
			}
		}

		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	private static final Slot[] SLOTS = Slot.values();
	static final float RADIUS = 52.0f;
	static final float CENTER_RADIUS = 11.0f;

	private DiamondWheel() {}

	public static Slot slotAt(double x, double y, double centerRadius) {
		if (Math.hypot(x, y) < centerRadius) return Slot.CENTER;
		if (Math.abs(y) >= Math.abs(x)) return y < 0 ? Slot.UP : Slot.DOWN;
		return x < 0 ? Slot.LEFT : Slot.RIGHT;
	}

	/** Draw a five-slot indicator at GUI coordinates in the caller's current pose. */
	public static void draw(GuiGraphics graphics, float x, float y, float radius, @Nullable Slot active) {
		if (!(radius > 0) || !Float.isFinite(radius)) return;
		graphics.flush();
		var buffer = graphics.bufferSource().getBuffer(RenderType.guiOverlay());
		var pose = graphics.pose().last().pose();
		float scale = radius / RADIUS;
		drawFrame(buffer, pose, x, y, scale);
		for (Slot slot : SLOTS) {
			drawSlot(buffer, pose, x, y, scale, slot, slot == active, false);
		}
		graphics.flush();
	}

	static void drawFrame(VertexConsumer buffer, Matrix4f pose, float x, float y, float scale) {
		float radius = RADIUS * scale;
		SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, x, y, radius, 0x9910141C);
		SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, radius, Math.max(0.65f, 1.1f * scale), 0x77DCE8F5);
		SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, CENTER_RADIUS * scale, Math.max(0.5f, 0.9f * scale), 0x55DCE8F5);
		float d = radius * 0.5f;
		float line = Math.max(0.5f, 0.8f * scale);
		SpellTargetMarkerRenderer.drawSegment(buffer, pose, x - d, y - d, x + d, y + d, line, 0x44DCE8F5);
		SpellTargetMarkerRenderer.drawSegment(buffer, pose, x + d, y - d, x - d, y + d, line, 0x44DCE8F5);
	}

	static void drawSlot(VertexConsumer buffer, Matrix4f pose, float x, float y, float scale, Slot slot,
			boolean selected, boolean active) {
		x += slot.x * scale;
		y += slot.y * scale;
		if (selected) {
			SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, x, y, 7.0f * scale, 0xE6F4CA64);
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 10.0f * scale, Math.max(0.65f, scale), 0xCCF4CA64);
		} else if (active) {
			SpellTargetMarkerRenderer.drawSolidDiamond(buffer, pose, x, y, 4.5f * scale, 0xCC7CE8FF);
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 7.0f * scale, Math.max(0.5f, 0.9f * scale), 0x88DCE8F5);
		} else {
			SpellTargetMarkerRenderer.drawHollowDiamond(buffer, pose, x, y, 5.0f * scale, Math.max(0.55f, scale), 0x88DCE8F5);
		}
	}
}
