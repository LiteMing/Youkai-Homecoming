package dev.xkmc.youkaishomecoming.content.spell.preview;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Checks actual editor billboarding without launching Minecraft or a render context. */
public final class ViewAngleOrientationTest {
	public static void main(String[] args) {
		int checks = 0;
		for (float pitch : new float[]{-90, -45, -15, 0, 15, 45, 90}) {
			for (float yaw : new float[]{0, 90, 180, 273}) {
				Matrix4f facing = new Matrix4f().rotateX((float) Math.toRadians(pitch))
						.rotateY((float) Math.toRadians(yaw)).rotate(ViewAngle.computeOrientation(pitch, yaw));
				for (Vector3f axis : new Vector3f[]{new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1)}) {
					Vector3f transformed = facing.transformDirection(new Vector3f(axis));
					if (transformed.distance(axis) > 0.00001f)
						throw new AssertionError("Billboard follows the wrong direction at pitch=" + pitch + ", yaw=" + yaw);
				}
				checks++;
			}
		}
		System.out.println("ViewAngleOrientationTest: " + checks + " view angles passed");
	}
}
