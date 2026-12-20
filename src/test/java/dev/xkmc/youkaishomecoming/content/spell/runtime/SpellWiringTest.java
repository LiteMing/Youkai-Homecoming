package dev.xkmc.youkaishomecoming.content.spell.runtime;

import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.action.*;
import dev.xkmc.youkaishomecoming.content.spell.analysis.*;
import dev.xkmc.youkaishomecoming.content.spell.definition.*;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyModifiers;
import dev.xkmc.youkaishomecoming.content.spell.mover.MoverInfo;
import dev.xkmc.youkaishomecoming.content.spell.mover.TargetPosMover;
import net.minecraft.world.phys.Vec3;
import dev.xkmc.youkaishomecoming.content.spell.game.MigratedSpellCards;
import dev.xkmc.youkaishomecoming.content.spell.mover.CompositeMover;
import dev.xkmc.l2serial.serialization.codec.TagCodec;
import net.minecraft.nbt.CompoundTag;
import dev.xkmc.youkaishomecoming.content.spell.preview.WiringEditorTest;
import net.minecraft.world.item.DyeColor;
import java.util.List;

/** Offline coverage for editor → Codec → analysis → flight and callback contracts. */
public final class SpellWiringTest {
	private static final Vec3 ORIGIN = new Vec3(71, 20, -31);
	private static final Vec3 FORWARD = new Vec3(0, 0, 1);
	private static final String CARD = """
			{"id":"test:wiring","display":{"name":"Wiring","description":"test"},
			 "entry_phase":"test:main","phases":{"test:main":{"id":"test:main","on_enter":[%s],"on_tick":[]}}}
			""";
	private static final String SHOT = """
			{"type":"fire_danmaku","bullet":"ball","color":"cyan","lifetime":80,"count":1,"speed":0.3,"mover":%s}
			""";

