package dev.xkmc.youkaishomecoming.compat.stg.control;

import java.util.Locale;

/**
 * Unified combat flight regime shared across client prediction, camera pipeline, and server state.
 * Route 2 keeps Entity#isFallFlying() active during BOOST and ROLL for native OpenYSM / trail / DABR compatibility
 * while YH overrides vanilla elytra gravity, stall, and drag physics.
 */
public enum CombatFlightRegime {
	INACTIVE("inactive"),
	HOVER("hover"),
	BOOST("boost"),
	ROLL("roll");

	private final String id;

	CombatFlightRegime(String id) {
		this.id = id;
	}

	public String id() {
		return id;
	}

	public boolean isPoweredGlide() {
		return this == BOOST || this == ROLL;
	}

	public static CombatFlightRegime fromId(String id) {
		if (id == null) return INACTIVE;
		return switch (id.toLowerCase(Locale.ROOT)) {
			case "hover" -> HOVER;
			case "boost" -> BOOST;
			case "roll" -> ROLL;
			default -> INACTIVE;
		};
	}
}
