package dev.xkmc.youkaishomecoming.content.entity.flight;

import com.google.gson.JsonObject;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Ephemeral combat and explicit-route owners share exactly one bounded Forge ticket set per actor. */
public final class ActorChunkLease {
    interface Tickets {
        boolean add(ServerLevel level, YoukaiEntity actor, ChunkPos chunk);
        void remove(ServerLevel level, YoukaiEntity actor, ChunkPos chunk);
        boolean ready(ServerLevel level, ChunkPos chunk);
    }

    private static final Tickets FORGE = new Tickets() {
        @Override public boolean add(ServerLevel level, YoukaiEntity actor, ChunkPos chunk) {
            return net.minecraftforge.common.world.ForgeChunkManager.forceChunk(level, YoukaisHomecoming.MODID, actor, chunk.x, chunk.z, true, true);
        }
        @Override public void remove(ServerLevel level, YoukaiEntity actor, ChunkPos chunk) {
            net.minecraftforge.common.world.ForgeChunkManager.forceChunk(level, YoukaisHomecoming.MODID, actor, chunk.x, chunk.z, false, true);
        }
        @Override public boolean ready(ServerLevel level, ChunkPos chunk) {
            return level.hasChunk(chunk.x, chunk.z) && level.isPositionEntityTicking(new BlockPos(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ()));
        }
    };

    private final YoukaiEntity actor;
    private final Tickets tickets;
    private final Map<String, Vec3> routeFocus = new LinkedHashMap<>();
    private final Map<String, Set<ChunkPos>> requests = new LinkedHashMap<>();
    private final Set<ChunkPos> held = new LinkedHashSet<>();
    private final Set<ChunkPos> admitted = new LinkedHashSet<>();
    private final Set<ChunkPos> protectedCore = new LinkedHashSet<>();
    private final Set<ChunkPos> unconfirmed = new LinkedHashSet<>();
    private ServerLevel level;
    private long lastTick = Long.MIN_VALUE, combatUntil = Long.MIN_VALUE;
    private Vec3 combatFocus = Vec3.ZERO;
    private String state = "IDLE";
    private int requestedCount;

    public ActorChunkLease(YoukaiEntity actor) { this(actor, FORGE); }
    ActorChunkLease(YoukaiEntity actor, Tickets tickets) { this.actor = actor; this.tickets = tickets; }

    public void requestRoute(String owner, Vec3 focus) {
        if (owner == null || owner.isBlank() || focus == null || !Double.isFinite(focus.x) || !Double.isFinite(focus.y) || !Double.isFinite(focus.z))
            throw new IllegalArgumentException("Chunk route requires an owner and finite focus");
        routeFocus.put(owner, focus);
    }
    public void releaseRoute(String owner) { routeFocus.remove(owner); requests.remove("route:" + owner); }

    public void tick() {
        if (!(actor.level() instanceof ServerLevel current) || !actor.isAlive() || actor.isRemoved() || actor.isBeaten() || actor.isNoAi()) {
            close();
            return;
        }
        if (level != current) {
            // The physical tickets belong to the previous world, even after actor.level() changes.
            if (level != null) close();
            level = current;
        }
        long now = level.getGameTime();
        if (lastTick == now) return;
        lastTick = now;
        var c = YHModConfig.COMMON;
        LivingEntity target = actor.getTarget();
        double range = actor.getAttributeValue(Attributes.FOLLOW_RANGE) * c.actorChunkCombatRangeFactor.get();
        boolean combat = target != null && target.isAlive() && !target.isRemoved() && target.level() == level
                && actor.distanceToSqr(target) <= range * range;
        if (combat) {
            combatFocus = target.position();
            combatUntil = now + c.actorChunkCombatGraceTicks.get();
        }
        requests.clear();
        Set<ChunkPos> core = bodyChunks(actor.getBoundingBox());
        Set<ChunkPos> base = baseWindow(core, c.actorChunkRadius.get());
        routeFocus.forEach((owner, focus) -> requests.put("route:" + owner, demand(base, focus)));
        if (combat || now < combatUntil) requests.put("combat", demand(base, combatFocus));

        admitted.clear();
        Set<ChunkPos> desired = new LinkedHashSet<>();
        if (!requests.isEmpty()) desired.addAll(base);
        requests.values().forEach(desired::addAll);
        desired.removeIf(chunk -> !level.getWorldBorder().isWithinBounds(chunk));
        requestedCount = desired.size();
        desired.stream().limit(c.actorChunkMaxHeld.get()).forEach(admitted::add);
        boolean limited = requestedCount > admitted.size();
        unconfirmed.clear();
        int additions = 0;
        int peakLimit = c.actorChunkMaxHeld.get() + c.actorChunkHandoffReserve.get();
        // A second external displacement during handoff must not fill the reserve with obsolete look-ahead tickets.
        if (held.size() >= peakLimit) for (ChunkPos old : new ArrayList<>(held)) {
            if (!admitted.contains(old) && !protectedCore.contains(old)) {
                tickets.remove(level, actor, old);
                held.remove(old);
            }
        }
        for (ChunkPos chunk : admitted) {
            if (held.contains(chunk)) continue;
            if (additions >= c.actorChunkNewPerTick.get() || held.size() >= peakLimit) break;
            additions++;
            // Forge's result means a ticket-set change, not entity-ticking readiness.
            if (tickets.add(level, actor, chunk)) held.add(chunk);
            else unconfirmed.add(chunk);
        }
        boolean coreProtected = core.stream().allMatch(chunk -> held.contains(chunk) && tickets.ready(level, chunk));
        if (coreProtected) { protectedCore.clear(); protectedCore.addAll(core); }
        if (requests.isEmpty() || coreProtected) {
            for (ChunkPos old : new ArrayList<>(held)) {
                if (!admitted.contains(old)) {
                    tickets.remove(level, actor, old);
                    held.remove(old);
                }
            }
        }
        if (requests.isEmpty()) state = "IDLE";
        else if (!unconfirmed.isEmpty()) state = "ACQUIRE_UNCONFIRMED";
        else if (limited) state = "BUDGET_LIMITED";
        else if (!held.containsAll(admitted)) state = "ACQUIRING";
        else if (!admitted.stream().allMatch(chunk -> tickets.ready(level, chunk))) state = "WAITING_TICKING";
        else state = "READY";
    }

