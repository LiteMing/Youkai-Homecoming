package dev.xkmc.youkaishomecoming.compat.stg.control;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Pure math helpers for the built-in 3D combat flight camera and decoupled entity facing.
 * Free of Minecraft client singletons so geometry invariants can be tested headlessly.
 */
public final class CombatFlightCameraMath {

	private static final double MIN_VECTOR_SQR = 1.0E-8;

	private CombatFlightCameraMath() {}

	/** Matches vanilla Entity#calculateViewVector(pitch, yaw) in world coordinates. */
	public static Vec3 forward3D(float yawDeg, float pitchDeg) {
		double pitchRad = Math.toRadians(pitchDeg);
		double yawRad = Math.toRadians(yawDeg);
		double cosPitch = Math.cos(pitchRad);
		return new Vec3(
				-Math.sin(yawRad) * cosPitch,
				-Math.sin(pitchRad),
				Math.cos(yawRad) * cosPitch
		);
	}

	/** Horizontal camera-right unit vector; singularity-free even at ±89° pitch. */
	public static Vec3 rightHorizontal(float yawDeg) {
		double yawRad = Math.toRadians(yawDeg);
		return new Vec3(-Math.cos(yawRad), 0.0, -Math.sin(yawRad));
	}

	/** Camera-local upward unit vector orthogonal to forward3D and rightHorizontal. */
	public static Vec3 cameraUp(float yawDeg, float pitchDeg) {
		Vec3 right = rightHorizontal(yawDeg);
		Vec3 forward = forward3D(yawDeg, pitchDeg);
		Vec3 up = right.cross(forward);
		return up.lengthSqr() < MIN_VECTOR_SQR ? new Vec3(0.0, 1.0, 0.0) : up.normalize();
	}

	/** Minecraft entity yaw in degrees pointing along horizontal direction (dx, dz). */
	public static float yawFromHorizontal(double dx, double dz) {
		return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
	}

	/** Minecraft entity pitch in degrees pointing along 3D vector (dx, dy, dz), clamped to [-maxPitchDeg, maxPitchDeg]. */
	public static float pitchFromVector(double dx, double dy, double dz, float maxPitchDeg) {
		double horiz = Math.hypot(dx, dz);
		if (horiz < 1.0E-6 && Math.abs(dy) < 1.0E-6) return 0.0f;
		float raw = (float) -Math.toDegrees(Math.atan2(dy, horiz));
		return Mth.clamp(raw, -maxPitchDeg, maxPitchDeg);
	}

	public static float shortestAngleDiff(float fromDeg, float toDeg) {
		return Mth.wrapDegrees(toDeg - fromDeg);
	}

	/** Advance angle along shortest arc without overshooting targetDeg. */
	public static float stepAngleDeg(float currentDeg, float targetDeg, float maxStepDeg) {
		if (maxStepDeg <= 0.0f) return currentDeg;
		float diff = shortestAngleDiff(currentDeg, targetDeg);
		if (Math.abs(diff) <= maxStepDeg) return currentDeg + diff;
		return currentDeg + Math.copySign(maxStepDeg, diff);
	}

	/**
	 * Tuning parameters for the Dragon Ball style velocity-lag rear camera.
	 * Moving left shifts the camera focus point to the right (+right), so the character shifts left in screen space.
	 */
	public record DynamicCameraParams(
			double lateralStrength,
			double lateralMax,
			double verticalStrength,
			double verticalMax,
			double depthStrength,
			double depthMax,
			double followRate,
			double returnRate
	) {
		public static final DynamicCameraParams DEFAULT = new DynamicCameraParams(
				1.35, 1.15,
				0.75, 0.65,
				1.20, 1.10,
				8.5, 5.5
		);
	}

	/**
	 * Smoothed camera-local focus lag offset (right, up) and rear distance delta (depth).
	 * Positive focusRight means camera focus lies to the right of the player -> player appears toward the left of the frame.
	 */
	public static final class DynamicOffsetState {
		private double focusRight;
		private double focusUp;
		private double extraDistance;

		public void reset() {
			focusRight = 0.0;
			focusUp = 0.0;
			extraDistance = 0.0;
		}

