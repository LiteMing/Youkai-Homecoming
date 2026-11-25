package dev.xkmc.youkaishomecoming.compat.stg.event;

import dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode;
import net.minecraftforge.eventbus.api.Event;

/**
 * Client-side notification that the combat mouse movement mode or effective plane changed.
 * Useful for camera mods (e.g. CMDCam) and radar overlays (e.g. Viewpoint Radar).
 */
public final class MouseMovementModeEvent extends Event {

	private final MouseMovementMode previousMode;
	private final MouseMovementMode mode;
	private final MouseMovementMode effectiveMode;

	public MouseMovementModeEvent(MouseMovementMode previousMode, MouseMovementMode mode, MouseMovementMode effectiveMode) {
		this.previousMode = previousMode;
		this.mode = mode;
		this.effectiveMode = effectiveMode;
	}

	public MouseMovementMode getPreviousModeEnum() {
		return previousMode;
	}

	public MouseMovementMode getModeEnum() {
		return mode;
	}

	public MouseMovementMode getEffectiveModeEnum() {
		return effectiveMode;
	}

	public String getPreviousMode() {
		return previousMode.serializedName();
	}

	public String getMode() {
		return mode.serializedName();
	}

	public String getEffectiveMode() {
		return effectiveMode.serializedName();
	}

	public boolean isOff() {
		return effectiveMode == MouseMovementMode.OFF;
	}

	public boolean isHorizontal() {
		return effectiveMode == MouseMovementMode.HORIZONTAL;
	}

	public boolean isVertical() {
		return effectiveMode == MouseMovementMode.VERTICAL;
	}
}
