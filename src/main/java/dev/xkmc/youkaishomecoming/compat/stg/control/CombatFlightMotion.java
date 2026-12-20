package dev.xkmc.youkaishomecoming.compat.stg.control;

import net.minecraft.world.phys.Vec3;

public final class CombatFlightMotion {

	private CombatFlightMotion() {}

	static boolean usesClassicKeys(boolean arrowsHeld, boolean wasdHeld, boolean classicLiftHeld, boolean mouseMoves) {
		return arrowsHeld || !wasdHeld && (classicLiftHeld || mouseMoves);
	}

	public static double speedTier(boolean classic, boolean modifierHeld) {
		return classic != modifierHeld ? 1.0 : 0.5;
	}

	static Vec3 keyboardInput(Vec3 forward, double forwardInput, double leftInput, int liftInput,
			boolean verticalArrows) {
		Vec3 right = forward.cross(new Vec3(0, 1, 0));
		double depth = verticalArrows ? liftInput : forwardInput;
		double lift = verticalArrows ? forwardInput : liftInput;
		return forward.scale(depth).add(right.scale(-leftInput)).add(0, lift, 0);
	}

	/**
	 * 3D omnidirectional flight input: W/S follows the 3D camera forward vector (including pitch),
	 * A/D strafes horizontally along the camera's right axis, and Space/Shift moves along world Y.
	 */
	public static Vec3 keyboardInput3D(Vec3 forward3D, Vec3 rightHorizontal,
			double forwardInput, double leftInput, int liftInput) {
		return forward3D.scale(forwardInput)
				.add(rightHorizontal.scale(-leftInput))
				.add(0, liftInput, 0);
	}

	/** Combine unit inputs before applying one speed cap to all three axes. */
	public static Vec3 displacement(Vec3 input, double flyingSpeed, double cruiseMultiplier, double speedTier) {
		double scale = flyingSpeed * cruiseMultiplier * speedTier / Math.max(1.0, input.length());
		// Vanilla applies two times flight speed to 0.98 horizontal input, then keeps 0.91 velocity.
		return input.scale(scale * 2.0 * 0.98F / (1.0 - 0.91F));
	}
}
