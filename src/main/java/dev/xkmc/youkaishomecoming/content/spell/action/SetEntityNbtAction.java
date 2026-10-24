package dev.xkmc.youkaishomecoming.content.spell.action;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.commands.data.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/** The entity equivalent of data merge; the selected SNBT compound is a partial patch. */
public record SetEntityNbtAction(Target target, String nbt) implements SpellAction {

	public enum Target { CASTER, HIT_ENTITY, TARGET }

	private static final Codec<String> SNBT = Codec.STRING.flatXmap(SetEntityNbtAction::validate, SetEntityNbtAction::validate);
	public static final Codec<SetEntityNbtAction> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.comapFlatMap(SetEntityNbtAction::parseTarget, value -> value.name().toLowerCase(Locale.ROOT))
					.optionalFieldOf("target", Target.CASTER).forGetter(SetEntityNbtAction::target),
			SNBT.fieldOf("nbt").forGetter(SetEntityNbtAction::nbt)
	).apply(i, SetEntityNbtAction::new));

	private static DataResult<Target> parseTarget(String value) {
		try {
			return DataResult.success(Target.valueOf(value.toUpperCase(Locale.ROOT)));
		} catch (IllegalArgumentException e) {
			return DataResult.error(() -> "Unknown entity NBT target: " + value);
		}
	}

	private static DataResult<String> validate(String value) {
		try {
			TagParser.parseTag(value);
			return DataResult.success(value);
		} catch (CommandSyntaxException e) {
			return DataResult.error(() -> "Invalid entity NBT: " + e.getMessage());
		}
	}

	@Override
	public void execute(SpellContext ctx) {
		Entity entity = switch (target) {
			case CASTER -> ctx.self();
			case TARGET -> ctx.holder().targetEntity();
			case HIT_ENTITY -> ctx.callbackContext().map(callback -> callback.hitEntity())
					.orElseGet(() -> ctx.hitContext().map(hit -> hit.hitEntity()).orElse(null));
		};
		if (entity == null || entity.isRemoved() || entity instanceof Player) return;
		// Preview actors are local entities, never registered in the live client level.
		if (entity.level().isClientSide() && entity.level().getEntity(entity.getId()) == entity) return;
		try {
			var accessor = new EntityDataAccessor(entity);
			var current = accessor.getData();
			var merged = current.copy().merge(TagParser.parseTag(nbt));
			if (!merged.equals(current)) accessor.setData(merged);
		} catch (CommandSyntaxException ignored) {
			// Incomplete text is allowed while editing; the Codec rejects it on save.
		}
	}
}