    private Set<ChunkPos> baseWindow(Set<ChunkPos> core, int radius) {
        Set<ChunkPos> result = new LinkedHashSet<>(core);
        ChunkPos center = new ChunkPos(actor.blockPosition());
        var neighbors = new ArrayList<ChunkPos>();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
            neighbors.add(new ChunkPos(center.x + x, center.z + z));
        neighbors.sort(Comparator.comparingInt(chunk -> Math.abs(chunk.x - center.x) + Math.abs(chunk.z - center.z)));
        result.addAll(neighbors);
        return result;
    }

    private Set<ChunkPos> demand(Set<ChunkPos> base, Vec3 focus) {
        Set<ChunkPos> result = new LinkedHashSet<>(base);
        addCorridor(result, focus);
        Vec3 velocity = actor.getDeltaMovement();
        if (velocity.lengthSqr() > 1.0e-8) {
            double braking = YHModConfig.COMMON.flightLookAhead.get() + velocity.lengthSqr() / (2 * YHModConfig.COMMON.flightMaxAcceleration.get());
            addCorridor(result, actor.position().add(velocity.normalize().scale(braking)));
        }
        return result;
    }

    private void addCorridor(Set<ChunkPos> result, Vec3 focus) {
        Vec3 delta = focus.subtract(actor.position());
        double length = Math.min(YHModConfig.COMMON.actorChunkAheadBlocks.get(), delta.length());
        if (length < 1.0e-8) return;
        Vec3 direction = delta.normalize();
        // Match the same conservative complete-body swept box used by movement permission checks.
        result.addAll(bodyChunks(actor.getBoundingBox().expandTowards(direction.scale(length))));
    }

    private static Set<ChunkPos> bodyChunks(AABB box) {
        Set<ChunkPos> result = new LinkedHashSet<>();
        for (int x = ((int)Math.floor(box.minX)) >> 4; x <= ((int)Math.floor(box.maxX)) >> 4; x++)
            for (int z = ((int)Math.floor(box.minZ)) >> 4; z <= ((int)Math.floor(box.maxZ)) >> 4; z++) result.add(new ChunkPos(x, z));
        return result;
    }

    public JsonObject status(String routeOwner) {
        JsonObject result = new JsonObject();
        result.addProperty("state", state);
        result.addProperty("requested_chunks", requestedCount);
        result.addProperty("admitted_chunks", admitted.size());
        result.addProperty("held_chunks", held.size());
        result.addProperty("ready_chunks", level == null ? 0 : admitted.stream().filter(chunk -> tickets.ready(level, chunk)).count());
        result.addProperty("combat", requests.containsKey("combat"));
        Set<ChunkPos> route = requests.getOrDefault("route:" + routeOwner, Set.of());
        result.addProperty("route_state", route.isEmpty() ? "NONE"
                : route.stream().anyMatch(unconfirmed::contains) ? "ACQUIRE_UNCONFIRMED"
                : !admitted.containsAll(route) ? "BUDGET_LIMITED"
                : !held.containsAll(route) ? "ACQUIRING"
                : level == null || !route.stream().allMatch(chunk -> tickets.ready(level, chunk)) ? "WAITING_TICKING" : "READY");
        result.addProperty("route_requested_chunks", route.size());
        result.addProperty("route_held_chunks", route.stream().filter(held::contains).count());
        result.addProperty("route_ready_chunks", level == null ? 0 : route.stream().filter(chunk -> tickets.ready(level, chunk)).count());
        return result;
    }

    public void close() {
        if (level != null) for (ChunkPos chunk : held) tickets.remove(level, actor, chunk);
        held.clear(); admitted.clear(); protectedCore.clear(); unconfirmed.clear(); requests.clear(); routeFocus.clear();
        level = null; lastTick = combatUntil = Long.MIN_VALUE; requestedCount = 0; state = "IDLE";
    }
}
