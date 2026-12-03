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
public final class TracingMover extends DanmakuMover {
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
                prepared = delta.normalize().scale(Math.min(speed, delta.length()));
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
        double cruise = Math.min(speed, defaults.maxSpeed());
        if (cruise == 0) { publish(actor, Vec3.ZERO); return; }
        var settings = new FlightSettings(cruise, cruise, defaults.maxAcceleration(), defaults.lookAhead(),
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
        return ProjectileMovement.of(delta.normalize().scale(Math.min(speed, delta.length())));
    }
}
