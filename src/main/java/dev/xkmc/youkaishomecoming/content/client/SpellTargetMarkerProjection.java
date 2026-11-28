package dev.xkmc.youkaishomecoming.content.client;

import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Projects target centers into GUI coordinates and clamps offscreen directions to the frame. */
public final class SpellTargetMarkerProjection {
	public record Marker(float x, float y, float directionX, float directionY, boolean offscreen) {}

	private SpellTargetMarkerProjection() {}

	public static Vec2 crosshairCenter(Matrix4fc guiPose, int width, int height) {
		Vector3f center = guiPose.transformPosition(width * 0.5f, height * 0.5f, 0, new Vector3f());
		return new Vec2(center.x, center.y);
	}

	public static Marker project(Vec3 relative, Matrix4fc view, Matrix4fc projection,
			int width, int height, float padding) {
		if (width <= 0 || height <= 0 || !Double.isFinite(relative.x + relative.y + relative.z)
				|| relative.lengthSqr() < 1.0e-12) return null;
		Vector4f clip = new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1);
		view.transform(clip);
		projection.transform(clip);
		if (!Float.isFinite(clip.x) || !Float.isFinite(clip.y) || !Float.isFinite(clip.w)) return null;
		float cx = width / 2.0F, cy = height / 2.0F;
		float margin = Math.min(Math.max(8, padding), Math.max(0, Math.min(cx, cy) - 8));
		float halfWidth = cx - margin, halfHeight = cy - margin;
		if (clip.w > 1.0E-5F) {
			float sx = clip.x / clip.w * cx, sy = -clip.y / clip.w * cy;
			if (Math.abs(sx) <= cx && Math.abs(sy) <= cy)
				return new Marker(cx + sx, cy + sy, 0, 0, false);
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
