package dev.xkmc.youkaishomecoming.content.spell.game;

import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.action.*;
import dev.xkmc.youkaishomecoming.content.spell.definition.*;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyModifiers;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** Moving the encounter must translate every world-space emitter exactly once. */
public final class MigratedSpellOriginTest {
	private static final Vec3 CENTER = new Vec3(1234, 86, -5678);

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(MigratedSpellOriginTest.class, args)) return;
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		var koishi = MigratedSpellCards.koishi();
		var loop = (SpellActions.RepeatAction) koishi.phases.get(koishi.entryPhase).onTick.get(0);
		var laser = (FireLaserAction) loop.body().get(0);
		for (int dy : new int[]{0, -20}) {
			var near = context(koishi, Vec3.ZERO, dy);
			var far = context(koishi, CENTER, dy);
			if (loop.count().get(far) != 10) throw new AssertionError("Koishi laser count");
			for (int i = 0; i < 10; i++) {
				near.setVariable(loop.indexVariable(), i);
				far.setVariable(loop.indexVariable(), i);
				Vec3 local = laser.origin().resolve(near);
				check("Koishi beam " + i, CENTER.add(local), laser.origin().resolve(far));
				if (i == 0) check("Koishi first beam", new Vec3(32, Math.min(-15, dy - 10), 0), local);
			}
		}
		checkEmitters(MigratedSpellCards.doremi(), 16); // Maze laser + spiral + seven pairs
		checkEmitters(MigratedSpellCards.kisin(), 1); // falling shooter
		var legacy = new OriginConfig(OriginConfig.OriginMode.ABSOLUTE, NumberProvider.constant(1),
				NumberProvider.constant(2), NumberProvider.constant(3), NumberProvider.constant(0));
		check("legacy absolute", CENTER.add(1, 2, 3), legacy.resolve(context(koishi, CENTER, 0)));
		System.out.println("MigratedSpellOriginTest passed");
	}

	private static SpellContext context(SpellDefinition def, Vec3 center, int dy) {
		var random = RandomSource.create(42);
		var holder = (CardHolder) Proxy.newProxyInstance(CardHolder.class.getClassLoader(),
				new Class<?>[]{CardHolder.class}, (proxy, method, args) -> switch (method.getName()) {
					case "center" -> center;
					case "target" -> center.add(7, dy, -8);
					case "random" -> random;
					default -> throw new AssertionError(method);
				});
		var ctx = new SpellContext(holder, def, new SpellRuntime(def), DifficultyModifiers.DEFAULT, null, null, null);
		// Doremy snapshots the target once at the start of the maze.
		var target = holder.target();
		ctx.setVariable("maze_x", target.x);
		ctx.setVariable("maze_y", target.y - 0.3);
		ctx.setVariable("maze_z", target.z);
		return ctx;
	}

	private static void checkEmitters(SpellDefinition def, int expected) {
		var near = context(def, Vec3.ZERO, 0);
		var far = context(def, CENTER, 0);
		var origins = new ArrayList<OriginConfig>();
		def.phases.values().forEach(phase -> collect(phase.onTick, origins));
		if (origins.size() != expected) throw new AssertionError(def.id + " emitters: " + origins.size());
		for (var origin : origins) {
			check(def.id.toString(), CENTER.add(origin.resolve(near)), origin.resolve(far));
		}
	}

	private static void collect(List<SpellAction> actions, List<OriginConfig> origins) {
		for (var action : actions) {
			if (action instanceof SpellActions.ConditionalAction c) {
				collect(c.ifTrue(), origins);
				collect(c.ifFalse(), origins);
			} else if (action instanceof SpellActions.SequenceAction s) collect(s.actions(), origins);
			else if (action instanceof SpellActions.RepeatAction r) collect(r.body(), origins);
			else if (action instanceof BurstAction b) collect(b.body(), origins);
			else {
				OriginConfig o;
				if (action instanceof FireLaserAction l) o = l.origin();
				else if (action instanceof FireDanmakuAction d) o = d.origin();
				else if (action instanceof SpawnShooterAction s) o = s.origin();
				else continue;
				if (o.mode() == OriginConfig.OriginMode.WORLD || o.mode() == OriginConfig.OriginMode.ABSOLUTE)
					origins.add(o);
			}
		}
	}

	private static void check(String label, Vec3 expected, Vec3 actual) {
		if (!(expected.distanceTo(actual) < 1e-7))
			throw new AssertionError(label + " expected " + expected + " got " + actual);
	}
}
