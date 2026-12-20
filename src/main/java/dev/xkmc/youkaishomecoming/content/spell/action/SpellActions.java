package dev.xkmc.youkaishomecoming.content.spell.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.content.spell.condition.SpellCondition;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.feedback.CueOrigin;
import dev.xkmc.youkaishomecoming.content.spell.feedback.SoundCue;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

public class SpellActions {

	private static final Map<String, Codec<? extends SpellAction>> REGISTRY = new HashMap<>();
	private static final Map<Class<?>, String> CLASS_TO_TYPE = new HashMap<>();

	static {
		register("set_variable", SetVariable.CODEC, SetVariable.class);
		register("add_variable", AddVariable.CODEC, AddVariable.class);
		register("clear_screen", ClearScreen.CODEC, ClearScreen.class);
		register("erase_enemy_danmaku", EraseEnemyDanmakuAction.CODEC, EraseEnemyDanmakuAction.class);
		register("force_phase", ForcePhase.CODEC, ForcePhase.class);
		register("force_spell", ForceSpell.CODEC, ForceSpell.class);
		register("fire_spell", FireSpell.CODEC, FireSpell.class);
		register("play_sound", PlaySoundAction.CODEC, PlaySoundAction.class);
		register("camera_shake", CameraShakeAction.CODEC, CameraShakeAction.class);
		register("run_command", RunCommandAction.CODEC, RunCommandAction.class);
		register("show_spell_title", ShowSpellTitleAction.CODEC, ShowSpellTitleAction.class);
		register("show_spell_card", ShowSpellCardAction.CODEC, ShowSpellCardAction.class);
		register("set_spell_circle", SetSpellCircleAction.CODEC, SetSpellCircleAction.class);
		register("spellcard_init", SetSpellHealthAction.CODEC, SetSpellHealthAction.class);
		register("set_spell_health", SetSpellHealthAction.CODEC);
		register("conditional", ConditionalAction.CODEC, ConditionalAction.class);
		register("sequence", SequenceAction.CODEC, SequenceAction.class);
		register("legacy_ticker", LegacyTickerAction.CODEC, LegacyTickerAction.class);
		register("track", TrackActions.Track.CODEC, TrackActions.Track.class);
		register("start_track", TrackActions.Start.CODEC, TrackActions.Start.class);
		register("end_track", TrackActions.End.CODEC, TrackActions.End.class);
		register("vector_math", TrackActions.Vector.CODEC, TrackActions.Vector.class);
		register("set_velocity", TrackActions.Velocity.CODEC, TrackActions.Velocity.class);
		register("vector_bullet", TrackActions.Bullet.CODEC, TrackActions.Bullet.class);
		register("vector_laser", TrackActions.Laser.CODEC, TrackActions.Laser.class);
		register("orbit_emitter", TrackActions.Orbit.CODEC, TrackActions.Orbit.class);
		register("marisa_pattern", MarisaPatternAction.CODEC, MarisaPatternAction.class);
		register("noop", NoopAction.CODEC, NoopAction.class);
		register("fire_danmaku", FireDanmakuAction.CODEC, FireDanmakuAction.class);
		register("fire_laser", FireLaserAction.CODEC, FireLaserAction.class);
		register("fire_text_danmaku", FireTextDanmakuAction.CODEC, FireTextDanmakuAction.class);
		register("repeat", RepeatAction.CODEC, RepeatAction.class);
		register("performance_exempt", PerformanceExemptAction.CODEC, PerformanceExemptAction.class);
		register("delay", DelayAction.CODEC, DelayAction.class);
		register("teleport", TeleportAction.CODEC, TeleportAction.class);
		register("spawn_shooter", SpawnShooterAction.CODEC, SpawnShooterAction.class);
		register("burst", BurstAction.CODEC, BurstAction.class);
		register("disabled", DisabledAction.CODEC, DisabledAction.class);
		register("broken", BrokenAction.CODEC, BrokenAction.class);
		register("confine_target", ConfineTargetAction.CODEC, ConfineTargetAction.class);
		register("set_entity_nbt", SetEntityNbtAction.CODEC, SetEntityNbtAction.class);
		register("set_invulnerable", SetInvulnerableAction.CODEC, SetInvulnerableAction.class);
		register("set_danmaku_protection", SetDanmakuProtectionAction.CODEC, SetDanmakuProtectionAction.class);
		register("freeze_on_tick", FreezeOnTickAction.CODEC, FreezeOnTickAction.class);
		register("teleport_random", TeleportRandomAction.CODEC, TeleportRandomAction.class);
		register("ysm_render", YsmRenderAction.CODEC, YsmRenderAction.class);
		register("caster_moves", CasterMovesAction.CODEC, CasterMovesAction.class);
		register("bounce", BounceAction.CODEC, BounceAction.class);
		register("bounce_source", BounceAction.CODEC, BounceAction.class);
		register("expire_source", ExpireSourceAction.CODEC, ExpireSourceAction.class);
		register("discard_source", DiscardSourceAction.CODEC, DiscardSourceAction.class);
		register("continue_source", ContinueSourceAction.CODEC, ContinueSourceAction.class);
		register("hold_source", HoldSourceAction.CODEC, HoldSourceAction.class);
	}

