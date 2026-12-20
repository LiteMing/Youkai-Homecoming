package dev.xkmc.youkaishomecoming.content.spell.game;

import dev.xkmc.youkaishomecoming.content.spell.action.FireDanmakuAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpawnShooterAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellActions;
import dev.xkmc.youkaishomecoming.content.spell.condition.SpellConditions;
import dev.xkmc.youkaishomecoming.content.spell.definition.AimMode;
import dev.xkmc.youkaishomecoming.content.spell.definition.ColorProvider;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfigs;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProviders;
import dev.xkmc.youkaishomecoming.content.spell.definition.OriginConfig;
import dev.xkmc.youkaishomecoming.content.spell.definition.PatternType;
import dev.xkmc.youkaishomecoming.content.spell.definition.PhaseDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDisplay;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellItemForm;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyProfile;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Deterministic, pure-Shooter stage wave spells registered as built-in defaults so
 * STG stages can choreograph repeatable fairy/turret formations without vanilla mob AI.
 */
public final class StageWaveSpells {

	public static final ResourceLocation WING_FAN = YoukaisHomecoming.loc("stage_wave_wing_fan");
	public static final ResourceLocation RING_BLOOM = YoukaisHomecoming.loc("stage_wave_ring_bloom");
	public static final ResourceLocation MIDBOSS_TURRET = YoukaisHomecoming.loc("stage_wave_midboss_turret");

	private StageWaveSpells() {
	}

	public static void registerDefaults() {
		SpellRegistry.registerDefault(wingFan());
		SpellRegistry.registerDefault(ringBloom());
		SpellRegistry.registerDefault(midbossTurret());
	}

	/** Sweeping 3-shooter curved arc firing aimed 3-way cyan/blue rice volleys. */
	private static SpellDefinition wingFan() {
		SpellAction volley = new SpellActions.ConditionalAction(
				new SpellConditions.TickInterval(22, 12),
				List.of(new FireDanmakuAction(
						YHDanmaku.Bullet.MENTOS,
						ColorProvider.constant(DyeColor.LIGHT_BLUE),
						NumberProvider.constant(3),
						NumberProvider.constant(0.62),
						NumberProvider.constant(90),
						NumberProvider.constant(0),
						NumberProvider.constant(34),
						NumberProvider.constant(0),
						PatternType.LINE,
						OriginConfig.caster(),
						new AimMode.AimModes.Target(),
						Optional.empty(),
						Optional.empty(),
						Optional.empty(),
						Optional.empty(),
						0)),
				List.of());

		SpawnShooterAction spawn = new SpawnShooterAction(
				16, 4.0f, 160,
				OriginConfig.caster(),
				NumberProvider.constant(1),
				NumberProvider.constant(0.24),
				NumberProvider.constant(0),
				NumberProvider.constant(0),
				NumberProvider.constant(0),
				PatternType.AIMED,
				new AimMode.AimModes.CasterFacing(),
				Optional.empty(),
				Optional.empty(),
				Optional.empty(),
				Optional.of(MoverConfigs.FormulaMoverConfig.local(
						"min(16, tick * 0.18)",
						"4.5 * sin_rad(tick * 0.045)",
						"1.5 * sin_rad(tick * 0.09)",
						0.0)),
				List.of(volley));

		SpellAction waveTick = new SpellActions.ConditionalAction(
				new SpellConditions.TickInterval(14, 0),
				List.of(spawn),
				List.of());

		ResourceLocation phaseId = YoukaisHomecoming.loc("stage_wave_wing_fan/main");
		PhaseDefinition main = new PhaseDefinition(phaseId, List.of(), List.of(waveTick), List.of(), List.of(), List.of());
		return new SpellDefinition(
				WING_FAN,
				new SpellDisplay("Stage Wave: Wing Fan", "Deterministic curved Shooter stream",
						Optional.empty(), Optional.empty()),
				SpellItemForm.NONE,
				phaseId,
				Map.of(phaseId, main),
				DifficultyProfile.DEFAULT);
	}

