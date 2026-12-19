package dev.xkmc.youkaishomecoming.content.spell.mover;

import com.google.gson.JsonParser;
import com.electronwill.nightconfig.core.CommentedConfig;
import com.mojang.serialization.JsonOps;
import dev.xkmc.fastprojectileapi.collision.UserMatrixCache;
import dev.xkmc.fastprojectileapi.entity.AsyncProjectile;
import dev.xkmc.fastprojectileapi.entity.ParallelTicker;
import dev.xkmc.fastprojectileapi.render.virtual.DanmakuManager;
import dev.xkmc.l2serial.serialization.codec.PacketCodec;
import dev.xkmc.youkaishomecoming.content.capability.SpellCombatEntryTest;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfig;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfigs;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberExprParser;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import sun.misc.Unsafe;

public final class TracingRetargetTest {
    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            SpellCombatEntryTest.runWithoutModRegistration(TracingRetargetTest.class);
            return;
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        CommentedConfig forgeConfig = CommentedConfig.inMemory();
        YHModConfig.COMMON_SPEC.correct(forgeConfig);
        YHModConfig.COMMON_SPEC.setConfig(forgeConfig);
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Unsafe unsafe = (Unsafe) unsafeField.get(null);
        Field beaten = YHEffects.class.getDeclaredField("BEATEN");
        var effectEntry = Class.forName(SpellCombatEntryTest.class.getName() + "$TestEffectEntry");
        unsafe.putObject(unsafe.staticFieldBase(beaten), unsafe.staticFieldOffset(beaten), unsafe.allocateInstance(effectEntry));

        var legacy = JsonParser.parseString("{\"type\":\"tracing\",\"speed\":0.6}");
        var oldConfig = (MoverConfigs.TracingConfig) decode(legacy.toString());
        check(!oldConfig.customSteering() && oldConfig.retarget() && MoverConfig.CODEC.encodeStart(JsonOps.INSTANCE, oldConfig).result().orElseThrow().equals(legacy),
                "legacy default and round trip");
        var config = (MoverConfigs.TracingConfig) decode("""
                {"type":"tracing","speed":1,"retarget":false,"offset_space":"target_facing",
                 "offset_x":2,"offset_y":"sin_deg(tick * 90)","offset_z":"3"}
                """);
        check(!config.retarget() && config.offsetX().equals("2"), "numeric offset");
        check(config.equals(decode(MoverConfig.CODEC.encodeStart(JsonOps.INSTANCE, config).result().orElseThrow().toString())),
                "new fields survive codec round trip");
        check(decode("""
                {"type":"composite","segments":[{"duration":4,"mover":{"type":"tracing","speed":0.7}}]}
                """) instanceof MoverConfigs.CompositeMoverConfig, "composite codec");
        for (String axis : new String[]{"x", "y", "z"}) {
            String name = "caster_facing_" + axis;
            check(NumberExprParser.unparse(NumberExprParser.parse(name)).equals(name), "caster expression " + axis);
        }

        var tunedJson = JsonParser.parseString("""
                {"type":"tracing","speed":3,"turn_rate":12,"delay":2}
                """);
        var tuned = (MoverConfigs.TracingConfig) decode(tunedJson.toString());
        check(tuned.customSteering() && MoverConfig.CODEC.encodeStart(JsonOps.INSTANCE, tuned).result().orElseThrow().equals(tunedJson),
                "explicit defaults still opt in and round trip");
        check(((MoverConfigs.TracingConfig) decode("{\"type\":\"tracing\",\"speed\":1,\"delay\":0}")).customSteering(),
                "explicit zero delay still selects custom steering");

