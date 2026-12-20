package dev.xkmc.youkaishomecoming.compat.stg.control;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Pure math for Route 2 powered glide (BOOST) and barrel roll maneuvers (ROLL).
 * Eliminates vanilla elytra gravity and stall while retaining responsive drift/banking feel.
 */
public final class CombatFlightGlideMath {

	private CombatFlightGlideMath() {}

	public record BoostSettings(double thrust, double speed, double response, double steering) {
		// A partial steering weight must not slow down a pure strafe or climb.
		public Vec3 direction(Vec3 forward, Vec3 right, double depth, double left, int lift) {
			double weight = depth == 0 ? 1 : steering;
			Vec3 input = forward.scale(depth).add(right.scale(-left * weight)).add(0, lift * weight, 0);
			return input.lengthSqr() > 1.0E-6 ? input.normalize() : forward.normalize();
		}

		public Vec3 step(Vec3 current, Vec3 direction) {
			return boostVelocityAlong(current, direction, thrust, speed, response);
		}
	}

	/**
	 * Compute one tick of powered-glide boost velocity.
	 * Matches the modpack's Booster drift formula with optional horizontal strafe and world-Y trim.
	 */
	public static Vec3 boostVelocity(Vec3 current, Vec3 lookDir, Vec3 rightHorizontal,
			double strafeInput, int liftInput,
			double constantVelocity, double targetSpeed, double frictionFactor, double strafeScale) {
		double friction = Mth.clamp(frictionFactor, 0.05, 1.0);
		double drift = 1.0 - friction;
		Vec3 forward = lookDir.lengthSqr() > 1.0E-8 ? lookDir.normalize() : new Vec3(0, 0, 1);
		double push = constantVelocity + targetSpeed * friction;
		Vec3 next = current.scale(drift).add(forward.scale(push));
		if (Math.abs(strafeInput) > 1.0E-4 || liftInput != 0) {
			Vec3 trim = rightHorizontal.scale(-strafeInput).add(0.0, liftInput, 0.0);
			if (trim.lengthSqr() > 1.0E-8) {
				next = next.add(trim.normalize().scale(Math.max(0.0, strafeScale) * friction));
			}
		}
		return next;
	}

	/**
	 * Compute one tick of powered-glide boost velocity along an arbitrary 3D input direction
	 * (key-direction driven, pitch-coupled W/S, horizontal A/D, world-Y Space/Shift).
	 */
	public static Vec3 boostVelocityAlong(Vec3 current, Vec3 desiredDir,
			double constantVelocity, double targetSpeed, double frictionFactor) {
		double friction = Mth.clamp(frictionFactor, 0.05, 1.0);
		double drift = 1.0 - friction;
		Vec3 dir = desiredDir.lengthSqr() > 1.0E-8 ? desiredDir.normalize() : Vec3.ZERO;
		double push = constantVelocity + targetSpeed * friction;
		return current.scale(drift).add(dir.scale(push));
	}

	/** Retain current speed smoothly with mild drag during a roll maneuver (no gravity drop). */
	public static Vec3 rollVelocity(Vec3 current, double drag) {
		double keep = Mth.clamp(drag, 0.0, 1.0);
		return current.scale(keep);
	}

	/**
	 * Compute world-space roll impulse axis matching the modpack's maneuverAxis convention.
	 * strafe = +1 (left) / -1 (right), lift = +1 (up) / -1 (down).
	 */
	public static Vec3 rollAxis(float yawDeg, float pitchDeg, float rollDeg, int strafe, int lift) {
		double yaw = Math.toRadians(yawDeg);
		double pitch = Math.toRadians(pitchDeg);
		double roll = Math.toRadians(rollDeg);
		double sy = Math.sin(yaw), cy = Math.cos(yaw);
		double sp = Math.sin(pitch), cp = Math.cos(pitch);
		double sr = Math.sin(roll), cr = Math.cos(roll);
		double length = Math.max(1.0, Math.hypot(strafe, lift));
		double left = (strafe * cr - lift * sr) / length;
		double up = (strafe * sr + lift * cr) / length;
		Vec3 axis = new Vec3(
				left * cy - up * sy * sp,
				up * cp,
				left * sy + up * cy * sp
		);
		return axis.lengthSqr() > 1.0E-8 ? axis.normalize() : Vec3.ZERO;
	}

	/** Smoothstep 0 -> 360 degree roll progression. */
	public static float rollProgressAngle(double elapsedMs, double durationMs) {
		if (!(durationMs > 0.0)) return 360.0f;
		double t = Mth.clamp(elapsedMs / durationMs, 0.0, 1.0);
		return (float) (360.0 * t * t * (3.0 - 2.0 * t));
	}

	/** Subtle camera roll banking curve (peaks mid-roll and returns smoothly to 0). */
	public static float cameraRollOffset(float angleDeg, int strafe, float maxTiltDeg) {
		if (strafe == 0 || maxTiltDeg <= 0.0f) return 0.0f;
		return (float) (-strafe * maxTiltDeg * Math.sin(Math.toRadians(angleDeg)));
	}

