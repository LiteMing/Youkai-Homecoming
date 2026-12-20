package dev.xkmc.youkaishomecoming.content.spell.game;

import dev.xkmc.youkaishomecoming.content.spell.action.FireDanmakuAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellActions.*;
import dev.xkmc.youkaishomecoming.content.spell.action.TrackActions.*;
import dev.xkmc.youkaishomecoming.content.spell.condition.SpellCondition;
import dev.xkmc.youkaishomecoming.content.spell.condition.SpellConditions.*;
import dev.xkmc.youkaishomecoming.content.spell.definition.*;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProviders.*;

import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.world.item.DyeColor;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static dev.xkmc.youkaishomecoming.content.spell.action.TrackActions.Operation.*;

/** Builds ordinary editor nodes. No per-tick code or callbacks live in this definition. */
final class MarisaTracks {
	private static final NumberProvider ZERO = n(0), ONE = n(1), AGE = v("track_tick");
	private static final SpellCondition ULTIMATE = check("hp_delta", "<=", 0);

	private MarisaTracks() {}

	static List<SpellAction> actions(SpellAction select) {
		return List.of(select, vortex(), dash(), earth(), spark());
	}

	static Start start(String name) {
		return new Start(name, ONE, ONE, true);
	}

	static Start dashStart() {
		return new Start("dash_star", ONE, n(2), true);
	}

