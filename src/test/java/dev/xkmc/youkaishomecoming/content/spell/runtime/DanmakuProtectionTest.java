package dev.xkmc.youkaishomecoming.content.spell.runtime;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.xkmc.fastprojectileapi.collision.*;
import dev.xkmc.fastprojectileapi.entity.AsyncProjectile;
import dev.xkmc.youkaishomecoming.content.effect.FloatingMovement;
import dev.xkmc.youkaishomecoming.content.capability.DanmakuProtection;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemLaserEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.SpellCertificationEntity;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.compat.stg.YHStg;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.action.*;
import dev.xkmc.youkaishomecoming.content.spell.analysis.*;
import dev.xkmc.youkaishomecoming.content.spell.certification.*;
import dev.xkmc.youkaishomecoming.content.spell.definition.*;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.*;
import dev.xkmc.youkaishomecoming.content.spell.feedback.NoopFeedbackSink;
import dev.xkmc.youkaishomecoming.content.spell.runtime.*;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.*;

/** Focused real-Codecs/runtime/collision tests with bounded, world-free server fixtures. */
public final class DanmakuProtectionTest {
    private static final ResourceLocation START = new ResourceLocation("yh_test", "start");
    private static final ResourceLocation NEXT = new ResourceLocation("yh_test", "next");
    private static int checks;
    private static Unsafe unsafe;

    public static void main(String[] args) throws Exception {
        if (SpellTestBootstrap.enter(DanmakuProtectionTest.class, args)) return;
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var config = CommentedConfig.inMemory();
        YHModConfig.COMMON_SPEC.correct(config);
        YHModConfig.COMMON_SPEC.setConfig(config);
        var field = Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
        unsafe = (Unsafe) field.get(null);
        windows();
        codecAndPolicy();
        castLifetime();
        terminalCastCannotRevive();
        casterResolution();
        independentShooter();
        collisions();
        protectedGraze();
        virtualClockInterpolation();
        certification();
        floatingFormula();
        System.out.println("DanmakuProtectionTest: " + checks + " checks passed");
    }

    private static void windows() throws Exception {
        var level = level(); var target = cow(level, 0);
        level.time = 100;
        DanmakuProtection.grant(target, "test:dodge", 4);
        check("grant starts immediately", DanmakuProtection.isProtected(target));
        level.time = 103;
        check("last included tick", DanmakuProtection.isProtected(target));
        level.time = 104;
        check("deadline excluded", !DanmakuProtection.isProtected(target));
        DanmakuProtection.grant(target, "test:a", 10);
        DanmakuProtection.grant(target, "test:b", 20);
        DanmakuProtection.clear(target, "test:a");
        YHStg.grantDanmakuProtection(target, "test:kjs", 4);
        check("KJS facade accepts non-player LivingEntity", YHStg.hasDanmakuProtection(target));
        YHStg.clearDanmakuProtection(target, "test:kjs");
        check("KJS facade preserves unrelated source", YHStg.hasDanmakuProtection(target));
        check("clear preserves other source", DanmakuProtection.isProtected(target));
        DanmakuProtection.grant(target, "test:b", 1);
        level.time++;
        check("same source replaces instead of adding", !DanmakuProtection.isProtected(target));
        DanmakuProtection.grant(target, "test:a", 10);
        target.dead = true;
        check("death clears", !DanmakuProtection.isProtected(target));
        target.dead = false;
        DanmakuProtection.grant(target, "test:a", 10);
        target.testLevel = level();
        check("dimension change clears", !DanmakuProtection.isProtected(target));
        target.testLevel = level;
        check("return does not revive old window", !DanmakuProtection.isProtected(target));
        var workerProtected = new java.util.concurrent.atomic.AtomicBoolean(true);
        Thread worker = new Thread(() -> workerProtected.set(DanmakuProtection.isProtected(target)));
        DanmakuProtection.grant(target, "test:a", 10);
        worker.start(); worker.join();
        check("worker cannot read live state", !workerProtected.get());
        DanmakuProtection.clear(target, "test:a");
    }

