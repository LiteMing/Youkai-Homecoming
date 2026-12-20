package dev.xkmc.youkaishomecoming.content.spell.definition;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.datafixers.util.Pair;
import dev.xkmc.youkaishomecoming.content.spell.mover.DanmakuMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.MoverInfo;
import dev.xkmc.youkaishomecoming.content.spell.mover.TargetPosMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.FixedDirMover;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.TrackContext;
import net.minecraft.world.phys.Vec3;

/**
 * Codec-serializable wrapper that produces a DanmakuMover instance at runtime.
 * Bridges the Codec world (JSON/datapack) to the L2Serial world (DanmakuMover).
 */
public interface MoverConfig {

	/** Absolute paths may start off the anchor. Never advance steering just to initialize a spawn. */
	static Vec3 spawnPosition(DanmakuMover mover, Vec3 anchor, Vec3 velocity) {
		if (!(FixedDirMover.pathOf(mover) instanceof TargetPosMover path)) return anchor;
		return path.pos(new MoverInfo(0, anchor, velocity, null, null));
	}

	/** Optional orientation is independent of the path's type and parameters. */
	default MoverConfig motion() {
		return this instanceof MoverConfigs.FacingConfig facing ? facing.path() : this;
	}

	default MoverConfig withMotion(MoverConfig path) {
		return this instanceof MoverConfigs.FacingConfig facing ? new MoverConfigs.FacingConfig(path.motion(), facing.rate()) : path;
	}

	default MoverConfig childAt(int index) {
		if (motion() != this) return motion().childAt(index);
		if (this instanceof MoverConfigs.CompositeMoverConfig group) return group.segments().get(index).mover();
		if (this instanceof MoverConfigs.LayeredMoverConfig group) return group.layers().get(index);
		throw new IndexOutOfBoundsException(index);
	}

	default MoverConfig withChild(int index, MoverConfig value) {
		if (motion() != this) return withMotion(motion().withChild(index, value));
		if (this instanceof MoverConfigs.CompositeMoverConfig group) {
			var segments = new java.util.ArrayList<>(group.segments());
			segments.set(index, new MoverConfigs.CompositeMoverConfig.Segment(segments.get(index).duration(), value));
			return new MoverConfigs.CompositeMoverConfig(segments);
		}
		if (this instanceof MoverConfigs.LayeredMoverConfig group) {
			var layers = new java.util.ArrayList<>(group.layers());
			layers.set(index, value);
			return new MoverConfigs.LayeredMoverConfig(layers);
		}
		throw new IndexOutOfBoundsException(index);
	}

	/** Includes nested accelerations in layered, segmented and fixed-direction paths. */
	default boolean missingVector(SpellContext ctx) {
		return usesTrackVector(key -> !(ctx instanceof TrackContext track) || !track.hasVector(key));
	}

	default boolean usesTrackVector(java.util.function.Predicate<String> matches) {
		if (this instanceof MoverConfigs.AccelerationConfig acc) return acc.vector().filter(matches).isPresent();
		if (motion() != this) return motion().usesTrackVector(matches);
		if (this instanceof MoverConfigs.LayeredMoverConfig group)
			return group.layers().stream().anyMatch(layer -> layer.usesTrackVector(matches));
		if (this instanceof MoverConfigs.CompositeMoverConfig group)
			return group.segments().stream().anyMatch(segment -> segment.mover().usesTrackVector(matches));
		return false;
	}

	Codec<MoverConfig> CODEC = new Codec<>() {
		@Override
		public <T> DataResult<Pair<MoverConfig, T>> decode(DynamicOps<T> ops, T input) {
			var type = ops.get(input, "type").flatMap(ops::getStringValue).result();
			if (type.isPresent() && !MoverConfigs.knownType(type.get()))
				return DataResult.error(() -> "Unknown mover: " + type.get());
			var decoded = MoverConfigs.DISPATCH_CODEC.decode(ops, input);
			var rate = ops.get(input, "facing_rate").result();
			if (rate.isEmpty()) return decoded;
			return decoded.flatMap(pair -> NumberProvider.CODEC.parse(ops, rate.get()).map(value ->
					Pair.of(new MoverConfigs.FacingConfig(pair.getFirst(), value), pair.getSecond())));
		}

		@Override
		public <T> DataResult<T> encode(MoverConfig input, DynamicOps<T> ops, T prefix) {
			var encoded = MoverConfigs.DISPATCH_CODEC.encode(input.motion(), ops, prefix);
			if (!(input instanceof MoverConfigs.FacingConfig facing)) return encoded;
			return encoded.flatMap(map -> NumberProvider.CODEC.encodeStart(ops, facing.rate()).flatMap(rate ->
					ops.mergeToMap(map, ops.createString("facing_rate"), rate)));
		}
	};

	/**
	 * Create a DanmakuMover for a projectile starting at the given origin with the given velocity.
	 */
	DanmakuMover create(Vec3 origin, Vec3 velocity);

	/**
	 * Create a DanmakuMover with an additional baseDirection parameter.
	 * baseDirection is the overall aim direction (e.g., toward target), shared by all projectiles in a pattern.
	 * Used by movers that need to drift the origin along a common direction (e.g., formula mover's speed).
	 * Default implementation ignores baseDirection.
	 */
	default DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 baseDirection) {
		return create(origin, velocity);
	}

	/**
	 * Create a DanmakuMover with target and caster position context.
	 * Used by movers that need to reference entity positions in expressions (e.g., formula mover).
	 * Target/caster positions are snapshotted at creation time.
	 * Default implementation delegates to the 3-arg version (ignores target/caster).
	 */
	default DanmakuMover create(Vec3 origin, Vec3 velocity, Vec3 baseDirection, Vec3 targetPos, Vec3 casterPos) {
		return create(origin, velocity, baseDirection);
	}

	/**
	 * Resolve the target position passed to movers at spawn time.
	 * Most movers keep the historical no-target fallback of using the spawn origin.
	 */
	default Vec3 resolveTargetPos(SpellContext ctx, Vec3 originPos) {
		Vec3 target = ctx.holder().target();
		return target != null ? target : originPos;
	}

	/**
	 * Create a mover with access to the spell context at projectile spawn time.
	 * Implementations can snapshot runtime variables into formulas without keeping
	 * a live SpellRuntime reference on every projectile.
	 */
	default DanmakuMover create(SpellContext ctx, Vec3 origin, Vec3 velocity, Vec3 baseDirection, Vec3 targetPos, Vec3 casterPos) {
		return create(origin, velocity, baseDirection, targetPos, casterPos);
	}

}
