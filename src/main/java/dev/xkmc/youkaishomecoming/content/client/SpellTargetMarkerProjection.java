package dev.xkmc.youkaishomecoming.content.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector4f;

/** Projects target centers into GUI coordinates and clamps offscreen directions to the frame. */
public final class SpellTargetMarkerProjection {
	public record Marker(float x, float y, float directionX, float directionY, boolean offscreen) {}

	private SpellTargetMarkerProjection() {}

	public static Marker projectAim(Vec3 relative, Matrix4fc view, Matrix4fc projection, int width, int height) {
		return project(relative, view, projection, width, height, 10, true);
	}

	public static Marker project(Vec3 relative, Matrix4fc view, Matrix4fc projection,
			int width, int height, float padding) {
		return project(relative, view, projection, width, height, padding, false);
	}

	private static Marker project(Vec3 relative, Matrix4fc view, Matrix4fc projection,
			int width, int height, float padding, boolean aim) {
		if (width <= 0 || height <= 0 || !Double.isFinite(relative.x + relative.y + relative.z)
				|| relative.lengthSqr() < 1.0e-12) return null;
		Vector4f clip = new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1);
		view.transform(clip);
		projection.transform(clip);
		if (!Float.isFinite(clip.x) || !Float.isFinite(clip.y) || !Float.isFinite(clip.w)) return null;
		if (aim && (clip.w <= 1.0E-5F || !Float.isFinite(clip.z) || clip.z < -clip.w)) return null;
		float cx = width / 2.0F, cy = height / 2.0F;
		float margin = Math.min(Math.max(8, padding), Math.max(0, Math.min(cx, cy) - 8));
		float halfWidth = cx - margin, halfHeight = cy - margin;
		if (clip.w > 1.0E-5F) {
			float sx = clip.x / clip.w * cx, sy = -clip.y / clip.w * cy;
			if (Math.abs(sx) <= cx && Math.abs(sy) <= cy)
				return new Marker(cx + sx, cy + sy, 0, 0, false);
			if (aim) {
				float x = Math.max(-halfWidth, Math.min(sx, halfWidth));
				float y = Math.max(-halfHeight, Math.min(sy, halfHeight));
				float length = (float) Math.hypot(sx - x, sy - y);
				return new Marker(cx + x, cy + y, (sx - x) / length, (sy - y) / length, true);
			}
		}
		double dx = (double) clip.x * cx, dy = -(double) clip.y * cy;
		double length = Math.hypot(dx, dy);
		if (length < 1.0E-5) { dx = 0; dy = 1; length = 1; }
		dx /= length;
		dy /= length;
		double scale = Math.min(halfWidth / Math.abs(dx == 0 ? Double.MIN_NORMAL : dx),
				halfHeight / Math.abs(dy == 0 ? Double.MIN_NORMAL : dy));
		return new Marker((float) (cx + dx * scale), (float) (cy + dy * scale), (float) dx, (float) dy, true);
	}
}