	/** 3-shooter fan braking smoothly into a hover and emitting rotating magenta rings. */
	private static SpellDefinition ringBloom() {
		SpellAction ringShot = new SpellActions.ConditionalAction(
				new SpellConditions.TickInterval(26, 18),
				List.of(new FireDanmakuAction(
						YHDanmaku.Bullet.BALL,
						ColorProvider.constant(DyeColor.MAGENTA),
						NumberProvider.constant(10),
						NumberProvider.constant(0.45),
						NumberProvider.constant(100),
						new NumberProviders.Mul(new NumberProviders.PhaseTick(), NumberProvider.constant(3.5)),
						NumberProvider.constant(360),
						NumberProvider.constant(0),
						PatternType.RING,
						OriginConfig.caster(),
						new AimMode.AimModes.FixedDirection(new Vec3(0, 0, 1)),
						Optional.empty(),
						Optional.empty(),
						Optional.empty(),
						Optional.empty(),
						0)),
				List.of());

		SpawnShooterAction spawn = new SpawnShooterAction(
				24, 4.0f, 200,
				OriginConfig.caster(),
				NumberProvider.constant(3),
				NumberProvider.constant(0.36),
				NumberProvider.constant(0),
				NumberProvider.constant(50),
				NumberProvider.constant(0),
				PatternType.LINE,
				new AimMode.AimModes.CasterFacing(),
				Optional.empty(),
				Optional.empty(),
				Optional.empty(),
				Optional.of(new MoverConfigs.CompositeMoverConfig(List.of(
						new MoverConfigs.CompositeMoverConfig.Segment(24, new MoverConfigs.DecelerationConfig(1.0 / 24.0)),
						new MoverConfigs.CompositeMoverConfig.Segment(200, new MoverConfigs.ZeroMoverConfig())
				))),
				List.of(ringShot));

		ResourceLocation phaseId = YoukaisHomecoming.loc("stage_wave_ring_bloom/main");
		PhaseDefinition main = new PhaseDefinition(phaseId, List.of(spawn), List.of(), List.of(), List.of(), List.of());
		return new SpellDefinition(
				RING_BLOOM,
				new SpellDisplay("Stage Wave: Ring Bloom", "Hovering 3-Shooter crimson ring bloom",
						Optional.empty(), Optional.empty()),
				SpellItemForm.NONE,
				phaseId,
				Map.of(phaseId, main),
				DifficultyProfile.DEFAULT);
	}

	/** High-HP centerpiece objective Shooter alternating golden spiral rings and aimed fans. */
	private static SpellDefinition midbossTurret() {
		SpellAction spiralRing = new SpellActions.ConditionalAction(
				new SpellConditions.TickInterval(14, 10),
				List.of(new FireDanmakuAction(
						YHDanmaku.Bullet.STAR,
						ColorProvider.constant(DyeColor.ORANGE),
						NumberProvider.constant(12),
						NumberProvider.constant(0.48),
						NumberProvider.constant(110),
						new NumberProviders.Mul(new NumberProviders.PhaseTick(), NumberProvider.constant(5.0)),
						NumberProvider.constant(360),
						NumberProvider.constant(0),
						PatternType.RING,
						OriginConfig.caster(),
						new AimMode.AimModes.FixedDirection(new Vec3(0, 0, 1)),
						Optional.empty(),
						Optional.empty(),
						Optional.empty(),
						Optional.empty(),
						0)),
				List.of());

		SpellAction aimedFan = new SpellActions.ConditionalAction(
				new SpellConditions.TickInterval(36, 24),
				List.of(new FireDanmakuAction(
						YHDanmaku.Bullet.MENTOS,
						ColorProvider.constant(DyeColor.RED),
						NumberProvider.constant(5),
						NumberProvider.constant(0.68),
						NumberProvider.constant(100),
						NumberProvider.constant(0),
						NumberProvider.constant(48),
						NumberProvider.constant(0),
						PatternType.LINE,
						OriginConfig.caster(),
						new AimMode.AimModes.Target(),
						Optional.empty(),
						Optional.empty(),
						Optional.empty(),
						Optional.empty(),
						0)),
				List.of());

		// Bounded figure-8 patrol in front of the player: stays inside the arena for the full 2400-tick battle.
		SpawnShooterAction spawn = new SpawnShooterAction(
				120, 6.0f, 2400,
				OriginConfig.caster(),
				NumberProvider.constant(1),
				NumberProvider.constant(0.20),
				NumberProvider.constant(0),
				NumberProvider.constant(0),
				NumberProvider.constant(0),
				PatternType.AIMED,
				new AimMode.AimModes.CasterFacing(),
				Optional.empty(),
				Optional.empty(),
				Optional.empty(),
				Optional.of(MoverConfigs.FormulaMoverConfig.local(
						"1.2 * sin_rad(tick * 0.04)",
						"6.5 * sin_rad(tick * 0.035)",
						"1.6 * sin_rad(tick * 0.07)",
						0.0)),
				List.of(spiralRing, aimedFan));

		ResourceLocation phaseId = YoukaisHomecoming.loc("stage_wave_midboss_turret/main");
		PhaseDefinition main = new PhaseDefinition(phaseId, List.of(spawn), List.of(), List.of(), List.of(), List.of());
		return new SpellDefinition(
				MIDBOSS_TURRET,
				new SpellDisplay("Stage Wave: Midboss Turret", "Deterministic centerpiece objective Shooter",
						Optional.empty(), Optional.empty()),
				SpellItemForm.NONE,
				phaseId,
				Map.of(phaseId, main),
				DifficultyProfile.DEFAULT);
	}
}
