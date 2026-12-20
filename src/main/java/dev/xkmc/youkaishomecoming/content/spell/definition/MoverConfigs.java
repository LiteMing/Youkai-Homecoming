package dev.xkmc.youkaishomecoming.content.spell.definition;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuHelper;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.TrackContext;
import dev.xkmc.youkaishomecoming.content.spell.mover.*;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.Vec3;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MoverConfigs {

	private static final Map<String, Codec<? extends MoverConfig>> REGISTRY = new HashMap<>();
	private static final Map<Class<?>, String> CLASS_TO_TYPE = new HashMap<>();

	static {
		register("acceleration", AccelerationConfig.CODEC, AccelerationConfig.class);
		register("deceleration", DecelerationConfig.CODEC, DecelerationConfig.class);
		register("composite", CompositeMoverConfig.CODEC, CompositeMoverConfig.class);
		register("layered", LayeredMoverConfig.CODEC, LayeredMoverConfig.class);
		register("zero", ZeroMoverConfig.CODEC, ZeroMoverConfig.class);
		register("bezier", BezierMoverConfig.CODEC, BezierMoverConfig.class);
		register("spline", SplineMoverConfig.CODEC, SplineMoverConfig.class);
		register("formula", FormulaMoverConfig.CODEC, FormulaMoverConfig.class);
		register("attached", AttachedMoverConfig.CODEC, AttachedMoverConfig.class);
		register("orbital", OrbitalMoverConfig.CODEC, OrbitalMoverConfig.class);
		register("tracing", TracingConfig.CODEC, TracingConfig.class);
	}

	public static void register(String id, Codec<? extends MoverConfig> codec, Class<? extends MoverConfig> clazz) {
		REGISTRY.put(id, codec);
		CLASS_TO_TYPE.put(clazz, id);
	}

	static boolean knownType(String type) {
		return REGISTRY.containsKey(type);
	}

	private static String getType(MoverConfig config) {
		String type = CLASS_TO_TYPE.get(config.getClass());
		if (type != null) return type;
		throw new IllegalStateException("Unknown MoverConfig type: " + config.getClass());
	}

	/**
	 * Returns the registered type ID string for the given MoverConfig instance,
	 * or null if the type is not registered.
	 */
	public static String getTypeId(MoverConfig config) {
		return CLASS_TO_TYPE.get(config.motion().getClass());
	}

	private static final Pattern FORMULA_VARIABLE = Pattern.compile("\\$([A-Za-z_][A-Za-z0-9_]*)");

	/** Use the same launch-time substitutions for the editor, Raw JSON and certification. */
	public static boolean validFormula(String formula) {
		if (formula == null || formula.isBlank()) return false;
		String sample = FORMULA_VARIABLE.matcher(formula).replaceAll("1.0")
				.replaceAll("\\b(?:phase_tick|total_tick)\\b", "1.0");
		return FormulaExpr.parseRich(sample) != null;
	}

	private static String bindFormula(String formula, SpellContext ctx) {
		if (formula == null || formula.isBlank()) return "0";
		if (ctx == null) return formula;
		Matcher matcher = FORMULA_VARIABLE.matcher(formula);
		StringBuffer sb = new StringBuffer();
		while (matcher.find()) {
			matcher.appendReplacement(sb, Matcher.quoteReplacement(formatFormulaNumber(ctx.getVariable(matcher.group(1)))));
		}
		matcher.appendTail(sb);
		return sb.toString()
				.replaceAll("\\bphase_tick\\b", formatFormulaNumber(ctx.phaseTick()))
				.replaceAll("\\btotal_tick\\b", formatFormulaNumber(ctx.totalTick()));
	}

	private static String formatFormulaNumber(double value) {
		if (!Double.isFinite(value)) return "0";
		return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
	}

	private static double getNumber(NumberProvider provider, SpellContext ctx) {
		if (ctx != null) return provider.get(ctx);
		if (provider instanceof NumberProviders.Constant c) return c.value();
		return 0;
	}

	private static int getTicks(NumberProvider provider, SpellContext ctx) {
		return Math.max(0, (int) Math.round(getNumber(provider, ctx)));
	}

	@SuppressWarnings("unchecked")
	static final Codec<MoverConfig> DISPATCH_CODEC = Codec.STRING.dispatch(
			"type",
			MoverConfigs::getType,
			id -> {
				var codec = REGISTRY.get(id);
				if (codec == null) throw new IllegalStateException("Unknown MoverConfig: " + id);
				return (Codec<MoverConfig>) (Codec<?>) codec;
			}
	);

	/**
	 * Adds acceleration to the projectile (creates BoundedAccelerationMover).
	 * Supports independent XYZ acceleration and optional per-axis terminal velocities.
	 * JSON: {"type": "acceleration", "x": 0.02, "y": -0.03, "z": 0, "terminal_vx": 0.8, "terminal_vy": -0.6}
	 */
	public record AccelerationConfig(
			NumberProvider x,
			NumberProvider y,
			NumberProvider z,
			Optional<NumberProvider> terminalVx,
			Optional<NumberProvider> terminalVy,
			Optional<NumberProvider> terminalVz,
			Optional<String> space,
			Optional<String> vector
	) implements MoverConfig {
		public AccelerationConfig(NumberProvider x, NumberProvider y, NumberProvider z,
				Optional<NumberProvider> terminalVx, Optional<NumberProvider> terminalVy,
				Optional<NumberProvider> terminalVz, Optional<String> space) {
			this(x, y, z, terminalVx, terminalVy, terminalVz, space, Optional.empty());
		}

		public AccelerationConfig withVector(String name) {
			return new AccelerationConfig(x, y, z, terminalVx, terminalVy, terminalVz, space, Optional.of(name));
		}

		/** Normalize malformed/legacy editor payloads before they reach a mover. */
		public AccelerationConfig {
			x = x == null ? NumberProvider.constant(0) : x;
			y = y == null ? NumberProvider.constant(0) : y;
			z = z == null ? NumberProvider.constant(0) : z;
			terminalVx = terminalVx == null ? Optional.empty() : terminalVx;
			terminalVy = terminalVy == null ? Optional.empty() : terminalVy;
			terminalVz = terminalVz == null ? Optional.empty() : terminalVz;
			space = space == null ? Optional.empty() : space.filter(s -> !s.isBlank());
			vector = vector == null ? Optional.empty() : vector.filter(s -> !s.isBlank());
		}

		public static final Codec<AccelerationConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
				NumberProvider.CODEC.optionalFieldOf("x", NumberProvider.constant(0)).forGetter(AccelerationConfig::x),
				NumberProvider.CODEC.optionalFieldOf("y", NumberProvider.constant(0)).forGetter(AccelerationConfig::y),
				NumberProvider.CODEC.optionalFieldOf("z", NumberProvider.constant(0)).forGetter(AccelerationConfig::z),
				NumberProvider.CODEC.optionalFieldOf("terminal_vx").forGetter(AccelerationConfig::terminalVx),
				NumberProvider.CODEC.optionalFieldOf("terminal_vy").forGetter(AccelerationConfig::terminalVy),
				NumberProvider.CODEC.optionalFieldOf("terminal_vz").forGetter(AccelerationConfig::terminalVz),
				Codec.STRING.optionalFieldOf("space").forGetter(AccelerationConfig::space),
				Codec.STRING.optionalFieldOf("vector").forGetter(AccelerationConfig::vector)
		).apply(i, AccelerationConfig::new));

		public AccelerationConfig(NumberProvider x, NumberProvider y, NumberProvider z) {
			this(x, y, z, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
		}

		public AccelerationConfig(Vec3 acceleration) {
			this(NumberProvider.constant(acceleration.x), NumberProvider.constant(acceleration.y),
					NumberProvider.constant(acceleration.z));
		}

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			return create(null, origin, velocity, velocity, null, null);
		}

		@Override
		public DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 baseDirection, Vec3 targetPos, Vec3 casterPos) {
			Vec3 rawAcc;
			if (vector.isPresent()) {
				rawAcc = ctx instanceof TrackContext track ? track.vector(vector.get()) : Vec3.ZERO;
				// Preserve the original analytic trajectory and floating-point order.
				if (!"local".equalsIgnoreCase(space.orElse("world"))
						&& terminalVx.isEmpty() && terminalVy.isEmpty() && terminalVz.isEmpty())
					return new RectMover(origin, velocity, rawAcc);
			} else {
				rawAcc = new Vec3(getNumber(x, ctx), getNumber(y, ctx), getNumber(z, ctx));
			}

			Double tvx = terminalVx.map(p -> getNumber(p, ctx)).orElse(null);
			Double tvy = terminalVy.map(p -> getNumber(p, ctx)).orElse(null);
			Double tvz = terminalVz.map(p -> getNumber(p, ctx)).orElse(null);

			if ("local".equalsIgnoreCase(space.orElse("world")) && velocity.lengthSqr() > 1e-8) {
				// Local space aligned with FormulaMover convention:
				// X = Forward (along velocity), Y = Right, Z = Up
				Vec3 fwd = velocity.normalize();
				Vec3 worldUp = Math.abs(fwd.y) > 0.99 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
				Vec3 right = fwd.cross(worldUp).normalize();
				Vec3 up = right.cross(fwd).normalize();

				return dev.xkmc.youkaishomecoming.content.spell.mover.BoundedAccelerationMover.local(
						origin, velocity, fwd, right, up, rawAcc, tvx, tvy, tvz);
			} else {
				return dev.xkmc.youkaishomecoming.content.spell.mover.BoundedAccelerationMover.world(
						origin, velocity, rawAcc, tvx, tvy, tvz);
			}
		}
	}

	/**
	 * Velocity-proportional deceleration: acceleration = -velocity * factor.
	 * At factor=0.06, a bullet with speed=1.0 decelerates to ~0 in ~17 ticks.
	 * JSON: {"type": "deceleration", "factor": 0.06}
	 */
	public record DecelerationConfig(NumberProvider factor) implements MoverConfig {
		public static final Codec<DecelerationConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
				NumberProvider.CODEC.fieldOf("factor").forGetter(DecelerationConfig::factor)
		).apply(i, DecelerationConfig::new));

		public DecelerationConfig(double factor) {
			this(NumberProvider.constant(factor));
		}

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			Vec3 acc = velocity.scale(-getNumber(factor, null));
			return new RectMover(origin, velocity, acc);
		}

		@Override
		public DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 baseDirection, Vec3 targetPos, Vec3 casterPos) {
			Vec3 acc = velocity.scale(-getNumber(factor, ctx));
			return new RectMover(origin, velocity, acc);
		}
	}

	/**
	 * Composite (segmented) motion: chains multiple movers with specified durations.
	 * JSON: {"type": "composite", "segments": [{"duration": 20, "mover": {"type": "acceleration", ...}}, ...]}
	 */
	public record CompositeMoverConfig(List<Segment> segments) implements MoverConfig {
		public record Segment(NumberProvider duration, MoverConfig mover) {
			public static final Codec<Segment> CODEC = RecordCodecBuilder.create(i -> i.group(
					NumberProvider.CODEC.fieldOf("duration").forGetter(Segment::duration),
					MoverConfig.CODEC.fieldOf("mover").forGetter(Segment::mover)
			).apply(i, Segment::new));

			public Segment(int duration, MoverConfig mover) {
				this(NumberProvider.constant(duration), mover);
			}
		}

		public static final Codec<CompositeMoverConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
				Segment.CODEC.listOf().fieldOf("segments").forGetter(CompositeMoverConfig::segments)
		).apply(i, CompositeMoverConfig::new));

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			return create(origin, velocity, velocity, Vec3.ZERO, Vec3.ZERO);
		}

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 baseDirection) {
			return create(origin, velocity, baseDirection, Vec3.ZERO, Vec3.ZERO);
		}

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 baseDirection, Vec3 targetPos, Vec3 casterPos) {
			// All segments share the same origin, velocity, and baseDirection.
			// Each sub-mover receives (global tick - segment start) as its local tick via CompositeMover.
			// Position continuity is achieved by the mover parameters themselves (not by chaining pos/vel).
			var composite = new CompositeMover(origin);
			for (var seg : segments) {
				composite.add(getTicks(seg.duration, null), seg.mover.create(origin, velocity, baseDirection, targetPos, casterPos));
			}
			return composite;
		}

		@Override
		public DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 baseDirection, Vec3 targetPos, Vec3 casterPos) {
			var composite = new CompositeMover(origin);
			for (var seg : segments) {
				composite.add(getTicks(seg.duration, ctx), seg.mover.create(ctx, origin, velocity, baseDirection, targetPos, casterPos));
			}
			return composite;
		}
	}

	/**
	 * Zero-velocity mover: projectile stays at its spawn position.
	 * JSON: {"type": "zero"}
	 */
	public record ZeroMoverConfig() implements MoverConfig {
		public static final Codec<ZeroMoverConfig> CODEC = Codec.unit(ZeroMoverConfig::new);

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			// Use actual ZeroMover (velocity-based, not position-based) to keep bullet
			// at its current position rather than teleporting back to origin.
			// rot0 = rot1 = current direction → no rotation change.
			Vec3 dir = velocity.lengthSqr() > 1e-8 ? velocity : new Vec3(0, 0, 1);
			return new ZeroMover(dir, dir, 1);
		}
	}

	/**
	 * Layered (additive) motion: multiple movers run simultaneously and their displacements are summed.
	 * Unlike composite which chains movers in time, layered applies all movers every tick.
	 * JSON: {"type": "layered", "layers": [{"type": "acceleration", ...}, {"type": "orbital", ...}]}
	 */
	public record LayeredMoverConfig(List<MoverConfig> layers) implements MoverConfig {
		public static final Codec<LayeredMoverConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
				MoverConfig.CODEC.listOf().fieldOf("layers").forGetter(LayeredMoverConfig::layers)
		).apply(i, LayeredMoverConfig::new));

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			return create(origin, velocity, velocity, Vec3.ZERO, Vec3.ZERO);
		}

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 baseDirection) {
			return create(origin, velocity, baseDirection, Vec3.ZERO, Vec3.ZERO);
		}

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 baseDirection, Vec3 targetPos, Vec3 casterPos) {
			var movers = new java.util.ArrayList<DanmakuMover>();
			for (var layer : layers) {
				movers.add(layer.create(origin, velocity, baseDirection, targetPos, casterPos));
			}
			return new LayeredMover(origin, movers);
		}

		@Override
		public DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 baseDirection, Vec3 targetPos, Vec3 casterPos) {
			var movers = new java.util.ArrayList<DanmakuMover>();
			for (var layer : layers) {
				movers.add(layer.create(ctx, origin, velocity, baseDirection, targetPos, casterPos));
			}
			return new LayeredMover(origin, movers);
		}
	}

	/**
	 * One or more cubic Bezier segments with automatic or explicit control points.
	 * Each segment has its own control points (relative to origin/velocity direction) and duration.
	 * The end point of segment N automatically becomes the start of segment N+1.
	 * JSON: {"type": "bezier", "segments": [{"end_forward": 15, "duration": 40}], "bend_up": 2}
	 */
	public record BezierMoverConfig(List<BezierSegment> segments, boolean automatic,
			NumberProvider bendRight, NumberProvider bendUp) implements MoverConfig {

		public BezierMoverConfig(List<BezierSegment> segments) {
			this(segments, false, NumberProvider.constant(0), NumberProvider.constant(0));
		}

		public BezierMoverConfig withSegments(List<BezierSegment> value) {
			return new BezierMoverConfig(List.copyOf(value), automatic, bendRight, bendUp);
		}

		public record BezierSegment(
				NumberProvider cp1Forward, NumberProvider cp1Right, NumberProvider cp1Up,
				NumberProvider cp2Forward, NumberProvider cp2Right, NumberProvider cp2Up,
				NumberProvider endForward, NumberProvider endRight, NumberProvider endUp,
				NumberProvider duration
		) {
			public static final Codec<BezierSegment> CODEC = RecordCodecBuilder.create(i -> i.group(
					NumberProvider.CODEC.optionalFieldOf("cp1_forward", NumberProvider.constant(5)).forGetter(BezierSegment::cp1Forward),
					NumberProvider.CODEC.optionalFieldOf("cp1_right", NumberProvider.constant(3)).forGetter(BezierSegment::cp1Right),
					NumberProvider.CODEC.optionalFieldOf("cp1_up", NumberProvider.constant(0)).forGetter(BezierSegment::cp1Up),
					NumberProvider.CODEC.optionalFieldOf("cp2_forward", NumberProvider.constant(10)).forGetter(BezierSegment::cp2Forward),
					NumberProvider.CODEC.optionalFieldOf("cp2_right", NumberProvider.constant(-3)).forGetter(BezierSegment::cp2Right),
					NumberProvider.CODEC.optionalFieldOf("cp2_up", NumberProvider.constant(0)).forGetter(BezierSegment::cp2Up),
					NumberProvider.CODEC.optionalFieldOf("end_forward", NumberProvider.constant(15)).forGetter(BezierSegment::endForward),
					NumberProvider.CODEC.optionalFieldOf("end_right", NumberProvider.constant(0)).forGetter(BezierSegment::endRight),
					NumberProvider.CODEC.optionalFieldOf("end_up", NumberProvider.constant(0)).forGetter(BezierSegment::endUp),
					NumberProvider.CODEC.optionalFieldOf("duration", NumberProvider.constant(40)).forGetter(BezierSegment::duration)
			).apply(i, BezierSegment::new));

			public BezierSegment(double cp1Forward, double cp1Right, double cp1Up,
								 double cp2Forward, double cp2Right, double cp2Up,
								 double endForward, double endRight, double endUp,
								 int duration) {
				this(NumberProvider.constant(cp1Forward), NumberProvider.constant(cp1Right), NumberProvider.constant(cp1Up),
						NumberProvider.constant(cp2Forward), NumberProvider.constant(cp2Right), NumberProvider.constant(cp2Up),
						NumberProvider.constant(endForward), NumberProvider.constant(endRight), NumberProvider.constant(endUp),
						NumberProvider.constant(duration));
			}
		}

		public static final Codec<BezierMoverConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
				BezierSegment.CODEC.listOf().comapFlatMap(list -> list.isEmpty()
						? com.mojang.serialization.DataResult.error(() -> "Bezier path requires an endpoint")
						: com.mojang.serialization.DataResult.success(list), list -> list).fieldOf("segments").forGetter(BezierMoverConfig::segments),
				Codec.BOOL.optionalFieldOf("automatic", true).forGetter(BezierMoverConfig::automatic),
				NumberProvider.CODEC.optionalFieldOf("bend_right", NumberProvider.constant(0)).forGetter(BezierMoverConfig::bendRight),
				NumberProvider.CODEC.optionalFieldOf("bend_up", NumberProvider.constant(0)).forGetter(BezierMoverConfig::bendUp)
		).apply(i, BezierMoverConfig::new));

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			return create(null, origin, velocity, velocity, Vec3.ZERO, Vec3.ZERO);
		}

		@Override
		public DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 baseDirection, Vec3 targetPos, Vec3 casterPos) {
			Vec3 dir = velocity.lengthSqr() > 1e-8 ? velocity.normalize() : new Vec3(0, 0, 1);
			var ori = DanmakuHelper.getOrientation(dir);

			var moverSegments = new java.util.ArrayList<MultiBezierMover.Segment>();
			Vec3 currentStart = origin;

			for (var seg : segments) {
				// In automatic mode skip the hidden providers (including random draws).
				Vec3 cp1 = currentStart, cp2 = currentStart;
				if (!automatic) {
					cp1 = currentStart
							.add(dir.scale(getNumber(seg.cp1Forward, ctx)))
							.add(ori.side().scale(getNumber(seg.cp1Right, ctx)))
							.add(ori.normal().scale(getNumber(seg.cp1Up, ctx)));
					cp2 = currentStart
							.add(dir.scale(getNumber(seg.cp2Forward, ctx)))
							.add(ori.side().scale(getNumber(seg.cp2Right, ctx)))
							.add(ori.normal().scale(getNumber(seg.cp2Up, ctx)));
				}
				Vec3 end = currentStart
						.add(dir.scale(getNumber(seg.endForward, ctx)))
						.add(ori.side().scale(getNumber(seg.endRight, ctx)))
						.add(ori.normal().scale(getNumber(seg.endUp, ctx)));

				moverSegments.add(new MultiBezierMover.Segment(currentStart, cp1, cp2, end, getTicks(seg.duration, ctx)));
				currentStart = end; // Chain: next segment starts where this one ends
			}

			if (automatic && !moverSegments.isEmpty()) {
				Vec3 bend = moverSegments.size() == 1
						? ori.side().scale(getNumber(bendRight, ctx)).add(ori.normal().scale(getNumber(bendUp, ctx)))
						: Vec3.ZERO;
				MultiBezierMover.smooth(moverSegments, bend);
			}
			return new MultiBezierMover(moverSegments);
		}
	}

	/**
	 * Spline mover: the projectile smoothly passes through a list of waypoints using Catmull-Rom interpolation.
	 * Only requires specifying the points the path goes through — no manual control points needed.
	 * Each waypoint is [forward, right, up] relative to the initial velocity direction.
	 * If closed=true, the path loops back to the start (useful for circular/orbital paths).
	 * JSON: {"type": "spline", "waypoints": [[5,5,0],[5,-5,0],[-5,-5,0],[-5,5,0]], "duration": 60, "closed": true}
	 */
	public record SplineMoverConfig(List<double[]> waypoints, NumberProvider duration, boolean closed) implements MoverConfig {
		public static final Codec<SplineMoverConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.DOUBLE.listOf().listOf().xmap(
						// List<List<Double>> -> List<double[]>
						lists -> lists.stream().map(l -> new double[]{
								l.size() > 0 ? l.get(0) : 0,
								l.size() > 1 ? l.get(1) : 0,
								l.size() > 2 ? l.get(2) : 0
						}).collect(java.util.stream.Collectors.toList()),
						// List<double[]> -> List<List<Double>>
						arrays -> arrays.stream().map(a -> List.of(a[0], a[1], a[2])).collect(java.util.stream.Collectors.toList())
				).comapFlatMap(points -> points.size() < 2
						? com.mojang.serialization.DataResult.error(() -> "Spline requires at least two points")
						: com.mojang.serialization.DataResult.success(points), points -> points)
						.fieldOf("waypoints").forGetter(SplineMoverConfig::waypoints),
				NumberProvider.CODEC.optionalFieldOf("duration", NumberProvider.constant(60)).forGetter(SplineMoverConfig::duration),
				Codec.BOOL.optionalFieldOf("closed", false).forGetter(SplineMoverConfig::closed)
		).apply(i, SplineMoverConfig::new));

		public SplineMoverConfig(List<double[]> waypoints, int duration, boolean closed) {
			this(waypoints, NumberProvider.constant(duration), closed);
		}

		@Override
		public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			return create(null, origin, velocity, velocity, Vec3.ZERO, Vec3.ZERO);
		}

		@Override
		public DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 baseDirection, Vec3 targetPos, Vec3 casterPos) {
			Vec3 dir = velocity.lengthSqr() > 1e-8 ? velocity.normalize() : new Vec3(0, 0, 1);
			var ori = DanmakuHelper.getOrientation(dir);

			// Convert relative waypoints to absolute world positions
			var absolutePoints = new java.util.ArrayList<Vec3>();
			for (var wp : waypoints) {
				Vec3 point = origin
						.add(dir.scale(wp[0]))
						.add(ori.side().scale(wp[1]))
						.add(ori.normal().scale(wp[2]));
				absolutePoints.add(point);
			}

			return new dev.xkmc.youkaishomecoming.content.spell.mover.SplineMover(absolutePoints, getTicks(duration, ctx), closed);
		}
	}

	/** Facing is orthogonal to the trajectory and is stored inline on any mover. */
	public record FacingConfig(MoverConfig path, NumberProvider rate) implements MoverConfig {
		@Override public Vec3 resolveTargetPos(SpellContext ctx, Vec3 origin) {
			return path.resolveTargetPos(ctx, origin);
		}

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			return create(null, origin, velocity, velocity, origin, origin);
		}

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 base) {
			return create(null, origin, velocity, base, origin, origin);
		}

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 base, Vec3 target, Vec3 caster) {
			return create(null, origin, velocity, base, target, caster);
		}

		@Override public DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 base, Vec3 target, Vec3 caster) {
			return new FixedDirMover(path.create(ctx, origin, velocity, base, target, caster),
					direction(velocity, base), getNumber(rate, ctx));
		}
	}

	private static Vec3 direction(Vec3 preferred, Vec3 fallback) {
		if (preferred != null && preferred.lengthSqr() > 1e-8) return preferred.normalize();
		return fallback != null && fallback.lengthSqr() > 1e-8 ? fallback.normalize() : new Vec3(0, 0, 1);
	}

	public record AttachedMoverConfig(boolean followFacing) implements MoverConfig {
		public static final Codec<AttachedMoverConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.optionalFieldOf("follow_facing", false).forGetter(AttachedMoverConfig::followFacing)
		).apply(i, AttachedMoverConfig::new));

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			return followFacing ? new AttachedFreeRotMover() : new AttachedMover();
		}
	}

	/** Cross-section, launch plane or horizontal plane. Formula offsets add to the numeric controls. */
	public record OrbitalMoverConfig(String plane, NumberProvider angularSpeed, NumberProvider angularAccel,
			NumberProvider initialAngle, String radius, NumberProvider radialSpeed, NumberProvider radialAccel,
			NumberProvider axialSpeed, String drift) implements MoverConfig {
		private static final Codec<String> EXPR = Codec.either(Codec.STRING, Codec.DOUBLE)
				.xmap(value -> value.map(s -> s, MoverConfigs::formatFormulaNumber), Either::left);
		public static final Codec<OrbitalMoverConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.optionalFieldOf("plane", "cross").forGetter(OrbitalMoverConfig::plane),
				NumberProvider.CODEC.optionalFieldOf("angular_speed", NumberProvider.constant(0)).forGetter(OrbitalMoverConfig::angularSpeed),
				NumberProvider.CODEC.optionalFieldOf("angular_accel", NumberProvider.constant(0)).forGetter(OrbitalMoverConfig::angularAccel),
				NumberProvider.CODEC.optionalFieldOf("initial_angle", NumberProvider.constant(0)).forGetter(OrbitalMoverConfig::initialAngle),
				EXPR.optionalFieldOf("radius", "0").forGetter(OrbitalMoverConfig::radius),
				NumberProvider.CODEC.optionalFieldOf("radial_speed", NumberProvider.constant(0)).forGetter(OrbitalMoverConfig::radialSpeed),
				NumberProvider.CODEC.optionalFieldOf("radial_accel", NumberProvider.constant(0)).forGetter(OrbitalMoverConfig::radialAccel),
				NumberProvider.CODEC.optionalFieldOf("axial_speed", NumberProvider.constant(0)).forGetter(OrbitalMoverConfig::axialSpeed),
				EXPR.optionalFieldOf("drift", "0").forGetter(OrbitalMoverConfig::drift)
		).apply(i, OrbitalMoverConfig::new));

		public static OrbitalMoverConfig spiral() {
			var zero = NumberProvider.constant(0);
			return new OrbitalMoverConfig("cross", NumberProvider.constant(12), zero, zero, "0",
					NumberProvider.constant(.04), zero, NumberProvider.constant(.3), "0");
		}

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			return create(origin, velocity, velocity);
		}

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 base) {
			return create(null, origin, velocity, base, origin, origin);
		}

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 base, Vec3 target, Vec3 caster) {
			return create(null, origin, velocity, base, target, caster);
		}

		@Override public DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 base, Vec3 target, Vec3 caster) {
			return new OrbitalMover(origin, direction(base, velocity), velocity, getNumber(angularSpeed, ctx),
					bindFormula(radius, ctx), bindFormula(drift, ctx), plane, getNumber(initialAngle, ctx),
					getNumber(angularAccel, ctx), getNumber(radialSpeed, ctx), getNumber(radialAccel, ctx), getNumber(axialSpeed, ctx)).coordinates(target, caster);
		}
	}

	/** Formula coordinates are independent of the shared drift direction. */
	public record FormulaMoverConfig(String x, String y, String z, NumberProvider speed, String aim, String space) implements MoverConfig {
		public static final Codec<FormulaMoverConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.optionalFieldOf("x", "0").forGetter(FormulaMoverConfig::x),
				Codec.STRING.optionalFieldOf("y", "0").forGetter(FormulaMoverConfig::y),
				Codec.STRING.optionalFieldOf("z", "0").forGetter(FormulaMoverConfig::z),
				NumberProvider.CODEC.optionalFieldOf("speed", NumberProvider.constant(0)).forGetter(FormulaMoverConfig::speed),
				Codec.STRING.optionalFieldOf("aim", "none").forGetter(FormulaMoverConfig::aim),
				Codec.STRING.optionalFieldOf("space", "world").forGetter(FormulaMoverConfig::space)
		).apply(i, FormulaMoverConfig::new));

		public static FormulaMoverConfig local(String forward, String right, String up, double driftSpeed) {
			return new FormulaMoverConfig(forward, right, up, NumberProvider.constant(driftSpeed), "forward", "local");
		}

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			return create(origin, velocity, velocity);
		}

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 base) {
			return create(null, origin, velocity, base, origin, origin);
		}

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 base, Vec3 target, Vec3 caster) {
			return create(null, origin, velocity, base, target, caster);
		}

		@Override public DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 base, Vec3 target, Vec3 caster) {
			Vec3 axis = "base".equals(space) ? direction(base, velocity) : direction(velocity, base);
			Vec3 drift = switch (aim) {
				case "forward" -> direction(base, velocity);
				case "velocity" -> direction(velocity, base);
				case "caster_to_target" -> target.subtract(caster).normalize();
				case "target" -> target.subtract(origin).normalize();
				default -> Vec3.ZERO;
			};
			if ("fixed".equals(aim)) {
				var vector = new Vec3(component(x, ctx, origin, target, caster), component(y, ctx, origin, target, caster),
						component(z, ctx, origin, target, caster));
				if (!"world".equals(space)) {
					var frame = DanmakuHelper.getOrientation(axis);
					vector = axis.scale(vector.x).add(frame.side().scale(vector.y)).add(frame.normal().scale(vector.z));
				}
				return new TranslateMover(origin, vector.normalize(), getNumber(speed, ctx));
			}
			return new TranslateMover(origin, bindFormula(x, ctx), bindFormula(y, ctx), bindFormula(z, ctx),
					target, caster, axis, !"world".equals(space), "none".equals(aim) ? Vec3.ZERO : drift.scale(getNumber(speed, ctx)));
		}

		private static double component(String formula, SpellContext ctx, Vec3 origin, Vec3 target, Vec3 caster) {
			var expr = FormulaExpr.parseRich(bindFormula(formula, ctx));
			return expr == null ? 0 : expr.eval(0, target.x, target.y, target.z,
					caster.x, caster.y, caster.z, origin.x, origin.y, origin.z);
		}

		@Override
		public Vec3 resolveTargetPos(SpellContext ctx, Vec3 originPos) {
			Vec3 target = ctx.holder().target();
			if (target != null || !"caster_to_target".equals(aim)) {
				return target != null ? target : originPos;
			}
			Vec3 forward = ctx.holder().forward();
			if (forward.lengthSqr() < 1.0E-8) {
				return originPos;
			}
			return ctx.holder().center().add(forward.normalize().scale(10));
		}

	}

	public record TracingConfig(NumberProvider speed, Optional<NumberProvider> turnRate, Optional<NumberProvider> delay,
								boolean retarget, TracingMover.OffsetSpace offsetSpace,
								String offsetX, String offsetY, String offsetZ) implements MoverConfig {
		private static final Codec<String> OFFSET = Codec.either(Codec.STRING, Codec.DOUBLE)
				.xmap(value -> value.map(s -> s, MoverConfigs::formatFormulaNumber), Either::left);
		public static final Codec<TracingConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
				NumberProvider.CODEC.fieldOf("speed").forGetter(TracingConfig::speed),
				NumberProvider.CODEC.optionalFieldOf("turn_rate").forGetter(TracingConfig::turnRate),
				NumberProvider.CODEC.optionalFieldOf("delay").forGetter(TracingConfig::delay),
				Codec.BOOL.optionalFieldOf("retarget", true).forGetter(TracingConfig::retarget),
				StringRepresentable.fromEnum(TracingMover.OffsetSpace::values)
						.optionalFieldOf("offset_space", TracingMover.OffsetSpace.WORLD).forGetter(TracingConfig::offsetSpace),
				OFFSET.optionalFieldOf("offset_x", "0").forGetter(TracingConfig::offsetX),
				OFFSET.optionalFieldOf("offset_y", "0").forGetter(TracingConfig::offsetY),
				OFFSET.optionalFieldOf("offset_z", "0").forGetter(TracingConfig::offsetZ)
		).apply(i, TracingConfig::new));

		public TracingConfig(NumberProvider speed) {
			this(speed, Optional.empty(), Optional.empty(),
					true, TracingMover.OffsetSpace.WORLD, "0", "0", "0");
		}

		public TracingConfig(NumberProvider speed, boolean retarget, TracingMover.OffsetSpace offsetSpace,
							 String offsetX, String offsetY, String offsetZ) {
			this(speed, Optional.empty(), Optional.empty(),
					retarget, offsetSpace, offsetX, offsetY, offsetZ);
		}

		public boolean customSteering() { return turnRate.isPresent() || delay.isPresent(); }

		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity) {
			return create(origin, velocity, velocity, origin.add(velocity.normalize().scale(GrazeHelper.SPELL_TARGET_RANGE)), origin);
		}
		@Override public DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 direction, Vec3 target, Vec3 caster) {
			return create(null, origin, velocity, direction, target, caster);
		}
		@Override public DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 direction, Vec3 target, Vec3 caster) {
			var holder = ctx == null ? null : ctx.holder();
			double cruise = getNumber(speed, ctx);
			String x = bindFormula(offsetX, ctx), y = bindFormula(offsetY, ctx), z = bindFormula(offsetZ, ctx);
			if (!customSteering()) return new TracingMover(cruise, target, origin, holder, retarget, offsetSpace, x, y, z);
			return new TracingMover.Steered(velocity, cruise, turnRate.map(value -> getNumber(value, ctx)).orElse(TracingMover.DEFAULT_TURN_RATE),
					delay.map(value -> (int) Math.max(0, Math.min(Integer.MAX_VALUE, Math.round(getNumber(value, ctx))))).orElse(0),
					target, origin, holder, retarget, offsetSpace, x, y, z);
		}
	}

}