	public static void register(String id, Codec<? extends SpellAction> codec) {
		REGISTRY.put(id, codec);
	}

	public static void register(String id, Codec<? extends SpellAction> codec, Class<? extends SpellAction> clazz) {
		REGISTRY.put(id, codec);
		CLASS_TO_TYPE.put(clazz, id);
	}

	private static String getType(SpellAction action) {
		String type = CLASS_TO_TYPE.get(action.getClass());
		if (type != null) return type;
		throw new IllegalStateException("Unknown action type: " + action.getClass());
	}

	/**
	 * Returns the registered type ID for the given action, or null if unknown.
	 */
	public static String getTypeId(SpellAction action) {
		return CLASS_TO_TYPE.get(action.getClass());
	}

	/**
	 * Snapshot of the action discriminator IDs understood by the current Codec.
	 * This is intentionally exposed for generated prompts and compatibility
	 * adapters; the Codec registry remains the runtime authority.
	 */
	public static Set<String> typeIds() {
		return Set.copyOf(new TreeSet<>(REGISTRY.keySet()));
	}

	@SuppressWarnings("unchecked")
	static final Codec<SpellAction> DISPATCH_CODEC = Codec.STRING.dispatch(
			"type",
			SpellActions::getType,
			id -> {
				var codec = REGISTRY.get(id);
				if (codec == null) throw new IllegalStateException("Unknown action: " + id);
				return (Codec<SpellAction>) (Codec<?>) codec;
			}
	);

	// --- Action implementations ---

