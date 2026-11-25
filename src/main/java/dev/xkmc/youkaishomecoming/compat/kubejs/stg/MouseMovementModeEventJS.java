package dev.xkmc.youkaishomecoming.compat.kubejs.stg;

import dev.latvian.mods.kubejs.event.EventJS;
import dev.xkmc.youkaishomecoming.compat.stg.event.MouseMovementModeEvent;

public final class MouseMovementModeEventJS extends EventJS {

	private final String previousMode;
	private final String mode;
	private final String effectiveMode;
	private final boolean off;
	private final boolean horizontal;
	private final boolean vertical;

	public MouseMovementModeEventJS(MouseMovementModeEvent event) {
		this.previousMode = event.getPreviousMode();
		this.mode = event.getMode();
		this.effectiveMode = event.getEffectiveMode();
		this.off = event.isOff();
		this.horizontal = event.isHorizontal();
		this.vertical = event.isVertical();
	}

	public String getPreviousMode() {
		return previousMode;
	}

	public String getMode() {
		return mode;
	}

	public String getEffectiveMode() {
		return effectiveMode;
	}

	public boolean isOff() {
		return off;
	}

	public boolean isHorizontal() {
		return horizontal;
	}

	public boolean isVertical() {
		return vertical;
	}
}
