package dev.xkmc.youkaishomecoming.compat.kubejs.stg;

import dev.latvian.mods.kubejs.event.EventJS;
import dev.xkmc.youkaishomecoming.compat.stg.event.CombatFlightCameraPresetEvent;
import org.jetbrains.annotations.Nullable;

public final class CombatFlightCameraPresetEventJS extends EventJS {

	private final CombatFlightCameraPresetEvent event;

	public CombatFlightCameraPresetEventJS(CombatFlightCameraPresetEvent event) {
		this.event = event;
	}

	@Nullable
	public String getPreset() {
		return event.getPreset();
	}

	@Nullable
	public String getPreviousPreset() {
		return event.getPreviousPreset();
	}
}