	public record SetVariable(String key, NumberProvider value) implements SpellAction {
		public static final Codec<SetVariable> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("key").forGetter(SetVariable::key),
				NumberProvider.CODEC.fieldOf("value").forGetter(SetVariable::value)
		).apply(i, SetVariable::new));

		/** Convenience constructor for constant values. */
		public SetVariable(String key, double constantValue) {
			this(key, NumberProvider.constant(constantValue));
		}

		@Override
		public void execute(SpellContext ctx) {
			ctx.setVariable(key, value.get(ctx));
		}
	}

	public record AddVariable(String key, double delta) implements SpellAction {
		public static final Codec<AddVariable> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("key").forGetter(AddVariable::key),
				Codec.DOUBLE.fieldOf("delta").forGetter(AddVariable::delta)
		).apply(i, AddVariable::new));

		@Override
		public void execute(SpellContext ctx) {
			ctx.setVariable(key, ctx.getVariable(key) + delta);
		}
	}

	public record ClearScreen() implements SpellAction {
		public static final Codec<ClearScreen> CODEC = Codec.unit(ClearScreen::new);

		@Override
		public void execute(SpellContext ctx) {
			ctx.clearDanmaku();
		}
	}

	public record ForcePhase(ResourceLocation phaseId, boolean clearScreen) implements SpellAction {
		public static final Codec<ForcePhase> CODEC = RecordCodecBuilder.create(i -> i.group(
				ResourceLocation.CODEC.fieldOf("phase_id").forGetter(ForcePhase::phaseId),
				Codec.BOOL.optionalFieldOf("clear_screen", true).forGetter(ForcePhase::clearScreen)
		).apply(i, ForcePhase::new));

		@Override
		public void execute(SpellContext ctx) {
			if (ctx.holder() instanceof dev.xkmc.youkaishomecoming.content.spell.preview.PreviewCardHolder preview
					&& preview.switchPhase(phaseId, clearScreen)) {
				return;
			}
			ctx.runtime().forceTransition(ctx, phaseId, clearScreen);
		}
	}

	public record ForceSpell(ResourceLocation spellId, boolean clearScreen) implements SpellAction {
		public static final Codec<ForceSpell> CODEC = RecordCodecBuilder.create(i -> i.group(
				ResourceLocation.CODEC.fieldOf("spell_id").forGetter(ForceSpell::spellId),
				Codec.BOOL.optionalFieldOf("clear_screen", true).forGetter(ForceSpell::clearScreen)
		).apply(i, ForceSpell::new));

		@Override
		public void execute(SpellContext ctx) {
			ctx.switchSpell(spellId, clearScreen);
		}
	}

	public record FireSpell(ResourceLocation spellId, Optional<ResourceLocation> phaseId,
							NumberProvider duration) implements SpellAction {
		public static final Codec<FireSpell> CODEC = RecordCodecBuilder.create(i -> i.group(
				ResourceLocation.CODEC.fieldOf("spell_id").forGetter(FireSpell::spellId),
				ResourceLocation.CODEC.optionalFieldOf("phase_id").forGetter(FireSpell::phaseId),
				NumberProvider.CODEC.optionalFieldOf("duration", NumberProvider.constant(1)).forGetter(FireSpell::duration)
		).apply(i, FireSpell::new));

		public FireSpell(ResourceLocation spellId, @Nullable ResourceLocation phaseId, int duration) {
			this(spellId, Optional.ofNullable(phaseId), NumberProvider.constant(duration));
		}

		@Override
		public void execute(SpellContext ctx) {
			var definition = SpellRegistry.get(spellId);
			if (definition == null) {
				return;
			}
			int ticks = Math.max(0, (int) duration.get(ctx));
			ctx.runtime().startChildRuntime(ctx.holder(), definition, phaseId.orElse(null), ticks, ctx.protectionSource());
		}
	}

	public record PlaySoundAction(ResourceLocation soundId, float volume, float pitch,
			SoundSource source, CueOrigin origin, double radius, boolean attenuation) implements SpellAction {
		public static final Codec<PlaySoundAction> CODEC = RecordCodecBuilder.create(i -> i.group(
				ResourceLocation.CODEC.fieldOf("sound").forGetter(PlaySoundAction::soundId),
				Codec.FLOAT.optionalFieldOf("volume", 1.0f).forGetter(PlaySoundAction::volume),
				Codec.FLOAT.optionalFieldOf("pitch", 1.0f).forGetter(PlaySoundAction::pitch),
				Codec.STRING.optionalFieldOf("source", "hostile").xmap(SpellActions::soundSource,
						SoundSource::getName).forGetter(PlaySoundAction::source),
				Codec.STRING.optionalFieldOf("origin", "caster").xmap(SpellActions::cueOrigin,
						value -> value.name().toLowerCase(java.util.Locale.ROOT)).forGetter(PlaySoundAction::origin),
				Codec.DOUBLE.optionalFieldOf("radius", 0d).forGetter(PlaySoundAction::radius),
				Codec.BOOL.optionalFieldOf("attenuation", true).forGetter(PlaySoundAction::attenuation)
		).apply(i, PlaySoundAction::new));

		public PlaySoundAction(ResourceLocation soundId, float volume, float pitch) {
			this(soundId, volume, pitch, SoundSource.HOSTILE, CueOrigin.CASTER, 0, true);
		}

		@Override
		public void execute(SpellContext ctx) {
			if (ForgeRegistries.SOUND_EVENTS.containsKey(soundId)) {
				ctx.feedback().playSound(new SoundCue(soundId, source, origin, null,
						volume, pitch, radius, attenuation));
			}
		}
	}

	private static SoundSource soundSource(String value) {
		if (value == null) return SoundSource.HOSTILE;
		try {
			return SoundSource.valueOf(value.toUpperCase(java.util.Locale.ROOT));
		} catch (IllegalArgumentException ignored) {
			return SoundSource.HOSTILE;
		}
	}

	private static CueOrigin cueOrigin(String value) {
		if (value == null) return CueOrigin.CASTER;
		try {
			return CueOrigin.valueOf(value.toUpperCase(java.util.Locale.ROOT));
		} catch (IllegalArgumentException ignored) {
			return CueOrigin.CASTER;
		}
	}

	public record ConditionalAction(SpellCondition condition, List<SpellAction> ifTrue,
									List<SpellAction> ifFalse) implements SpellAction {
		public static final Codec<ConditionalAction> CODEC = RecordCodecBuilder.create(i -> i.group(
				SpellCondition.CODEC.fieldOf("condition").forGetter(ConditionalAction::condition),
				SpellAction.CODEC.listOf().fieldOf("if_true").forGetter(ConditionalAction::ifTrue),
				SpellAction.CODEC.listOf().optionalFieldOf("if_false", List.of()).forGetter(ConditionalAction::ifFalse)
		).apply(i, ConditionalAction::new));

		@Override
		public void execute(SpellContext ctx) {
			var actions = condition.test(ctx) ? ifTrue : ifFalse;
			ctx.executeList(actions);
		}
	}

	public record SequenceAction(List<SpellAction> actions) implements SpellAction {
		public static final Codec<SequenceAction> CODEC = RecordCodecBuilder.create(i -> i.group(
				SpellAction.CODEC.listOf().fieldOf("actions").forGetter(SequenceAction::actions)
		).apply(i, SequenceAction::new));

		@Override
		public void execute(SpellContext ctx) {
			ctx.executeList(actions);
		}
	}

	public record NoopAction() implements SpellAction {
		public static final Codec<NoopAction> CODEC = Codec.unit(NoopAction::new);

		@Override
		public void execute(SpellContext ctx) {
		}
	}

	/**
	 * Repeats body actions count times in a single tick, setting indexVariable to the current iteration index.
	 * Enables compound patterns like "outer ring 8 x inner ring 3".
	 * JSON: {"type": "repeat", "count": 8, "index_variable": "i", "body": [...]}
	 */
	public record RepeatAction(NumberProvider count, String indexVariable,
							   List<SpellAction> body) implements SpellAction {
		public static final Codec<RepeatAction> CODEC = RecordCodecBuilder.create(i -> i.group(
				NumberProvider.CODEC.fieldOf("count").forGetter(RepeatAction::count),
				Codec.STRING.optionalFieldOf("index_variable", "i").forGetter(RepeatAction::indexVariable),
				SpellAction.CODEC.listOf().fieldOf("body").forGetter(RepeatAction::body)
		).apply(i, RepeatAction::new));

		@Override
		public void execute(SpellContext ctx) {
			int n = (int) count.get(ctx);
			for (int idx = 0; idx < n; idx++) {
				if (ctx.shouldAbortActionList()) break;
				ctx.setVariable(indexVariable, idx);
				ctx.executeList(body);
			}
		}
	}

	/**
	 * Wrapper that disables a child action. The inner action is preserved but never executed.
	 * Used by the editor to temporarily disable nodes without deleting them.
	 */
	public record DisabledAction(SpellAction inner) implements SpellAction {
		public static final Codec<DisabledAction> CODEC = RecordCodecBuilder.create(i -> i.group(
				SpellAction.CODEC.fieldOf("inner").forGetter(DisabledAction::inner)
		).apply(i, DisabledAction::new));

		@Override
		public void execute(SpellContext ctx) {
			// Intentionally empty — disabled action does nothing
		}
	}

	/**
	 * Placeholder for a JSON fragment the editor could not decode.
	 *
	 * <p>When the Raw JSON panel fails a strict parse, {@code SpellJsonSalvage}
	 * rebuilds the tree action by action and wraps each undecodable element in one
	 * of these, so the node panel still comes up and the user can inspect, replace
	 * or delete the offending node instead of staring at a single error string.
	 *
	 * <p>The original fragment is kept as a raw string rather than a parsed element,
	 * so re-encoding a salvaged definition can never fail a second time.
	 *
	 * <p>It never executes, and {@code SpecialNodeCounter} classifies it as DENY —
	 * that is what keeps a salvaged definition out of certification and out of a
	 * survival draft save.
	 */
	public record BrokenAction(String originalType, String rawJson, String error) implements SpellAction {
		public static final Codec<BrokenAction> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.optionalFieldOf("original_type", "").forGetter(BrokenAction::originalType),
				Codec.STRING.optionalFieldOf("raw", "").forGetter(BrokenAction::rawJson),
				Codec.STRING.optionalFieldOf("error", "").forGetter(BrokenAction::error)
		).apply(i, BrokenAction::new));

		@Override
		public void execute(SpellContext ctx) {
			// Intentionally empty — a fragment we could not decode must never run.
		}
	}
}
