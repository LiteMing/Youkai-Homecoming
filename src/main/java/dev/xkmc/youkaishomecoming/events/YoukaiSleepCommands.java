package dev.xkmc.youkaishomecoming.events;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.xkmc.youkaishomecoming.compat.kubejs.YHSleepApi;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;

final class YoukaiSleepCommands {
	private static final String LANG = "commands.youkaishomecoming.sleep.";

	static LiteralArgumentBuilder<CommandSourceStack> sleep() {
		return Commands.literal("sleep")
				.then(Commands.literal("set")
						.then(Commands.argument("target", EntityArgument.entity())
								.then(Commands.argument("bed", BlockPosArgument.blockPos())
									.executes(ctx -> bind(ctx, false, 0))
									.then(slot(false))
									.then(Commands.literal("night").executes(ctx -> bind(ctx, false, 0)).then(slot(false)))
									.then(Commands.literal("day").executes(ctx -> bind(ctx, true, 0)).then(slot(true))))))
				.then(Commands.literal("get")
						.then(Commands.argument("target", EntityArgument.entity())
								.executes(ctx -> report(ctx.getSource(), getYoukai(ctx)))))
				.then(Commands.literal("clear")
						.then(Commands.argument("target", EntityArgument.entity())
								.executes(YoukaiSleepCommands::clear)));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> slot(boolean daytime) {
		return Commands.literal("slot").then(Commands.argument("number", IntegerArgumentType.integer(1))
				.executes(ctx -> bind(ctx, daytime, IntegerArgumentType.getInteger(ctx, "number"))));
	}

	private static int bind(CommandContext<CommandSourceStack> context, boolean daytime, int slot) throws CommandSyntaxException {
		YoukaiEntity youkai = getYoukai(context);
		var source = context.getSource();
		if (source.getLevel() != youkai.level()) {
			throw new SimpleCommandExceptionType(Component.translatable(LANG + "dimension")).create();
		}
		var pos = BlockPosArgument.getLoadedBlockPos(context, "bed");
		if (!YHSleepApi.bindBed(youkai, pos.getX(), pos.getY(), pos.getZ(), daytime, slot)) {
			throw new SimpleCommandExceptionType(Component.translatable(LANG + "invalid_bed")).create();
		}
		return report(source, youkai);
	}

	private static int report(CommandSourceStack source, YoukaiEntity youkai) {
		var assignment = youkai.getAssignedBed();
		if (assignment == null) {
			source.sendSuccess(() -> Component.translatable(LANG + "unbound", youkai.getDisplayName()), false);
			return 0;
		}
		var bed = assignment.bed();
		var location = Component.literal(bed.pos().toShortString());
		if (assignment.slot() > 0) location.append(Component.translatable(LANG + "slot", assignment.slot()));
		source.sendSuccess(() -> Component.translatable(LANG + "assigned", youkai.getDisplayName(),
				bed.dimension().location().toString(), location,
				Component.translatable(LANG + (assignment.daytime() ? "day" : "night")),
				Component.translatable(LANG + (youkai.isSleeping() ? "asleep" : "awake"))), false);
		return 1;
	}

	private static int clear(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		YoukaiEntity youkai = getYoukai(context);
		boolean cleared = YHSleepApi.clearBed(youkai);
		context.getSource().sendSuccess(() -> Component.translatable(
				LANG + (cleared ? "cleared" : "unbound"), youkai.getDisplayName()), false);
		return cleared ? 1 : 0;
	}

	private static YoukaiEntity getYoukai(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		if (EntityArgument.getEntity(context, "target") instanceof YoukaiEntity youkai) return youkai;
		throw new SimpleCommandExceptionType(Component.translatable(LANG + "invalid_target")).create();
	}
}
