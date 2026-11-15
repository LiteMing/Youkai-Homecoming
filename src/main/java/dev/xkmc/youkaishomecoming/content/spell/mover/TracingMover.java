package dev.xkmc.youkaishomecoming.content.spell.mover;

import dev.xkmc.fastprojectileapi.entity.ProjectileMovement;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.entity.flight.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Main-thread terrain guidance. The parallel motion pass only consumes the prepared velocity. */
@SerialClass
public final class TracingMover extends DanmakuMover {
    @SerialClass.SerialField private double speed;
    @SerialClass.SerialField private Vec3 target = Vec3.ZERO;
    @Nullable @SerialClass.SerialField private UUID targetId;
    private transient FlightAvoidance avoidance;
    private transient Vec3 prepared;
    private transient boolean detouring;

    public TracingMover() {}
    public TracingMover(double speed, Vec3 target, @Nullable LivingEntity live) {
        this.speed = Double.isFinite(speed) ? Math.max(0, speed) : 0;
        this.target = target;
        this.targetId = live == null ? null : live.getUUID();
    }

    @Override public void prepare(MoverOwner owner) {
        Entity actor = owner.self();
        Vec3 velocity = actor.getDeltaMovement();
        prepared = velocity;
        if (!(actor.level() instanceof ServerLevel level)) return;
        Vec3 goal = target;
        if (targetId != null) {
            Entity live = level.getEntity(targetId);
            if (live == null || !live.isAlive()) { publish(actor, Vec3.ZERO); return; }
            goal = live.position().add(0, live.getBbHeight() * .5, 0);
        }
        var defaults = FlightSettings.defaults();
        double cruise = Math.min(speed, defaults.maxSpeed());
        if (cruise == 0) { publish(actor, Vec3.ZERO); return; }
        var settings = new FlightSettings(cruise, cruise, defaults.maxAcceleration(), defaults.lookAhead(),
                defaults.arrivalRadius(), defaults.targetDistance(), 0, FlightSettings.Facing.TRAVEL);
        Vec3 pos = actor.position(), offset = goal.subtract(pos);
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

    private void publish(Entity actor, Vec3 motion) {
        prepared = motion;
        if (!motion.equals(actor.getDeltaMovement())) {
            if (actor instanceof dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile projectile && !actor.isAddedToWorld()) {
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