	private static void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
	}

	private static SpellDefinition accept(String action) {
		var result = SpellJsonChecker.check(CARD.formatted(action));
		check(result.clean(), result.feedback());
		return result.definition();
	}

	private static void reject(String action) {
		check(!SpellJsonChecker.check(CARD.formatted(action)).clean(), action);
	}

	private static TargetPosMover path(String mover) {
		var action = (FireDanmakuAction) accept(SHOT.formatted(mover)).phases.values().iterator().next().onEnter.get(0);
		return (TargetPosMover) action.mover().orElseThrow().create(ORIGIN, FORWARD.scale(.3), FORWARD,
				ORIGIN.add(0, 0, 32), ORIGIN);
	}

	private static Vec3 sample(String mover, int ticks) {
		var path = path(mover);
		Vec3 pos = ORIGIN, velocity = FORWARD.scale(.3);
		for (int t = 0; t <= ticks; t++) {
			var info = new MoverInfo(t, pos, velocity, null, null);
			Vec3 next = path.pos(info);
			check(next.distanceTo(path.pos(info)) < 1e-7, "double sampling at " + t);
			if (t > 0) velocity = next.subtract(pos);
			pos = next;
		}
		return pos.subtract(ORIGIN);
	}

	private static void trajectories() throws Exception {
		String segments = """
				{"type":"composite","segments":[
				 {"duration":20,"mover":{"type":"formula","z":"0.3*tick"}},
				 {"duration":10,"mover":%s},
				 {"duration":20,"mover":{"type":"formula","y":"0.2*tick"}}]}
				""";
		String stop = segments.formatted("{\"type\":\"zero\"}");
		String seek = segments.formatted("{\"type\":\"tracing\",\"speed\":0.45}");
		check(sample(stop, 20).distanceTo(new Vec3(0,0,6)) < 1e-6, "stop boundary");
		check(sample(seek, 31).distanceTo(new Vec3(0,.2,10.5)) < 1e-6, "seek endpoint");
		String nested = """
				{"type":"composite","segments":[
				 {"duration":20,"mover":{"type":"formula","z":"0.3*tick"}},
				 {"duration":10,"mover":{"type":"composite","segments":[
				  {"duration":10,"mover":{"type":"tracing","speed":0.45}}]}},
				 {"duration":20,"mover":{"type":"formula","y":"0.2*tick"}}]}
				""";
		check(sample(nested, 31).distanceTo(new Vec3(0,.2,10.5)) < 1e-6, "nested steering translation");
		var moving = (CompositeMover) path(seek);
		Vec3 pos = ORIGIN;
		for (int tick = 1; tick <= 31; tick++) {
			pos = moving.pos(new MoverInfo(tick, pos, FORWARD, null, null));
			if (tick == 25) {
				var restored = new CompositeMover();
				var tag = (CompoundTag) TagCodec.toTag(new CompoundTag(), moving);
				TagCodec.fromTag(tag, CompositeMover.class, restored, field -> true);
				moving = restored;
			}
		}
		check(pos.distanceTo(ORIGIN.add(0,.2,10.5)) < 1e-6, "steering after NBT reload");
		String layers = """
				{"type":"layered","layers":[%s,{"type":"formula","y":"0.1*tick"}]}
				""";
		check(sample(layers.formatted(stop), 29).distanceTo(new Vec3(0,2.9,6)) < 1e-6, "layer history");
		check(sample(layers.formatted(stop.replace("0.2*tick", "0")), 41).distanceTo(new Vec3(0,4.1,6)) < 1e-6, "layer drift");
		reject(SHOT.formatted(layers.formatted(seek)));
		reject(SHOT.formatted(layers.formatted("{\"type\":\"tracing\",\"speed\":1}")));
		String orbit = """
				{"type":"orbital","radius":"dist / 4","angular_speed":12}
				""";
		var shot = accept(SHOT.formatted(orbit)).phases.values().iterator().next().onEnter.get(0);
		check(SpecialNodeCounter.capabilities(shot).contains(SpellCapability.TARGET_COORDINATE), "orbit target permission");
		var start = MoverConfig.spawnPosition(path(orbit), ORIGIN, FORWARD);
		check(Math.abs(start.distanceTo(ORIGIN) - 8) < 1e-6, "spawn offset");
		check(start.distanceTo(ORIGIN.add(sample(orbit, 1))) < 1.68, "tangent first step");
	}

	private static void callbacks(SpellDefinition definition) {
		var rt = new SpellRuntime(definition);
		var root = new SpellContext(null, definition, rt, DifficultyModifiers.DEFAULT);
		root.setVariable("i", 2);
		var track = new TrackContext(root, new TrackFrame("a", 1, FORWARD));
		track.setVariable("i", 7);
		track.setVariable("local", 5);
		var callback = new DataDrivenTrailAction(List.of(
				new SpellActions.SetVariable("result", new NumberProviders.Variable("i"))), track);
		var other = new TrackContext(root, new TrackFrame("b", 1, FORWARD));
		other.setVariable("i", 13);
		var second = new DataDrivenTrailAction(List.of(
				new SpellActions.SetVariable("result", new NumberProviders.Variable("i")),
				new SpellActions.SetVariable("local", NumberProvider.constant(20))), other);
		check(track.hasVector("zero") && !track.hasVector("cneter"), "undefined vector vs zero");
		var zero = NumberProvider.constant(0);
		var acc = new MoverConfigs.AccelerationConfig(zero, zero, zero);
		check(acc.withVector("pending").missingVector(track) && !acc.withVector("aim").missingVector(track), "uninitialized acceleration");
		root.setVariable("i", 9);
		track.setVariable("i", 11);
		track.end();
		callback.execute(null, Vec3.ZERO, FORWARD);
		check(rt.getVariable("result") == 7 && rt.getVariable("i") == 9, "track snapshot");
		check(!rt.getVariables().containsKey("local"), "local variable leaked");
		second.execute(null, Vec3.ZERO, FORWARD);
		check(rt.getVariable("result") == 13 && rt.getVariable("i") == 9 && rt.getVariable("local") == 20,
				"independent snapshots and explicit write");
	}

	private static void lasers() throws Exception {
		var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		var unsafe = (sun.misc.Unsafe) field.get(null);
		var laser = (dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemLaserEntity) unsafe.allocateInstance(dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemLaserEntity.class);
		laser.setDeltaMovement(Vec3.ZERO);
		for (var aim : List.of(new Vec3(1,0,0), new Vec3(0,1,0), new Vec3(-1,.5,-1).normalize())) {
			laser.setup(4, 40, 60, true, aim);
			Vec3 endpoint = laser.getForward().scale(60);
			check(endpoint.distanceTo(aim.scale(60)) < .02, "initial direction " + aim + " -> " + endpoint);
			laser.setupTime(5,0,1,0);
			for (boolean blocks : List.of(false, true)) {
				laser.setBypassWall(!blocks);
				check(laser.getForward().scale(60).equals(endpoint), "stationary beam endpoint");
				check(laser.getDeltaMovement().equals(Vec3.ZERO), "collision changed translation");
			}
		}
		for (int age = 5; age <= 7; age++) {
			laser.tickCount = age;
			check(laser.checkEntityHit() == (age == 6), "one tick window");
		}
		laser.setupTime(20,1,0,2);
		for (int age = 0; age <= 23; age++) {
			laser.tickCount = age;
			check(!laser.checkEntityHit(), "Marisa warning damage");
		}
		laser.setupTime(0,0,40,0);
		for (int age = 0; age <= 41; age++) {
			laser.tickCount = age;
			check(laser.checkEntityHit() == (age > 0 && age <= 40), "default active window");
		}
		var text = accept("""
				{"type":"fire_text_danmaku","text":"A","setup_prepare":10,"setup_start":10,"lifetime":190,"setup_end":10}
				""");
		check(SpellAnalyzer.analyzePreview(text, SpellAnalysisLimits.certificationDefaults()).projectileTicks() == 220,
				"text flight budget");
		check(SpecialNodeCounter.capabilities(text.phases.values().iterator().next().onEnter.get(0))
				.contains(SpellCapability.LONG_LIFETIME), "duration permission includes setup");
		var chars = accept("""
				{"type":"fire_text_danmaku","text":"A𠀀","per_char":true,"setup_prepare":10,"lifetime":20}
				""");
		var budget = SpellAnalyzer.analyzePreview(chars, SpellAnalysisLimits.certificationDefaults());
		check(budget.totalSpawnUpperBound() == 2 && budget.projectileTicks() == 60, "per-code-point flight budget");
		check(dev.xkmc.youkaishomecoming.content.spell.util.SpellTextResolver.codePointBound("{spell_id}/{i}", "a:b")
				.orElseThrow() == 28, "placeholder expansion");
		check(dev.xkmc.youkaishomecoming.content.spell.util.SpellTextResolver.codePointBound("{caster_name}", "a:b")
				.isEmpty(), "caster name length is dynamic");
		String beam = """
				{"type":"fire_laser","color":"cyan","lifetime":20,%s"trail_interval":5,
				"on_trail":[{"type":"fire_danmaku","bullet":"ball","color":"cyan","lifetime":30,"count":1,"speed":0.5}]}
				""";
		for (int extra : new int[]{0,20}) {
			var def = accept(beam.formatted(("\"setup_prepare\":%d,\"setup_start\":%d,\"setup_end\":%d,")
					.formatted(extra, extra, extra)));
			var bounds = SpellAnalyzer.analyzePreview(def, SpellAnalysisLimits.certificationDefaults());
			int life = 20 + 3 * extra;
			check(bounds.hookExecutionUpperBound() == life / 5 && bounds.projectileTicks() == life * 7, "trail budget");
		}
		reject(beam.formatted("\"delayed_v0\":0.1,"));
		reject(beam.formatted("\"delayed_v0\":0.1,\"delayed_v1\":0.5,\"mover\":{\"type\":\"zero\"},"));
		reject(beam.formatted("\"setup_prepare\":-1,"));
	}

	private static void builtin(SpellDefinition definition) {
		SpellAnalyzer.validateWiring(definition);
		var ops = com.mojang.serialization.JsonOps.INSTANCE;
		var json = SpellDefinition.CODEC.encodeStart(ops, definition).result().orElseThrow();
		var restored = SpellDefinition.CODEC.parse(ops, json).result().orElseThrow();
		SpellAnalyzer.validateWiring(restored);
		check(json.equals(SpellDefinition.CODEC.encodeStart(ops, restored).result().orElseThrow()), "round trip " + definition.id);
		System.out.println("Checked " + definition.id);
	}

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(SpellWiringTest.class, args)) return;
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		var config = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
		dev.xkmc.youkaishomecoming.init.data.YHModConfig.COMMON_SPEC.correct(config);
		dev.xkmc.youkaishomecoming.init.data.YHModConfig.COMMON_SPEC.setConfig(config);
		callbacks(accept("""
				{"type":"spellcard_init","mode":"set","health":50,"duration":100}
				"""));
		reject("{\"type\":\"spellcard_init\",\"healht\":50}");
		for (var mover : List.of("{\"type\":\"formula\",\"x\":\"0.3 * (\"}",
				"{\"type\":\"formula\",\"x\":\"tikk\"}", "{\"type\":\"formula\",\"space\":\"bsae\"}",
				"{\"type\":\"orbital\",\"plane\":\"vertikal\"}")) reject(SHOT.formatted(mover));
		reject("""
				{"type":"fire_danmaku","bullet":"ball","color":"cyan","count":1,"lifetime":30,"speed":1,
				 "launch_vectors":{"position":"center","velocity":"forward"}}
				""");
		var track = CARD.replace("\"on_enter\":[%s],\"on_tick\":[]", "\"on_enter\":[],\"on_tick\":[%s]");
		var misspelled = track.formatted("""
				{"type":"track","name":"a","duration":1,"requires_target":false,"body":[
				 {"type":"fire_danmaku","bullet":"ball","color":"cyan","count":1,"lifetime":30,"speed":1,
				  "launch_vectors":{"position":"cneter","velocity":"forward"}}]}
				""");
		check(SpellJsonChecker.check(misspelled).feedback().contains("cneter"), "unknown vector name");
		check(SpellJsonChecker.check(misspelled.replace("cneter", "center")).clean(), "valid track scope");
		WiringEditorTest.run();
		trajectories();
		lasers();
		builtin(MigratedSpellCards.mediumFairy(16, DyeColor.MAGENTA, DyeColor.PURPLE));
		builtin(MigratedSpellCards.mediumFairy(17, DyeColor.ORANGE, DyeColor.YELLOW));
		for (var factory : MigratedSpellCards.class.getDeclaredMethods()) {
			if (java.lang.reflect.Modifier.isPublic(factory.getModifiers()) && factory.getParameterCount() == 0
					&& factory.getReturnType() == SpellDefinition.class) {
				builtin((SpellDefinition) factory.invoke(null));
			}
		}
		System.out.println("SpellWiringTest PASS");
	}
}
