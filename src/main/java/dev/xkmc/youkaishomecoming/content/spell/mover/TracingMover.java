package dev.xkmc.youkaishomecoming.content.spell.mover;

import dev.xkmc.fastprojectileapi.entity.ProjectileMovement;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlService;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuHelper;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.IYHDanmaku;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity;
import dev.xkmc.youkaishomecoming.content.entity.flight.*;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.LivingCardHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Main-thread terrain guidance. The parallel motion pass only consumes the prepared velocity. */
@SerialClass
public sealed class TracingMover extends DanmakuMover permits TracingMover.Steered {
    public enum OffsetSpace implements StringRepresentable {
        WORLD("world"), TARGET_FACING("target_facing"), CASTER_FACING("caster_facing");

        private final String name;

        OffsetSpace(String name) {
            this.name = name;
        }

        @Override public String getSerializedName() {
            return name;
        }
    }

    public static final double DEFAULT_TURN_RATE = 12;
    private static final double CUSTOM_SPEED_LIMIT = 4;

    @SerialClass.SerialField private double speed;
    @SerialClass.SerialField private Vec3 target = Vec3.ZERO;
    @Nullable @SerialClass.SerialField private UUID targetId;
    @Nullable @SerialClass.SerialField private UUID casterId;
    @SerialClass.SerialField private Vec3 origin = Vec3.ZERO;
    @SerialClass.SerialField private boolean retarget;
    @SerialClass.SerialField private OffsetSpace offsetSpace = OffsetSpace.WORLD;
    @SerialClass.SerialField private String offsetX = "0";
    @SerialClass.SerialField private String offsetY = "0";
    @SerialClass.SerialField private String offsetZ = "0";
    private transient CardHolder previewHolder;
    private transient FormulaExpr.RichEvaluable[] offsets;
    private transient FlightAvoidance avoidance;
    private transient Vec3 prepared;
    private transient boolean detouring;

    public TracingMover() {}

    public TracingMover(double speed, Vec3 target, @Nullable LivingEntity live) {
        this.speed = Double.isFinite(speed) ? Math.max(0, speed) : 0;
        this.target = target;
        this.targetId = live == null ? null : live.getUUID();
    }

    public TracingMover(double speed, Vec3 target, Vec3 origin, @Nullable CardHolder holder, boolean retarget,
                        OffsetSpace offsetSpace, String offsetX, String offsetY, String offsetZ) {
        this(speed, target, holder == null ? null : holder.targetEntity());
        this.origin = origin;
        this.casterId = holder == null ? null : holder.self().getUUID();
        this.retarget = retarget && holder != null;
        this.offsetSpace = offsetSpace;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.offsetZ = offsetZ;
        if (holder != null && holder.self().level().isClientSide()) previewHolder = holder;
    }

