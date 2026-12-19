package dev.xkmc.youkaishomecoming.content.spell.shooter;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.action.SpawnShooterAction;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyModifiers;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;

/** Focused real-Codec and live-expression checks; no world or game launch. */
public final class ShooterPresentationTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        if (SpellTestBootstrap.enter(ShooterPresentationTest.class, args)) return;
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        check("shooter spawn does not inherit the vanilla packet that drops additional data",
                ShooterEntity.class.getMethod("getAddEntityPacket").getDeclaringClass()
                        != net.minecraft.world.entity.Entity.class);
        for (var circle : java.util.Arrays.asList(new net.minecraft.resources.ResourceLocation("youkaishomecoming:custom_shooter_circle"), null)) {
            var data = new ShooterData(40, 4, 100, circle, true);
            var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            try {
                dev.xkmc.l2serial.serialization.codec.PacketCodec.to(buffer, data);
                var received = dev.xkmc.l2serial.serialization.codec.PacketCodec.from(buffer, ShooterData.class, null);
                check("spawn packet retains circle " + circle, data.equals(received));
                buffer.clear();
                var shooter = allocate(ShooterEntity.class);
                var client = allocate(ShooterEntity.class);
                setData(shooter, data);
                setData(client, ShooterData.EMPTY);
                shooter.setDanmakuDeathMode(dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathMode.DRAIN);
                shooter.mover = new dev.xkmc.youkaishomecoming.content.spell.mover.ZeroMover(
                        new net.minecraft.world.phys.Vec3(0, 0, 1), new net.minecraft.world.phys.Vec3(1, 0, 0), 20);
                var card = ShooterEntity.class.getDeclaredField("spellCard");
                card.setAccessible(true);
                card.set(shooter, new dev.xkmc.youkaishomecoming.content.spell.spellcard.SpellCard() {});
                shooter.writeSpawnData(buffer);
                client.readSpawnData(buffer);
                check("actual shooter spawn payload retains circle " + circle,
                        java.util.Objects.equals(client.getSpellCircle(), circle)
                                && client.shouldShowSpellCircle() == (circle != null));
                check("spawn payload restores mover without serializing server-only spell logic " + circle,
                        client.mover instanceof dev.xkmc.youkaishomecoming.content.spell.mover.ZeroMover
                                && card.get(client) == null && !buffer.isReadable());
                buffer.clear();
                shooter.mover = null;
                shooter.writeSpawnData(buffer);
                client.readSpawnData(buffer);
                check("ordinary spawn supports no mover " + circle, client.mover == null
                        && java.util.Objects.equals(client.getSpellCircle(), circle) && !buffer.isReadable());
            } finally { buffer.release(); }
        }
        var basic = action("");
        var defense = allocate(ShooterEntity.class);
        var save = new net.minecraft.nbt.CompoundTag();
        save.putBoolean("BossDefense", true);
        defense.readAdditionalSaveData(save);
        check("explicit Boss defense is restored", defense.hasBossDefense());
        defense.readAdditionalSaveData(new net.minecraft.nbt.CompoundTag());
        check("old saves retain ordinary shooter damage rules", !defense.hasBossDefense());
        check("the old stage spawn signature is still callable",
                dev.xkmc.youkaishomecoming.compat.stg.StageWaveRuntime.spawnShooterSpell(
                        null, null, 0, 0, null, 40, 4, 100, null, null, null, null,
                        null, true, 0, 0, null, null) == null);
		var animated = action(",\"ysm_projectile\":{\"model\":\"test/main\",\"clip\":\"animation.fire\",\"preset\":\"editor:test\",\"max_instances\":0}");
		var animationJson = SpawnShooterAction.CODEC.encodeStart(JsonOps.INSTANCE, animated).getOrThrow(false, message -> {});
		var animationRoundTrip = SpawnShooterAction.CODEC.parse(JsonOps.INSTANCE, animationJson).getOrThrow(false, message -> {});
		check("shooter animation and preset survive export", animationRoundTrip.ysm().equals(animated.ysm()));
		check("unlimited animated shooter remains enabled", animationRoundTrip.ysm().enabled() && animationRoundTrip.ysm().maxInstances() == 0);
		var edited = animated.ysm().withModelScale(2).withOffsets(1, 2, 3).withMaxInstances(12)
				.withAcknowledgeCost(true).withOrientationOffsets(10, 20, 30).withReference("test/projectile");
		check("ordinary presentation edits retain animation", edited.clip().equals("animation.fire") && edited.preset().equals("editor:test"));
		check("legacy shooter animations migrate", action(",\"ysm\":{\"model\":\"test/main\",\"clip\":\"animation.legacy\"}")
				.ysm().clip().equals("animation.legacy"));
		check("old shooter definitions have empty animation selectors", basic.ysm().clip().isEmpty() && basic.ysm().preset().isEmpty());
		var presentedShooter = allocate(ShooterEntity.class);
		presentedShooter.configureYsmProjectile(animated.ysm());
		check("synced shooter presentation contains clip and preset", presentedShooter.ysmProjectileClip().equals("animation.fire")
				&& presentedShooter.ysmProjectilePreset().equals("editor:test") && presentedShooter.hasYsmProjectile());
		presentedShooter.configureYsmProjectile(dev.xkmc.youkaishomecoming.content.spell.definition.YsmProjectileConfig.EMPTY);
		check("removing shooter model clears animation selectors", !presentedShooter.hasYsmProjectile()
				&& presentedShooter.ysmProjectileClip().isEmpty() && presentedShooter.ysmProjectilePreset().isEmpty());
        check("ordinary shooters keep their circle and movement facing", basic.showCircle()
                && basic.facing().equals(ShooterFacing.DEFAULT));
        for (var mode : ShooterFacing.Mode.values()) {
            var action = action(",\"show_circle\":false,\"facing\":{\"mode\":\""
                    + mode.name().toLowerCase(java.util.Locale.ROOT) + "\",\"yaw\":\"$turn\",\"pitch\":15}");
            var encoded = SpawnShooterAction.CODEC.encodeStart(JsonOps.INSTANCE, action).getOrThrow(false, message -> {});
            var restored = SpawnShooterAction.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow(false, message -> {});
            check("round trip " + mode, restored.facing().equals(action.facing()) && !restored.showCircle());
            check("ordinary editor updates retain facing and visibility " + mode,
                    restored.withCount(basic.count()).withRandomAxis(false).facing().equals(action.facing())
                            && !restored.withHealth(7).showCircle());
        }
        var definition = SpellDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"id":"youkaishomecoming:facing_test","display":{"name":"Facing test"},
                 "entry_phase":"youkaishomecoming:facing_test/main",
                 "phases":{"youkaishomecoming:facing_test/main":{"id":"youkaishomecoming:facing_test/main"}}}
                """)).getOrThrow(false, message -> {});
        var runtime = new SpellRuntime(definition);
        var context = new SpellContext(null, definition, runtime, DifficultyModifiers.DEFAULT);
        var facing = ShooterFacing.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"mode":"fixed","yaw":"$turn","pitch":"tick * 2"}
                """)).getOrThrow(false, message -> {});
        runtime.setVariable("turn", 30);
        check("live variable initial value", facing.yaw().get(context) == 30);
        runtime.setVariable("turn", 75);
        check("same provider observes updated variable", facing.yaw().get(context) == 75);
        var tick = SpellRuntime.class.getDeclaredField("phaseTick");
        tick.setAccessible(true);
        tick.setInt(runtime, 10);
        check("pitch formula observes shooter time", facing.pitch().get(context) == 20);
        tick.setInt(runtime, 11);
        check("same pitch formula reevaluates next tick", facing.pitch().get(context) == 22);
        System.out.println("ShooterPresentationTest: " + checks + " checks passed");
    }

    private static SpawnShooterAction action(String extra) {
        return SpawnShooterAction.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"count\":1,\"speed\":0,\"body\":[]" + extra + "}")).getOrThrow(false, message -> {});
    }

    private static void check(String label, boolean pass) {
        if (!pass) throw new AssertionError(label);
        checks++;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        T value = type.cast(((sun.misc.Unsafe) field.get(null)).allocateInstance(type));
        if (value instanceof ShooterEntity shooter) {
            var entityData = new net.minecraft.network.syncher.SynchedEntityData(shooter);
            var circle = ShooterEntity.class.getDeclaredField("CIRCLE_OVERRIDE");
            circle.setAccessible(true);
            @SuppressWarnings("unchecked")
            var key = (net.minecraft.network.syncher.EntityDataAccessor<net.minecraft.nbt.CompoundTag>) circle.get(null);
            entityData.define(key, new net.minecraft.nbt.CompoundTag());
			for (String name : new String[]{"YSM_MODEL_OVERRIDE", "YSM_TEXTURE_OVERRIDE", "YSM_ANIMATION_OVERRIDE"})
				define(entityData, name, "");
			for (String name : new String[]{"YSM_MODEL_OVERRIDE_UNTIL", "YSM_TEXTURE_OVERRIDE_UNTIL", "YSM_ANIMATION_OVERRIDE_UNTIL"})
				define(entityData, name, 0);
			define(entityData, "YSM_PROJECTILE", new net.minecraft.nbt.CompoundTag());
            var data = net.minecraft.world.entity.Entity.class.getDeclaredField("entityData");
            data.setAccessible(true);
            data.set(shooter, entityData);
            var level = ((sun.misc.Unsafe) field.get(null)).allocateInstance(net.minecraft.server.level.ServerLevel.class);
            var levelData = net.minecraft.world.level.Level.class.getDeclaredField("levelData");
            levelData.setAccessible(true);
            levelData.set(level, java.lang.reflect.Proxy.newProxyInstance(
                    ShooterPresentationTest.class.getClassLoader(),
                    new Class<?>[]{net.minecraft.world.level.storage.WritableLevelData.class},
                    (proxy, method, args) -> method.getName().equals("getGameTime") ? 1000L : null));
            var entityLevel = net.minecraft.world.entity.Entity.class.getDeclaredField("level");
            entityLevel.setAccessible(true);
            entityLevel.set(shooter, level);
            var position = net.minecraft.world.entity.Entity.class.getDeclaredField("position");
            position.setAccessible(true);
            position.set(shooter, net.minecraft.world.phys.Vec3.ZERO);
        }
        return value;
    }

	@SuppressWarnings("unchecked")
	private static <T> void define(net.minecraft.network.syncher.SynchedEntityData data, String name, T value) throws Exception {
		var field = ShooterEntity.class.getDeclaredField(name); field.setAccessible(true);
		data.define((net.minecraft.network.syncher.EntityDataAccessor<T>) field.get(null), value);
	}

    private static void setData(ShooterEntity shooter, ShooterData value) throws Exception {
        var field = ShooterEntity.class.getDeclaredField("data");
        field.setAccessible(true);
        field.set(shooter, value);
    }
}