	/**
	 * Compute world-space roll burst axis for a roll request.
	 * Bare tap (strafe == 0, forward == 0) bursts forward along the 3D camera look vector;
	 * directional requests preserve lateral left/right and vertical up/down maneuver axes.
	 */
	public static Vec3 rollAxisForRequest(float yawDeg, float pitchDeg, float rollDeg, int strafe, int forward) {
		if (strafe == 0 && forward == 0) {
			return CombatFlightCameraMath.forward3D(yawDeg, pitchDeg);
		}
		int lift = strafe == 0 ? forward : 0;
		return rollAxis(yawDeg, pitchDeg, rollDeg, strafe, lift);
	}

	/** Remove lateral drift when starting or ending boost while keeping the component along lookDir. */
	public static Vec3 keepAxialVelocity(Vec3 velocity, Vec3 lookDir) {
		double lenSqr = lookDir.lengthSqr();
		if (lenSqr <= 1.0E-8) return Vec3.ZERO;
		return lookDir.scale(velocity.dot(lookDir) / lenSqr);
	}

	/**
	 * Pure short-tap vs long-hold detector for the combat flight boost key.
	 * - Short press & release (< holdThresholdNanos) triggers a barrel roll (ROLL) without starting BOOST.
	 * - Long press (>= holdThresholdNanos) enters continuous BOOST; pressing WASD while holding BOOST never rolls.
	 */
	public static final class BoostKeyDetector {

		public static final long DEFAULT_HOLD_THRESHOLD_NANOS = 180_000_000L;

		public enum Action {
			NONE, START_BOOST, STOP_BOOST, TRIGGER_ROLL
		}

		public record Result(Action action, int rollStrafe, int rollForward) {
			public static final Result NONE = new Result(Action.NONE, 0, 0);
			public static final Result START_BOOST = new Result(Action.START_BOOST, 0, 0);
			public static final Result STOP_BOOST = new Result(Action.STOP_BOOST, 0, 0);
		}

		private final long holdThresholdNanos;
		private boolean keyHeld;
		private boolean boostActive;
		private boolean waitingForRoll;
		private long pressStartedNanos;
		private int tapDirMask;

		public BoostKeyDetector() {
			this(DEFAULT_HOLD_THRESHOLD_NANOS);
		}

		public BoostKeyDetector(long holdThresholdNanos) {
			this.holdThresholdNanos = Math.max(1L, holdThresholdNanos);
		}

		public boolean isKeyHeld() {
			return keyHeld;
		}

		public boolean isBoostActive() {
			return boostActive;
		}

		public void reset() {
			keyHeld = false;
			boostActive = false;
			waitingForRoll = false;
			pressStartedNanos = 0L;
			tapDirMask = 0;
		}

		/**
		 * Advance the key detector by one tick.
		 * dirMask bit layout: bit 0 = W (+forward), bit 1 = S (-forward), bit 2 = A (+strafe/left), bit 3 = D (-strafe/right).
		 */
		public Result update(boolean inputOpen, boolean keyDown, boolean clicked, int dirMask,
				long nowNanos, CombatFlightRegime regime) {
			if (!inputOpen) {
				boolean wasBoosting = boostActive || regime == CombatFlightRegime.BOOST;
				reset();
				return wasBoosting && regime == CombatFlightRegime.BOOST ? Result.STOP_BOOST : Result.NONE;
			}

			if (keyDown) {
				if (!keyHeld) {
					keyHeld = true;
					boostActive = false;
					pressStartedNanos = nowNanos;
					tapDirMask = dirMask;
					return Result.NONE;
				}
				if (!boostActive) {
					if (dirMask != 0) {
						tapDirMask = dirMask;
					}
					if (nowNanos - pressStartedNanos >= holdThresholdNanos) {
						boostActive = true;
						waitingForRoll = regime == CombatFlightRegime.ROLL;
						if (regime != CombatFlightRegime.BOOST && regime != CombatFlightRegime.ROLL) {
							return Result.START_BOOST;
						}
					}
					return Result.NONE;
				}
				// A cancelled start/tick must not continuously re-request boost until the key is released.
				if (waitingForRoll && regime != CombatFlightRegime.ROLL) {
					waitingForRoll = false;
					if (regime != CombatFlightRegime.BOOST) return Result.START_BOOST;
				}
				return Result.NONE;
			}

			if (keyHeld) {
				boolean wasTap = !boostActive;
				int resolvedMask = dirMask != 0 ? dirMask : tapDirMask;
				reset();
				if (wasTap) {
					return rollResult(resolvedMask);
				}
				return regime == CombatFlightRegime.BOOST ? Result.STOP_BOOST : Result.NONE;
			}

			if (clicked) {
				return rollResult(dirMask);
			}
			return Result.NONE;
		}

		private static Result rollResult(int mask) {
			int strafe = ((mask >> 2) & 1) - ((mask >> 3) & 1);
			int forward = (mask & 1) - ((mask >> 1) & 1);
			return new Result(Action.TRIGGER_ROLL, strafe, forward);
		}
	}
}
