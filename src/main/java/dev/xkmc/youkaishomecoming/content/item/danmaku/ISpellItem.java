package dev.xkmc.youkaishomecoming.content.item.danmaku;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public interface ISpellItem {

	/** Entity clicks carry an explicit target rather than an inferred server look direction. */
	default InteractionResultHolder<ItemStack> useOnEntity(Player player, InteractionHand hand, LivingEntity target) {
		return player.getItemInHand(hand).getItem().use(player.level(), player, hand);
	}

	/** Whether this stack is eligible for automatic/API spell-card selection. */
	default boolean isCastReady(ItemStack stack) {
		return true;
	}

	boolean castSpell(ItemStack stack, Player player, boolean consume, boolean cooldown);

}