		/**
		 * Advance damped offsets given world velocity in blocks/tick, camera orientation, and frame delta seconds.
		 * Regime scale allows Phase 2 (e.g. Boost / Roll) to intensify dynamic swing cleanly.
		 */
		public void update(Vec3 velocityPerTick, float camYawDeg, float camPitchDeg, double dtSeconds,
				DynamicCameraParams params, double regimeScale) {
			double dt = Mth.clamp(dtSeconds, 0.0, 0.1);
			if (dt <= 0.0) return;

			Vec3 forward = forward3D(camYawDeg, camPitchDeg);
			Vec3 right = rightHorizontal(camYawDeg);
			Vec3 up = cameraUp(camYawDeg, camPitchDeg);

			double vRight = velocityPerTick.dot(right);
			double vUp = velocityPerTick.dot(up);
			double vForward = velocityPerTick.dot(forward);

			// Camera lags slightly behind lateral/vertical maneuvers so the player shifts toward the maneuver side on screen.
			double targetRight = Mth.clamp(-vRight * params.lateralStrength() * regimeScale,
					-params.lateralMax(), params.lateralMax());
			double targetUp = Mth.clamp(-vUp * params.verticalStrength() * regimeScale,
					-params.verticalMax(), params.verticalMax());
			// Surging forward widens rear distance; retreating compresses gently with a conservative floor.
			double minPullIn = -params.depthMax() * 0.45;
			double targetDepth = Mth.clamp(vForward * params.depthStrength() * regimeScale,
					minPullIn, params.depthMax());

			focusRight = dampAxis(focusRight, targetRight, dt, params);
			focusUp = dampAxis(focusUp, targetUp, dt, params);
			extraDistance = dampAxis(extraDistance, targetDepth, dt, params);
		}

		private static double dampAxis(double current, double target, double dt, DynamicCameraParams params) {
			double rate = Math.abs(target) > Math.abs(current) ? params.followRate() : params.returnRate();
			double alpha = 1.0 - Math.exp(-dt * Math.max(0.1, rate));
			return current + (target - current) * alpha;
		}

		public double focusRight() {
			return focusRight;
		}

		public double focusUp() {
			return focusUp;
		}

		public double extraDistance() {
			return extraDistance;
		}
	}

	/** Editable preset offsets for built-in overhead and chase combat cameras (matching modpack defaults). */
	public static final class PresetProfile {
		public static final double BASE_HEIGHT = 9.0;
		public static final double BASE_DISTANCE = 5.5;
		public static final float BASE_OVERHEAD_PITCH = (float) Math.toDegrees(Math.atan2(BASE_HEIGHT, BASE_DISTANCE));
		public static final double MIN_HEIGHT = -2.0;
		public static final double MAX_HEIGHT = 20.0;
		public static final double PAN_LIMIT = 32.0;

		public final double defaultHeight;
		public final double defaultDistance;
		public final float defaultPitch;

		public double height;
		public double distance;
		public double offsetX;
		public double offsetZ;
		public float yawOffset;
		public float pitchOffset;

		public PresetProfile(double height, double distance, float pitch) {
			this.defaultHeight = height;
			this.defaultDistance = distance;
			this.defaultPitch = pitch;
			reset();
		}

		public static PresetProfile createOverhead() {
			return new PresetProfile(BASE_HEIGHT, BASE_DISTANCE, BASE_OVERHEAD_PITCH);
		}

		public static PresetProfile createChase() {
			return new PresetProfile(0.9, 4.0, 6.0f);
		}

		public void reset() {
			height = defaultHeight;
			distance = defaultDistance;
			offsetX = 0.0;
			offsetZ = 0.0;
			yawOffset = 0.0f;
			pitchOffset = 0.0f;
		}

		public float effectivePitch() {
			return Mth.clamp(defaultPitch + pitchOffset, -85.0f, 88.0f);
		}

		public Vec3 desiredPosition(Vec3 anchor, float baseYawDeg) {
			float yaw = baseYawDeg + yawOffset;
			Vec3 forwardHoriz = forward3D(yaw, 0.0f);
			Vec3 right = rightHorizontal(yaw);
			return anchor
					.add(0.0, height, 0.0)
					.add(forwardHoriz.scale(-(distance + offsetZ)))
					.add(right.scale(offsetX));
		}
	}
}
