package dev.xkmc.youkaishomecoming.content.spell.runtime;

/** Identity of one cast; retained by child patterns and projectile callbacks. */
public final class SpellProtectionSource {

	private final SpellRuntime runtime;
	private boolean valid = true;

	SpellProtectionSource(SpellRuntime runtime) {
		this.runtime = runtime;
	}

	public SpellRuntime runtime() {
		return runtime;
	}

	public boolean isValid() {
		return valid && !runtime.isFinished();
	}

	void invalidate() {
		valid = false;
	}
}
