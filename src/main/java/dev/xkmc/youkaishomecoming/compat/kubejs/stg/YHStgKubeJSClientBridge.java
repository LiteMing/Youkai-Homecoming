package dev.xkmc.youkaishomecoming.compat.kubejs.stg;

import dev.latvian.mods.kubejs.script.ScriptType;
import dev.xkmc.youkaishomecoming.compat.stg.event.ClassicControlModeEvent;
import dev.xkmc.youkaishomecoming.compat.stg.event.CombatFlightCameraPresetEvent;
import dev.xkmc.youkaishomecoming.compat.stg.event.MouseMovementModeEvent;
import net.minecraftforge.common.MinecraftForge;

public final class YHStgKubeJSClientBridge {

	private YHStgKubeJSClientBridge() {
	}

	public static void register() {
		MinecraftForge.EVENT_BUS.addListener(YHStgKubeJSClientBridge::onClassicControlChanged);
		MinecraftForge.EVENT_BUS.addListener(YHStgKubeJSClientBridge::onMouseMovementModeChanged);
		MinecraftForge.EVENT_BUS.addListener(YHStgKubeJSClientBridge::onCombatFlightCameraPresetChanged);
	}

	private static void onCombatFlightCameraPresetChanged(CombatFlightCameraPresetEvent event) {
		if (YHStgKubeJSEvents.COMBAT_FLIGHT_CAMERA_PRESET_CHANGED.hasListeners()) {
			YHStgKubeJSEvents.COMBAT_FLIGHT_CAMERA_PRESET_CHANGED.post(
					ScriptType.CLIENT, new CombatFlightCameraPresetEventJS(event));
		}
	}

	private static void onClassicControlChanged(ClassicControlModeEvent event) {
		if (YHStgKubeJSEvents.CLASSIC_CONTROL_CHANGED.hasListeners()) {
			YHStgKubeJSEvents.CLASSIC_CONTROL_CHANGED.post(
					ScriptType.CLIENT, new ClassicControlModeEventJS(event));
		}
	}

	private static void onMouseMovementModeChanged(MouseMovementModeEvent event) {
		if (YHStgKubeJSEvents.MOUSE_MOVEMENT_MODE_CHANGED.hasListeners()) {
			YHStgKubeJSEvents.MOUSE_MOVEMENT_MODE_CHANGED.post(
					ScriptType.CLIENT, new MouseMovementModeEventJS(event));
		}
	}
}