        TestLevel level = (TestLevel) unsafe.allocateInstance(TestLevel.class);
        level.entities = new HashMap<>();
        TestZombie caster = zombie(unsafe, level, Vec3.ZERO);
        TestZombie first = zombie(unsafe, level, new Vec3(4, 0, 0));
        TestZombie next = zombie(unsafe, level, new Vec3(8, 0, 0));
        caster.target = next;
        TestProjectile projectile = (TestProjectile) unsafe.allocateInstance(TestProjectile.class);
        field(AsyncProjectile.class, "tickData").set(projectile, new AsyncProjectile.TickData());
        projectile.world = level;
        projectile.source = caster;
        projectile.setId(301);
        var tracing = new TracingMover(0, first.position(), first);
        field(TracingMover.class, "retarget").setBoolean(tracing, true);
        projectile.mover = new CompositeMover().add(4, new ZeroMover()).add(8, tracing);
        first.alive = false;
        var delayed = new TracingMover.Steered(new Vec3(1, 0, 0), 0, 12, 20, first.position(),
                Vec3.ZERO, null, false, TracingMover.OffsetSpace.WORLD, "0", "0", "0");
        field(TracingMover.class, "targetId").set(delayed, first.getUUID());
        field(TracingMover.class, "retarget").setBoolean(delayed, true);
        delayed.prepare(projectile, 1);
        check(field(TracingMover.class, "targetId").get(delayed).equals(next.getUUID()) && !projectile.isErased(),
                "launch delay and zero speed do not skip live target replacement");
        projectile.prepareParallelTick(3);
        check(field(TracingMover.class, "targetId").get(tracing).equals(first.getUUID()), "inactive segment has no side effects");
        projectile.prepareParallelTick(4);
        check(!projectile.isErased() && field(TracingMover.class, "targetId").get(tracing).equals(next.getUUID()),
                "missing target replaced at start of active segment");
        check(projectile.resolveRetargetTarget().equals(next.position()), "bounce reads the replacement target");
        next.alive = false;
        projectile.tickCount = 5;
        projectile.tick();
        check(projectile.isErased() && !projectile.isValid() && projectile.tickData().stopTick && projectile.began == 0,
                "erase skips the entire projectile tick");
        var ids = (it.unimi.dsi.fastutil.ints.IntArrayList) field(DanmakuManager.class, "eraseIds").get(null);
        check(ids.contains(301), "virtual erase is queued");

        TestCache cache = (TestCache) unsafe.allocateInstance(TestCache.class);
        var batch = new ArrayList<AsyncProjectile>();
        field(Entity.class, "dimensions").set(caster, EntityDimensions.fixed(1, 0));
        caster.facing = new Vec3(0, 0, 1);
        for (int i = 0; i < 64; i++) {
            TestProjectile bullet = (TestProjectile) unsafe.allocateInstance(TestProjectile.class);
            field(AsyncProjectile.class, "tickData").set(bullet, new AsyncProjectile.TickData());
            bullet.world = level;
            bullet.source = caster;
            bullet.setId(400 + i);
            bullet.mover = new CompositeMover().add(4, new ZeroMover()).add(8, new TracingMover(0, next.position(), next));
            bullet.tickCount = 3;
            batch.add(bullet);
        }
        ParallelTicker.tickAll(batch, () -> false, cache);
        check(batch.stream().allMatch(bullet -> bullet.isErased() && !bullet.isValid() && ((TestProjectile) bullet).began == 0),
                "parallel batch sees erase before move stages");
        check(ids.contains(463), "all batch erases reach the packet queue");

