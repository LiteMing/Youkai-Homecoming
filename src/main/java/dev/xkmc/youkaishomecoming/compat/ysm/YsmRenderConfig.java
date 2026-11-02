package dev.xkmc.youkaishomecoming.compat.ysm;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * A small, shared initial YSM override used by spell actions.
 *
 * <p>This is deliberately limited to the action-scoped override fields that the
 * client renderer still consumes: model, texture and an animation clip. It
 * does not resolve presets or model parameters; those belong to OYSM.
 */
public record YsmRenderConfig(String model, String texture, String clip, int duration, String clearTarget) {

	public static final YsmRenderConfig EMPTY = new YsmRenderConfig("", "", "", 0, "changed");

	public static final Codec<YsmRenderConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("model", "").forGetter(YsmRenderConfig::model),
			Codec.STRING.optionalFieldOf("texture", "").forGetter(YsmRenderConfig::texture),
			Codec.STRING.optionalFieldOf("clip", "").forGetter(YsmRenderConfig::clip),
			Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("duration", 0).forGetter(YsmRenderConfig::duration),
			Codec.STRING.optionalFieldOf("clear_target", "changed").forGetter(YsmRenderConfig::clearTarget)
	).apply(i, YsmRenderConfig::new));

	public YsmRenderConfig {
		model = normalize(model);
		texture = normalize(texture);
		clip = normalizeClip(clip);
		duration = Math.max(0, duration);
		clearTarget = normalize(clearTarget);
		if (clearTarget.isEmpty()) clearTarget = "changed";
	}

	public boolean enabled() {
		return !model.isBlank() || !texture.isBlank() || !clip.isBlank();
	}

	public void apply(YsmRenderOverrideTarget target) {
		if (target != null && enabled()) {
			target.setYsmRenderOverride(model, texture, clip, duration, clearTarget);
		}
	}

	public static YsmRenderConfig clip(String value, int duration) {
		return new YsmRenderConfig("", "", value, duration, "animation");
	}

	public YsmRenderConfig withModel(String value) {
		return new YsmRenderConfig(value, texture, clip, duration, clearTarget);
	}

	public YsmRenderConfig withTexture(String value) {
		return new YsmRenderConfig(model, value, clip, duration, clearTarget);
	}

	public YsmRenderConfig withClip(String value) {
		return new YsmRenderConfig(model, texture, value, duration, clearTarget);
	}

	public YsmRenderConfig withDuration(int value) {
		return new YsmRenderConfig(model, texture, clip, value, clearTarget);
	}

	public YsmRenderConfig withClearTarget(String value) {
		return new YsmRenderConfig(model, texture, clip, duration, value);
	}

    public static String normalizeClip(String value) {
        String clip = normalize(value);
        if (!clip.isEmpty() && (clip.length() > 128 || clip.chars().anyMatch(c -> Character.isWhitespace(c)
                || Character.isISOControl(c) || ",;|=+\"\\".indexOf(c) >= 0)))
            throw new IllegalArgumentException("Expected one exact YSM clip");
        return clip;
    }

	private static String normalize(String value) {
		return value == null ? "" : value.trim();
	}
}
