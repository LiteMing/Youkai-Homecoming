package dev.xkmc.youkaishomecoming.content.item.danmaku;

import dev.xkmc.youkaishomecoming.content.spell.definition.SpellCardType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** One-use crafting reagent that changes an unfinished card's declared type. */
public class SpellAuraItem extends Item {
	private final SpellCardType type;
	private final boolean ex;

	public SpellAuraItem(Properties properties, SpellCardType type) {
		this(properties, type, false);
	}

	public SpellAuraItem(Properties properties, SpellCardType type, boolean ex) {
		super(properties.stacksTo(16));
		this.type = type;
		this.ex = ex;
	}

	public SpellCardType type() {
		return type;
	}

	public boolean isEx() {
		return ex;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
		String input = !ex && type == SpellCardType.NON_SPELL ? "blank_or_draft" : "bound_draft";
		tooltip.add(Component.translatable("item.youkaishomecoming.spell_aura." + input)
				.withStyle(ChatFormatting.GRAY));
	}
}
