package dev.xkmc.youkaishomecoming.content.spell.registry;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.spell.action.SetSpellHealthAction;
import dev.xkmc.youkaishomecoming.content.spell.definition.PhaseDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellItemForm;
import dev.xkmc.youkaishomecoming.content.spell.game.MigratedSpellCards;
import dev.xkmc.youkaishomecoming.content.spell.game.BuiltinSpellPresentation;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Mod.EventBusSubscriber(modid = YoukaisHomecoming.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SpellItemAutoRegister {
	public static final ResourceLocation EXAMPLE_NON_SPELL = new ResourceLocation(YoukaisHomecoming.MODID, "example_non_spell");
	public static final ResourceLocation EXAMPLE_SPELL = new ResourceLocation(YoukaisHomecoming.MODID, "example_spell");

	private SpellItemAutoRegister() {}

	public static void registerExamples() {
		String path = "/data/" + YoukaisHomecoming.MODID + "/builtin_spells/example_non_spell.json";
		try (var input = SpellItemAutoRegister.class.getResourceAsStream(path)) {
			if (input == null) throw new IllegalStateException("Missing " + path);
			var json = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8));
			var definition = SpellDefinition.CODEC.parse(JsonOps.INSTANCE, json).result()
					.orElseThrow(() -> new IllegalStateException("Invalid spell definition in " + path));
			if (!EXAMPLE_NON_SPELL.equals(definition.id)) throw new IllegalStateException("Unexpected spell ID in " + path);
			SpellRegistry.registerDefault(definition);
		} catch (IOException e) {
			throw new IllegalStateException("Failed to read " + path, e);
		}

		var star = MigratedSpellCards.starSapphire();
		var source = star.phases.get(star.entryPhase);
		var phaseId = new ResourceLocation(EXAMPLE_SPELL.getNamespace(), EXAMPLE_SPELL.getPath() + "/main");
		int duration = 240;
		int hp = 20;
		var entry = new PhaseDefinition(phaseId,
				List.of(new SetSpellHealthAction(SetSpellHealthAction.Mode.SET,
						NumberProvider.constant(hp), NumberProvider.constant(duration))),
				source.onTick, source.onExit, source.onDamage, source.transitions);
		var form = new SpellItemForm(true, 100, false, Optional.empty(), false, duration, hp);
		SpellRegistry.registerDefault(BuiltinSpellPresentation.decorate(
				new SpellDefinition(EXAMPLE_SPELL, star.display, form, phaseId, Map.of(phaseId, entry), star.difficulty), star.id));
	}

	@SubscribeEvent
	public static void buildTab(BuildCreativeModeTabContentsEvent event) {
		if (event.getTabKey().equals(YHDanmaku.TAB.getKey())) populateCreativeTab(event);
	}

	/**
	 * Call during creative tab build event to add dynamic spell item stacks.
	 */
	public static void populateCreativeTab(CreativeModeTab.Output output) {
		for (ResourceLocation id : List.of(EXAMPLE_NON_SPELL, EXAMPLE_SPELL)) {
			ItemStack stack = DynamicSpellItem.createStack(YHDanmaku.DYNAMIC_SPELL.get(), id);
			DynamicSpellItem.setComplete(stack, true);
			output.accept(stack);
		}
	}
}
