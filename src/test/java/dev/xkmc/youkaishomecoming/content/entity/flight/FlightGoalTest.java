package dev.xkmc.youkaishomecoming.content.entity.flight;

import com.google.gson.JsonParser;
import com.electronwill.nightconfig.core.CommentedConfig;
import dev.xkmc.youkaishomecoming.content.entity.goal.YoukaiFlightGoal;
import dev.xkmc.youkaishomecoming.content.entity.goal.YoukaiFlyCompanionGoal;
import dev.xkmc.youkaishomecoming.content.entity.goal.CompanionFlightSettings;
import dev.xkmc.youkaishomecoming.content.entity.goal.CompanionFlightMath;
import dev.xkmc.youkaishomecoming.content.spell.action.CasterMovesAction;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.definition.OriginConfig;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellMovementDirective;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.EntitySpellProxyEntity;
import dev.xkmc.youkaishomecoming.content.spell.action.TeleportAction;
import dev.xkmc.youkaishomecoming.content.spell.action.TeleportRandomAction;
import dev.xkmc.youkaishomecoming.content.spell.action.TrailCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import dev.xkmc.youkaishomecoming.content.entity.youkai.GeneralYoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.SpellCertificationEntity;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationArena;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationController;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationFlightGoal;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationState;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiTargetContainer;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.game.MarisaSpell;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterData;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.SpellCard;
import dev.xkmc.youkaishomecoming.content.spell.mover.MoverInfo;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathMode;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemLaserEntity;
import dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.world.item.DyeColor;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.sensing.Sensing;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.FlyNodeEvaluator;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Real Goal ticks and request lifecycle, with terrain/target fixtures; no Minecraft process. */
public final class FlightGoalTest {
	private static int checks;
	private static final FlightSettings SETTINGS = new FlightSettings(.4, .85, .05, 4, 1, 16, 0, FlightSettings.Facing.TARGET);

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(FlightGoalTest.class, args)) return;
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		// Native node evaluation consults Forge's air-fluid type; replay its real deferred supplier.
		Field fluids = net.minecraftforge.common.ForgeMod.class.getDeclaredField("VANILLA_FLUID_TYPES");
		fluids.setAccessible(true);
		Field entries = net.minecraftforge.registries.DeferredRegister.class.getDeclaredField("entries");
		entries.setAccessible(true);
		var factory = (java.util.function.Supplier<?>) ((java.util.Map<?, ?>) entries.get(fluids.get(null))).get(net.minecraftforge.common.ForgeMod.EMPTY_TYPE);
		set(net.minecraftforge.registries.RegistryObject.class, net.minecraftforge.common.ForgeMod.EMPTY_TYPE, "value", factory.get());
		var config = CommentedConfig.inMemory();
		YHModConfig.COMMON_SPEC.correct(config);
		YHModConfig.COMMON_SPEC.setConfig(config);
		TestLevel level = allocate(TestLevel.class);
		set(Level.class, level, "dimension", Level.OVERWORLD);
		level.border = new WorldBorder();
		level.loaded = true;
		TestActor actor = actor(level, Vec3.ZERO);
		YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
		var route = new FlightRouteRequest(Level.OVERWORLD.location(), List.of(new Vec3(20, 0, 0), new Vec3(40, 8, 0)), SETTINGS);
		check("pending request accepted", goal.activate("route-a", route));
		check("pending is not movement ownership", !actor.isFlightControlled());
		check("another owner cannot overwrite route", !goal.activate("route-b", route));
		check("another owner cannot cancel route", !goal.cancel("route-b"));
		check("noncombat route can start", goal.canUse());
		goal.start();
		check("running Goal owns movement", actor.isFlightControlled());
		goal.tick();
		check("noncombat route produces velocity", actor.velocity.length() > 0);
		actor.enemy = actor(level, new Vec3(100, 0, 0));
		goal.tick();
		check("combat cannot fall through to default navigation", actor.nav.moveCalls == 0);
		check("combat target retained", actor.getTarget() == actor.enemy);
		testSpellMovementOverrides(actor, goal);
		level.blocked = true;
		goal.tick();
		check("blocked movement holds zero", actor.velocity.lengthSqr() == 0);
		check("zero movement still owns control", actor.isFlightControlled() && actor.nav.moveCalls == 0);
		check("blocked terrain has a receipt", status(goal, "route_status").equals("BLOCKED_TERRAIN"));
		level.blocked = false;
		level.loaded = false;
		goal.tick();
		check("unloaded destination holds zero", actor.velocity.lengthSqr() == 0 && status(goal, "route_status").equals("UNLOADED"));
		level.loaded = true;
		goal.tick();
		check("loaded terrain resumes without restarting route", actor.velocity.length() > 0 && status(goal, "route_status").equals("ACTIVE"));
		actor.enemy = null;
		check("owner cancels", goal.cancel("route-a"));
		check("cancel receipt retained", status(goal, "route_status").equals("CANCELLED"));
		check("cancelled noncombat Goal stops", !goal.canContinueToUse());
		goal.stop();
		check("stop releases movement and restores gravity", !actor.isFlightControlled() && !actor.noGravity && actor.velocity.lengthSqr() == 0);
		check("spell movement is restored when flight stops", actor.allowsSpellMovement());
		check("route can be acquired after cancellation", goal.activate("route-b", route));
		actor.beaten = true;
		goal.checkLifecycle();
		check("pending defeat has explicit terminal status", status(goal, "route_status").equals("DEFEATED"));
		actor.beaten = false;
		check("pending defeat does not reactivate on recovery", !goal.canUse());
		check("new route after defeat", goal.activate("route-c", route));
		actor.noAi = true;
		goal.checkLifecycle();
		actor.noAi = false;
		check("no-AI cancels rather than silently restarting", !goal.canUse() && status(goal, "route_status").equals("INTERRUPTED"));
		check("new route before removal", goal.activate("route-d", route));
		goal.removed();
		check("removal clears request", status(goal, "route_status").equals("REMOVED"));
		testAutomaticCombat(level);
		testAuthoredRoutePacing(level);
		testGroundedRouteTakeoff(level);
		testMasterSparkMovement(level);
		testMirrorSparkLifecycle(level);
		testFacing(level);
		testMovingPursuit(level);
		testPlayerChaseSpacing(level);
		testObstacleDetour(level);
		testAuthoredObstacleDetour(level);
		testBlockedAuthoredWaypoint(level);
		testRearOpeningBox(level);
		testChunkLeases(level);
		testActiveNoAi(level);
		testCompanionCombat(level);
		check("certification seed reproduces the shared flight trajectory", certificationFlight(level).equals(certificationFlight(level)));
		reject("unknown route fields", () -> FlightRouteRequest.parse("{\"dimension\":\"minecraft:overworld\",\"waypoints\":[{\"x\":20,\"y\":0,\"z\":0}],\"speed\":1}"));
		reject("missing waypoint coordinate", () -> FlightRouteRequest.parse("{\"dimension\":\"minecraft:overworld\",\"waypoints\":[{\"x\":20,\"z\":0}]}"));
		reject("string coordinates", () -> FlightRouteRequest.parse("{\"dimension\":\"minecraft:overworld\",\"waypoints\":[{\"x\":\"20\",\"y\":0,\"z\":0}]}"));
		check("JSON contract resolves current config defaults", FlightRouteRequest.parse("{\"dimension\":\"minecraft:overworld\",\"waypoints\":[{\"x\":20,\"y\":0,\"z\":0}]}").settings().maxAcceleration() > 0);
		System.out.println("FlightGoalTest: " + checks + " checks passed");
	}

	private static void testAuthoredRoutePacing(TestLevel level) throws Exception {
		var pacing = new FlightSettings(.4, .85, .05, 4, 1, 16, .1, FlightSettings.Facing.TARGET);
		TestActor actor = actor(level, Vec3.ZERO);
		actor.enemy = actor(level, new Vec3(-200, 0, 0));
		YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
		check("paced authored route accepted", goal.activate("paced-route", new FlightRouteRequest(Level.OVERWORLD.location(),
				List.of(new Vec3(20, 0, 0), new Vec3(60, 0, 0)), pacing)));
		goal.start();
		goal.tick();
		check("far player behind cannot stall the route at its entry", actor.velocity.x > 0);
		int reached = 0;
		for (int tick = 0; tick < 1000 && goal.hasRoute(); tick++) {
			advance(actor);
			if (tick == 35) {
				position(actor, actor.position().add(0, 8, -9));
				actor.velocity = actor.velocity.add(.4, .6, -.4);
			}
			position(actor, actor.position().add(actor.velocity));
			// Keep the player behind throughout the approach; signed combat pacing would retreat.
			position(actor.enemy, actor.position().add(-200, 0, 0));
			Vec3 before = actor.velocity;
			goal.tick();
			int next = JsonParser.parseString(goal.statusJson()).getAsJsonObject().get("reached_waypoints").getAsInt();
			check("route pacing retains ordered waypoint receipts", next >= reached);
			reached = next;
			check("route pacing does not amplify external knockback", actor.velocity.length() <= Math.max(pacing.maxSpeed(), before.length()) + 1e-8);
			check("route pacing recovers within the acceleration limit", actor.velocity.distanceTo(before) <= pacing.maxAcceleration() + 1e-8);
		}
		check("far player does not prevent authored route completion", status(goal, "route_status").equals("COMPLETED") && reached == 2);
		check("route pacing preserves combat target", actor.getTarget() == actor.enemy);
		goal.stop();
	}

	private static void testGroundedRouteTakeoff(TestLevel level) throws Exception {
		// Live route regression: a walking actor's gravity residual bent the entry below the floor.
		Vec3 start = new Vec3(2227.369120242576, 41, 1743.5438933149485);
		Vec3 entry = new Vec3(2883, 189, 1403);
		var settings = new FlightSettings(.35, 3.2, .2, 4, 1, 32, .12, FlightSettings.Facing.TARGET);
		try {
			level.wall = new AABB(2000, 0, 1500, 2500, start.y, 2000);
			for (Vec3 residual : List.of(new Vec3(-.04320115835238433, -.0784000015258789, -.05232512529780581),
					new Vec3(0, -.0784000015258789, 0))) {
				TestActor actor = actor(level, start);
				set(Entity.class, actor, "onGround", true);
				actor.velocity = residual;
				actor.enemy = actor(level, start.add(0, 0, 4));
				YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
				set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
				check("grounded entry accepted", goal.activate("grounded-entry", new FlightRouteRequest(Level.OVERWORLD.location(),
						List.of(entry, new Vec3(2881, 192, 2878)), settings)));
				check("entry construction does not erase physical momentum", actor.velocity.equals(residual));
				goal.start();
				for (int tick = 0; tick < 200; tick++) {
					advance(actor);
					Vec3 before = actor.velocity;
					goal.tick();
					check("grounded takeoff respects acceleration", actor.velocity.distanceTo(before) <= settings.maxAcceleration() + 1e-8);
					check("grounded takeoff respects the floor", level.noCollision(actor, actor.getBoundingBox().expandTowards(actor.velocity)));
					position(actor, actor.position().add(actor.velocity));
					set(Entity.class, actor, "onGround", actor.getY() <= start.y);
				}
				check("grounded route climbs instead of holding on the floor", actor.getY() > start.y + 1);
				check("grounded route approaches its actual entry", actor.position().distanceTo(entry) < start.distanceTo(entry) - 20);
				check("grounded takeoff retains native combat target", actor.getTarget() == actor.enemy);
				check("grounded takeoff does not use default chase navigation", actor.nav.moveCalls == 0);
				goal.cancel("grounded-entry");
				goal.stop();
			}
			level.wall = null;
			TestActor airborne = actor(level, start);
			airborne.velocity = new Vec3(-.04320115835238433, -.0784000015258789, -.05232512529780581);
			YoukaiFlightGoal airborneGoal = new YoukaiFlightGoal(airborne);
			set(GeneralYoukaiEntity.class, airborne, "flightGoal", airborneGoal);
			check("airborne route accepted", airborneGoal.activate("airborne-entry", new FlightRouteRequest(Level.OVERWORLD.location(),
					List.of(entry, new Vec3(2881, 192, 2878)), settings)));
			airborneGoal.start();
			airborneGoal.tick();
			check("airborne route preserves its real initial tangent", airborne.velocity.x < 0 && airborne.velocity.y < 0);
			airborneGoal.cancel("airborne-entry");
			airborneGoal.stop();
		} finally {
			level.wall = null;
		}
	}

	private static void testAutomaticCombat(TestLevel level) throws Exception {
		TestActor far = actor(level, Vec3.ZERO);
		far.enemy = actor(level, new Vec3(40, 0, 0));
		YoukaiFlightGoal goal = new YoukaiFlightGoal(far);
		set(GeneralYoukaiEntity.class, far, "flightGoal", goal);
		check("combat starts without script request", goal.canUse());
		goal.start();
		goal.tick();
		check("far target is approached", far.velocity.x > 0 && far.nav.moveCalls == 0);
		check("combat mode has no fabricated explicit receipt", status(goal, "mode").equals("COMBAT") && status(goal, "route_status").equals("NONE"));
		var explicit = new FlightRouteRequest(Level.OVERWORLD.location(), List.of(new Vec3(20, 0, 0)), SETTINGS);
		check("explicit route can acquire native combat movement", goal.activate("script", explicit));
		position(far, new Vec3(20, 0, 0));
		far.velocity = Vec3.ZERO;
		goal.tick();
		check("final real position produces completion receipt", status(goal, "route_status").equals("COMPLETED"));
		goal.tick();
		check("combat resumes without losing completion receipt", status(goal, "mode").equals("COMBAT") && status(goal, "route_status").equals("COMPLETED"));
		TestActor near = actor(level, Vec3.ZERO);
		near.enemy = actor(level, new Vec3(1, 0, 0));
		YoukaiFlightGoal escaping = new YoukaiFlightGoal(near);
		set(GeneralYoukaiEntity.class, near, "flightGoal", escaping);
		escaping.start();
		for (int i = 0; i < 12; i++) { advance(near); escaping.tick(); }
		check("near target is evaded", near.velocity.x < 0 && near.nav.moveCalls == 0);
		check("existing melee cooldown and attack are retained", near.meleeAttacks > 0);
	}

	private static void testMasterSparkMovement(TestLevel level) throws Exception {
		for (float health : new float[]{48, 20, 4}) {
			TestActor actor = actor(level, Vec3.ZERO);
			actor.health = health;
			actor.enemy = actor(level, new Vec3(32, 0, 0));
			YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
			set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
			goal.start();
			goal.tick();
			check("flight moves before Master Spark", actor.velocity.lengthSqr() > 0);
			var spark = new MarisaSpell.MasterSpark(new Vec3(1, 0, 0));
			Field direction = MarisaSpell.MasterSpark.class.getDeclaredField("target");
			direction.setAccessible(true);
			boolean finished = false;
			int ticks = 0;
			while (!finished && ticks < 160) {
				advance(actor);
				if (ticks == 21) position(actor.enemy, new Vec3(0, 0, 32));
				Vec3 before = (Vec3) direction.get(spark);
				// Include residual flight/knockback velocity: the spell must stop it every tick.
				actor.velocity = new Vec3(.8, .1, 0);
				finished = spark.tick(actor, null);
				goal.tick();
				check("Master Spark holds still through charge and emission", actor.velocity.equals(Vec3.ZERO)
						&& actor.isSpellMovementControlled() && status(goal, "movement_status").equals("YIELDING_SPELL"));
				check("Master Spark keeps its existing slow aim independently of flight look", before.distanceTo((Vec3) direction.get(spark)) <= .020000001);
				if (actor.mirrorShooter != null && !actor.mirrorShooter.isRemoved()) {
					actor.mirrorShooter.stepOrbit();
					check("mirror stays on its configured boss-centered orbit", Math.abs(actor.mirrorShooter.center().distanceTo(actor.center())
							- YHModConfig.COMMON.marisaMirrorOrbitRadius.get()) < 1.0e-6);
				}
				ticks++;
			}
			check("Master Spark keeps its phase duration", finished && ticks == (health <= 4.8f ? 151 : 101));
			check("Master Spark still emits its warning laser", actor.lasers == 1);
			int bulletsPerTick = health == 4 ? 20 : 30;
			check("main spark keeps its original forward output without same-origin reverse fire", actor.bullets == (ticks - 21) * bulletsPerTick);
			if (health == 4) check("ultimate spark emission trace is unchanged", Long.toUnsignedString(actor.emissionHash, 16).equals("bbef212eddce9182"));
			if (health == 20) {
				check("double spark creates exactly one real shooter", actor.shooterSpawns == 1);
				check("mirror emits a complete standard spark", actor.mirrorShooter.output.lasers == 1 && actor.mirrorBullets == 80 * 30);
				check("mirror bullets use root dispatch instead of the shooter world-entity path", actor.mirrorShooter.output.bullets == 0);
				check("mirror inherits the root caster damage", actor.mirrorShooter.getDamage(YHDanmaku.Bullet.STAR) == actor.getDamage(YHDanmaku.Bullet.STAR));
				check("normal end drains and removes the mirror", actor.mirrorShooter.isRemoved()
						&& actor.mirrorShooter.getDanmakuDeathMode() == DanmakuDeathMode.DRAIN);
			} else check("normal and ultimate phases never spawn a mirror", actor.shooterSpawns == 0);
			advance(actor);
			goal.tick();
			check("flight resumes the tick after Master Spark finishes", !actor.isSpellMovementControlled()
					&& status(goal, "movement_status").equals("ACTIVE") && actor.velocity.lengthSqr() > 0);
			// Cancellation uses the same expiring claim; it must not leave a persistent freeze.
			advance(actor);
			new MarisaSpell.MasterSpark(new Vec3(1, 0, 0)).tick(actor, null);
			goal.tick();
			check("new spark can claim movement again", actor.velocity.equals(Vec3.ZERO));
			advance(actor);
			goal.tick();
			check("interrupted spark releases flight without cleanup flags", !actor.isSpellMovementControlled() && actor.velocity.lengthSqr() > 0);
			goal.stop();
		}
	}

	private static void testMirrorSparkLifecycle(TestLevel level) throws Exception {
		TestActor actor = actor(level, Vec3.ZERO);
		actor.enemy = actor(level, new Vec3(32, 0, 0));
		var spark = new MarisaSpell.MasterSpark(new Vec3(1, 0, 0));
		for (int i = 0; i < 25; i++) { advance(actor); spark.tick(actor, null); }
		actor.health = 20;
		advance(actor);
		spark.tick(actor, null);
		TestMirrorShooter mirror = actor.mirrorShooter;
		check("crossing half health creates one mirror with a fresh warning", actor.shooterSpawns == 1
				&& mirror.output.lasers == 1 && mirror.output.bullets == 0 && mirror.invulnerable);
		var owner = new MoverInfo.OwnerInfo(actor.center(), actor.forward());
		for (int age : new int[]{0, 1, 10, 20}) {
			Vec3 bottom = ((MarisaSpell.MirrorOrbitMover) mirror.mover).pos(new MoverInfo(age, mirror.position(), Vec3.ZERO, mirror, owner));
			Vec3 warning = ((dev.xkmc.youkaishomecoming.content.spell.mover.TargetPosMover) mirror.warning.mover)
					.pos(new MoverInfo(age, mirror.center(), Vec3.ZERO, mirror, owner));
			check("late warning and shooter share orbit phase and emitter height", warning.distanceTo(bottom.add(0, mirror.getBbHeight() / 2, 0)) < 1.0e-8);
		}
		Field aim = MarisaSpell.MasterSpark.class.getDeclaredField("mirrorDirection");
		Field goal = MarisaSpell.MasterSpark.class.getDeclaredField("mirrorGoalDirection");
		aim.setAccessible(true); goal.setAccessible(true);
		for (int i = 0; i < 24; i++) {
			Vec3 before = (Vec3) aim.get(spark), desired = (Vec3) goal.get(spark);
			advance(actor);
			spark.tick(actor, null);
			double change = Math.acos(Math.max(-1, Math.min(1, ((Vec3) aim.get(spark)).dot(before))));
			check("random mirror aim never snaps beyond its angular speed", Math.abs(change) <= YHModConfig.COMMON.marisaMirrorAimSpeed.get() + 1.0e-10);
			if (Math.acos(Math.max(-1, Math.min(1, desired.dot(before)))) > YHModConfig.COMMON.marisaMirrorAimSpeed.get())
				check("unreached random heading is retained instead of rerolled each tick", goal.get(spark).equals(desired));
			mirror.stepOrbit();
		}
		goal.set(spark, aim.get(spark));
		advance(actor); spark.tick(actor, null);
		check("reaching a random heading selects the next destination smoothly", !aim.get(spark).equals(goal.get(spark)));
		position(actor, new Vec3(10, 5, -3));
		mirror.stepOrbit();
		check("mirror orbit follows a displaced boss", Math.abs(mirror.center().distanceTo(actor.center()) - YHModConfig.COMMON.marisaMirrorOrbitRadius.get()) < 1.0e-6);
		int output = actor.mirrorBullets;
		mirror.serverAiStep();
		check("shooter cannot keep emitting independently after parent stops", actor.mirrorBullets == output);
		var tag = dev.xkmc.l2serial.serialization.codec.TagCodec.toTag(new CompoundTag(), spark);
		var restored = new MarisaSpell.MasterSpark();
		dev.xkmc.l2serial.serialization.codec.TagCodec.fromTag((CompoundTag) tag, MarisaSpell.MasterSpark.class, restored, field -> true);
		advance(actor); restored.tick(actor, null);
		check("restored parent resolves its existing shooter without a duplicate", actor.shooterSpawns == 1 && actor.mirrorBullets > output);
		var card = new MarisaSpell();
		set(dev.xkmc.youkaishomecoming.content.spell.spellcard.ActualSpellCard.class, card, "tickers", new java.util.ArrayList<>(List.of(restored)));
		card.reset();
		check("card reset clears and removes its mirror", mirror.isRemoved() && mirror.getDanmakuDeathMode() == DanmakuDeathMode.CLEAR);
		// Crossing into ultimate stops the mirror immediately and keeps prior shots draining.
		var phase = new MarisaSpell.MasterSpark(new Vec3(1, 0, 0));
		advance(actor); phase.tick(actor, null);
		var phaseMirror = actor.mirrorShooter;
		actor.health = 4;
		advance(actor); phase.tick(actor, null);
		check("ultimate transition stops the double spark emitter", phaseMirror.isRemoved() && phaseMirror.getDanmakuDeathMode() == DanmakuDeathMode.DRAIN);
		actor.health = 20;
		int spawns = actor.shooterSpawns;
		advance(actor); phase.tick(actor, null);
		check("removed mirror cannot respawn inside the same cast", actor.shooterSpawns == spawns);
		var unavailable = actor(level, Vec3.ZERO);
		unavailable.health = 20; unavailable.enemy = actor.enemy;
		level.loaded = false;
		var blocked = new MarisaSpell.MasterSpark(new Vec3(1, 0, 0));
		advance(unavailable); blocked.tick(unavailable, null);
		check("unloaded orbit origin never adds a shooter to the world", unavailable.shooterSpawns == 0);
		level.loaded = true;
		advance(unavailable); blocked.tick(unavailable, null);
		check("unavailable spawn is not retried every tick", unavailable.shooterSpawns == 0);
	}

	private static void testActiveNoAi(TestLevel level) throws Exception {
		TestActor actor = actor(level, Vec3.ZERO);
		YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
		actor.attach(goal);
		goal.activate("running", new FlightRouteRequest(Level.OVERWORLD.location(), List.of(new Vec3(30, 0, 0)), SETTINGS));
		actor.wrappedFlight().start();
		goal.tick();
		check("wrapper starts actual flying movement", actor.wrappedFlight().isRunning() && actor.noGravity && actor.velocity.length() > 0);
		check("active flight owns friction as well as acceleration", actor.shouldDiscardFriction());
		actor.noAi = true;
		goal.checkLifecycle();
		check("active NoAI stops wrapper without selector tick", !actor.wrappedFlight().isRunning());
		check("active NoAI restores gravity and stops drift", !actor.noGravity && actor.velocity.lengthSqr() == 0);
		check("NoAI restores vanilla friction", !actor.shouldDiscardFriction());
		actor.noAi = false;
		check("active NoAI does not restart old route", !goal.canUse() && status(goal, "route_status").equals("INTERRUPTED"));
	}

	private static void testFacing(TestLevel level) throws Exception {
		TestActor actor = actor(level, Vec3.ZERO);
		actor.enemy = actor(level, new Vec3(200, 0, 0));
		YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
		goal.start();
		BodyRotationControl body = new BodyRotationControl(actor);
		for (int i = 0; i < 12; i++) {
			advance(actor); goal.tick(); actor.look.tick(); body.clientTick();
		}
		check("far lock rotates the body toward target outside attack range", Math.abs(actor.yBodyRot + 90) < .01);
		check("far lock rotates head and root with body after vanilla controllers", Math.abs(actor.yHeadRot - actor.yBodyRot) < .01
				&& Math.abs(actor.getYRot() - actor.yBodyRot) < .01);
		actor.xo = actor.getX(); actor.zo = actor.getZ() - 1;
		body.clientTick();
		check("sideways movement cannot turn body away from locked target", Math.abs(actor.yBodyRot + 90) < .01 && Math.abs(actor.yHeadRot + 90) < .01);
		actor.enemy = null;
		check("script target-facing route accepts missing combat target", goal.activate("facing",
				new FlightRouteRequest(Level.OVERWORLD.location(), List.of(new Vec3(0, 10, 80)), SETTINGS)));
		actor.velocity = Vec3.ZERO;
		for (int i = 0; i < 16; i++) {
			advance(actor); goal.tick(); actor.look.tick(); body.clientTick();
		}
		float travelYaw = (float) Math.toDegrees(Math.atan2(-actor.velocity.x, actor.velocity.z));
		check("target-facing script falls back to actual travel yaw", Math.abs(actor.yBodyRot - travelYaw) < .01 && Math.abs(actor.yHeadRot - travelYaw) < .01);
		check("travel fallback also looks along vertical movement", actor.getXRot() < 0);
		goal.cancel("facing"); goal.stop();
	}

	private static void testMovingPursuit(TestLevel level) throws Exception {
		TestActor actor = actor(level, Vec3.ZERO);
		actor.enemy = actor(level, new Vec3(60, 0, 0));
		YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
		goal.start();
		double initial = actor.distanceTo(actor.enemy), peak = 0;
		for (int i = 0; i < 260; i++) {
			// Server player delta may stay zero even while client-reported positions change.
			position(actor.enemy, actor.enemy.position().add(2.2, 0, 0));
			advance(actor); goal.tick();
			peak = Math.max(peak, actor.velocity.length());
			check("pursuit command stays within its dedicated cap", actor.velocity.length() <= YHModConfig.COMMON.flightCombatMaxSpeed.get() + 1e-8);
			travel(actor);
		}
		check("pursuit exceeds rocket-like target speed with real travel drag policy", peak > 2.2);
		check("observed-motion pursuit closes the gap", actor.distanceTo(actor.enemy) < initial - 15);
		check("ordinary combat never enables noPhysics", !actor.noPhysics);
		actor.claimSpellMovement();
		check("spell override restores original friction semantics", !actor.shouldDiscardFriction());
		advance(actor); goal.stop();
		check("goal release restores original friction semantics", !actor.shouldDiscardFriction());
	}

	private static void testPlayerChaseSpacing(TestLevel level) throws Exception {
		FlightSettings authoredDefaults = FlightSettings.defaults();
		for (boolean boost : new boolean[]{false, true}) {
			TestActor actor = actor(level, Vec3.ZERO);
			actor.enemy = actor(level, new Vec3(-48, 0, 0));
			YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
			set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
			goal.start();
			double minimum = 48, lateMinimum = 48, peak = 0;
			for (int i = 0; i < 600; i++) {
				Vec3 before = actor.position().subtract(actor.enemy.position());
				double speed = boost && i >= 100 && i < 180 ? 2.8 : 2.2;
				position(actor.enemy, actor.enemy.position().add(before.normalize().scale(speed)));
				Vec3 velocity = actor.velocity;
				advance(actor); goal.tick();
				check("automatic combat respects its acceleration budget", actor.velocity.subtract(velocity).length() <= YHModConfig.COMMON.flightCombatMaxAcceleration.get() + 1e-8);
				check("chased boss respects its speed cap", actor.velocity.length() <= YHModConfig.COMMON.flightCombatMaxSpeed.get() + 1e-8);
				travel(actor);
				Vec3 after = actor.position().subtract(actor.enemy.position());
				Vec3 change = after.subtract(before);
				double t = change.lengthSqr() < 1e-12 ? 0 : Math.max(0, Math.min(1, -before.dot(change) / change.lengthSqr()));
				double separation = before.add(change.scale(t)).length();
				minimum = Math.min(minimum, separation);
				if (i >= 100) lateMinimum = Math.min(lateMinimum, separation);
				peak = Math.max(peak, actor.velocity.length());
			}
			System.out.println("Player chases boss: boost=" + boost + ", sweptMinimum=" + minimum + ", lateMinimum=" + lateMinimum + ", peakSpeed=" + peak + ", final=" + actor.distanceTo(actor.enemy));
			check("chased boss remains at least 24 blocks away in open air", minimum >= 24);
			check("chased boss settles near its combat spacing instead of escaping forever", actor.distanceTo(actor.enemy) >= 24 && actor.distanceTo(actor.enemy) < 48);
			check("combat defaults never rewrite authored-route or certification settings", FlightSettings.defaults().equals(authoredDefaults));
			goal.stop();
		}
	}

	private static void testObstacleDetour(TestLevel level) throws Exception {
		TestActor actor = actor(level, new Vec3(.5, 0, .5));
		actor.enemy = actor(level, new Vec3(60, 0, .5));
		level.wall = new AABB(4, -20, -4, 5, 8, 5);
		actor.nav.detour = List.of(new Node(0, 0, 0), new Node(2, 0, 6), new Node(6, 0, 6), new Node(12, 0, 0));
		YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
		goal.start();
		boolean usedDetour = false;
		for (int i = 0; i < 500 && actor.getX() < 7; i++) {
			advance(actor); goal.tick();
			usedDetour |= status(goal, "movement_status").equals("AVOIDING_TERRAIN");
			check("detour output never crosses wall", !actor.getBoundingBox().expandTowards(actor.velocity).intersects(level.wall));
			travel(actor);
		}
		check("ordinary combat requests a native flying detour", actor.nav.pathCalls > 0 && usedDetour);
		check("detour actually passes the wall instead of waiting at its corner", actor.getX() >= 7);
		check("obstacle avoidance never turns on noPhysics", !actor.noPhysics);
		check("combat detours do not invent explicit route receipts", status(goal, "route_status").equals("NONE"));
		goal.stop();
		level.wall = null;
		level.blocked = true;
		TestActor trapped = actor(level, Vec3.ZERO);
		trapped.enemy = actor(level, new Vec3(60, 0, 0));
		YoukaiFlightGoal failed = new YoukaiFlightGoal(trapped);
		set(GeneralYoukaiEntity.class, trapped, "flightGoal", failed);
		failed.start();
		for (int i = 0; i < 30; i++) { advance(trapped); failed.tick(); }
		check("failed obstacle searches obey retry budget", trapped.nav.pathCalls <= 3);
		check("fully blocked actor holds safely", trapped.velocity.lengthSqr() == 0);
		failed.stop(); level.blocked = false;
	}

	private static void travel(TestActor actor) throws Exception {
		Vec3 previous = actor.position();
		position(actor, previous.add(actor.velocity));
		actor.xo = previous.x; actor.zo = previous.z;
		// Same post-movement coefficients as real LivingEntity.travel in ordinary air.
		if (!actor.shouldDiscardFriction()) actor.velocity = actor.velocity.multiply(.91, .98, .91);
	}

	/** Script waypoints remain mandatory while the native search supplies temporary steering. */
	private static void testAuthoredObstacleDetour(TestLevel level) throws Exception {
		try {
			for (int scenario = 0; scenario < 4; scenario++) {
				boolean combat = scenario == 1;
				level.solids = new HashSet<>();
				if (scenario != 3) for (BlockPos block : BlockPos.betweenClosed(6, -4, -5, 8, 10, 5)) level.solids.add(block.immutable());
				TestActor actor = actor(level, new Vec3(scenario == 2 ? -40.5 : .5, 2, .5));
				if (scenario == 2) actor.velocity = new Vec3(3.2, 0, 0);
				actor.followRange = 128;
				if (combat) actor.enemy = actor(level, new Vec3(-32, 2, .5));
				NativeNavigation navigation = nativeNavigation(actor, level);
				YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
				set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
				var settings = new FlightSettings(.8, 3.2, .2, 4, 1, 32, .12, FlightSettings.Facing.TARGET);
				check("scripted obstacle route accepted", goal.activate("obstacle-route", new FlightRouteRequest(Level.OVERWORLD.location(),
						List.of(new Vec3(24, 2, .5), new Vec3(40, 2, 12)), settings)));
				goal.start();
				boolean avoiding = false, curved = false, yielded = false;
				int reached = 0, safetyStops = 0, curveTicks = 0;
				for (int tick = 0; tick < 1200 && goal.hasRoute(); tick++) {
					advance(actor);
					if (scenario == 3 && tick == 6) for (BlockPos block : BlockPos.betweenClosed(12, -4, -5, 14, 10, 5)) level.solids.add(block.immutable());
					if (combat && avoiding && !yielded) {
						actor.claimSpellMovement(); actor.velocity = Vec3.ZERO;
						goal.tick();
						check("spell movement preempts an active script detour", status(goal, "movement_status").equals("YIELDING_SPELL"));
						yielded = true;
						continue;
					}
					Vec3 before = actor.velocity;
					goal.tick();
					var receipt = JsonParser.parseString(goal.statusJson()).getAsJsonObject();
					avoiding |= receipt.get("avoidance_active").getAsBoolean();
					curved |= receipt.has("avoidance_curve") && receipt.get("avoidance_curve").getAsBoolean();
					if (receipt.get("avoidance_curve").getAsBoolean()) curveTicks++;
					if (status(goal, "movement_status").equals("BLOCKED_TERRAIN")) safetyStops++;
					int cursor = receipt.get("reached_waypoints").getAsInt();
					check("temporary detours never skip or rewind authored waypoints", cursor >= reached && cursor <= reached + 1);
					reached = cursor;
					check("script detour never clips a solid with the actor body", level.noCollision(actor, actor.getBoundingBox().expandTowards(actor.velocity)));
					check("script detour respects the speed cap", actor.velocity.length() <= settings.maxSpeed() + 1e-8);
					check("open detour steering respects acceleration", actor.velocity.distanceTo(before) <= settings.maxAcceleration() + 1e-8
							|| !status(goal, "movement_status").equals("ACTIVE") && !status(goal, "movement_status").equals("AVOIDING_TERRAIN"));
					travel(actor);
				}
				check("script route actually invokes native obstacle search", navigation.pathCalls > 0 && avoiding);
				check("open detour uses a collision-checked smooth curve", curved);
				check("script returns to the route and reaches every waypoint", status(goal, "route_status").equals("COMPLETED") && reached == 2);
				check("script detour keeps its combat target", !combat || actor.getTarget() == actor.enemy && yielded);
				check("script detour never enables noPhysics", !actor.noPhysics);
				check("roomy detours brake and turn without emergency stops", safetyStops == 0);
				System.out.println("Authored detour: scenario=" + scenario + ", searches=" + navigation.pathCalls + ", curveTicks=" + curveTicks + ", safetyStops=" + safetyStops);
				check("finished route releases temporary avoidance", !JsonParser.parseString(goal.statusJson()).getAsJsonObject().get("avoidance_active").getAsBoolean());
				goal.stop();
			}
		} finally { level.solids = null; }
	}

	private static void testBlockedAuthoredWaypoint(TestLevel level) throws Exception {
		try {
			level.solids = new HashSet<>();
			for (BlockPos block : BlockPos.betweenClosed(10, 0, -2, 14, 6, 2)) level.solids.add(block.immutable());
			TestActor actor = actor(level, new Vec3(.5, 2, .5));
			actor.followRange = 128;
			NativeNavigation navigation = nativeNavigation(actor, level);
			YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
			set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
			goal.activate("blocked-waypoint", new FlightRouteRequest(Level.OVERWORLD.location(),
					List.of(new Vec3(12, 2, .5), new Vec3(28, 2, .5)), SETTINGS));
			goal.start();
			for (int tick = 0; tick < 180; tick++) {
				advance(actor); goal.tick();
				check("unreachable mandatory waypoint is never replaced by a nearby search target", status(goal, "reached_waypoints").equals("0") && goal.hasRoute());
				check("blocked waypoint keeps body collision protection", level.noCollision(actor, actor.getBoundingBox().expandTowards(actor.velocity)));
				travel(actor);
			}
			check("unreachable script search is throttled", navigation.pathCalls > 0 && navigation.pathCalls <= 18);
			level.solids.clear();
			for (int tick = 0; tick < 500 && goal.hasRoute(); tick++) { advance(actor); goal.tick(); travel(actor); }
			check("removing an obstacle resumes the same owned route", status(goal, "owner").equals("blocked-waypoint")
					&& status(goal, "route_status").equals("COMPLETED") && status(goal, "reached_waypoints").equals("2"));
			goal.stop();
		} finally { level.solids = null; }
	}

	private static NativeNavigation nativeNavigation(TestActor actor, TestLevel level) throws Exception {
		NativeNavigation navigation = allocate(NativeNavigation.class);
		navigation.actor = actor;
		navigation.region = allocate(NativeRegion.class);
		navigation.region.terrain = level;
		actor.nav = navigation;
		set(YoukaiEntity.class, actor, "fltNav", navigation);
		return navigation;
	}

	/** Runs the Minecraft FlyNodeEvaluator + PathFinder, never a pre-authored detour. */
	private static void testRearOpeningBox(TestLevel level) throws Exception {
		int originalBudget = YHModConfig.COMMON.flightCombatSearchNodes.get();
		try {
			runRearOpeningBox(level, originalBudget, 0, false);
			runRearOpeningBox(level, 32, .1, false);
			runRearOpeningBox(level, originalBudget, 0, true);
			runRearOpeningBox(level, 32, .1, true);
		} finally {
			YHModConfig.COMMON.flightCombatSearchNodes.set(originalBudget);
			level.solids = null;
		}
	}

	private static void runRearOpeningBox(TestLevel level, int initialBudget, double playerSpeed, boolean authored) throws Exception {
		YHModConfig.COMMON.flightCombatSearchNodes.set(initialBudget);
		level.solids = new HashSet<>();
		for (BlockPos pos : BlockPos.betweenClosed(-6, 0, -5, 6, 6, 5)) {
			boolean shell = pos.getX() == -6 || pos.getX() == 6 || Math.abs(pos.getZ()) == 5 || pos.getY() == 0 || pos.getY() == 6;
			boolean rearDoor = pos.getX() == -6 && Math.abs(pos.getZ()) <= 1 && pos.getY() >= 1 && pos.getY() <= 4;
			if (shell && !rearDoor) level.solids.add(pos.immutable());
		}
		for (BlockPos pos : BlockPos.betweenClosed(-24, -1, -24, 80, -1, 24)) level.solids.add(pos.immutable());
		TestActor actor = actor(level, new Vec3(2.5, 2, .5));
		actor.followRange = 128; // The production Boss FOLLOW_RANGE, including its native path-length bound.
		actor.enemy = actor(level, new Vec3(44, 2, .5));
		NativeNavigation navigation = allocate(NativeNavigation.class);
		navigation.actor = actor;
		navigation.region = allocate(NativeRegion.class);
		navigation.region.terrain = level;
		actor.nav = navigation;
		set(YoukaiEntity.class, actor, "fltNav", navigation);
		YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
		if (authored) goal.activate("box-route", new FlightRouteRequest(Level.OVERWORLD.location(),
				List.of(new Vec3(14, 2, .5), new Vec3(28, 2, .5)), SETTINGS));
		goal.start();
		boolean exitedRear = false, wentAway = false;
		int ticks = 0;
		for (; ticks < 2400 && actor.getX() < 9; ticks++) {
			position(actor.enemy, actor.enemy.position().add(playerSpeed, 0, 0));
			advance(actor); goal.tick();
			check("native box detour respects the complete actor body", level.noCollision(actor, actor.getBoundingBox().expandTowards(actor.velocity)));
			if (authored) check("rear-door detour cannot complete a front-side script waypoint", status(goal, "reached_waypoints").equals("0"));
			travel(actor);
			wentAway |= actor.getX() < -1;
			exitedRear |= actor.getX() < -6.4 && Math.abs(actor.getZ()) < 1.8;
		}
		System.out.println("Rear-opening box: authored=" + authored + ", initialBudget=" + initialBudget + ", playerSpeed=" + playerSpeed + ", ticks=" + ticks + ", searches=" + navigation.pathCalls + ", reachedPaths=" + navigation.reachedPaths + ", maxBudget=" + navigation.maxBudget + ", end=" + actor.position());
		check("native box search actually ran", navigation.pathCalls > 0);
		check("boss first retreats away from the front-side player", wentAway);
		check("boss escapes only through the rear opening", exitedRear);
		check("boss returns around the box toward the player", actor.getX() >= 9);
		check("rear-opening escape never enables noPhysics", !actor.noPhysics);
		check("native searches obey configured maximum", navigation.maxBudget <= YHModConfig.COMMON.flightCombatSearchMaxNodes.get());
		if (initialBudget == 32) check("partial paths grow the bounded search budget", navigation.maxBudget > initialBudget);
		if (authored) {
			check("script cancellation releases an active detour", goal.cancel("box-route"));
			check("cancelled script detour retains its terminal receipt", status(goal, "route_status").equals("CANCELLED")
					&& !JsonParser.parseString(goal.statusJson()).getAsJsonObject().get("avoidance_active").getAsBoolean());
		}
		goal.stop();
		level.solids = null;
	}

	private static void testChunkLeases(TestLevel level) throws Exception {
		int originalGrace = YHModConfig.COMMON.actorChunkCombatGraceTicks.get();
		YHModConfig.COMMON.actorChunkCombatGraceTicks.set(3);
		try {
			TestActor actor = actor(level, new Vec3(.5, 2, .5));
			actor.enemy = actor(level, new Vec3(40, 2, .5));
			TestTickets tickets = new TestTickets();
			actor.chunks = new ActorChunkLease(actor, tickets);
			YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
			set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
			var route = new FlightRouteRequest(Level.OVERWORLD.location(), List.of(new Vec3(-80, 2, .5)), SETTINGS);
			check("explicit route requests the shared chunk lease", goal.activate("scene", route));
			tickLeases(actor, tickets, 16);
			var status = actor.chunks.status("scene");
			check("combat and script demands share one ready ticket set", status.get("state").getAsString().equals("READY") && status.get("combat").getAsBoolean() && status.get("route_held_chunks").getAsInt() > 0);
			advance(actor); actor.claimSpellMovement(); actor.chunks.tick();
			check("spell movement overrides never revoke combat retention", actor.chunks.status("scene").get("combat").getAsBoolean() && !tickets.held.isEmpty());
			int heldTogether = tickets.held.size();
			check("script cancellation remains owner-specific", goal.cancel("scene"));
			tickLeases(actor, tickets, 1);
			check("cancel script keeps combat tickets", !tickets.held.isEmpty() && tickets.held.size() <= heldTogether && actor.chunks.status("scene").get("route_requested_chunks").getAsInt() == 0);
			check("script can reacquire while combat still owns its demand", goal.activate("scene", route));
			actor.enemy = null;
			tickLeases(actor, tickets, 2);
			check("combat grace retains demand temporarily", actor.chunks.status("scene").get("combat").getAsBoolean());
			tickLeases(actor, tickets, 2);
			check("combat expiry cannot drop the active script lease", !actor.chunks.status("scene").get("combat").getAsBoolean() && !tickets.held.isEmpty());
			goal.cancel("scene"); tickLeases(actor, tickets, 1);
			check("last owner cancellation releases all physical tickets", tickets.held.isEmpty());
			goal.activate("scene", route); tickLeases(actor, tickets, 3);
			actor.noAi = true; goal.checkLifecycle(); actor.chunks.tick();
			check("NoAI releases pending route and held chunks", tickets.held.isEmpty() && !goal.hasRoute());
			actor.noAi = false;
			tickLeases(actor, tickets, 1);
			check("NoAI recovery never resurrects old chunk ownership", tickets.held.isEmpty());

			actor.chunks.requestRoute("handoff", new Vec3(40, 2, .5));
			tickLeases(actor, tickets, 16);
			Set<TestTickets.Ticket> previous = Set.copyOf(tickets.held);
			int handoffStart = tickets.events.size();
			position(actor, new Vec3(160.5, 2, .5));
			actor.chunks.requestRoute("handoff", new Vec3(200, 2, .5));
			tickets.ready = false;
			tickLeases(actor, tickets, 1);
			check("unready handoff preserves old coverage", tickets.held.containsAll(previous));
			tickets.ready = true;
			tickLeases(actor, tickets, 16);
			List<String> handoffEvents = tickets.events.subList(handoffStart, tickets.events.size());
			check("handoff acquires new core before releasing the old core", handoffEvents.indexOf("add:10,0") >= 0 && handoffEvents.indexOf("add:10,0") < handoffEvents.indexOf("remove:0,0"));
			check("handoff eventually releases all obsolete tickets", tickets.held.stream().noneMatch(previous::contains));

			TestLevel other = allocate(TestLevel.class);
			set(Level.class, other, "dimension", Level.NETHER);
			other.border = new WorldBorder(); other.loaded = true;
			actor.testLevel = other;
			actor.chunks.tick();
			check("dimension change releases tickets from their original world", tickets.held.isEmpty() && tickets.removedWorlds.get(tickets.removedWorlds.size() - 1) == level);
			actor.testLevel = level;
			actor.chunks.close();

			TestActor failed = actor(level, new Vec3(.5, 2, .5));
			TestTickets rejecting = new TestTickets(); rejecting.reject = true;
			failed.chunks = new ActorChunkLease(failed, rejecting);
			failed.chunks.requestRoute("failure", new Vec3(30, 2, .5));
			tickLeases(failed, rejecting, 1);
			check("unconfirmed ticket additions never become phantom held chunks", rejecting.held.isEmpty() && failed.chunks.status("failure").get("held_chunks").getAsInt() == 0 && failed.chunks.status("failure").get("state").getAsString().equals("ACQUIRE_UNCONFIRMED"));
			rejecting.reject = false;
			tickLeases(failed, rejecting, 16);
			check("transient ticket acquisition failure can recover", failed.chunks.status("failure").get("state").getAsString().equals("READY"));
			failed.chunks.close();
			check("entity removal cleanup releases every held ticket", rejecting.held.isEmpty());
			int originalCap = YHModConfig.COMMON.actorChunkMaxHeld.get();
			int originalRadius = YHModConfig.COMMON.actorChunkRadius.get();
			int originalReserve = YHModConfig.COMMON.actorChunkHandoffReserve.get();
			try {
				YHModConfig.COMMON.actorChunkMaxHeld.set(4);
				YHModConfig.COMMON.actorChunkRadius.set(2);
				YHModConfig.COMMON.actorChunkHandoffReserve.set(4);
				failed.chunks.requestRoute("bounded", new Vec3(40, 2, .5));
				tickLeases(failed, rejecting, 8);
				check("oversized demand has an explicit budget-limited owner receipt", failed.chunks.status("bounded").get("route_state").getAsString().equals("BUDGET_LIMITED") && rejecting.held.size() == 4);
				rejecting.ready = false;
				for (int step = 1; step <= 4; step++) {
					position(failed, new Vec3(160 * step + .5, 2, .5));
					failed.chunks.requestRoute("bounded", failed.position().add(40, 0, 0));
					tickLeases(failed, rejecting, 1);
				}
				rejecting.ready = true;
				tickLeases(failed, rejecting, 8);
				check("repeated displacement cannot deadlock a full handoff reserve", rejecting.held.size() == 4 && rejecting.held.stream().allMatch(ticket -> ticket.chunk().x >= 39));
				failed.chunks.close();
			} finally {
				YHModConfig.COMMON.actorChunkMaxHeld.set(originalCap);
				YHModConfig.COMMON.actorChunkRadius.set(originalRadius);
				YHModConfig.COMMON.actorChunkHandoffReserve.set(originalReserve);
			}
		} finally {
			YHModConfig.COMMON.actorChunkCombatGraceTicks.set(originalGrace);
		}
	}

	private static void tickLeases(TestActor actor, TestTickets tickets, int count) {
		for (int i = 0; i < count; i++) {
			int calls = tickets.addCalls;
			advance(actor); actor.chunks.tick();
			check("chunk acquisitions per actor tick stay bounded", tickets.addCalls - calls <= YHModConfig.COMMON.actorChunkNewPerTick.get());
			check("steady plus handoff chunk budget is never exceeded", tickets.held.size() <= YHModConfig.COMMON.actorChunkMaxHeld.get() + YHModConfig.COMMON.actorChunkHandoffReserve.get());
			int once = tickets.addCalls;
			actor.chunks.tick();
			check("multiple calls in one world tick cannot spend the budget twice", tickets.addCalls == once);
		}
	}

	private static void testSpellMovementOverrides(TestActor actor, YoukaiFlightGoal goal) throws Exception {
		check("running flight permits higher-priority spell movement", actor.allowsSpellMovement());
		Vec3 original = actor.position();
		actor.spellRuntime = allocate(SpellRuntime.class);
		var context = new SpellContext(actor, null, actor.spellRuntime, null);
		new CasterMovesAction(SpellMovementDirective.Mode.NONE).execute(context);
		actor.applySpellMovement();
		goal.tick();
		check("none movement node suspends flight and stops drift", actor.velocity.lengthSqr() == 0
				&& status(goal, "movement_status").equals("YIELDING_SPELL"));
		actor.tickCount++;
		goal.tick();
		check("spell claim survives caster tick ordering within one world tick", actor.isSpellMovementControlled()
				&& status(goal, "movement_status").equals("YIELDING_SPELL"));
		advance(actor);
		new CasterMovesAction(SpellMovementDirective.Mode.ABSOLUTE, NumberProvider.constant(1),
				NumberProvider.constant(0), NumberProvider.constant(0)).execute(context);
		actor.applySpellMovement();
		goal.tick();
		check("absolute node moves caster without flight overwriting it", actor.position().equals(original.add(1, 0, 0))
				&& actor.velocity.lengthSqr() == 0 && actor.isFlightControlled());
		var proxy = allocate(EntitySpellProxyEntity.class);
		set(EntitySpellProxyEntity.class, proxy, "hostEntity", actor);
		set(EntitySpellProxyEntity.class, proxy, "targetPos", actor.enemy.position());
		check("proxy retains spell movement permission", proxy.allowsSpellMovement());
		var trail = new TrailCardHolder(new TrailCardHolder(proxy, Vec3.ZERO, new Vec3(1, 0, 0)), Vec3.ZERO, new Vec3(0, 0, 1));
		check("nested projectile callbacks retain caster permission", trail.allowsSpellMovement());
		for (var holder : List.of(actor, proxy, trail)) {
			advance(actor);
			var teleportContext = new SpellContext(holder, null, null, null);
			var destination = new OriginConfig(OriginConfig.OriginMode.WORLD, NumberProvider.constant(30),
					NumberProvider.constant(0), NumberProvider.constant(0), NumberProvider.constant(0));
			new TeleportAction(destination, false).execute(teleportContext);
			goal.tick();
			check("teleport wins through actual caster and callbacks", actor.position().equals(new Vec3(30, 0, 0))
					&& actor.isSpellMovementControlled() && actor.velocity.lengthSqr() == 0);
			check("spell teleport cannot complete crossed flight waypoints", status(goal, "reached_waypoints").equals("0"));
			advance(actor);
			new TeleportRandomAction(2, .8, 0, 1, false, false).execute(teleportContext);
			goal.tick();
			check("random teleport also takes priority", actor.isSpellMovementControlled() && actor.velocity.lengthSqr() == 0);
		}
		advance(actor);
		position(actor, original);
		new CasterMovesAction(SpellMovementDirective.Mode.RANDOM).execute(context);
		actor.applySpellMovement();
		goal.tick();
		check("random node returns movement to existing route", !actor.isSpellMovementControlled()
				&& status(goal, "route_status").equals("ACTIVE") && actor.velocity.length() > 0);
		actor.spellRuntime = null;
	}

	private static void testCompanionCombat(TestLevel level) throws Exception {
		TestActor actor = actor(level, Vec3.ZERO);
		actor.enemy = actor(level, new Vec3(1, 0, 0));
		TestPlayer player = allocate(TestPlayer.class);
		player.testLevel = level;
		player.setUUID(UUID.randomUUID());
		set(Entity.class, player, "position", new Vec3(0, 0, 3));
		set(Entity.class, player, "dimensions", EntityDimensions.fixed(.6f, 1.8f));
		level.player = player;
		var settings = new CompanionFlightSettings(CompanionFlightMath.TargetMode.ABSOLUTE, 20, 0, 0,
				Level.OVERWORLD.location().toString(), .4, 1, CompanionFlightMath.MovementMode.STEER, CompanionFlightMath.FacingMode.KEEP);
		var binding = new CompoundTag();
		binding.putString(CompanionFlightSettings.OWNER_KEY, "companion-test");
		binding.putUUID(CompanionFlightSettings.PLAYER_UUID_KEY, player.getUUID());
		binding.putString(CompanionFlightSettings.SETTINGS_KEY, settings.json());
		actor.data.put(CompanionFlightSettings.NBT_KEY, binding);
		YoukaiFlightGoal flight = new YoukaiFlightGoal(actor);
		var companion = new YoukaiFlyCompanionGoal<>(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", flight);
		set(GeneralYoukaiEntity.class, actor, "companionGoal", companion);
		actor.attach(companion, flight);
		check("companion binding remains eligible with an enemy", companion.canUse());
		check("automatic combat flight yields to companion binding", !flight.canUse());
		actor.selectorTick();
		check("selector runs companion exclusively", companion.ownsMovement() && !flight.ownsMovement());
		for (int i = 0; i < 22; i++) { advance(actor); companion.tick(); }
		check("companion combat retains melee and movement", actor.meleeAttacks > 0 && actor.velocity.x > 0 && actor.nav.moveCalls == 0);
		actor.enemy = null;
		check("temporary lack of enemy cannot stop companion flight", companion.canContinueToUse() && !flight.canUse());
		actor.claimSpellMovement();
		actor.velocity = new Vec3(.1, 0, 0);
		companion.tick();
		check("companion yields to spell without switching Goals", actor.velocity.equals(new Vec3(.1, 0, 0))
				&& companion.ownsMovement() && actor.data.getString("yh_companion_flight_status").equals("YIELDING_SPELL"));
		advance(actor);
		check("explicit route accepted during companion flight", flight.activate("route", new FlightRouteRequest(
				Level.OVERWORLD.location(), List.of(new Vec3(30, 0, 0)), SETTINGS)));
		check("explicit route alone preempts companion movement", !companion.canContinueToUse() && flight.canUse());
		actor.selectorTick();
		check("selector hands movement to route exclusively", flight.ownsMovement() && !companion.ownsMovement());
		flight.cancel("route");
		actor.selectorTick();
		check("route release restores companion without enemy dependence", companion.ownsMovement() && !flight.ownsMovement());
		actor.noAi = true;
		companion.checkLifecycle();
		check("NoAI stops actual companion selector wrapper", !companion.ownsMovement() && !actor.anyGoalRunning());
		actor.noAi = false;
		actor.data.remove(CompanionFlightSettings.NBT_KEY);
		actor.enemy = actor(level, new Vec3(40, 0, 0));
		actor.selectorTick();
		check("removing companion binding resumes automatic combat flight", flight.ownsMovement() && !companion.ownsMovement());
		actor.beaten = true;
		flight.checkLifecycle();
		check("defeat releases active combat selector wrapper", !actor.anyGoalRunning());
		level.player = null;
	}

	private static List<Vec3> certificationFlight(TestLevel level) throws Exception {
		TestCertification actor = allocate(TestCertification.class);
		actor.body = actor(level, Vec3.ZERO);
		actor.body.enemy = actor(level, new Vec3(1, 0, 0));
		actor.setUUID(UUID.randomUUID());
		position(actor, Vec3.ZERO);
		set(Entity.class, actor, "dimensions", EntityDimensions.fixed(.6f, 1.8f));
		set(Entity.class, actor, "passengers", com.google.common.collect.ImmutableList.of());
		set(Mob.class, actor, "goalSelector", new GoalSelector(() -> InactiveProfiler.INSTANCE));
		set(YoukaiEntity.class, actor, "targets", new EmptyTargets(actor));
		var player = allocate(TestPlayer.class);
		player.testLevel = level;
		player.setUUID(UUID.randomUUID());
		position(player, new Vec3(4, 0, 0));
		set(Entity.class, player, "dimensions", EntityDimensions.fixed(.6f, 1.8f));
		var arena = new CertificationArena(Vec3.ZERO, 24);
		var controller = allocate(CertificationController.class);
		set(CertificationController.class, controller, "state", CertificationState.PREPARE);
		set(CertificationController.class, controller, "arena", arena);
		set(CertificationController.class, controller, "author", player);
		set(SpellCertificationEntity.class, actor, "controller", controller);
		var goal = new CertificationFlightGoal(actor);
		set(SpellCertificationEntity.class, actor, "flightGoal", goal);
		goal.initialize(arena, 7731);
		actor.attach(goal);
		check("certification prepare does not start random flight", !goal.canUse());
		set(CertificationController.class, controller, "state", CertificationState.ACTIVE);
		check("certification active enters the shared flight Goal", goal.canUse());
		actor.startFlight();
		actor.spellRuntime = allocate(SpellRuntime.class);
		actor.spellRuntime.setMovementDirective(new SpellMovementDirective(SpellMovementDirective.Mode.NONE, Vec3.ZERO));
		actor.applySpellMovement();
		goal.tick();
		check("certification none node suspends flight", actor.isSpellMovementControlled() && actor.getDeltaMovement().lengthSqr() == 0
				&& status(goal, "movement_status").equals("YIELDING_SPELL"));
		advance(actor);
		actor.spellRuntime.setMovementDirective(SpellMovementDirective.random());
		goal.tick();
		Field followerField = YoukaiFlightGoal.class.getDeclaredField("follower");
		followerField.setAccessible(true);
		check("certification plans three future flight waypoints", ((FlightFollower) followerField.get(goal)).size() == 3);
		level.blocked = true;
		advance(actor);
		goal.tick();
		check("certification keeps its existing pass-through-terrain policy", status(goal, "movement_status").equals("ACTIVE")
				&& actor.getDeltaMovement().lengthSqr() > 0);
		level.blocked = false;
		var trajectory = new java.util.ArrayList<Vec3>();
		for (int tick = 0; tick < 160; tick++) {
			advance(actor);
			goal.tick();
			check("certification flight respects speed cap", actor.getDeltaMovement().length() <= YHModConfig.COMMON.certificationEnemyMaxSpeed.get() + 1e-8);
			position(actor, actor.position().add(actor.getDeltaMovement()));
			check("certification shared flight remains inside its fixed arena", arena.contains(actor.position()));
			trajectory.add(actor.position());
		}
		check("certification movement does not consume spell RNG", actor.body.random.nextLong() == RandomSource.create(1234).nextLong());
		check("certification never gains an ordinary melee attack", actor.body.meleeAttacks == 0);
		check("certification makes actual progress", actor.position().lengthSqr() > 1);
		actor.noAi = true;
		goal.checkLifecycle();
		check("certification NoAI stops its actual Goal wrapper", !goal.ownsMovement() && !actor.flightRunning());
		return trajectory;
	}

	private static String status(YoukaiFlightGoal goal, String key) {
		return JsonParser.parseString(goal.statusJson()).getAsJsonObject().get(key).getAsString();
	}

	private static TestActor actor(TestLevel level, Vec3 position) throws Exception {
		TestActor actor = allocate(TestActor.class);
		actor.testLevel = level;
		actor.velocity = Vec3.ZERO;
		actor.random = RandomSource.create(1234);
		actor.data = new CompoundTag();
		actor.followRange = 48;
		actor.health = 48;
		actor.emissionHash = 0xcbf29ce484222325L;
		set(Entity.class, actor, "passengers", com.google.common.collect.ImmutableList.of());
		actor.setUUID(UUID.randomUUID());
		position(actor, position);
		set(Entity.class, actor, "dimensions", EntityDimensions.fixed(.6f, 1.8f));
		actor.nav = allocate(TestNavigation.class);
		set(YoukaiEntity.class, actor, "fltNav", actor.nav);
		actor.control = new MoveControl(actor);
		actor.sensing = new TestSensing(actor);
		actor.look = new LookControl(actor);
		set(Mob.class, actor, "goalSelector", new GoalSelector(() -> InactiveProfiler.INSTANCE));
		set(YoukaiEntity.class, actor, "targets", new EmptyTargets(actor));
		return actor;
	}

	private static void position(Entity actor, Vec3 point) throws Exception {
		set(Entity.class, actor, "position", point);
		set(Entity.class, actor, "blockPosition", BlockPos.containing(point));
		actor.setBoundingBox(new AABB(point.x - .3, point.y, point.z - .3, point.x + .3, point.y + 1.8, point.z + .3));
	}

	private static void advance(YoukaiEntity actor) {
		actor.tickCount++;
		((TestLevel) actor.level()).gameTime++;
	}

	private static final class TestLevel extends ServerLevel {
		boolean blocked;
		AABB wall;
		Set<BlockPos> solids;
		boolean loaded = true;
		WorldBorder border;
		TestPlayer player;
		TestMirrorShooter mirror;
		long gameTime;
		private TestLevel() { super(null, null, null, null, null, null, null, false, 0, null, false, null); }
		@Override public boolean hasChunk(int x, int z) { return loaded; }
		@Override public long getGameTime() { return gameTime; }
		@Override public boolean hasChunkAt(BlockPos pos) { return loaded; }
		@Override public Player getPlayerByUUID(UUID id) { return player != null && player.getUUID().equals(id) ? player : null; }
		@Override public Entity getEntity(UUID id) { return mirror != null && mirror.getUUID().equals(id) ? mirror : null; }
		@Override public void broadcastEntityEvent(Entity entity, byte event) {}
		@Override public void gameEvent(GameEvent event, Vec3 position, GameEvent.Context context) {}
		@Override public boolean isPositionEntityTicking(BlockPos pos) { return loaded; }
		@Override public boolean noCollision(Entity entity, AABB box) {
			if (blocked || wall != null && box.intersects(wall)) return false;
			if (solids != null) for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ)))
				if (solids.contains(pos) && box.intersects(new AABB(pos))) return false;
			return true;
		}
		@Override public BlockState getBlockState(BlockPos pos) { return solids != null && solids.contains(pos) ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(); }
		@Override public int getMinBuildHeight() { return -64; }
		@Override public int getHeight() { return 384; }
		@Override public WorldBorder getWorldBorder() { return border; }
	}

	private static class TestNavigation extends GroundPathNavigation {
		int moveCalls;
		int pathCalls;
		List<Node> detour;
		private TestNavigation() { super(null, null); }
		@Override public void stop() {}
		@Override public boolean isDone() { return true; }
		@Override public boolean moveTo(double x, double y, double z, double speed) { moveCalls++; return true; }
		@Override public void setCanFloat(boolean value) {}
		@Override public void setMaxVisitedNodesMultiplier(float value) {}
		@Override public void resetMaxVisitedNodesMultiplier() {}
		@Override public Path createPath(java.util.Set<BlockPos> targets, int accuracy) {
			pathCalls++;
			return detour == null ? null : new Path(detour, targets.iterator().next(), true);
		}
	}

	private static final class NativeNavigation extends TestNavigation {
		TestActor actor;
		NativeRegion region;
		float multiplier;
		int reachedPaths;
		int maxBudget;
		@Override public void setMaxVisitedNodesMultiplier(float value) { multiplier = value; }
		@Override public void resetMaxVisitedNodesMultiplier() { multiplier = 1; }
		@Override public Path createPath(Set<BlockPos> targets, int accuracy) {
			pathCalls++;
			maxBudget = Math.max(maxBudget, (int)(actor.followRange * 16 * multiplier));
			FlyNodeEvaluator evaluator = new FlyNodeEvaluator();
			evaluator.setCanPassDoors(true);
			evaluator.setCanFloat(true);
			Path path = new PathFinder(evaluator, (int) actor.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE) * 16)
					.findPath(region, actor, targets, (float) actor.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE), accuracy, multiplier);
			if (path != null && path.canReach()) reachedPaths++;
			if (pathCalls <= 5) System.out.println("Native box search: budget=" + (int)(actor.followRange * 16 * multiplier) + ", reachable=" + (path != null && path.canReach()) + ", nodes=" + (path == null ? 0 : path.getNodeCount()));
			return path;
		}
	}

	private static final class NativeRegion extends PathNavigationRegion {
		TestLevel terrain;
		private NativeRegion() { super(null, null, null); }
		@Override public BlockState getBlockState(BlockPos pos) { return terrain.getBlockState(pos); }
		@Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
		@Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
		@Override public int getMinBuildHeight() { return terrain.getMinBuildHeight(); }
		@Override public int getHeight() { return terrain.getHeight(); }
		@Override public net.minecraft.util.profiling.ProfilerFiller getProfiler() { return InactiveProfiler.INSTANCE; }
	}

	private static final class TestSensing extends Sensing {
		TestSensing(TestActor actor) { super(actor); }
		@Override public boolean hasLineOfSight(Entity entity) { return true; }
	}

	private static final class EmptyTargets extends YoukaiTargetContainer {
		EmptyTargets(YoukaiEntity entity) { super(entity, 10); }
		@Override public List<LivingEntity> getTargets() { return List.of(); }
	}

	private static final class TestActor extends GeneralYoukaiEntity {
		TestLevel testLevel;
		Vec3 velocity;
		TestNavigation nav;
		MoveControl control;
		TestSensing sensing;
		LookControl look;
		TestActor enemy;
		RandomSource random;
		CompoundTag data;
		int meleeAttacks;
		int runtimeReads;
		int lasers, bullets, mirrorBullets;
		float health;
		long emissionHash;
		int shooterSpawns;
		TestMirrorShooter mirrorShooter;
		double followRange;
		ActorChunkLease chunks;
		boolean beaten, noAi, noGravity;
		private TestActor() { super(null, null); }
		@Override public Level level() { return testLevel; }
		@Override public ActorChunkLease actorChunkLeases() { return chunks; }
		@Override public boolean isAlive() { return true; }
		@Override public float getHealth() { return health; }
		@Override public ItemDanmakuEntity prepareDanmaku(int life, Vec3 velocity, YHDanmaku.Bullet type, DanmakuColor color) {
			recordEmission(life, velocity.x, velocity.y, velocity.z, type.ordinal(), color.argb());
			try { var bullet = allocate(TestBullet.class); bullet.recorder = this; return bullet; } catch (Exception error) { throw new RuntimeException(error); }
		}
		@Override public ItemLaserEntity prepareLaser(int life, Vec3 pos, Vec3 direction, float length, YHDanmaku.Laser type, DyeColor color) {
			recordEmission(-life, pos.x, pos.y, pos.z, direction.x, direction.y, direction.z, length, type.ordinal(), color.ordinal());
			try { return allocate(ItemLaserEntity.class); } catch (Exception error) { throw new RuntimeException(error); }
		}
		void recordEmission(double... values) {
			for (double value : values) { emissionHash ^= Double.doubleToLongBits(value); emissionHash *= 0x100000001b3L; }
		}
		@Override public void shoot(Entity projectile) {
			if (projectile instanceof ItemLaserEntity) lasers++;
			else if (projectile instanceof TestBullet bullet && bullet.recorder != this) mirrorBullets++;
			else if (projectile instanceof ItemDanmakuEntity) bullets++;
			else if (projectile instanceof ShooterEntity) shooterSpawns++;
		}
		@Override public ShooterEntity prepareShooter(ShooterData data, SpellCard spell) {
			try {
				var shooter = allocate(TestMirrorShooter.class);
				shooter.owner = this;
				shooter.output = actor(testLevel, Vec3.ZERO);
				shooter.velocity = Vec3.ZERO;
				shooter.setUUID(UUID.randomUUID());
				set(Entity.class, shooter, "dimensions", EntityDimensions.fixed(.5f, .5f));
				FlightGoalTest.position(shooter, Vec3.ZERO);
				set(ShooterEntity.class, shooter, "data", data);
				set(ShooterEntity.class, shooter, "spellCard", spell);
				set(ShooterEntity.class, shooter, "inheritedBulletDamage", new float[YHDanmaku.Bullet.values().length]);
				set(ShooterEntity.class, shooter, "inheritedLaserDamage", new float[YHDanmaku.Laser.values().length]);
				mirrorShooter = testLevel.mirror = shooter;
				return shooter;
			} catch (Exception error) { throw new RuntimeException(error); }
		}
		@Override public boolean isBeaten() { return beaten; }
		@Override public boolean isNoAi() { return noAi; }
		@Override public boolean isNoGravity() { return noGravity; }
		@Override public void setNoGravity(boolean value) { noGravity = value; }
		@Override public LivingEntity getTarget() { return enemy; }
		@Override public boolean canAttack(LivingEntity entity) { return true; }
		@Override public boolean isSilent() { return true; }
		@Override public CompoundTag getPersistentData() { return data; }
		@Override public void move(MoverType type, Vec3 movement) { teleportTo(getX() + movement.x, getY() + movement.y, getZ() + movement.z); }
		@Override public void teleportTo(double x, double y, double z) {
			try { FlightGoalTest.position(this, new Vec3(x, y, z)); } catch (Exception error) { throw new RuntimeException(error); }
		}
		@Override public RandomSource getRandom() { return random; }
		@Override public boolean doHurtTarget(Entity entity) { meleeAttacks++; return true; }
		@Override public void setAggressive(boolean value) {}
		@Override public double getAttributeValue(Attribute attribute) { return attribute == net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE ? followRange : 48; }
		@Override public void onPathfindingStart() {}
		@Override public void onPathfindingDone() {}
		@Override public float getPathfindingMalus(BlockPathTypes type) { return type.getMalus(); }
		@Override public PathNavigation getNavigation() { return nav; }
		@Override public MoveControl getMoveControl() { return control; }
		@Override public Sensing getSensing() { return sensing; }
		@Override public LookControl getLookControl() { return look; }
		@Override public Vec3 getDeltaMovement() { return velocity; }
		@Override public void setDeltaMovement(Vec3 value) { velocity = value; }
		@Override public Vec3 suggestFlightDodge(Vec3 preferred) { return preferred; }
		@Override public void resetFlightDodge() {}
		@Override public SpellRuntime getSpellRuntime() { runtimeReads++; return spellRuntime; }
		void attach(YoukaiFlightGoal goal) { goalSelector.addGoal(4, goal); }
		void attach(YoukaiFlyCompanionGoal<?> companion, YoukaiFlightGoal flight) {
			goalSelector.addGoal(4, companion);
			goalSelector.addGoal(5, flight);
			goalSelector.setNewGoalRate(1);
		}
		void selectorTick() { goalSelector.tick(); }
		boolean anyGoalRunning() { return goalSelector.getAvailableGoals().stream().anyMatch(WrappedGoal::isRunning); }
		WrappedGoal wrappedFlight() { return goalSelector.getAvailableGoals().iterator().next(); }
	}

	private static final class TestBullet extends ItemDanmakuEntity {
		TestActor recorder;
		private TestBullet() { super(null, null); }
		@Override public void setPos(double x, double y, double z) { if (recorder != null) recorder.recordEmission(x, y, z); }
	}

	private static final class TestMirrorShooter extends ShooterEntity {
		TestActor owner, output;
		Vec3 velocity;
		ItemLaserEntity warning;
		boolean invulnerable;
		private TestMirrorShooter() { super(null, null); }
		@Override public Level level() { return owner.level(); }
		@Override public Entity getOwner() { return owner; }
		@Override public boolean isAlive() { return !isRemoved(); }
		@Override public RandomSource getRandom() { return output.random; }
		@Override public void setInvulnerable(boolean value) { invulnerable = value; }
		@Override public void setPos(double x, double y, double z) {
			try { FlightGoalTest.position(this, new Vec3(x, y, z)); } catch (Exception error) { throw new RuntimeException(error); }
		}
		@Override public Vec3 getDeltaMovement() { return velocity; }
		@Override public void setDeltaMovement(Vec3 value) { velocity = value; }
		@Override public ItemDanmakuEntity prepareDanmaku(int life, Vec3 velocity, YHDanmaku.Bullet type, DanmakuColor color) {
			return output.prepareDanmaku(life, velocity, type, color);
		}
		@Override public ItemLaserEntity prepareLaser(int life, Vec3 pos, Vec3 direction, float length, YHDanmaku.Laser type, DyeColor color) {
			return output.prepareLaser(life, pos, direction, length, type, color);
		}
		@Override public void shoot(Entity projectile) { if (projectile instanceof ItemLaserEntity laser) warning = laser; output.shoot(projectile); }
		@Override public void remove(RemovalReason reason) {
			try { set(Entity.class, this, "removalReason", reason); } catch (Exception error) { throw new RuntimeException(error); }
		}
		void stepOrbit() {
			var move = mover.move(new MoverInfo(++tickCount, position(), velocity, this,
					new MoverInfo.OwnerInfo(owner.center(), owner.forward())));
			check("orbit movement cannot overwrite mirror aim", move.rot().equals(rot()));
			setPos(position().add(move.vec()));
			velocity = move.vec();
		}
	}

	private static final class TestTickets implements ActorChunkLease.Tickets {
		record Ticket(ServerLevel level, net.minecraft.world.level.ChunkPos chunk) {}
		Set<Ticket> held = new HashSet<>();
		List<String> events = new java.util.ArrayList<>();
		List<ServerLevel> removedWorlds = new java.util.ArrayList<>();
		int addCalls;
		boolean ready = true, reject;
		@Override public boolean add(ServerLevel level, YoukaiEntity actor, net.minecraft.world.level.ChunkPos chunk) {
			addCalls++;
			if (reject) return false;
			check("shared owners do not duplicate physical ticket additions", held.add(new Ticket(level, chunk)));
			events.add("add:" + chunk.x + "," + chunk.z);
			return true;
		}
		@Override public void remove(ServerLevel level, YoukaiEntity actor, net.minecraft.world.level.ChunkPos chunk) {
			check("released ticket belongs to the correct world and actor controller", held.remove(new Ticket(level, chunk)));
			events.add("remove:" + chunk.x + "," + chunk.z); removedWorlds.add(level);
		}
		@Override public boolean ready(ServerLevel level, net.minecraft.world.level.ChunkPos chunk) { return ready && held.contains(new Ticket(level, chunk)); }
	}

	private static final class TestPlayer extends ServerPlayer {
		TestLevel testLevel;
		private TestPlayer() { super(null, null, null); }
		@Override public Level level() { return testLevel; }
		@Override public boolean isAlive() { return true; }
		@Override public boolean isSpectator() { return false; }
	}

	private static final class TestCertification extends SpellCertificationEntity {
		TestActor body;
		boolean noAi;
		private TestCertification() { super(null, null); }
		@Override public Level level() { return body.testLevel; }
		@Override public boolean isAlive() { return true; }
		@Override public boolean isBeaten() { return false; }
		@Override public boolean isNoAi() { return noAi; }
		@Override public boolean isNoGravity() { return body.noGravity; }
		@Override public void setNoGravity(boolean value) { body.noGravity = value; }
		@Override public LivingEntity getTarget() { return body.enemy; }
		@Override public boolean canAttack(LivingEntity entity) { return true; }
		@Override public RandomSource getRandom() { return body.random; }
		@Override public boolean doHurtTarget(Entity entity) { body.meleeAttacks++; return true; }
		@Override public void setAggressive(boolean value) {}
		@Override public double getAttributeValue(Attribute attribute) { return 48; }
		@Override public PathNavigation getNavigation() { return body.nav; }
		@Override public MoveControl getMoveControl() { return body.control; }
		@Override public Sensing getSensing() { return body.sensing; }
		@Override public LookControl getLookControl() { return body.look; }
		@Override public Vec3 getDeltaMovement() { return body.velocity; }
		@Override public void setDeltaMovement(Vec3 value) { body.velocity = value; }
		@Override public Vec3 suggestFlightDodge(Vec3 preferred) { return preferred; }
		@Override public void resetFlightDodge() {}
		void attach(YoukaiFlightGoal goal) { goalSelector.addGoal(5, goal); }
		void startFlight() { goalSelector.getAvailableGoals().iterator().next().start(); }
		boolean flightRunning() { return goalSelector.getAvailableGoals().iterator().next().isRunning(); }
	}

	private static void set(Class<?> type, Object object, String name, Object value) throws Exception {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(object, value);
	}
	private static <T> T allocate(Class<T> type) throws Exception {
		Field field = Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
	}
	private static void check(String name, boolean condition) { checks++; if (!condition) throw new AssertionError(name); }
	private static void reject(String name, Runnable action) {
		try { action.run(); } catch (RuntimeException expected) { checks++; return; }
		throw new AssertionError(name);
	}
}
