package dev.xkmc.youkaishomecoming.content.spell.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.content.spell.preview.PreviewCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import net.minecraft.util.StringRepresentable;

public record MarisaPatternAction(Pattern pattern) implements SpellAction {

	public static final Codec<MarisaPatternAction> CODEC = RecordCodecBuilder.create(i -> i.group(
			StringRepresentable.fromEnum(Pattern::values).fieldOf("pattern").forGetter(MarisaPatternAction::pattern)
	).apply(i, MarisaPatternAction::new));

	public static final MarisaPatternAction ADVANCE = new MarisaPatternAction(Pattern.ADVANCE);
	public static final MarisaPatternAction BLACK_HOLE = new MarisaPatternAction(Pattern.BLACK_HOLE);
	public static final MarisaPatternAction DASH_STAR = new MarisaPatternAction(Pattern.DASH_STAR);
	public static final MarisaPatternAction EARTH_LIGHT = new MarisaPatternAction(Pattern.EARTH_LIGHT);
	public static final MarisaPatternAction MASTER_SPARK = new MarisaPatternAction(Pattern.MASTER_SPARK);

	public enum Pattern implements StringRepresentable {
		ADVANCE("advance"),
		BLACK_HOLE("black_hole"),
		DASH_STAR("dash_star"),
		EARTH_LIGHT("earth_light"),
		MASTER_SPARK("master_spark");

		private final String id;

		Pattern(String id) {
			this.id = id;
		}

		@Override
		public String getSerializedName() {
			return id;
		}
	}

	@Override
	public void execute(SpellContext ctx) {
		// This native boss pattern has no player-cost model.
		if (ctx.runtime().hasPlayerPermissions()) return;
		if (!(ctx.holder() instanceof PreviewCardHolder) && (ctx.host() == null || !ctx.host().isBossHost())) return;
		if (pattern == Pattern.ADVANCE) {
			ctx.runtime().advanceMarisaPatterns(ctx.holder());
		} else {
			ctx.runtime().startMarisaPattern(ctx.holder(), pattern);
		}
	}
}
