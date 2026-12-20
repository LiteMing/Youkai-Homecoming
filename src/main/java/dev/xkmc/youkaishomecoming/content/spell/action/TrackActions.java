package dev.xkmc.youkaishomecoming.content.spell.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProviders;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.TrackContext;
import net.minecraft.util.StringRepresentable;

import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import java.util.List;
import java.util.Locale;

/** Independently clocked action bodies and reusable vector operations. */
public interface TrackActions extends SpellAction {

	static boolean privileged(SpellAction action) {
		return action instanceof Velocity || action instanceof Orbit
				|| action instanceof Start start && start.overlap()
				|| action instanceof Vector v && v.operation() == Operation.GROUND;
	}

	Codec<YHDanmaku.Bullet> BULLET_TYPE = Codec.STRING.comapFlatMap(name -> {
		try {
			return com.mojang.serialization.DataResult.success(YHDanmaku.Bullet.valueOf(name.toUpperCase(Locale.ROOT)));
		} catch (IllegalArgumentException invalid) {
			return com.mojang.serialization.DataResult.error(() -> "Unknown bullet " + name);
		}
	}, b -> b.name().toLowerCase(Locale.ROOT));

	enum Operation implements StringRepresentable {
		COPY, ADD, OFFSET, NORMALIZE, PLANE, ROTATE, APPROACH, GROUND;

		static final Codec<Operation> CODEC = StringRepresentable.fromEnum(Operation::values);
		@Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
	}

	enum Attachment implements StringRepresentable {
		NONE, CASTER, ORBIT;

		static final Codec<Attachment> CODEC = StringRepresentable.fromEnum(Attachment::values);
		@Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
	}

	enum Selection implements StringRepresentable {
		INDEX, RANDOM, COIN;

		static final Codec<Selection> CODEC = StringRepresentable.fromEnum(Selection::values);
		@Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
	}

