package dev.xkmc.youkaishomecoming.content.spell.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.content.spell.definition.*;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.TrackContext;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.world.phys.Vec3;

import dev.xkmc.youkaishomecoming.content.entity.danmaku.HitBehavior;
import dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuDamageType;

import java.util.List;
import java.util.Optional;

/**
 * Data-driven action to fire danmaku projectiles.
 * Supports ring, line, random, aimed, and nested_ring patterns with configurable parameters.
 */
public record FireDanmakuAction(
		BulletProvider bulletType,
		ColorProvider color,
		NumberProvider count,
		NumberProvider speed,
		NumberProvider lifetime,
		NumberProvider angleOffset,
		NumberProvider spread,
		NumberProvider elevation,
		PatternType pattern,
		OriginConfig origin,
		AimMode aimMode,
		Optional<MoverConfig> mover,
		Optional<NumberProvider> outerCount,
		Optional<List<SpellAction>> onExpiry,
		Optional<List<SpellAction>> onTrail,
		int trailInterval,
		Optional<NumberProvider> tiltAngle,
		Optional<List<SpellAction>> onHitEntity,
		Optional<List<SpellAction>> onHitBlock,
		HitBehavior hitBehaviorEntity,
		HitBehavior hitBehaviorBlock,
		Optional<DanmakuDamageType> damageType,
		Optional<GroupRotation> groupRotation,
		Optional<DanmakuColorAnimation> colorAnimation,
		NumberProvider size,
		boolean randomAxis,
		Optional<YsmProjectileConfig> ysmProjectile,
		Optional<LaunchVectors> launchVectors
) implements SpellAction {

	/** World-space spawn point and unnormalised velocity from the current track. */
	public record LaunchVectors(String position, String velocity) {
		public static final Codec<LaunchVectors> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("position").forGetter(LaunchVectors::position),
				Codec.STRING.fieldOf("velocity").forGetter(LaunchVectors::velocity)
		).apply(i, LaunchVectors::new));
	}

	/** Preserve the pre-vector constructor for existing callers. */
	public FireDanmakuAction(
			BulletProvider bulletType,
			ColorProvider color,
			NumberProvider count,
			NumberProvider speed,
			NumberProvider lifetime,
			NumberProvider angleOffset,
			NumberProvider spread,
			NumberProvider elevation,
			PatternType pattern,
			OriginConfig origin,
			AimMode aimMode,
			Optional<MoverConfig> mover,
			Optional<NumberProvider> outerCount,
			Optional<List<SpellAction>> onExpiry,
			Optional<List<SpellAction>> onTrail,
			int trailInterval,
			Optional<NumberProvider> tiltAngle,
			Optional<List<SpellAction>> onHitEntity,
			Optional<List<SpellAction>> onHitBlock,
			HitBehavior hitBehaviorEntity,
			HitBehavior hitBehaviorBlock,
			Optional<DanmakuDamageType> damageType,
			Optional<GroupRotation> groupRotation,
			Optional<DanmakuColorAnimation> colorAnimation,
			NumberProvider size,
			boolean randomAxis,
			Optional<YsmProjectileConfig> ysmProjectile) {
		this(bulletType, color, count, speed, lifetime, angleOffset, spread,
				elevation, pattern, origin, aimMode, mover, outerCount, onExpiry,
				onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock,
				damageType, groupRotation, colorAnimation, size, randomAxis, ysmProjectile, Optional.empty());
	}

	public FireDanmakuAction withLaunchVectors(Optional<LaunchVectors> value) {
		return new FireDanmakuAction(bulletType, color, count, speed, lifetime, angleOffset, spread,
				elevation, pattern, origin, aimMode, mover, outerCount, onExpiry,
				onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock,
				damageType, groupRotation, colorAnimation, size, randomAxis, ysmProjectile, value);
	}

	/** Backwards-compatible constructor without tiltAngle/onHit/damageType/bounce fields (16 args). */
	public FireDanmakuAction(
			YHDanmaku.Bullet bulletType, ColorProvider color,
			NumberProvider count, NumberProvider speed, NumberProvider lifetime,
			NumberProvider angleOffset, NumberProvider spread, NumberProvider elevation,
			PatternType pattern, OriginConfig origin, AimMode aimMode,
			Optional<MoverConfig> mover, Optional<NumberProvider> outerCount,
			Optional<List<SpellAction>> onExpiry, Optional<List<SpellAction>> onTrail,
			int trailInterval) {
		this(BulletProvider.constant(bulletType), color, count, speed, lifetime, angleOffset, spread, elevation,
				pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval,
				Optional.empty(), Optional.empty(), Optional.empty(), HitBehavior.CONTINUE, HitBehavior.CONTINUE,
				Optional.empty(), Optional.empty(), Optional.empty(), NumberProvider.constant(1), true, Optional.empty());
	}

	/** Backwards-compatible constructor with tiltAngle but without onHit/damageType fields (17 args). */
	public FireDanmakuAction(
			YHDanmaku.Bullet bulletType, ColorProvider color,
			NumberProvider count, NumberProvider speed, NumberProvider lifetime,
			NumberProvider angleOffset, NumberProvider spread, NumberProvider elevation,
			PatternType pattern, OriginConfig origin, AimMode aimMode,
			Optional<MoverConfig> mover, Optional<NumberProvider> outerCount,
			Optional<List<SpellAction>> onExpiry, Optional<List<SpellAction>> onTrail,
			int trailInterval, Optional<NumberProvider> tiltAngle) {
		this(BulletProvider.constant(bulletType), color, count, speed, lifetime, angleOffset, spread, elevation,
				pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval,
				tiltAngle, Optional.empty(), Optional.empty(), HitBehavior.CONTINUE, HitBehavior.CONTINUE,
				Optional.empty(), Optional.empty(), Optional.empty(), NumberProvider.constant(1), true, Optional.empty());
	}

	public FireDanmakuAction(
			YHDanmaku.Bullet bulletType, ColorProvider color,
			NumberProvider count, NumberProvider speed, NumberProvider lifetime,
			NumberProvider angleOffset, NumberProvider spread, NumberProvider elevation,
			PatternType pattern, OriginConfig origin, AimMode aimMode,
			Optional<MoverConfig> mover, Optional<NumberProvider> outerCount,
			Optional<List<SpellAction>> onExpiry, Optional<List<SpellAction>> onTrail,
			int trailInterval, Optional<NumberProvider> tiltAngle,
			Optional<List<SpellAction>> onHitEntity, Optional<List<SpellAction>> onHitBlock,
			HitBehavior hitBehaviorEntity, HitBehavior hitBehaviorBlock,
			Optional<DanmakuDamageType> damageType, Optional<GroupRotation> groupRotation) {
		this(BulletProvider.constant(bulletType), color, count, speed, lifetime, angleOffset, spread, elevation,
				pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval,
				tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock,
				damageType, groupRotation, Optional.empty(), NumberProvider.constant(1), true, Optional.empty());
	}

	public FireDanmakuAction(
			YHDanmaku.Bullet bulletType, ColorProvider color,
			NumberProvider count, NumberProvider speed, NumberProvider lifetime,
			NumberProvider angleOffset, NumberProvider spread, NumberProvider elevation,
			PatternType pattern, OriginConfig origin, AimMode aimMode,
			Optional<MoverConfig> mover, Optional<NumberProvider> outerCount,
			Optional<List<SpellAction>> onExpiry, Optional<List<SpellAction>> onTrail,
			int trailInterval, Optional<NumberProvider> tiltAngle,
			Optional<List<SpellAction>> onHitEntity, Optional<List<SpellAction>> onHitBlock,
			HitBehavior hitBehaviorEntity, HitBehavior hitBehaviorBlock,
			Optional<DanmakuDamageType> damageType, Optional<GroupRotation> groupRotation,
			NumberProvider size) {
		this(BulletProvider.constant(bulletType), color, count, speed, lifetime, angleOffset, spread, elevation,
				pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval,
				tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock,
				damageType, groupRotation, Optional.empty(), size, true, Optional.empty());
	}

	// 16-field group (DFU RecordCodecBuilder limit)
	private static final com.mojang.serialization.MapCodec<FireDanmakuAction> BASE_MAP = RecordCodecBuilder.mapCodec(i -> i.group(
			BulletProvider.CODEC.fieldOf("bullet").forGetter(FireDanmakuAction::bulletType),
			ColorProvider.CODEC.fieldOf("color").forGetter(FireDanmakuAction::color),
			NumberProvider.CODEC.fieldOf("count").forGetter(FireDanmakuAction::count),
			NumberProvider.CODEC.fieldOf("speed").forGetter(FireDanmakuAction::speed),
			NumberProvider.CODEC.fieldOf("lifetime").forGetter(FireDanmakuAction::lifetime),
			NumberProvider.CODEC.optionalFieldOf("angle_offset", NumberProvider.constant(0)).forGetter(FireDanmakuAction::angleOffset),
			NumberProvider.CODEC.optionalFieldOf("spread", NumberProvider.constant(360)).forGetter(FireDanmakuAction::spread),
			NumberProvider.CODEC.optionalFieldOf("elevation", NumberProvider.constant(0)).forGetter(FireDanmakuAction::elevation),
			PatternType.CODEC.optionalFieldOf("pattern", PatternType.RING).forGetter(FireDanmakuAction::pattern),
			OriginConfig.CODEC.optionalFieldOf("origin", OriginConfig.caster()).forGetter(FireDanmakuAction::origin),
			AimMode.CODEC.optionalFieldOf("aim_mode", new AimMode.AimModes.Target()).forGetter(FireDanmakuAction::aimMode),
			MoverConfig.CODEC.optionalFieldOf("mover").forGetter(FireDanmakuAction::mover),
			NumberProvider.CODEC.optionalFieldOf("outer_count").forGetter(FireDanmakuAction::outerCount),
			SpellAction.CODEC.listOf().optionalFieldOf("on_expiry").forGetter(FireDanmakuAction::onExpiry),
			SpellAction.CODEC.listOf().optionalFieldOf("on_trail").forGetter(FireDanmakuAction::onTrail),
			Codec.INT.optionalFieldOf("trail_interval", 1).forGetter(FireDanmakuAction::trailInterval)
	).apply(i, (bt, c, cnt, spd, lt, ao, sp, el, pt, o, am, m, oc, oe, ot, ti) ->
			new FireDanmakuAction(bt, c, cnt, spd, lt, ao, sp, el, pt, o, am, m, oc, oe, ot, ti,
				Optional.empty(), Optional.empty(), Optional.empty(), HitBehavior.CONTINUE, HitBehavior.CONTINUE,
				Optional.empty(), Optional.empty(), Optional.empty(), NumberProvider.constant(1), true, Optional.empty())));

	public static final Codec<FireDanmakuAction> CODEC = RecordCodecBuilder.create(i -> i.group(
			BASE_MAP.forGetter(fda -> fda),
			NumberProvider.CODEC.optionalFieldOf("tilt_angle").forGetter(FireDanmakuAction::tiltAngle),
			SpellAction.CODEC.listOf().optionalFieldOf("on_hit_entity").forGetter(FireDanmakuAction::onHitEntity),
			SpellAction.CODEC.listOf().optionalFieldOf("on_hit_block").forGetter(FireDanmakuAction::onHitBlock),
			HitBehavior.CODEC.optionalFieldOf("hit_behavior_entity", HitBehavior.CONTINUE).forGetter(FireDanmakuAction::hitBehaviorEntity),
			HitBehavior.CODEC.optionalFieldOf("hit_behavior_block", HitBehavior.CONTINUE).forGetter(FireDanmakuAction::hitBehaviorBlock),
			DanmakuDamageType.CODEC.optionalFieldOf("damage_type").forGetter(FireDanmakuAction::damageType),
			GroupRotation.CODEC.optionalFieldOf("group_rotation").forGetter(FireDanmakuAction::groupRotation),
			DanmakuColorAnimation.CODEC.optionalFieldOf("color_animation").forGetter(FireDanmakuAction::colorAnimation),
			// Legacy wire name. Keep it readable for pre-0.29 definitions, but do not
			// emit it from new saves; base_scale is the canonical field below.
			NumberProvider.CODEC.optionalFieldOf("size").forGetter(f -> Optional.empty()),
			// New schema name. Encoding always writes the record's effective base scale;
			// decoding prefers this field when a legacy size is also present.
			NumberProvider.CODEC.optionalFieldOf("base_scale").forGetter(f -> Optional.of(f.size())),
			Codec.BOOL.optionalFieldOf("random_axis", true).forGetter(FireDanmakuAction::randomAxis),
			YsmProjectileConfig.CODEC.optionalFieldOf("ysm_projectile").forGetter(FireDanmakuAction::ysmProjectile),
			LaunchVectors.CODEC.optionalFieldOf("launch_vectors").forGetter(FireDanmakuAction::launchVectors)
	).apply(i, (base, tilt, hitEnt, hitBlk, hitEntBhv, hitBlkBhv, dmgType, grpRot, colorAnim, legacySize, baseScale, randomAxis, ysm, vectors) -> new FireDanmakuAction(
			base.bulletType, base.color, base.count, base.speed, base.lifetime,
			base.angleOffset, base.spread, base.elevation, base.pattern, base.origin,
			base.aimMode, base.mover, base.outerCount, base.onExpiry, base.onTrail,
			base.trailInterval, tilt, hitEnt, hitBlk, hitEntBhv, hitBlkBhv, dmgType, grpRot, colorAnim,
			baseScale.orElse(legacySize.orElse(NumberProvider.constant(1))), randomAxis, ysm, vectors
	)));

	// withXxx helper methods for editor use (preserve all fields)
	private FireDanmakuAction all(BulletProvider bt, ColorProvider c, NumberProvider cnt, NumberProvider spd, NumberProvider lt, NumberProvider ao, NumberProvider sp, NumberProvider el, PatternType pt, OriginConfig o, AimMode am, Optional<MoverConfig> m, Optional<NumberProvider> oc, Optional<List<SpellAction>> oe, Optional<List<SpellAction>> ot, int ti, Optional<NumberProvider> ta, Optional<List<SpellAction>> ohe, Optional<List<SpellAction>> ohb, HitBehavior hbe, HitBehavior hbb, Optional<DanmakuDamageType> ddt, Optional<GroupRotation> gr, Optional<DanmakuColorAnimation> ca, NumberProvider sz) { return new FireDanmakuAction(bt, c, cnt, spd, lt, ao, sp, el, pt, o, am, m, oc, oe, ot, ti, ta, ohe, ohb, hbe, hbb, ddt, gr, ca, sz, randomAxis, ysmProjectile, launchVectors); }
	public FireDanmakuAction withBulletType(YHDanmaku.Bullet v) { return withBulletProvider(BulletProvider.constant(v)); }
	public FireDanmakuAction withBulletProvider(BulletProvider v) { return all(v, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withColor(ColorProvider v) { return all(bulletType, v, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withCount(NumberProvider v) { return all(bulletType, color, v, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withSpeed(NumberProvider v) { return all(bulletType, color, count, v, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withLifetime(NumberProvider v) { return all(bulletType, color, count, speed, v, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withAngleOffset(NumberProvider v) { return all(bulletType, color, count, speed, lifetime, v, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withSpread(NumberProvider v) { return all(bulletType, color, count, speed, lifetime, angleOffset, v, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withElevation(NumberProvider v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, v, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withPattern(PatternType v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, v, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withOrigin(OriginConfig v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, v, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withAimMode(AimMode v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, v, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withMover(Optional<MoverConfig> v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, v, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withOuterCount(Optional<NumberProvider> v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, v, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withOnExpiry(Optional<List<SpellAction>> v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, v, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withOnTrail(Optional<List<SpellAction>> v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, v, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withTrailInterval(int v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, v, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withTiltAngle(Optional<NumberProvider> v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, v, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withOnHitEntity(Optional<List<SpellAction>> v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, v, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withOnHitBlock(Optional<List<SpellAction>> v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, v, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withHitBehaviorEntity(HitBehavior v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, v, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withHitBehaviorBlock(HitBehavior v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, v, damageType, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withDamageType(Optional<DanmakuDamageType> v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, v, groupRotation, colorAnimation, size); }
	public FireDanmakuAction withGroupRotation(Optional<GroupRotation> v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, v, colorAnimation, size); }
	public FireDanmakuAction withColorAnimation(Optional<DanmakuColorAnimation> v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, v, size); }
	public FireDanmakuAction withSize(NumberProvider v) { return all(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, v); }
	public FireDanmakuAction withRandomAxis(boolean v) { return new FireDanmakuAction(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size, v, ysmProjectile, launchVectors); }
	public FireDanmakuAction withYsmProjectile(Optional<YsmProjectileConfig> v) { return new FireDanmakuAction(bulletType, color, count, speed, lifetime, angleOffset, spread, elevation, pattern, origin, aimMode, mover, outerCount, onExpiry, onTrail, trailInterval, tiltAngle, onHitEntity, onHitBlock, hitBehaviorEntity, hitBehaviorBlock, damageType, groupRotation, colorAnimation, size, randomAxis, v, launchVectors); }

	@Override
	public void execute(SpellContext ctx) {
		if (mover.isPresent() && mover.get().missingVector(ctx)) return;
		CardHolder holder = ctx.holder();
		int life = (int) lifetime.get(ctx);
		if (launchVectors.isPresent()) {
			if (!(ctx instanceof TrackContext track) || life <= 0) return;
			// The track already computed the full velocity, including its magnitude.
			// Do not re-aim, normalise or apply difficulty a second time.
			var launch = launchVectors.get();
			if (!track.hasVector(launch.position()) || !track.hasVector(launch.velocity())) return;
			Vec3 pos = track.vector(launch.position());
			Vec3 velocity = track.vector(launch.velocity()).scale(speed.get(ctx));
			int shots = (int) count.get(ctx);
			Vec3 base = velocity.normalize();
			for (int i = 0; i < shots; i++)
				emitDanmaku(holder, ctx, life, velocity, pos, base, i, 0);
			return;
		}
		Vec3 originPos = origin.resolve(ctx);
		var settings = new PatternEmitter.Settings(count, speed, angleOffset, spread, elevation, pattern,
				aimMode, origin.rotation(), outerCount, tiltAngle, groupRotation, randomAxis);
		PatternEmitter.emit(ctx, originPos, settings, (dir, baseDir, spawnIndex, resolvedSpread) ->
				emitDanmaku(holder, ctx, life, dir, originPos, baseDir, spawnIndex, resolvedSpread));
	}

	private void emitDanmaku(CardHolder holder, SpellContext ctx, int life, Vec3 dir, Vec3 originPos,
			Vec3 baseDir, int spawnIndex, double resolvedSpread) {
		YHDanmaku.Bullet resolvedBullet = bulletType.get(ctx);
		DanmakuColor resolvedColor = color.get(ctx);
		// Preserve the encounter's native collision defaults for exact shots unless
		// the author explicitly enables hit handling. Player cards keep normal collision.
		boolean nativeCollision = launchVectors.isPresent() && !ctx.runtime().hasPlayerPermissions()
				&& onHitEntity.filter(actions -> !actions.isEmpty()).isEmpty()
				&& hitBehaviorEntity == HitBehavior.CONTINUE;
		var danmaku = holder.prepareDanmaku(life, dir, resolvedBullet, resolvedColor);
		if (launchVectors.isEmpty() || ctx.runtime().hasPlayerPermissions()) danmaku.setSourceSpellId(ctx.definition().id);
		colorAnimation.ifPresent(animation -> danmaku.configureColorAnimation(animation.resolve(ctx, spawnIndex)));
		double resolvedSize = size.get(ctx);
		NumberProvider scaleFunction = size instanceof NumberProviders.Constant ? null : size;
		danmaku.configureVisualScale((float) resolvedSize, scaleFunction);
		// YSM is an optional presentation override for every danmaku class. The
		// selected YH bullet remains the fallback when the model is unavailable,
		// regardless of whether the bullet is the Cross/"custom" class.
		ysmProjectile.filter(YsmProjectileConfig::enabled).ifPresent(danmaku::configureYsmProjectile);
		danmaku.setCallbackSourceMetadata(resolvedSize, resolvedSpread, life, resolvedColor);
		Vec3 spawn = originPos;
		// Apply per-action damage type override
		if (damageType.isPresent()) {
			danmaku.damageTypeOverride = damageType.get();
		}
		if (mover.isPresent()) {
			// Pass baseDir, target, and caster positions so movers can use them in expressions.
			Vec3 casterPos = holder.self() != null ? holder.self().position() : originPos;
			MoverConfig moverConfig = mover.get();
			Vec3 targetPos = moverConfig.resolveTargetPos(ctx, originPos);
			danmaku.mover = moverConfig.create(ctx, originPos, dir, baseDir, targetPos, casterPos);
			spawn = MoverConfig.spawnPosition(danmaku.mover, originPos, dir);
		}
		danmaku.setPos(spawn);
		if (onExpiry.isPresent()) {
			var expiryAction = new DataDrivenTrailAction(onExpiry.get(), ctx);
			expiryAction.setup(holder);
			danmaku.afterExpiry = expiryAction;
		}
		if (onTrail.isPresent()) {
			var trailAction = new DataDrivenTrailAction(onTrail.get(), ctx);
			trailAction.setup(holder);
			danmaku.onTrail = trailAction;
			danmaku.trailInterval = Math.max(1, trailInterval);
		}
		if (onHitEntity.filter(actions -> !actions.isEmpty()).isPresent()) {
			var hitAction = new DataDrivenTrailAction(onHitEntity.get(), ctx);
			hitAction.setup(holder);
			danmaku.onHitEntityAction = hitAction;
		}
		if (onHitBlock.filter(actions -> !actions.isEmpty()).isPresent()) {
			var hitAction = new DataDrivenTrailAction(onHitBlock.get(), ctx);
			hitAction.setup(holder);
			danmaku.onHitBlockAction = hitAction;
		}
		danmaku.hitBehaviorEntity = hitBehaviorEntity;
		danmaku.hitBehaviorBlock = hitBehaviorBlock;
		// Default from prepareDanmaku is bypassWall=true, bypassEntity=true (boss danmaku defaults).
		// Keep the legacy pass-through behavior unless this action explicitly uses block hit handling:
		// either a block-hit callback is configured, or block hits should stop/expire the danmaku.
		if (onHitBlock.filter(actions -> !actions.isEmpty()).isPresent()
				|| hitBehaviorBlock != HitBehavior.CONTINUE) {
			danmaku.setBypassWall(false);
		}
		if (!nativeCollision) danmaku.setBypassEntity(false);
		CardHolder output = launchVectors.isPresent() && ctx instanceof TrackContext track ? track.outputHolder() : holder;
		output.shoot(danmaku);
	}

}