    private static void codecAndPolicy() {
        var json = JsonParser.parseString("{\"type\":\"set_danmaku_protection\",\"duration\":\"4 + $extra\"}");
        var action = SpellAction.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
        var encoded = SpellAction.CODEC.encodeStart(JsonOps.INSTANCE, action).result().orElseThrow();
        var decoded = SpellAction.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow();
        check("node round trips", SpellAction.CODEC.encodeStart(JsonOps.INSTANCE, decoded).result().orElseThrow().equals(encoded));
        check("requires duration", SpellAction.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"type\":\"set_danmaku_protection\"}")).error().isPresent());
        check("OP-only policy", SpecialNodeCounter.policy(action) == SpellCapabilityPolicy.OP_ONLY);
        check("base permission denied", !SpellCapabilityPolicies.allowsAction(action, 1));
        check("OP permission allowed", SpellCapabilityPolicies.allowsAction(action, 4));
        var def = definition(List.of(), List.of(action));
        check("capability is reported", SpecialNodeCounter.capabilities(def).contains(SpellCapability.SET_DANMAKU_PROTECTION));
        boolean rejected = false;
        try { SpellAnalyzer.analyze(def, SpellAnalysisProfile.CERTIFICATION, SpellAnalysisLimits.certification()); }
        catch (SpellAnalysisException expected) { rejected = true; }
        check("OP node is not ordinary certifiable content", rejected);
    }

    private static void castLifetime() throws Exception {
        var runtime = runtime(List.of(), List.of()); var ctx = context(runtime);
        var original = runtime.protectionSource();
        runtime.forceTransition(ctx, NEXT, false);
        check("ordinary phase change keeps source", original.isValid() && runtime.protectionSource() == original);
        runtime.reset();
        check("reset invalidates old callbacks", !original.isValid() && runtime.protectionSource().isValid());
        final SpellProtectionSource[] entered = {null};
        runtime = runtime(List.of(c -> entered[0] = c.protectionSource()), List.of());
        ctx = context(runtime); original = runtime.protectionSource();
        runtime.restartAtPhase(ctx, START);
        check("restart on_enter receives new source", entered[0] == runtime.protectionSource() && entered[0].isValid() && !original.isValid());
        original = runtime.protectionSource();
        runtime.loadFromTag(runtime.saveToTag());
        check("NBT restore invalidates old callbacks", !original.isValid());

        var seen = new ArrayList<SpellProtectionSource>();
        runtime = runtime(List.of(), List.of()); ctx = context(runtime); original = runtime.protectionSource();
        var callback = new DataDrivenTrailAction(List.of(c -> {
            seen.add(c.protectionSource());
            new DelayAction(1, List.of(delayed -> seen.add(delayed.protectionSource()))).execute(c);
        }), ctx);
        runtime.reset();
        callback.execute(null, Vec3.ZERO, new Vec3(0, 0, 1));
        runtime.tickCurrentPhase(context(runtime), 100);
        runtime.tickCurrentPhase(context(runtime), 101);
        check("old callbacks still execute ordinary actions", seen.size() == 2);
        check("nested delay cannot gain a new protection source", seen.stream().allMatch(s -> s == seen.get(0) && !s.isValid()));
        original = runtime.protectionSource();
        runtime.tickDelayed(null);
        check("delayed-only loop cannot regain protection", !original.isValid() && !runtime.protectionSource().isValid());

        var level = level(); var holder = cow(level, 0);
        runtime = runtime(List.of(c -> seen.add(c.protectionSource())), List.of());
        original = runtime.protectionSource();
        // A lightweight holder is sufficient for parallel-pattern health and context resolution.
        var cast = new Holder(holder);
        runtime.startChildRuntime(cast, runtime.getDefinition(), START, 2, original);
        check("parallel child shares the root source", seen.get(seen.size() - 1) == original);
        runtime.reset();
        check("root reset invalidates child source", !seen.get(seen.size() - 1).isValid());
    }

    private static void collisions() throws Exception {
        var level = level(); var owner = cow(level, -5); var front = cow(level, 2); var behind = cow(level, 4);
        DanmakuProtection.grant(front, "test:dodge", 2);
        var protectedInfo = new EntityInfo(owner, front); var behindInfo = new EntityInfo(owner, behind);
        var bullet = allocate(Bullet.class); bullet.testLevel = level; bullet.data = new AsyncProjectile.TickData(); initializeProjectile(bullet);
        var laser = allocate(Laser.class); laser.testLevel = level; laser.data = new AsyncProjectile.TickData(); initializeProjectile(laser);
        IEntityIterator scan = (box, type) -> List.of(protectedInfo, behindInfo);
        var hits = new ArrayList<Entity>();
        ProjectileHitHelper.collectEntityHitOnMoveVector(bullet, Vec3.ZERO, new Vec3(0, 0, 6), hits, scan);
        check("protected front does not shield the next target", hits.equals(List.of(behind)));
        hits.clear();
        LaserHitHelper.collectEntityHitOnProjection(laser, Vec3.ZERO, Vec3.ZERO, new Vec3(0, 0, 6), new Vec3(0, 0, 6), hits, scan);
        check("laser skips only protected target", hits.equals(List.of(behind)));
        level.time = 2;
        check("parallel snapshot remains immutable", protectedInfo.danmakuProtected() && !DanmakuProtection.isProtected(front));
        scan = (box, type) -> List.of(new EntityInfo(owner, front), behindInfo);
        hits.clear();
        ProjectileHitHelper.collectEntityHitOnMoveVector(bullet, Vec3.ZERO, new Vec3(0, 0, 6), hits, scan);
        check("still-overlapping target is hittable on expiry", hits.equals(List.of(front)));
        DanmakuProtection.grant(front, "test:dodge", 2);
        // The live entry returns before consulting any projectile fields/callbacks.
        bullet.onHitEntity(new net.minecraft.world.phys.EntityHitResult(front));
        check("live contact guard accepts current protection", DanmakuProtection.isProtected(front));
    }

    private static void protectedGraze() throws Exception {
        var level = level();
        level.time = 20;
        var player = allocate(TestPlayer.class);
        player.testLevel = level;
        player.setUUID(UUID.randomUUID());
        player.setBoundingBox(new AABB(-.3, -.3, 2, .3, .3, 2.6));
        player.setDeltaMovement(Vec3.ZERO);
        // Supply the real collision snapshot shape without loading Forge's effect registry.
        var snapshot = allocate(EntityInfo.class);
        for (var entry : Map.<String, Object>of("entity", player, "boundingBox", player.getBoundingBox(),
                "deltaMovement", Vec3.ZERO, "danmakuProtected", true).entrySet()) {
            var field = EntityInfo.class.getDeclaredField(entry.getKey());
            field.setAccessible(true);
            field.set(snapshot, entry.getValue());
        }
        IEntityIterator scan = (box, type) -> List.of(snapshot);
        var bullet = allocate(Bullet.class);
        bullet.testLevel = level;
        bullet.data = new AsyncProjectile.TickData();
        bullet.graze = 1.5f;
        initializeProjectile(bullet);
        var hits = new ArrayList<Entity>();
        ProjectileHitHelper.collectEntityHitOnMoveVector(bullet, Vec3.ZERO, new Vec3(0, 0, 4), hits, scan);
        var contacts = AsyncProjectile.TickData.class.getDeclaredField("protectedGrazes");
        contacts.setAccessible(true);
        check("direct protected hit is not a graze", hits.isEmpty() && contacts.get(bullet.data) == null);
        ProjectileHitHelper.collectEntityHitOnMoveVector(bullet, new Vec3(2.3, 0, 0), new Vec3(2.3, 0, 4), hits, scan);
        check("protected contact uses the ordinary graze range", hits.isEmpty() && contacts.get(bullet.data) == null);
        ProjectileHitHelper.collectEntityHitOnMoveVector(bullet, new Vec3(1, 0, 0), new Vec3(1, 0, 4), hits, scan);
        check("protected near miss identifies the player without a hit or ordinary graze reward", hits.isEmpty()
                && bullet.data.grazed.isEmpty() && List.of(player).equals(contacts.get(bullet.data)));
        bullet.data.reset();
        check("old protected grazes do not repeat on the next tick", List.of().equals(contacts.get(bullet.data)));

        var laser = allocate(Laser.class);
        laser.testLevel = level;
        laser.data = new AsyncProjectile.TickData();
        laser.graze = 1.5f;
        initializeProjectile(laser);
        Vec3 direction = new Vec3(0, 0, 4);
        LaserHitHelper.collectEntityHitOnProjection(laser, Vec3.ZERO, Vec3.ZERO, direction, direction, hits, scan);
        check("protected direct laser contact is excluded", hits.isEmpty() && contacts.get(laser.data) == null);
        Vec3 laserStart = new Vec3(1, 0, 0);
        LaserHitHelper.collectEntityHitOnProjection(laser, laserStart, laserStart, laserStart.add(direction), direction, hits, scan);
        check("protected laser near miss uses the same ordinary graze range", hits.isEmpty()
                && laser.data.grazed.isEmpty() && List.of(player).equals(contacts.get(laser.data)));
    }

    private static void casterResolution() throws Exception {
        var level = level(); var hostEntity = cow(level, 0); var realCaster = cow(level, 1);
        var runtime = runtime(List.of(), List.of());
        var host = new Host(hostEntity, realCaster, runtime);
        var ctx = new SpellContext(host, runtime.getDefinition(), runtime, DifficultyModifiers.DEFAULT,
                null, NoopFeedbackSink.INSTANCE);
        DanmakuProtection.grantSpell(ctx, 20);
        check("bound host protects its actual caster", DanmakuProtection.isProtected(realCaster) && !DanmakuProtection.isProtected(hostEntity));
        DanmakuProtection.grant(realCaster, "test:external", 30);
        runtime.reset();
        check("cast reset leaves external dodge intact", DanmakuProtection.isProtected(realCaster));
        DanmakuProtection.clear(realCaster, "test:external");
        check("cast reset invalidates only its own window", !DanmakuProtection.isProtected(realCaster));
        host.boss = true;
        DanmakuProtection.grantSpell(context(host, runtime), 20);
        check("boss protects itself rather than owner", DanmakuProtection.isProtected(hostEntity) && !DanmakuProtection.isProtected(realCaster));
        host.runtime = runtime(List.of(), List.of());
        check("replacement invalidates old host source", !DanmakuProtection.isProtected(hostEntity));
        host.boss = false; host.owner = null;
        var trail = new TrailCardHolder(host, Vec3.ZERO, new Vec3(0, 0, 1));
        ctx = new SpellContext(trail, host.runtime.getDefinition(), host.runtime, DifficultyModifiers.DEFAULT,
                null, NoopFeedbackSink.INSTANCE);
        DanmakuProtection.grantSpell(ctx, 20);
        check("independent holder and trail protect self", DanmakuProtection.isProtected(hostEntity));
        hostEntity.dead = true;
        check("dead host releases protection", !DanmakuProtection.isProtected(hostEntity));
    }

    private static void terminalCastCannotRevive() {
        var missing = new ResourceLocation("yh_test", "done");
        var phase = new PhaseDefinition(START, List.of(), List.of(), List.of(), List.of(),
                List.of(new Transition(c -> true, missing, TransitionMode.IMMEDIATE)));
        var def = new SpellDefinition(new ResourceLocation("yh_test", "terminal"),
                new SpellDisplay("Terminal", "", Optional.empty(), Optional.empty()), SpellItemForm.NONE,
                START, Map.of(START, phase), DifficultyProfile.DEFAULT);
        var runtime = new SpellRuntime(def, id -> null, null);
        var original = runtime.protectionSource();
        var callback = new DataDrivenTrailAction(List.of(new SpellActions.ForcePhase(START, false)), context(runtime));
        runtime.tickCurrentPhase(context(runtime), 100);
        check("terminal phase ends protection", runtime.isFinished() && !original.isValid());
        callback.execute(null, Vec3.ZERO, new Vec3(0, 0, 1));
        check("ordinary old callbacks retain phase behavior", !runtime.isFinished());
        check("returning from terminal phase cannot revive its cast token", !original.isValid());
    }

    private static SpellContext context(Host host, SpellRuntime runtime) {
        return new SpellContext(host, runtime.getDefinition(), runtime, DifficultyModifiers.DEFAULT, null, NoopFeedbackSink.INSTANCE);
    }

    private static void independentShooter() throws Exception {
        var shooter = allocate(TestShooter.class); shooter.testLevel = level();
        var spell = new DataDrivenShooterSpell(List.of());
        Field currentSpell = ShooterEntity.class.getDeclaredField("spellCard"); currentSpell.setAccessible(true); currentSpell.set(shooter, spell);
        Field runtimeField = DataDrivenShooterSpell.class.getDeclaredField("runtime"); runtimeField.setAccessible(true);
        var runtime = (SpellRuntime) runtimeField.get(spell);
        var ctx = new SpellContext(shooter, runtime.getDefinition(), runtime, DifficultyModifiers.DEFAULT, null, NoopFeedbackSink.INSTANCE);
        DanmakuProtection.grantSpell(ctx, 20);
        check("real independent shooter protects itself", DanmakuProtection.isProtected(shooter));
        currentSpell.set(shooter, new DataDrivenShooterSpell(List.of()));
        check("replacing shooter controller releases protection", !DanmakuProtection.isProtected(shooter));
        DanmakuProtection.grantSpell(ctx, 20);
        check("old shooter callbacks cannot revive protection", !DanmakuProtection.isProtected(shooter));
    }

    private static void virtualClockInterpolation() throws Exception {
        var sample = dev.xkmc.youkaishomecoming.compat.timeclock.VirtualDanmakuClock.class
                .getDeclaredMethod("renderFraction", double.class, double.class, float.class);
        sample.setAccessible(true);
        close("20 TPS uses the frame directly", (Float) sample.invoke(null, 0d, 1d, .5f), .5);
        close("10 virtual TPS uses the first half of a movement segment",
                (Float) sample.invoke(null, 0d, .5, .5f), .25);
        close("10 virtual TPS completes the segment across a skipped tick",
                (Float) sample.invoke(null, .5, .5, .5f), .75);
        close("a fractional rate starts the new segment at the previous endpoint",
                (Float) sample.invoke(null, .4, .7, 0f), 0);
        close("a fractional rate does not wrap the segment early",
                (Float) sample.invoke(null, .7, .7, .75f), .875);
    }

    private static void certification() throws Exception {
        var level = level(); var player = allocate(TestPlayer.class); player.testLevel = level;
        var controller = allocate(TestController.class); var cert = allocate(Certifier.class); cert.controller = controller;
        DanmakuProtection.grant(player, "test:dodge", 4);
        GrazeHelper.graze(player, null);
        check("protected graze returns before capability/reward/event access", DanmakuProtection.isProtected(player));
        CertificationContactGateway.onCertificationContact(cert, player);
        check("legal dodge preserves no-hit", controller.contacts == 0);
        CertificationContactGateway.onCertificationContact(cert, player, false);
        check("unrelated damage retains its own rules", controller.contacts == 1);
        level.time = 4; player.hurtTime = 20;
        CertificationContactGateway.onCertificationContact(cert, player);
        check("expiry and vanilla hurtTime do not exempt contact", controller.contacts == 2);
        DanmakuProtection.grant(player, "test:dodge", 4);
        DanmakuProtection.clear(player, "test:dodge");
        CertificationContactGateway.onCertificationContact(cert, player);
        check("revocation restores no-hit contact", controller.contacts == 3);
    }

    private static void floatingFormula() {
        double g = 0.08;
        close("at target height no extra gravity", FloatingMovement.adjustedGravity(g, 2, 2, 0, .1), 0);
        close("below target pushes upward", FloatingMovement.adjustedGravity(g, 0, 2, 0, .1), -g);
        close("far surface restores gravity", FloatingMovement.adjustedGravity(g, 100, 2, 0, .1), g);
        close("downward velocity is damped", FloatingMovement.adjustedGravity(g, 2, 2, -.2, .1), -.02);
        close("upward velocity is damped", FloatingMovement.adjustedGravity(g, 2, 2, .2, .1), .02);
        close("level II doubles target height", FloatingMovement.adjustedGravity(g, 4, 4, 0, .1), 0);
    }

    private static SpellDefinition definition(List<SpellAction> enter, List<SpellAction> tick) {
        var phase = new PhaseDefinition(START, enter, tick, List.of(), List.of(), List.of());
        var next = new PhaseDefinition(NEXT, List.of(), List.of(), List.of(), List.of(), List.of());
        return new SpellDefinition(new ResourceLocation("yh_test", "protection"), new SpellDisplay("Protection", "", Optional.empty(), Optional.empty()),
                SpellItemForm.NONE, START, Map.of(START, phase, NEXT, next), DifficultyProfile.DEFAULT);
    }
    private static SpellRuntime runtime(List<SpellAction> enter, List<SpellAction> tick) { return new SpellRuntime(definition(enter, tick), id -> null, null); }
    private static SpellContext context(SpellRuntime runtime) { return new SpellContext(null, runtime.getDefinition(), runtime, DifficultyModifiers.DEFAULT); }
    private static TestLevel level() throws Exception {
        var result = allocate(TestLevel.class); var server = allocate(DedicatedServer.class);
        Field thread = MinecraftServer.class.getDeclaredField("serverThread");
        unsafe.putObject(server, unsafe.objectFieldOffset(thread), Thread.currentThread());
        result.server = server; return result;
    }
    private static TestCow cow(TestLevel level, double z) throws Exception {
        var result = allocate(TestCow.class); result.testLevel = level;
        result.setUUID(UUID.randomUUID());
        result.setBoundingBox(new AABB(-.3, -.3, z - .3, .3, .3, z + .3));
        return result;
    }
    private static void initializeProjectile(Entity projectile) throws Exception {
        projectile.setBoundingBox(new AABB(-.1, -.1, -.1, .1, .1, .1));
        Field dimensions = Entity.class.getDeclaredField("dimensions"); dimensions.setAccessible(true);
        dimensions.set(projectile, net.minecraft.world.entity.EntityDimensions.scalable(.2f, .2f));
    }
    @SuppressWarnings("unchecked") private static <T> T allocate(Class<T> type) throws Exception { return (T) unsafe.allocateInstance(type); }
    private static void check(String name, boolean value) { if (!value) throw new AssertionError(name); checks++; }
    private static void close(String name, double value, double expected) { check(name, Math.abs(value - expected) < 1e-9); }

    private static class TestLevel extends ServerLevel {
        long time; MinecraftServer server;
        private TestLevel() { super(null, null, null, null, null, null, null, false, 0, null, false, null); }
        @Override public long getGameTime() { return time; }
        @Override public MinecraftServer getServer() { return server; }
    }
    private static class TestCow extends Cow {
        Level testLevel; boolean dead;
        private TestCow() { super(null, null); }
        @Override public Level level() { return testLevel; }
        @Override public boolean isAlive() { return !dead; }
        @Override public boolean isPassenger() { return false; }
        @Override public boolean canBeHitByProjectile() { return true; }
        @Override public boolean isAlliedTo(Entity entity) { return false; }
        @Override public Vec3 getDeltaMovement() { return Vec3.ZERO; }
        @Override public float getHealth() { return 20; }
        @Override public double getAttributeValue(net.minecraft.world.entity.ai.attributes.Attribute attribute) { return 20; }
    }
    private record Holder(TestCow self) implements dev.xkmc.youkaishomecoming.content.spell.spellcard.LivingCardHolder {
        @Override public LivingEntity shooter() { return self; }
        @Override public LivingEntity targetEntity() { return null; }
        @Override public float getDamage(dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku.IDanmakuType type) { return 1; }
    }
    private static class Host implements SpellRuntimeHost {
        TestCow self; LivingEntity owner; SpellRuntime runtime; boolean boss;
        Host(TestCow self, LivingEntity owner, SpellRuntime runtime) { this.self = self; this.owner = owner; this.runtime = runtime; }
        @Override public LivingEntity self() { return self; }
        @Override public LivingEntity shooter() { return owner == null ? self : owner; }
        @Override public LivingEntity owner() { return owner; }
        @Override public LivingEntity targetEntity() { return null; }
        @Override public boolean isBossHost() { return boss; }
        @Override public SpellRuntime getSpellRuntime() { return runtime; }
        @Override public void setSpellRuntime(SpellRuntime value) { runtime = value; }
        @Override public void eraseDanmaku(net.minecraft.world.entity.player.Player player) { }
        @Override public void syncSpellState() { }
        @Override public float getDamage(dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku.IDanmakuType type) { return 1; }
    }
    private static class Bullet extends ItemDanmakuEntity {
        Level testLevel; AsyncProjectile.TickData data; float graze;
        private Bullet() { super(null, (Level) null); }
        @Override public Level level() { return testLevel; }
        @Override public Vec3 position() { return Vec3.ZERO; }
        @Override public AsyncProjectile.TickData tickData() { return data; }
        @Override public boolean ignoresEntity(Entity entity) { return false; }
        @Override public boolean canHitDanmakuTarget(EntityInfo info) { return true; }
        @Override public float grazeRange() { return graze; }
        @Override public boolean isValid() { return true; }
        @Override public AABB alterHitBox(EntityInfo info, float radius, float graze) { return info.boundingBox().inflate(radius + graze); }
    }
    private static class Laser extends ItemLaserEntity {
        Level testLevel; AsyncProjectile.TickData data; float graze;
        private Laser() { super(null, (Level) null); }
        @Override public Level level() { return testLevel; }
        @Override public Vec3 position() { return Vec3.ZERO; }
        @Override public AsyncProjectile.TickData tickData() { return data; }
        @Override public boolean ignoresEntity(Entity entity) { return false; }
        @Override public boolean canHitDanmakuTarget(EntityInfo info) { return true; }
        @Override public float grazeRange() { return graze; }
        @Override public float getEffectiveHitRadius() { return .1f; }
        @Override public AABB alterHitBox(EntityInfo info, float radius, float graze) { return info.boundingBox().inflate(radius + graze); }
    }
    private static class TestPlayer extends ServerPlayer {
        Level testLevel;
        private TestPlayer() { super(null, null, null); }
        @Override public Level level() { return testLevel; }
        @Override public boolean isAlive() { return true; }
    }
    private static class TestShooter extends ShooterEntity {
        Level testLevel;
        private TestShooter() { super(null, null); }
        @Override public Level level() { return testLevel; }
        @Override public boolean isAlive() { return true; }
    }
    private static class TestController extends CertificationController {
        int contacts;
        private TestController() { super(null, null, null, null, null, 0, false); }
        @Override public void onProjectileContact(ServerPlayer target) { contacts++; }
    }
    private static class Certifier extends SpellCertificationEntity {
        TestController controller;
        private Certifier() { super(null, null); }
        @Override public CertificationController controller() { return controller; }
    }
}