	record Track(String name, NumberProvider duration, boolean requiresTarget, List<SpellAction> body) implements TrackActions, BodyAction {
		public static final Codec<Track> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("name").forGetter(Track::name),
				NumberProvider.CODEC.fieldOf("duration").forGetter(Track::duration),
				Codec.BOOL.fieldOf("requires_target").forGetter(Track::requiresTarget),
				SpellAction.CODEC.listOf().fieldOf("body").forGetter(Track::body)
		).apply(i, Track::new));

		@Override public Track withBody(List<SpellAction> body) {
			return new Track(name, duration, requiresTarget, body);
		}

		@Override public void execute(SpellContext ctx) {
			// The runtime resolves declarations in the current phase by name.
		}
	}

	record Start(String name, NumberProvider minCycles, NumberProvider maxCycles, boolean overlap) implements TrackActions {
		public Start(String name, NumberProvider minCycles, NumberProvider maxCycles) {
			this(name, minCycles, maxCycles, false);
		}

		public static final Codec<Start> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("name").forGetter(Start::name),
				NumberProvider.CODEC.fieldOf("min_cycles").forGetter(Start::minCycles),
				NumberProvider.CODEC.fieldOf("max_cycles").forGetter(Start::maxCycles),
				Codec.BOOL.optionalFieldOf("overlap", false).forGetter(Start::overlap)
		).apply(i, Start::new));

		@Override public void execute(SpellContext ctx) {
			ctx.runtime().tracks().start(ctx, this);
		}
	}

	record End() implements TrackActions {
		public static final Codec<End> CODEC = Codec.unit(End::new);

		@Override public void execute(SpellContext ctx) {
			if (ctx instanceof TrackContext f) f.end();
		}
	}

	record Vector(String out, Operation operation, String source, String other, NumberProvider x, NumberProvider y, NumberProvider z, NumberProvider scale) implements TrackActions {
		public static final Codec<Vector> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("out").forGetter(Vector::out),
				Operation.CODEC.fieldOf("operation").forGetter(Vector::operation),
				Codec.STRING.fieldOf("source").forGetter(Vector::source),
				Codec.STRING.fieldOf("other").forGetter(Vector::other),
				NumberProvider.CODEC.fieldOf("x").forGetter(Vector::x),
				NumberProvider.CODEC.fieldOf("y").forGetter(Vector::y),
				NumberProvider.CODEC.fieldOf("z").forGetter(Vector::z),
				NumberProvider.CODEC.fieldOf("scale").forGetter(Vector::scale)
		).apply(i, Vector::new));

		@Override public void execute(SpellContext ctx) {
			if (ctx instanceof TrackContext f) f.calculate(this);
		}
	}

	record Velocity(String direction, NumberProvider speed) implements TrackActions {
		public static final Codec<Velocity> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("direction").forGetter(Velocity::direction),
				NumberProvider.CODEC.fieldOf("speed").forGetter(Velocity::speed)
		).apply(i, Velocity::new));

		@Override public void execute(SpellContext ctx) {
			if (ctx instanceof TrackContext f) f.velocity(direction, speed.get(ctx));
		}
	}

	record Bullet(YHDanmaku.Bullet bullet, String palette, Selection selection, NumberProvider index, NumberProvider life, String position, String velocity, String acceleration) implements TrackActions {
		public static final Codec<Bullet> CODEC = RecordCodecBuilder.create(i -> i.group(
				BULLET_TYPE.fieldOf("bullet").forGetter(Bullet::bullet),
				Codec.STRING.fieldOf("palette").forGetter(Bullet::palette),
				Selection.CODEC.fieldOf("selection").forGetter(Bullet::selection),
				NumberProvider.CODEC.fieldOf("index").forGetter(Bullet::index),
				NumberProvider.CODEC.fieldOf("life").forGetter(Bullet::life),
				Codec.STRING.fieldOf("position").forGetter(Bullet::position),
				Codec.STRING.fieldOf("velocity").forGetter(Bullet::velocity),
				Codec.STRING.fieldOf("acceleration").forGetter(Bullet::acceleration)
		).apply(i, Bullet::new));

		@Override public void execute(SpellContext ctx) {
			if (ctx instanceof TrackContext f) f.bullet(this);
		}
	}

	record Laser(String palette, Selection selection, NumberProvider index, NumberProvider life, NumberProvider length, String position, String direction, Attachment attachment, NumberProvider warning, NumberProvider fadeIn, NumberProvider active, NumberProvider fadeOut) implements TrackActions {
		/** setupTime replaces the nominal life when any timing segment is positive. */
		public NumberProvider lifetimeBound() {
			var start = new NumberProviders.Add(positive(warning), positive(fadeIn));
			var end = new NumberProviders.Add(positive(active), positive(fadeOut));
			return new NumberProviders.Max(life, new NumberProviders.Add(start, end));
		}

		private static NumberProvider positive(NumberProvider value) {
			return new NumberProviders.Max(NumberProvider.constant(0), value);
		}

		public static final Codec<Laser> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("palette").forGetter(Laser::palette),
				Selection.CODEC.fieldOf("selection").forGetter(Laser::selection),
				NumberProvider.CODEC.fieldOf("index").forGetter(Laser::index),
				NumberProvider.CODEC.fieldOf("life").forGetter(Laser::life),
				NumberProvider.CODEC.fieldOf("length").forGetter(Laser::length),
				Codec.STRING.fieldOf("position").forGetter(Laser::position),
				Codec.STRING.fieldOf("direction").forGetter(Laser::direction),
				Attachment.CODEC.fieldOf("attachment").forGetter(Laser::attachment),
				NumberProvider.CODEC.fieldOf("warning").forGetter(Laser::warning),
				NumberProvider.CODEC.fieldOf("fade_in").forGetter(Laser::fadeIn),
				NumberProvider.CODEC.fieldOf("active").forGetter(Laser::active),
				NumberProvider.CODEC.fieldOf("fade_out").forGetter(Laser::fadeOut)
		).apply(i, Laser::new));

		@Override public void execute(SpellContext ctx) {
			if (ctx instanceof TrackContext f) f.laser(this);
		}
	}

	record Orbit(String direction, NumberProvider radius, NumberProvider speed, NumberProvider turn, NumberProvider delay, NumberProvider lifetime, boolean randomSign, List<SpellAction> body) implements TrackActions, BodyAction {
		public static final Codec<Orbit> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("direction").forGetter(Orbit::direction),
				NumberProvider.CODEC.fieldOf("radius").forGetter(Orbit::radius),
				NumberProvider.CODEC.fieldOf("speed").forGetter(Orbit::speed),
				NumberProvider.CODEC.fieldOf("turn").forGetter(Orbit::turn),
				NumberProvider.CODEC.fieldOf("delay").forGetter(Orbit::delay),
				NumberProvider.CODEC.fieldOf("lifetime").forGetter(Orbit::lifetime),
				Codec.BOOL.fieldOf("random_sign").forGetter(Orbit::randomSign),
				SpellAction.CODEC.listOf().fieldOf("body").forGetter(Orbit::body)
		).apply(i, Orbit::new));

		@Override public Orbit withBody(List<SpellAction> body) {
			return new Orbit(direction, radius, speed, turn, delay, lifetime, randomSign, body);
		}

		@Override public void execute(SpellContext ctx) {
			if (ctx instanceof TrackContext f) f.orbit(this);
		}
	}
}
