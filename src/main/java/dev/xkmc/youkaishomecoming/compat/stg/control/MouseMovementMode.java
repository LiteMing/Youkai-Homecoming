package dev.xkmc.youkaishomecoming.compat.stg.control;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Client-side mouse displacement plane during danmaku combat. */
public enum MouseMovementMode {
	OFF("off"),
	HORIZONTAL("horizontal"),
	VERTICAL("vertical");

	public enum ControlStyle {
		NATIVE,
		SMOOTH_LEGACY
	}

	private final String serializedName;

	MouseMovementMode(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public MouseMovementMode next() {
		return switch (this) {
			case OFF -> HORIZONTAL;
			case HORIZONTAL -> VERTICAL;
			case VERTICAL -> OFF;
		};
	}

	@Nullable
	public static MouseMovementMode fromName(@Nullable String name) {
		if (name == null) return null;
		return switch (name.trim().toLowerCase(Locale.ROOT).replace('-', '_')) {
			case "off", "none", "disabled", "look" -> OFF;
			case "horizontal", "planar", "xz", "top_down" -> HORIZONTAL;
			case "vertical", "screen", "xy" -> VERTICAL;
			default -> null;
		};
	}
}