    @Override public void prepare(MoverOwner owner, int tick) {
        Steered steered = this instanceof Steered value ? value : null;
        Entity actor = owner.self();
        Vec3 velocity = actor.getDeltaMovement();
        prepared = velocity;
        if (!(actor.level() instanceof ServerLevel level)) {
            if (previewHolder != null) {
                LivingEntity live = previewHolder.targetEntity();
                if (!isLiveTarget(actor, null, live)) live = null;
                if (live == null && (retarget || targetId != null)) {
                    eraseOrStop(actor);
                    return;
                }
                Vec3 goal = resolveGoal(tick, live, previewHolder.self());
                Vec3 delta = goal.subtract(position(actor));
                prepared = steered != null
                        ? steered.velocity(tick, velocity, delta, Math.min(speed, CUSTOM_SPEED_LIMIT))
                        : delta.normalize().scale(Math.min(speed, delta.length()));
            }
            return;
        }
        Entity source = owner.asTraceable().getOwner();
        if (source instanceof LivingCardHolder holder) source = holder.shooter();
        Entity caster = casterId == null ? source : level.getEntity(casterId);
        if (caster == null) caster = source;
        Entity entity = targetId == null ? null : level.getEntity(targetId);
        LivingEntity live = entity instanceof LivingEntity living && isLiveTarget(actor, source, living) ? living : null;
        if (source instanceof ServerPlayer player && live != null
                && !ClassicControlService.isEligibleTarget(player, live)) live = null;
        if (live == null && (retarget || targetId != null)) {
            if (retarget) live = findNextTarget(level, actor, source, caster);
            if (live == null) {
                eraseOrStop(actor);
                return;
            }
            targetId = live.getUUID();
            if (actor instanceof ItemDanmakuEntity danmaku) danmaku.setRetargetTarget(live);
            if (actor instanceof IYHDanmaku danmaku && danmaku.isPlayerSpellProjectile()) {
                danmaku.restrictPlayerSpellDamage(live);
            }
            if (avoidance != null) avoidance.reset();
            detouring = false;
        }

        Vec3 goal = resolveGoal(tick, live, caster);
        var defaults = FlightSettings.defaults();
        double cruise = Math.min(speed, steered != null ? CUSTOM_SPEED_LIMIT : defaults.maxSpeed());
        if (cruise == 0) { publish(actor, Vec3.ZERO); return; }
        double avoidanceAccel = steered != null ? cruise : defaults.maxAcceleration();
        var settings = new FlightSettings(cruise, cruise, avoidanceAccel, defaults.lookAhead(),
                defaults.arrivalRadius(), defaults.targetDistance(), 0, FlightSettings.Facing.TRAVEL);
        Vec3 pos = position(actor), offset = goal.subtract(pos);
        AABB body = actor.getBoundingBox();
        Function<AABB, String> blocked = box -> {
            if (box.minY < level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight()
                    || !level.getWorldBorder().isWithinBounds(box)) return "OUT_OF_BOUNDS";
            if (!level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                    BlockPos.containing(box.maxX, box.maxY, box.maxZ))) return "UNLOADED";
            return level.getBlockCollisions(actor, box).iterator().hasNext() ? "BLOCKED_TERRAIN" : null;
        };
        if (steered == null) {
            Vec3 desired = offset.normalize().scale(Math.min(cruise, offset.length()));
            Vec3 ahead = offset.normalize().scale(Math.min(offset.length(), FlightAvoidance.validationHorizon(settings, velocity)));
            if (detouring || blocked.apply(body.expandTowards(ahead)) != null) {
                if (avoidance == null) avoidance = new FlightAvoidance();
                detouring = true;
                desired = avoidance.steer(pos, velocity, body, goal, settings, blocked, level, level.getGameTime(), true,
                        (end, nodes) -> new FlightAvoidance.NativeRoute(List.of(), false));
                if (avoidance.completed()) { avoidance.finishCombatLeg(); detouring = false; }
                else if (desired == null && !avoidance.hasGuidance() && blocked.apply(body.expandTowards(ahead)) == null) {
                    avoidance.reset(); detouring = false;
                }
                if (desired == null) desired = Vec3.ZERO;
            }
            publish(actor, FlightMotion.step(velocity, desired, settings, body, blocked, v -> v, true).velocity());
            return;
        }
        if (tick <= steered.delay) {
            publish(actor, safeStep(body, blocked, steered.initialDirection.scale(cruise)));
            return;
        }
        Vec3 ahead = offset.normalize().scale(Math.min(offset.length(), FlightAvoidance.validationHorizon(settings, velocity)));
        String obstruction = blocked.apply(body.expandTowards(ahead));
        Vec3 aim = offset;
        if (detouring || obstruction != null) {
            if (avoidance == null) avoidance = new FlightAvoidance();
            detouring = true;
            aim = avoidance.steer(pos, velocity, body, goal, settings, blocked, level, level.getGameTime(), true,
                    (end, nodes) -> new FlightAvoidance.NativeRoute(List.of(), false));
            if (avoidance.completed()) {
                avoidance.finishCombatLeg();
                detouring = false;
            } else if (aim == null && !avoidance.hasGuidance() && obstruction == null) {
                avoidance.reset();
                detouring = false;
            }
            if (aim == null) aim = obstruction == null && !detouring ? offset : Vec3.ZERO;
        }
        publish(actor, safeStep(body, blocked, steered.velocity(tick, velocity, aim, cruise)));
    }

    private static Vec3 safeStep(AABB body, Function<AABB, String> blocked, Vec3 motion) {
        return blocked.apply(body.expandTowards(motion)) == null ? motion : Vec3.ZERO;
    }

    @Nullable
    private static LivingEntity findNextTarget(ServerLevel level, Entity actor, @Nullable Entity source,
                                              @Nullable Entity caster) {
        if (source instanceof ServerPlayer player) {
            LivingEntity locked = ClassicControlService.getSpellAimTarget(player);
            if (isLiveTarget(actor, player, locked)) return locked;
            var cap = GrazeCapability.HOLDER.get(player);
            Vec3 eye = player.getEyePosition();
            Vec3 facing = player.getLookAngle();
            return level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(GrazeHelper.SPELL_TARGET_RANGE),
                            candidate -> isLiveTarget(actor, player, candidate)
                                    && ClassicControlService.isEligibleTarget(player, candidate)
                                    && player.hasLineOfSight(candidate))
                    .stream().min(Comparator
                            .comparingInt((LivingEntity candidate) -> cap.isInSession(candidate.getUUID()) ? 0 : 1)
                            .thenComparingDouble(candidate -> -candidate.getEyePosition().subtract(eye).normalize().dot(facing))
                            .thenComparingDouble(player::distanceToSqr)
                            .thenComparingInt(Entity::getId))
                    .orElse(null);
        }
        if (caster instanceof CardHolder holder) {
            LivingEntity candidate = holder.targetEntity();
            if (isLiveTarget(actor, source, candidate)) return candidate;
        }
        if (source instanceof Mob mob) {
            LivingEntity candidate = mob.getTarget();
            if (isLiveTarget(actor, source, candidate)) return candidate;
        }
        if (source instanceof YoukaiEntity youkai) {
            for (LivingEntity next : youkai.targets.getTargets()) {
                if (isLiveTarget(actor, source, next)) return next;
            }
        }
        return null;
    }

    private static boolean isLiveTarget(Entity actor, @Nullable Entity source, @Nullable LivingEntity candidate) {
        if (candidate == null || candidate == actor || candidate == source || !candidate.isAlive()
                || candidate.level() != actor.level() || candidate.isSpectator() || !GrazeHelper.canReceiveDanmaku(candidate)
                || source != null && (source.isAlliedTo(candidate) || candidate.isAlliedTo(source))) return false;
        if (candidate instanceof Player && actor instanceof IYHDanmaku danmaku) {
            return danmaku.hasHarmfulPlayerSnapshot() ? danmaku.isHarmfulToPlayer(candidate.getUUID())
                    : !(source instanceof Player);
        }
        return true;
    }

    private void eraseOrStop(Entity actor) {
        if (actor instanceof SimplifiedProjectile projectile) projectile.markErased(true);
        else publish(actor, Vec3.ZERO);
    }

    private static Vec3 position(Entity actor) {
        return actor instanceof YHBaseLaserEntity laser ? laser.beamStart() : actor.position();
    }

    private Vec3 resolveGoal(int tick, @Nullable LivingEntity live, @Nullable Entity caster) {
        Vec3 center = live == null ? target : live.position().add(0, live.getBbHeight() * .5, 0);
        Vec3 casterPos = caster == null ? origin : caster.position();
        Vec3 offset = offsetAt(tick, center, casterPos);
        Vec3 facing = switch (offsetSpace) {
            case WORLD -> Vec3.ZERO;
            case TARGET_FACING -> live == null ? center.subtract(casterPos) : live.getLookAngle();
            case CASTER_FACING -> caster == null ? center.subtract(origin) : caster.getLookAngle();
        };
        if (facing.lengthSqr() > 1e-8 && offset.lengthSqr() > 0) {
            var basis = DanmakuHelper.getOrientation(facing.normalize());
            offset = basis.side().scale(offset.x).add(basis.normal().scale(offset.y)).add(basis.forward().scale(offset.z));
        }
        return center.add(offset);
    }

    private Vec3 offsetAt(int tick, Vec3 center, Vec3 caster) {
        if (offsets == null) offsets = new FormulaExpr.RichEvaluable[]{
                FormulaExpr.parseRich(offsetX), FormulaExpr.parseRich(offsetY), FormulaExpr.parseRich(offsetZ)};
        return new Vec3(eval(offsets[0], tick, center, caster), eval(offsets[1], tick, center, caster),
                eval(offsets[2], tick, center, caster));
    }

    private double eval(@Nullable FormulaExpr.RichEvaluable expr, int tick, Vec3 center, Vec3 caster) {
        if (expr == null) return 0;
        double value = expr.eval(tick, center.x, center.y, center.z, caster.x, caster.y, caster.z,
                origin.x, origin.y, origin.z);
        return Double.isFinite(value) ? value : 0;
    }

    private void publish(Entity actor, Vec3 motion) {
        prepared = motion;
        if (!motion.equals(actor.getDeltaMovement())) {
            if (actor instanceof SimplifiedProjectile projectile && !actor.isAddedToWorld()) {
                projectile.requestVirtualMotionSync();
            } else actor.hasImpulse = true;
        }
    }

    @Override public ProjectileMovement move(MoverInfo info) {
        if (prepared != null) return ProjectileMovement.of(prepared);
        Vec3 delta = target.subtract(info.prevPos());
        return ProjectileMovement.of(this instanceof Steered steered
                ? steered.velocity(info.tick(), info.prevVel(), delta, Math.min(speed, CUSTOM_SPEED_LIMIT))
                : delta.normalize().scale(Math.min(speed, delta.length())));
    }

    /** Keep the legacy mover's packet and NBT field layout unchanged. */
    @SerialClass
    public static final class Steered extends TracingMover {
        @SerialClass.SerialField private Vec3 initialDirection = new Vec3(0, 0, 1);
        @SerialClass.SerialField private double turnRate = Math.toRadians(DEFAULT_TURN_RATE);
        @SerialClass.SerialField private int delay;

        public Steered() {}

        public Steered(Vec3 initialVelocity, double speed, double turnRateDegrees, int delay,
                            Vec3 target, Vec3 origin, @Nullable CardHolder holder, boolean retarget,
                            OffsetSpace offsetSpace, String offsetX, String offsetY, String offsetZ) {
            super(speed, target, origin, holder, retarget, offsetSpace, offsetX, offsetY, offsetZ);
            initialDirection = initialVelocity != null && initialVelocity.lengthSqr() > 1.0e-8
                    ? initialVelocity.normalize()
                    : (target != null && target.subtract(origin).lengthSqr() > 1.0e-8
                    ? target.subtract(origin).normalize() : new Vec3(0, 0, 1));
            double degrees = Double.isFinite(turnRateDegrees) ? turnRateDegrees : DEFAULT_TURN_RATE;
            turnRate = Math.toRadians(Math.max(0, Math.min(180, degrees)));
            this.delay = Math.max(0, delay);
        }

        private Vec3 velocity(int tick, Vec3 currentVelocity, Vec3 delta, double cruise) {
            if (cruise == 0) return Vec3.ZERO;
            if (tick <= delay) return initialDirection.scale(cruise);
            if (delta.lengthSqr() <= 1.0e-8) return Vec3.ZERO;
            Vec3 current = currentVelocity.lengthSqr() > 1.0e-8 ? currentVelocity.normalize() : initialDirection;
            return HomingMover.turnTowards(current, delta.normalize(), turnRate).scale(Math.min(cruise, delta.length()));
        }
    }
}
