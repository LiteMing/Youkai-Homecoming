package dev.xkmc.youkaishomecoming.compat.stg.control;

/**
 * Thread-local marker active strictly during EntityRenderDispatcher#render for the local player
 * while performing a combat flight boost or barrel roll.
 * Exposes visual glide attitude (isFallFlying / FALL_FLYING) to PlayerRenderer and OpenYSM
 * without ever mutating physics state.
 */
public final class CombatGlideRenderScope {

	private static final ThreadLocal<Boolean> ACTIVE = ThreadLocal.withInitial(() -> Boolean.FALSE);

	private CombatGlideRenderScope() {}

	public static boolean isActive() {
		return ACTIVE.get();
	}

	public static boolean enter() {
		boolean prev = ACTIVE.get();
		ACTIVE.set(Boolean.TRUE);
		return prev;
	}

	public static void exit(boolean prev) {
		ACTIVE.set(prev);
	}
}
