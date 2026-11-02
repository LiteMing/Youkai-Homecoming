package dev.xkmc.youkaishomecoming.content.spell.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmRenderConfig;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmSpellPresentation;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;

/** Exact spell animation requests; OYSM owns model selection and preset requests. */
public record YsmRenderAction(String clip, int duration) implements SpellAction {

	public static final Codec<YsmRenderAction> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("clip", "").forGetter(YsmRenderAction::clip),
			Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("duration", 0).forGetter(YsmRenderAction::duration)
	).apply(i, YsmRenderAction::new));

	public static YsmRenderAction empty() {
		return new YsmRenderAction("", 0);
	}

	public YsmRenderAction {
		clip = YsmRenderConfig.normalizeClip(clip);
		duration = Math.max(0, duration);
	}

	@Override
	public void execute(SpellContext ctx) {
		if (duration > dev.xkmc.youkaishomecoming.init.data.YHModConfig.COMMON.modelClipMaxTicks.get()) {
			throw new IllegalArgumentException("YSM clip duration exceeds configured maximum");
		}
		YsmSpellPresentation.apply(ctx, clip, duration);
	}

	public YsmRenderAction withClip(String value) { return new YsmRenderAction(value, duration); }
	public YsmRenderAction withDuration(int value) { return new YsmRenderAction(clip, value); }
}