        var mover = (TracingMover) config.create(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, next.position(), Vec3.ZERO);
        var goal = TracingMover.class.getDeclaredMethod("resolveGoal", int.class, LivingEntity.class, Entity.class);
        goal.setAccessible(true);
        next.facing = new Vec3(0, 0, 1);
        Vec3 a = (Vec3) goal.invoke(mover, 0, next, caster);
        Vec3 b = (Vec3) goal.invoke(mover, 1, next, caster);
        check(Math.abs(b.y - a.y - 1) < 1e-8, "tick changes the offset");
        next.facing = new Vec3(1, 0, 0);
        check(!goal.invoke(mover, 0, next, caster).equals(a), "offset follows target facing");
        var casterSpace = decode("""
                {"type":"tracing","speed":1,"retarget":false,"offset_space":"caster_facing",
                 "offset_x":1e-5,"offset_z":"3"}
                """).create(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, next.position(), Vec3.ZERO);
        var casterGoal = (Vec3) goal.invoke(casterSpace, 1, next, caster);
        check(Math.abs(casterGoal.z - 3) < 1e-8 && Math.abs(Math.abs(casterGoal.x - next.pos.x) - 1e-5) < 1e-8,
                "caster facing coordinates and small numeric offset");
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        PacketCodec.to(buffer, mover, DanmakuMover.class);
        var copy = PacketCodec.from(buffer, DanmakuMover.class, null);
        check(goal.invoke(copy, 1, next, caster).equals(goal.invoke(mover, 1, next, caster))
                && buffer.readableBytes() == 0, "wire round trip preserves settings");
        buffer.clear();
        var launch = (TracingMover) tuned.create(Vec3.ZERO, new Vec3(3, 0, 0), Vec3.ZERO, new Vec3(0, 0, 25), Vec3.ZERO);
        PacketCodec.to(buffer, launch, DanmakuMover.class);
        var restored = (TracingMover) PacketCodec.from(buffer, DanmakuMover.class, null);
        var straight = new MoverInfo(2, Vec3.ZERO, new Vec3(3, 0, 0), projectile, null);
        var steer = new MoverInfo(3, Vec3.ZERO, new Vec3(3, 0, 0), projectile, null);
        var velocity = restored.move(steer).vec();
        check(restored instanceof TracingMover.Steered && restored.move(straight).vec().equals(new Vec3(3, 0, 0)) && buffer.readableBytes() == 0,
                "wire preserves custom launch direction and delay");
        check(Math.abs(velocity.length() - 3) < 1e-8
                && Math.abs(velocity.normalize().x - Math.cos(Math.toRadians(12))) < 1e-8,
                "custom steering preserves selected speed and limits the turn");
        var oldTag = new net.minecraft.nbt.CompoundTag();
        oldTag.putDouble("speed", .6);
        var oldMover = new TracingMover();
        dev.xkmc.l2serial.serialization.codec.TagCodec.fromTag(oldTag, TracingMover.class, oldMover, f -> true);
        check(Math.abs(field(TracingMover.class, "speed").getDouble(oldMover) - .6) < 1e-8, "old saved mover preserves its speed");
        check(java.util.Arrays.stream(TracingMover.class.getDeclaredFields())
                        .noneMatch(f -> f.getName().equals("turnRate") || f.getName().equals("delay")),
                "new steering fields cannot change the old mover's packet shape");
        buffer.release();
        System.out.println("Tracing retarget, immediate erase, segment timing, offsets and Codec checks passed");
    }

    private static MoverConfig decode(String json) {
        return MoverConfig.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result().orElseThrow();
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }

    private static TestZombie zombie(Unsafe unsafe, TestLevel level, Vec3 pos) throws Exception {
        TestZombie entity = (TestZombie) unsafe.allocateInstance(TestZombie.class);
        entity.alive = true;
        entity.world = level;
        entity.pos = pos;
        field(Entity.class, "dimensions").set(entity, EntityDimensions.fixed(1, 0));
        entity.setUUID(UUID.randomUUID());
        level.entities.put(entity.getUUID(), entity);
        return entity;
    }

    private static final class TestLevel extends ServerLevel {
        Map<UUID, Entity> entities;
        private TestLevel() { super(null, null, null, null, null, null, null, false, 0, null, false, null); }
        @Override public Entity getEntity(UUID id) { return entities.get(id); }
    }

    private static final class TestZombie extends Zombie {
        TestLevel world;
        Vec3 pos, facing;
        LivingEntity target;
        boolean alive;
        private TestZombie() { super(null, null); }
        @Override public Level level() { return world; }
        @Override public boolean isAlive() { return alive; }
        @Override public boolean hasEffect(MobEffect effect) { return false; }
        @Override public LivingEntity getTarget() { return target; }
        @Override public Vec3 position() { return pos; }
        @Override public Vec3 getLookAngle() { return facing; }
        @Override public boolean isAlliedTo(Entity entity) { return false; }
    }

    private static final class TestProjectile extends ItemDanmakuEntity {
        TestLevel world;
        LivingEntity source;
        int began;
        private TestProjectile() { super(null, null, null); }
        @Override public Level level() { return world; }
        @Override public Entity getOwner() { return source; }
        @Override public Vec3 position() { return Vec3.ZERO; }
        @Override public Vec3 getDeltaMovement() { return Vec3.ZERO; }
        @Override protected void beginTick(TickData data) { began++; }
    }

    private static final class TestCache extends UserMatrixCache {
        private TestCache() { super(null, null, 0, 0, 0); }
        @Override public void flushPreheat() {}
    }
}
