package dev.xkmc.youkaishomecoming.compat.stg;

import java.util.List;
import java.util.Locale;

public enum StgCombatMode {

	AUTO("auto"),
	NOVICE_AUTO_BOMB("novice"),
	CLASSIC_MANUAL_BOMB("classic");

	private static final List<String> COMMAND_NAMES = List.of("auto", "novice", "classic");

	private final String commandName;

	StgCombatMode(String commandName) {
		this.commandName = commandName;
	}

	public String commandName() {
		return commandName;
	}

	public boolean autoBombOnHit(boolean playerSource) {
		return this == NOVICE_AUTO_BOMB || this == AUTO && !playerSource;
	}

	public static List<String> commandNames() {
		return COMMAND_NAMES;
	}

	public static StgCombatMode fromName(String name) {
		if (name == null) {
			throw new IllegalArgumentException("STG mode cannot be null");
		}
		return switch (name.toLowerCase(Locale.ROOT).replace('-', '_')) {
			case "auto" -> AUTO;
			case "novice", "auto_bomb", "novice_auto_bomb" -> NOVICE_AUTO_BOMB;
			case "classic", "manual", "manual_bomb", "classic_manual_bomb" -> CLASSIC_MANUAL_BOMB;
			default -> throw new IllegalArgumentException("Unknown STG mode: " + name);
		};
	}

	public static StgCombatMode fromSerialized(String name) {
		try {
			return fromName(name);
		} catch (IllegalArgumentException ignored) {
			return AUTO;
		}
	}

}