	private static FireDanmakuAction shot(YHDanmaku.Bullet type, ColorProvider color, int life, String position) {
		return new FireDanmakuAction(type, color, ONE, ONE, n(life), ZERO, n(360), ZERO,
				PatternType.RING, OriginConfig.caster(), new AimMode.AimModes.Target(),
				Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), 1)
				.withLaunchVectors(Optional.of(new FireDanmakuAction.LaunchVectors(position, "vel")));
	}

	private static Track vortex() {
		var arm = v("arm");
		var palette = new ColorProvider.Indexed(arm, List.of(DyeColor.RED, DyeColor.YELLOW,
				DyeColor.GREEN, DyeColor.CYAN, DyeColor.BLUE).stream().map(DanmakuColor::of).toList());
		var spark = shot(YHDanmaku.Bullet.SPARK, palette, 80, "pos")
				.withMover(Optional.of(new MoverConfigs.AccelerationConfig(ZERO, ZERO, ZERO).withVector("acc")));
		var pair = v("pair");
		var pairAngle = mul(n(24), pair);
		var angle = add(add(mul(AGE, n(7)), mul(n(72), arm)), pairAngle);
		var launch = add(add(mul(AGE, n(-4)), mul(n(72), v("ray"))), pairAngle);
		var speed = add(add(n(.35), mul(pair, n(.2))), new SinRad(add(mul(AGE, n(.1)), arm), .15, 0));
		var magnitude = mul(mul(speed, n(.8)), choose(check("track_tick", "<", 40), .1, .8));
		var acceleration = mul(mul(n(.05), choose(check("track_tick", "<", 20), .5, .9)),
				choose(check("health_fraction", "<=", .05), .5, 1));
		return new Track("black_hole", n(121), false, List.of(
				scale("offset", "forward", n(-24)),
				sum("origin", "center", "offset"),
				scale("acc", "forward", acceleration),
				repeat(5, "arm", repeat(2, "pair",
						op("radial", PLANE, "forward", angle, ZERO, mul(AGE, n(.2))),
						sum("pos", "origin", "radial"),
						repeat(2, "ray",
								op("vel", PLANE, "forward", launch, ZERO, magnitude),
								spark)))));
	}

	private static Track dash() {
		var noise = mul(add(new RandomRange(0, 1), n(-.5)), n(.1));
		return new Track("dash_star", n(41), true, List.of(
				when(check("track_tick", "==", 0),
						op("dash", OFFSET, "to_target", noise, noise, ONE),
						op("dash", NORMALIZE, "dash", ZERO, ZERO, ONE)),
				new Velocity("dash", choose(check("track_tick", "<", 40), 2.5, 0)),
				// The legacy stop tick resets the clock before emitting its five stars.
				repeat(5, "star",
						op("vel", ROTATE, "aim", new RandomRange(-30, 30), new RandomRange(-30, 30),
								new RandomRange(.5, 1)),
						scale("trail", "dash", v("star")),
						sum("pos", "center", "trail"),
						shot(YHDanmaku.Bullet.STAR, new ColorProvider.RandomChoice(
								Arrays.stream(DyeColor.values()).map(DanmakuColor::of).toList()), 80, "pos"))));
	}

	private static Track earth() {
		return new Track("earth_light", n(101), true, List.of(repeat(2, "beam",
				new Vector("sample", OFFSET, "target", "zero", new GaussianRandom(0, 10), ZERO, new GaussianRandom(0, 10), ONE),
				op("pos", GROUND, "sample", n(20), n(-1), ONE),
				new Vector("up", OFFSET, "zero", "zero", new GaussianRandom(0, 1), n(5), new GaussianRandom(0, 1), ONE),
				op("dir", NORMALIZE, "up", ZERO, ZERO, ONE),
				new Laser("red,blue", Selection.COIN, ZERO, n(60), n(80), "pos", "dir",
						Attachment.NONE, n(20), n(20), n(60), n(20)))));
	}

	private static Track spark() {
		var doubleBeam = new AndCondition(List.of(check("health_fraction", "<=", .5), new NotCondition(ULTIMATE)));
		var mirror = new Orbit("aim", v("mirror_radius"), v("mirror_speed"),
				v("mirror_turn"), n(20), add(n(101), mul(n(-1), AGE)), true, List.of(
				when(check("emitter_tick", "==", 0), warning("facing", Attachment.ORBIT)),
				when(check("emitter_tick", ">", 20), volley("facing", false))));
		return new Track("master_spark", choose(ULTIMATE, 151, 101), false, List.of(
				// The original divides by integer 10 in float for mode, but by double for speed.
				new SetVariable("hp_delta", add(v("caster_health"), mul(n(-1), new Float32(new Div(new CasterMaxHealth(), n(10)))))),
				new Velocity("zero", ZERO),
				when(check("track_tick", "==", 0), warning("aim", Attachment.CASTER)),
				when(check("track_tick", ">", 20),
						new Vector("aim", APPROACH, "aim", "to_target", n(.02), ZERO, ZERO, ONE),
						volley("aim", true)),
				when(doubleBeam, mirror)));
	}

	private static Laser warning(String direction, Attachment attachment) {
		return new Laser("yellow", Selection.INDEX, ZERO, ONE, n(80), "center", direction,
				attachment, n(20), ONE, ZERO, n(2));
	}

	private static SequenceAction volley(String direction, boolean scaleWithHealth) {
		var ultimate = scaleWithHealth ? ULTIMATE : new AlwaysCondition(false);
		var spread = mul(new RandomRange(-15, 15), choose(ultimate, 2, 1));
		var speedScale = scaleWithHealth ? choose(check("health_fraction", "<=", .1), .5, 1) : ONE;
		var speed = mul(mul(new RandomRange(2, 3), speedScale), choose(ultimate, .5, 1));
		var yellow = shot(YHDanmaku.Bullet.SPARK, ColorProvider.constant(DyeColor.YELLOW), 40, "center");
		return new SequenceAction(List.of(
				repeat(20, "star",
						scale("along", direction, add(mul(v("star"), n(1.4)), n(2))),
						sum("pos", "center", "along"),
						op("vel", ROTATE, direction, spread, spread, speed),
						shot(YHDanmaku.Bullet.STAR, ColorProvider.constant(DyeColor.WHITE), 40, "pos")),
				// Consume the same three random samples even when the yellow projectile is suppressed.
				repeat(10, "spark",
						op("vel", ROTATE, direction, new RandomRange(-60, 60), new RandomRange(-60, 60),
								mul(add(mul(new RandomRange(0, 1), n(.3)), n(.6)), speedScale)),
						when(new NotCondition(ultimate), yellow))));
	}

	private static NumberProvider n(double x) { return NumberProvider.constant(x); }
	private static NumberProvider v(String name) { return new Variable(name); }
	private static NumberProvider add(NumberProvider a, NumberProvider b) { return new Add(a, b); }
	private static NumberProvider mul(NumberProvider a, NumberProvider b) { return new Mul(a, b); }
	private static NumberProvider choose(SpellCondition condition, double yes, double no) {
		if (condition instanceof AlwaysCondition fixed) return n(fixed.value() ? yes : no);
		return new Conditional(condition, n(yes), n(no));
	}
	private static SpellCondition check(String name, String comparison, double value) {
		return new VariableCheck(name, comparison, value);
	}
	private static ConditionalAction when(SpellCondition condition, SpellAction... actions) {
		return new ConditionalAction(condition, List.of(actions), List.of());
	}
	private static RepeatAction repeat(int count, String index, SpellAction... actions) {
		return new RepeatAction(n(count), index, List.of(actions));
	}
	private static Vector scale(String key, String source, NumberProvider scale) {
		return op(key, COPY, source, ZERO, ZERO, scale);
	}
	private static Vector sum(String key, String a, String b) {
		return new Vector(key, ADD, a, b, ZERO, ZERO, ZERO, ONE);
	}
	private static Vector op(String key, Operation operation, String source, NumberProvider x, NumberProvider y, NumberProvider scale) {
		return new Vector(key, operation, source, "zero", x, y, ZERO, scale);
	}
}
