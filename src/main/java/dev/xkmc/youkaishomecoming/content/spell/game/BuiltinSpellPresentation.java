package dev.xkmc.youkaishomecoming.content.spell.game;

import dev.xkmc.youkaishomecoming.content.spell.action.ShowSpellCardAction;
import dev.xkmc.youkaishomecoming.content.spell.action.ShowSpellTitleAction;
import dev.xkmc.youkaishomecoming.content.spell.definition.PhaseDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDisplay;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

public final class BuiltinSpellPresentation {
	private static final Map<String, String> DECLARATIONS = Map.ofEntries(
			Map.entry("kirisame_marisa", "恋符「マスタースパーク」"),
			Map.entry("sunny_milk", "日符「サンシャインブラスト」"),
			Map.entry("luna_child", "月符「ルナサイクロン」"),
			Map.entry("star_sapphire", "星符「スターライトレイン」"),
			Map.entry("cirno", "氷符「アイシクルフォール」"),
			Map.entry("mystia_lorelei", "夜盲「夜雀の歌」"),
			Map.entry("konpaku_youmu", "獄界剣「二百由旬の一閃」"),
			Map.entry("eternity_larva", "蝶符「ミニットスケールス」"),
			Map.entry("kochiya_sanae", "奇跡「ミラクルフルーツ」"),
			Map.entry("clownpiece", "獄符「ヘルエクリプス」"),
			Map.entry("izayoi_sakuya", "幻符「殺人ドール」"),
			Map.entry("kisin_sagume", "玉符「烏合の逆呪」"),
			Map.entry("remilia_scarlet", "紅符「スカーレットシュート」"),
			Map.entry("doremy_sweet", "夢符「ドリームキャッチャー」"),
			Map.entry("komeiji_koishi", "抑制「スーパーエゴ」"),
			Map.entry("hakurei_reimu", "霊符「夢想封印」"),
			Map.entry("yukari_yakumo", "境符「四重結界」")
	);

	private BuiltinSpellPresentation() {}

	public static SpellDefinition decorate(SpellDefinition definition, ResourceLocation character) {
		if (!character.getNamespace().equals("touhou_little_maid")) return definition;
		String declaration = DECLARATIONS.get(character.getPath());
		PhaseDefinition entry = definition.getPhase(definition.entryPhase);
		if (declaration == null || entry == null) return definition;
		String translation = character.toLanguageKey("spell") + ".desc";
		definition.display = new SpellDisplay(declaration, translation, definition.display.icon(), definition.display.modelId());
		entry.onEnter.add(new ShowSpellTitleAction("", translation, 100, 64));
		entry.onEnter.add(ShowSpellCardAction.defaults());
		return definition;
	}
}
