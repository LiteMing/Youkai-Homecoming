package dev.xkmc.youkaishomecoming.compat.stg.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.Event;
import org.jetbrains.annotations.Nullable;

/** Client notification for a camera provider. A null preset releases the request. */
public final class CombatFlightCameraPresetEvent extends Event {

	@Nullable private final ResourceLocation previousPreset;
	@Nullable private final ResourceLocation preset;

	public CombatFlightCameraPresetEvent(@Nullable ResourceLocation previousPreset, @Nullable ResourceLocation preset) {
		this.previousPreset = previousPreset;
		this.preset = preset;
	}

	@Nullable
	public String getPreviousPreset() {
		return previousPreset == null ? null : previousPreset.toString();
	}

	@Nullable
	public String getPreset() {
		return preset == null ? null : preset.toString();
	}
}
