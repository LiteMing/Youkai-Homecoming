package dev.xkmc.youkaishomecoming.content.entity.danmaku;

import dev.xkmc.fastprojectileapi.entity.AsyncProjectile;
import dev.xkmc.fastprojectileapi.render.virtual.DanmakuManager;
import dev.xkmc.l2serial.serialization.codec.TagCodec;
import dev.xkmc.youkaishomecoming.compat.kubejs.YHDanmakuApi;
import dev.xkmc.youkaishomecoming.content.entity.fairy.SmallFairyEntity;
import dev.xkmc.youkaishomecoming.content.entity.fairy.FairyEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.CombatProgress;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.UUID;

/** Exercises real production methods without constructing a server or loading mod registries. */
public final class DanmakuDeathModeTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        if (SpellTestBootstrap.enter(DanmakuDeathModeTest.class, args)) return;
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        modesAndApi();
        retainedOwner();
        transfer();
        shooterDispatch();
        deadTargets();
        tracking();
        System.out.println("DanmakuDeathModeTest: " + checks + " checks passed");
    }

    private static void modesAndApi() throws Exception {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            check("parsing is locale independent", DanmakuDeathMode.parse("drain") == DanmakuDeathMode.DRAIN);
        } finally { Locale.setDefault(previous); }
        for (String mode : new String[]{null, "", "unknown"}) {
            expectInvalid(() -> DanmakuDeathMode.parse(mode));
        }
        for (var mode : DanmakuDeathMode.values()) {
            var tag = TagCodec.valueToTag(mode);
            check("mode survives the entity enum codec: " + mode,
                    TagCodec.valueFromTag(tag, DanmakuDeathMode.class) == mode);
        }
        var first = allocate(ShooterEntity.class);
        var second = allocate(ShooterEntity.class);
        YHDanmakuApi.setDeathMode(first, "drain");
        YHDanmakuApi.setDeathMode(second, DanmakuDeathMode.CLEAR);
        check("API sets an instance rather than a type", YHDanmakuApi.getDeathMode(first).equals("DRAIN")
                && YHDanmakuApi.getDeathMode(second).equals("CLEAR"));
        first.setDanmakuDeathMode("clear");
        check("Java string setter uses the same contract", YHDanmakuApi.getDeathMode(first).equals("CLEAR"));
        expectInvalid(() -> YHDanmakuApi.setDeathMode(allocate(ArmorStand.class), "DRAIN"));
        var method = YoukaiEntity.class.getDeclaredMethod("defaultDanmakuDeathMode");
        method.setAccessible(true);
        check("small fairy defaults to drain", method.invoke(allocate(SmallFairyEntity.class)) == DanmakuDeathMode.DRAIN);
        check("other youkai retain clear", method.invoke(allocate(TestYoukai.class)) == DanmakuDeathMode.CLEAR);
    }

    private static void retainedOwner() throws Exception {
        var source = allocate(ArmorStand.class);
        var shot = shot(41);
        shot.setOwner(source);
        check("normal owner is available", shot.getOwner() == source);
        set(Entity.class, source, "removalReason", Entity.RemovalReason.KILLED);
        check("ordinary removed owner is released", shot.getOwner() == null);
        shot.retainOwnerAfterRemoval();
        check("drain retains original damage owner", shot.getOwner() == source);
        check("retention does not revive the source", source.isRemoved());
    }

    private static void transfer() throws Exception {
        var source = new VirtualDanmakuHolder();
        var destination = new VirtualDanmakuHolder();
        var old = shot(51);
        var pending = shot(52);
        old.tickCount = 73;
        old.setDeltaMovement(new Vec3(0.4, -0.2, 0.1));
        source.shoot(old);
        set(VirtualDanmakuHolder.class, source, "temp", new ArrayList<AsyncProjectile>());
        source.shoot(pending);
        source.transferTo(destination);
        check("source no longer owns transferred shots", source.isEmpty());
        check("live and mid-tick shots are transferred", destination.activeProjectileCount() == 2);
        check("transfer preserves age, id and motion", old.tickCount == 73 && old.getId() == 51
                && old.getDeltaMovement().equals(new Vec3(0.4, -0.2, 0.1)));
        check("both transferred shots retain ownership", old.retainsOwnerAfterRemoval() && pending.retainsOwnerAfterRemoval());
        var queue = get(VirtualDanmakuHolder.class, destination, "toBeSent");
        check("unsent shots move to the new tracking owner", ((ArrayList<?>) queue).size() == 2);
        expectInvalid(() -> destination.transferTo(destination));
    }

    private static void shooterDispatch() throws Exception {
        var host = allocate(RecordingProxy.class);
        var shooter = allocate(ShooterEntity.class);
        set(ShooterEntity.class, shooter, "emittedDanmaku", new ArrayList<>());
        shooter.bindNonSpellHost(host);
        YHDanmakuApi.setDeathMode(shooter, "DRAIN");
        shooter.shoot(shot(61));
        check("drain marker precedes dispatch and spawn serialization", host.retained);
        YHDanmakuApi.setDeathMode(shooter, "CLEAR");
        shooter.shoot(shot(62));
        check("clear does not change normal owner policy", !host.retained);
        set(ShooterEntity.class, shooter, "deathDanmakuCleanupDone", true);
        var rejected = shot(63);
        shooter.shoot(rejected);
        check("clear rejects post-death callback output", rejected.erased && host.calls == 2);
        YHDanmakuApi.setDeathMode(shooter, "DRAIN");
        shooter.shoot(shot(64));
        check("drain allows callbacks from emitted shots", host.calls == 3 && host.retained);
    }

    private static void deadTargets() throws Exception {
        var source = allocate(TestYoukai.class);
        var target = allocate(TestVictim.class);
        target.health = 10;
        target.setUUID(UUID.randomUUID());
        set(YoukaiEntity.class, source, "drainingDanmakuTargetIds", new LinkedHashSet<>(java.util.Set.of(target.getUUID())));
        source.setDanmakuDeathMode(DanmakuDeathMode.DRAIN);
        set(YoukaiEntity.class, source, "combatProgress", new CombatProgress());
        check("dead drain caster retains original hostile target", source.shouldHurt(target));
        source.danmakuHitTarget(shot(71), null, target);
        check("draining danmaku deals real damage after caster death", target.health == 7);
        var stranger = allocate(ArmorStand.class);
        stranger.setUUID(UUID.randomUUID());
        check("death does not make everyone hostile", !source.shouldHurt(stranger));
        source.setDanmakuDeathMode(DanmakuDeathMode.CLEAR);
        check("clear caster cannot damage after death", !source.shouldHurt(target));
        source.danmakuHitTarget(shot(72), null, target);
        check("clear preserves health after caster death", target.health == 7);
    }

    private static void tracking() throws Exception {
        var original = allocate(ArmorStand.class);
        var proxy = allocate(ArmorStand.class);
        check("ordinary sync uses damage owner", DanmakuManager.trackingEntity(original) == original);
        DanmakuManager.setTrackingOverride(proxy);
        try {
            check("drain bounce and hold sync uses the live tracking proxy", DanmakuManager.trackingEntity(original) == proxy);
        } finally { DanmakuManager.setTrackingOverride(null); }
        check("tracking override does not leak to later entities", DanmakuManager.trackingEntity(original) == original);
    }

    private static TestShot shot(int id) throws Exception {
        var shot = allocate(TestShot.class);
        shot.setId(id);
        return shot;
    }

    private static final class TestShot extends AsyncProjectile implements IYHDanmaku {
        boolean erased;
        private TestShot() { super(null, null); }
        @Override protected void defineSynchedData() {}
        @Override public boolean isValid() { return !erased; }
        @Override public void markErased(boolean kill) { erased = true; }
        @Override public TestShot self() { return this; }
        @Override public float damage(Entity target) { return 3; }
    }

    private static final class RecordingProxy extends DanmakuProxyEntity {
        int calls;
        boolean retained;
        private RecordingProxy() { super(null, null); }
        @Override public void shoot(Entity entity) {
            calls++;
            retained = ((AsyncProjectile) entity).retainsOwnerAfterRemoval();
        }
    }

    private static final class TestYoukai extends FairyEntity {
        private TestYoukai() { super(null, null); }
        @Override public boolean isAlive() { return false; }
        @Override public boolean shouldIgnore(LivingEntity entity) { return false; }
        @Override protected boolean wouldAttack(LivingEntity entity) { return false; }
    }

    private static final class TestVictim extends ArmorStand {
        float health;
        private TestVictim() { super(null, null); }
        @Override public float getHealth() { return health; }
        @Override public boolean hurt(DamageSource source, float amount) { health -= amount; return true; }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }

    private static Object get(Class<?> type, Object instance, String name) throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(instance);
    }

    private static void set(Class<?> type, Object instance, String name, Object value) throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(instance, value);
    }

    private static void expectInvalid(Throwing action) throws Exception {
        try { action.run(); }
        catch (IllegalArgumentException expected) { checks++; return; }
        throw new AssertionError("Invalid input was accepted");
    }

    private static void check(String label, boolean pass) {
        if (!pass) throw new AssertionError(label);
        checks++;
    }

    @FunctionalInterface private interface Throwing { void run() throws Exception; }
}
