package dev.xkmc.youkaishomecoming.content.spell.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmRenderConfig;
import dev.xkmc.youkaishomecoming.content.spell.definition.AimMode;
import dev.xkmc.youkaishomecoming.content.spell.definition.GroupRotation;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfig;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.definition.OriginConfig;
import dev.xkmc.youkaishomecoming.content.spell.definition.PatternType;
import dev.xkmc.youkaishomecoming.content.spell.definition.YsmProjectileConfig;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterData;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterFacing;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ProjectileHealthEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * Spawns ShooterEntity instances with the same pattern emitter model used by danmaku actions.
 * Each shooter executes its own data-driven tick actions from its current position.
 *
 * <p>The initial YSM presentation uses the same {@link YsmProjectileConfig}
 * contract as danmaku and lasers. The physical Shooter remains a YH entity;
 * this configuration only controls its client-side model presentation.
 */
public record SpawnShooterAction(
        int health,
        float damage,
        int lifetime,
        ResourceLocation circle,
        OriginConfig origin,
        NumberProvider count,
        NumberProvider speed,
        NumberProvider angleOffset,
        NumberProvider spread,
        NumberProvider elevation,
        PatternType pattern,
        AimMode aimMode,
        Optional<NumberProvider> outerCount,
        Optional<NumberProvider> tiltAngle,
        Optional<GroupRotation> groupRotation,
        Optional<MoverConfig> mover,
        YsmProjectileConfig ysm,
        boolean targetable,
        List<SpellAction> body,
        boolean randomAxis,
        boolean showCircle,
        ShooterFacing facing
) implements SpellAction {

    private static final com.mojang.serialization.MapCodec<SpawnShooterAction> BASE_MAP = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.INT.optionalFieldOf("health", 40).forGetter(SpawnShooterAction::health),
            Codec.FLOAT.optionalFieldOf("damage", 4f).forGetter(SpawnShooterAction::damage),
            Codec.INT.optionalFieldOf("lifetime", 100).forGetter(SpawnShooterAction::lifetime),
            OriginConfig.CODEC.optionalFieldOf("origin", OriginConfig.caster()).forGetter(SpawnShooterAction::origin),
            NumberProvider.CODEC.fieldOf("count").forGetter(SpawnShooterAction::count),
            NumberProvider.CODEC.fieldOf("speed").forGetter(SpawnShooterAction::speed),
            NumberProvider.CODEC.optionalFieldOf("angle_offset", NumberProvider.constant(0)).forGetter(SpawnShooterAction::angleOffset),
            NumberProvider.CODEC.optionalFieldOf("spread", NumberProvider.constant(360)).forGetter(SpawnShooterAction::spread),
            NumberProvider.CODEC.optionalFieldOf("elevation", NumberProvider.constant(0)).forGetter(SpawnShooterAction::elevation),
            PatternType.CODEC.optionalFieldOf("pattern", PatternType.RING).forGetter(SpawnShooterAction::pattern),
            AimMode.CODEC.optionalFieldOf("aim_mode", new AimMode.AimModes.Target()).forGetter(SpawnShooterAction::aimMode),
            NumberProvider.CODEC.optionalFieldOf("outer_count").forGetter(SpawnShooterAction::outerCount),
            NumberProvider.CODEC.optionalFieldOf("tilt_angle").forGetter(SpawnShooterAction::tiltAngle)
    ).apply(i, SpawnShooterAction::new));

    public static final Codec<SpawnShooterAction> CODEC = RecordCodecBuilder.create(i -> i.group(
            BASE_MAP.forGetter(ssa -> ssa),
            ResourceLocation.CODEC.optionalFieldOf("circle", ShooterData.DEFAULT_CIRCLE).forGetter(SpawnShooterAction::circle),
            GroupRotation.CODEC.optionalFieldOf("group_rotation").forGetter(SpawnShooterAction::groupRotation),
            MoverConfig.CODEC.optionalFieldOf("mover").forGetter(SpawnShooterAction::mover),
			YsmProjectileConfig.CODEC.optionalFieldOf("ysm_projectile").forGetter(ssa ->
					ssa.ysm().enabled() ? Optional.of(ssa.ysm()) : Optional.empty()),
			YsmRenderConfig.CODEC.optionalFieldOf("ysm").forGetter(ssa -> Optional.empty()),
			Codec.BOOL.optionalFieldOf("targetable", true).forGetter(SpawnShooterAction::targetable),
			SpellAction.CODEC.listOf().fieldOf("body").forGetter(SpawnShooterAction::body),
			Codec.BOOL.optionalFieldOf("random_axis", true).forGetter(SpawnShooterAction::randomAxis),
            Codec.BOOL.optionalFieldOf("show_circle", true).forGetter(SpawnShooterAction::showCircle),
            ShooterFacing.CODEC.optionalFieldOf("facing", ShooterFacing.DEFAULT).forGetter(SpawnShooterAction::facing)
	).apply(i, (base, circle, groupRotation, mover, nestedYsm, legacyYsm, targetable, body, randomAxis, showCircle, facing) -> new SpawnShooterAction(
			base.health, base.damage, base.lifetime, circle, base.origin,
			base.count, base.speed, base.angleOffset, base.spread, base.elevation,
			base.pattern, base.aimMode, base.outerCount, base.tiltAngle, groupRotation, mover,
			nestedYsm.orElseGet(() -> legacyYsm.map(SpawnShooterAction::migrateLegacyYsm)
				.orElse(YsmProjectileConfig.EMPTY)), targetable, body, randomAxis, showCircle, facing
	)));

    public SpawnShooterAction {
        if (circle == null) circle = ShooterData.DEFAULT_CIRCLE;
        ysm = ysm == null ? YsmProjectileConfig.EMPTY : ysm;
        body = List.copyOf(body);
    }

    public SpawnShooterAction(
            int health, float damage, int lifetime, OriginConfig origin,
            NumberProvider count, NumberProvider speed, NumberProvider angleOffset,
            NumberProvider spread, NumberProvider elevation, PatternType pattern,
            AimMode aimMode, Optional<NumberProvider> outerCount, Optional<NumberProvider> tiltAngle) {
        this(health, damage, lifetime, ShooterData.DEFAULT_CIRCLE, origin, count, speed, angleOffset,
                spread, elevation, pattern, aimMode, outerCount, tiltAngle, Optional.empty(), Optional.empty(),
                YsmProjectileConfig.EMPTY, true, List.of(), true, true, ShooterFacing.DEFAULT);
    }

    public SpawnShooterAction(
            int health, float damage, int lifetime, OriginConfig origin,
            NumberProvider count, NumberProvider speed, NumberProvider angleOffset,
            NumberProvider spread, NumberProvider elevation, PatternType pattern,
            AimMode aimMode, Optional<NumberProvider> outerCount, Optional<NumberProvider> tiltAngle,
            Optional<GroupRotation> groupRotation, Optional<MoverConfig> mover, List<SpellAction> body) {
        this(health, damage, lifetime, ShooterData.DEFAULT_CIRCLE, origin, count, speed, angleOffset,
                spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover,
                YsmProjectileConfig.EMPTY, true, body, true, true, ShooterFacing.DEFAULT);
    }

    public String ysmModel() { return ysm.model(); }

    public SpawnShooterAction withTargetable(boolean v) {
        return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, spread, elevation,
                pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, v, body);
    }

    public SpawnShooterAction withRandomAxis(boolean v) {
        return new SpawnShooterAction(health, damage, lifetime, circle, origin, count, speed, angleOffset,
                spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover,
                ysm, targetable, body, v, showCircle, facing);
    }

    public SpawnShooterAction withShowCircle(boolean value) {
        return new SpawnShooterAction(health, damage, lifetime, circle, origin, count, speed, angleOffset,
                spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover,
                ysm, targetable, body, randomAxis, value, facing);
    }

    public SpawnShooterAction withFacing(ShooterFacing value) {
        return new SpawnShooterAction(health, damage, lifetime, circle, origin, count, speed, angleOffset,
                spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover,
                ysm, targetable, body, randomAxis, showCircle, value);
    }

    public SpawnShooterAction withBody(List<SpellAction> value) { return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, value); }
    public SpawnShooterAction withHealth(int value) { return all(value, damage, lifetime, circle, origin, count, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withDamage(float value) { return all(health, value, lifetime, circle, origin, count, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withLifetime(int value) { return all(health, damage, value, circle, origin, count, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withCircle(ResourceLocation value) { return all(health, damage, lifetime, value, origin, count, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withOrigin(OriginConfig value) { return all(health, damage, lifetime, circle, value, count, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withCount(NumberProvider value) { return all(health, damage, lifetime, circle, origin, value, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withSpeed(NumberProvider value) { return all(health, damage, lifetime, circle, origin, count, value, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withAngleOffset(NumberProvider value) { return all(health, damage, lifetime, circle, origin, count, speed, value, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withSpread(NumberProvider value) { return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, value, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withElevation(NumberProvider value) { return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, spread, value, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withPattern(PatternType value) { return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, spread, elevation, value, aimMode, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withAimMode(AimMode value) { return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, spread, elevation, pattern, value, outerCount, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withOuterCount(Optional<NumberProvider> value) { return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, spread, elevation, pattern, aimMode, value, tiltAngle, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withTiltAngle(Optional<NumberProvider> value) { return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, value, groupRotation, mover, ysm, targetable, body); }
    public SpawnShooterAction withGroupRotation(Optional<GroupRotation> value) { return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, value, mover, ysm, targetable, body); }
    public SpawnShooterAction withMover(Optional<MoverConfig> value) { return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, value, ysm, targetable, body); }

    public SpawnShooterAction withYsm(YsmProjectileConfig value) { return all(health, damage, lifetime, circle, origin, count, speed, angleOffset, spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover, value == null ? YsmProjectileConfig.EMPTY : value, targetable, body); }
    public SpawnShooterAction withYsmModel(String value) { return withYsm(ysm.withModel(value)); }

    private SpawnShooterAction all(int health, float damage, int lifetime, ResourceLocation circle,
            OriginConfig origin, NumberProvider count, NumberProvider speed, NumberProvider angleOffset,
            NumberProvider spread, NumberProvider elevation, PatternType pattern, AimMode aimMode,
            Optional<NumberProvider> outerCount, Optional<NumberProvider> tiltAngle,
            Optional<GroupRotation> groupRotation, Optional<MoverConfig> mover, YsmProjectileConfig ysm,
            boolean targetable, List<SpellAction> body) {
        return new SpawnShooterAction(health, damage, lifetime, circle, origin, count, speed, angleOffset,
                spread, elevation, pattern, aimMode, outerCount, tiltAngle, groupRotation, mover,
                ysm, targetable, body, randomAxis, showCircle, facing);
    }

    @Override
    public void execute(SpellContext ctx) {
        if (mover.isPresent() && mover.get().missingVector(ctx)) return;
        Vec3 spawnPos = origin.resolve(ctx);
        var settings = new PatternEmitter.Settings(count, speed, angleOffset, spread, elevation, pattern,
                aimMode, origin.rotation(), outerCount, tiltAngle, groupRotation, randomAxis);
        PatternEmitter.emit(ctx, spawnPos, settings, (vel, baseDir, spawnIndex, resolvedSpread) -> spawnOne(ctx, spawnPos, vel, baseDir));
    }

    private void spawnOne(SpellContext ctx, Vec3 spawnPos, Vec3 vel, Vec3 baseDir) {
        var holder = ctx.holder();
        var shooterSpell = new DataDrivenShooterSpell(body, ctx.runtime());
        var data = new ShooterData(health, damage, Math.max(1, lifetime), showCircle ? circle : null, targetable);
        var entity = holder.prepareShooter(data, shooterSpell);
        entity.inheritDamageFrom(holder);
        Vec3 start = spawnPos;
        if (vel.lengthSqr() > 1e-8) entity.setDeltaMovement(vel);
        if (mover.isPresent()) {
            Vec3 casterPos = holder.self() != null ? holder.self().position() : spawnPos;
            MoverConfig moverConfig = mover.get();
            Vec3 targetPos = moverConfig.resolveTargetPos(ctx, spawnPos);
            entity.mover = moverConfig.create(ctx, spawnPos, vel, baseDir, targetPos, casterPos);
            start = MoverConfig.spawnPosition(entity.mover, spawnPos, vel);
        }
        if (!ProjectileHealthEntity.canOccupyPosition(entity.level(), start)) return;
        entity.setPos(start);
        entity.configureFacing(facing, ctx.self());
        entity.configureYsmProjectile(ysm);
        holder.shoot(entity);
    }

	private static YsmProjectileConfig migrateLegacyYsm(YsmRenderConfig legacy) {
		if (legacy == null || legacy.model().isBlank()) return YsmProjectileConfig.EMPTY;
		return new YsmProjectileConfig(YsmProjectileConfig.ModelSource.FIXED, legacy.model(),
				1.0f, 8, YsmProjectileConfig.Fallback.YH, false).withClip(legacy.clip());
	}
}
