package dev.xkmc.youkaishomecoming.content.entity.flight;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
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
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiAttackGoal;
import dev.xkmc.youkaishomecoming.content.entity.fairy.SmallFairyEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.SpellCertificationEntity;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationArena;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationController;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationFlightGoal;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationState;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiTargetContainer;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.game.MarisaSpell;
import dev.xkmc.youkaishomecoming.content.spell.game.StageWaveSpells;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.content.spell.game.MigratedSpellCards;
import dev.xkmc.youkaishomecoming.content.spell.action.MarisaPatternAction;
import dev.xkmc.youkaishomecoming.content.spell.action.TrackActions;
import dev.xkmc.youkaishomecoming.content.spell.action.FireDanmakuAction;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfigs;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellActions;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellAnalysisLimits;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellAnalysisProfile;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellAnalyzer;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellAnalysisException;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCapability;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellHash;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberExprParser;
import dev.xkmc.youkaishomecoming.content.spell.definition.PhaseDefinition;

import dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyModifiers;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.mover.RectMover;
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
import net.minecraft.world.level.levelgen.Heightmap;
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
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfigs.BezierMoverConfig;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfigs.BezierMoverConfig.BezierSegment;
import dev.xkmc.youkaishomecoming.content.spell.mover.SplineMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.TranslateMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.AttachedFreeRotMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.AttachedMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.BezierMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.MultiBezierMover;
import dev.xkmc.youkaishomecoming.content.spell.mover.OrbitalMover;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfig;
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
		if (Boolean.getBoolean("yh.test.marisaMigrationOnly")) {
			testMarisaMigration(level);
			System.out.println("Marisa migration: " + checks + " checks passed");
			return;
		}
		if (Boolean.getBoolean("yh.test.flightScenariosOnly")) {
			testTerrainScenes(level);
			System.out.println("NPC flight terrain scenarios: " + checks + " checks passed");
			return;
		}
		if (Boolean.getBoolean("yh.test.flightCombatTerrainOnly")) {
			testDelayedDetourJoin();
			testCanopyBypass();
			testAutomaticCombatTerrainScenes(level);
			testCityPressureAndReversal(level);
			testCombatAnchorVisibility(level);
			testCombatFacadeAndHighPursuer(level);
			testRetreatBehindFacade(level);
			System.out.println("Automatic combat flight terrain scenarios: " + checks + " checks passed");
			return;
		}
		if (Boolean.getBoolean("yh.test.flightObstacleOnly")) {
			if (!Boolean.getBoolean("yh.test.flightClearanceOnly")) testReverseObstacleAhead(level);
			testCombatClearance(level);
			System.out.println("FlightGoalTest obstacle choice: " + checks + " checks passed");
			return;
		}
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
		testSmallFairyCombat(level);
		testMutualCombatHeight(level);
		testNonReciprocalCombatHeight(level);
		testAuthoredRoutePacing(level);
		testGroundedRouteTakeoff(level);
		testMasterSparkMovement(level);
		testStationaryCombatMode(level);
		testMarisaMigration(level);
		testMirrorSparkLifecycle(level);
		testFacing(level);
		testMovingPursuit(level);
		testPlayerChaseSpacing(level);
		testReverseObstacleAhead(level);
		testCombatClearance(level);
		testObstacleDetour(level);
		testAuthoredObstacleDetour(level);
		testBlockedAuthoredWaypoint(level);
		testRearOpeningBox(level);
		testTerrainScenes(level);
		testAutomaticCombatTerrainScenes(level);
		testCityPressureAndReversal(level);
		testCombatAnchorVisibility(level);
		testCombatFacadeAndHighPursuer(level);
		testRetreatBehindFacade(level);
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

	private static void testSmallFairyCombat(TestLevel level) throws Exception {
		for (Class<? extends GeneralYoukaiEntity> type : List.of(SmallFairyEntity.class,
				Class.forName("dev.xkmc.youkaishomecoming.compat.touhoulittlemaid.fairy.SmallFairy").asSubclass(GeneralYoukaiEntity.class))) {
			GeneralYoukaiEntity small = allocate(type);
			GoalSelector selector = new GoalSelector(() -> InactiveProfiler.INSTANCE);
			set(Mob.class, small, "goalSelector", selector);
			var register = GeneralYoukaiEntity.class.getDeclaredMethod("registerCombatGoals");
			register.setAccessible(true);
			register.invoke(small);
			Set<WrappedGoal> goals = selector.getAvailableGoals();
			check(type.getSimpleName() + " registers the original attack Goal at priority four", goals.stream().anyMatch(g ->
					g.getGoal().getClass() == YoukaiAttackGoal.class && g.getPriority() == 4));
			check(type.getSimpleName() + " retains explicit routes ahead of its legacy attack", goals.stream().anyMatch(g ->
					g.getGoal() == small.flightGoal() && g.getPriority() == 3));
			check(type.getSimpleName() + " retains its original lower companion priority", goals.stream().anyMatch(g ->
					g.getGoal() == small.companionFlightGoal() && g.getPriority() == 5));
		}

		TestActor actor = actor(level, Vec3.ZERO);
		TestActor enemy = actor(level, new Vec3(60, 0, 0));
		actor.enemy = enemy;
		actor.registerCombatGoalsForTest(false);
		YoukaiFlightGoal flight = actor.flightGoal();
		check("legacy combat does not activate autonomous flight", !flight.canUse());
		actor.selectorTick();
		check("legacy combat follows the original navigation instead of random orbiting", actor.legacyAttackRunning()
				&& actor.nav.moveCalls > 0 && !actor.isFlightControlled());
		check("small-fairy policy still accepts an explicit route", flight.activate("fairy-route", new FlightRouteRequest(
				Level.OVERWORLD.location(), List.of(new Vec3(20, 5, 0)), SETTINGS)));
		advance(actor);
		actor.selectorTick();
		check("explicit route preempts legacy attack without a second movement writer", actor.isFlightControlled() && !actor.legacyAttackRunning());
		check("small-fairy route can be cancelled", flight.cancel("fairy-route"));
		advance(actor);
		actor.selectorTick();
		check("legacy attack resumes after the explicit route", !actor.isFlightControlled() && actor.legacyAttackRunning());
		enemy.enemy = actor;
		YoukaiFlightGoal opponent = new YoukaiFlightGoal(enemy);
		set(GeneralYoukaiEntity.class, enemy, "flightGoal", opponent);
		opponent.start();
		for (int tick = 0; tick < 500; tick++) { advance(enemy); opponent.tick(); travel(enemy); }
		check("a legacy combat opponent also breaks reciprocal height feedback", Math.abs(enemy.getY() - actor.getY()) < .25);
		opponent.stop();
	}

	private static void testMutualCombatHeight(TestLevel level) throws Exception {
		for (double separation : new double[]{32, 100}) {
			for (double elevation : new double[]{0, 16}) {
				TestActor a = actor(level, new Vec3(0, 64, 0));
				TestActor b = actor(level, new Vec3(separation, 64 + elevation, 0));
				b.random = RandomSource.create(5678);
				a.enemy = b;
				b.enemy = a;
				YoukaiFlightGoal first = new YoukaiFlightGoal(a);
				YoukaiFlightGoal second = new YoukaiFlightGoal(b);
				set(GeneralYoukaiEntity.class, a, "flightGoal", first);
				set(GeneralYoukaiEntity.class, b, "flightGoal", second);
				first.start();
				second.start();
				double ceiling = Math.max(a.getY(), b.getY()) + Math.abs(YHModConfig.COMMON.flightCombatHeight.get()) + 8;
				double maximum = Math.max(a.getY(), b.getY());
				double floor = Math.min(a.getY(), b.getY()) - 8;
				for (int tick = 0; tick < 1200; tick++) {
					a.tickCount++;
					b.tickCount++;
					level.gameTime++;
					// Holding spells must not reset the anchor and ratchet it upward on every resume.
					if (tick % 160 >= 80 && tick % 160 < 100) { a.claimSpellMovement(); a.velocity = Vec3.ZERO; }
					if (tick % 160 >= 120 && tick % 160 < 140) { b.claimSpellMovement(); b.velocity = Vec3.ZERO; }
					if ((tick & 1) == 0) { first.tick(); second.tick(); }
					else { second.tick(); first.tick(); }
					travel(a);
					travel(b);
					maximum = Math.max(maximum, Math.max(a.getY(), b.getY()));
					check("mutual automatic combat cannot ratchet toward the build ceiling", maximum <= ceiling);
					check("mutual automatic combat cannot ratchet downward either", Math.min(a.getY(), b.getY()) >= floor);
				}
				check("mutual combat still moves instead of freezing", a.position().subtract(new Vec3(0, 64, 0)).horizontalDistance() > 4
						&& b.position().subtract(new Vec3(separation, 64 + elevation, 0)).horizontalDistance() > 4);
				System.out.println("Mutual combat: separation=" + separation + ", elevation=" + elevation + ", peakY=" + maximum);
				first.stop();
				second.stop();
			}
		}
	}

	private static void testNonReciprocalCombatHeight(TestLevel level) throws Exception {
		TestActor actor = actor(level, new Vec3(0, 64, 0));
		actor.enemy = actor(level, new Vec3(32, 64, 0));
		YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
		goal.start();
		for (int tick = 0; tick < 500; tick++) { advance(actor); goal.tick(); travel(actor); }
		check("ordinary target retains the configured height offset", Math.abs(actor.getY() - actor.enemy.getY()
				- YHModConfig.COMMON.flightCombatHeight.get()) < 2);
		position(actor.enemy, actor.enemy.position().add(0, 20, 0));
		for (int tick = 0; tick < 500; tick++) { advance(actor); goal.tick(); travel(actor); }
		check("nonreciprocal vertical pursuit remains responsive", Math.abs(actor.getY() - actor.enemy.getY()
				- YHModConfig.COMMON.flightCombatHeight.get()) < 2);
		goal.stop();
	}

	private static void testStationaryCombatMode(TestLevel level) throws Exception {
		var actor = actor(level, Vec3.ZERO);
		actor.enemy = actor(level, new Vec3(32, 0, 0));
		actor.registerCombatGoalsForTest(true);
		var route = actor.flightGoal();
		check("normal combat can choose automatic flight", route.canUse());
		actor.setNoGravity(true);
		actor.velocity = new Vec3(.25, .5, -.1);
		actor.claimSpellMovement();
		var scriptedVelocity = actor.velocity;
		actor.setCombatAiMode(GeneralYoukaiEntity.CombatAiMode.parse("static"));
		check("static preserves an authored spell move and existing gravity", actor.velocity.equals(scriptedVelocity)
				&& actor.isNoGravity() && actor.isSpellMovementControlled());
		check("static does not start automatic combat flight", !route.canUse());
		var attack = new YoukaiAttackGoal<>(actor, actor::isStaticCombatAi);
		check("static does not start legacy attacks", !attack.canUse());
		advance(actor);
		route.activate("static-test", new FlightRouteRequest(Level.OVERWORLD.location(), List.of(new Vec3(32, 4, 0)), SETTINGS));
		check("static permits explicit flight routes", route.hasRoute() && route.canUse());
		actor.setCombatAiMode(GeneralYoukaiEntity.CombatAiMode.FLIGHT);
		check("leaving static preserves gravity and the route", actor.isNoGravity() && route.hasRoute());
		actor.beaten = true;
		actor.setNoGravity(false);
		actor.setCombatAiMode(GeneralYoukaiEntity.CombatAiMode.STATIC);
		check("selecting static does not suspend a defeated caster", !actor.isNoGravity());
		route.checkLifecycle();
		check("beaten still cancels explicit routes", !route.hasRoute());
	}

	private static void checkTrackFormulas(Object node) {
		if (node instanceof NumberProvider value) {
			var expression = NumberExprParser.unparse(value);
			verifyTrack(expression != null && value.equals(NumberExprParser.parse(expression)),
					"editor round-trip: " + expression + " from " + value);
		} else if (node instanceof List<?> list) {
			list.forEach(FlightGoalTest::checkTrackFormulas);
		} else if (node instanceof SpellAction && node.getClass().isRecord()) {
			for (var field : node.getClass().getRecordComponents()) {
				try {
					checkTrackFormulas(field.getAccessor().invoke(node));
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			}
		}
	}

	private static void testCurveMovers() {
		var axis = new Vec3(0, 0, 1);
		var zero = NumberProvider.constant(0);
		var manual = new BezierMoverConfig(List.of(new BezierSegment(5, 3, 0, 10, -3, 0, 15, 0, 0, 40)));
		var saved = MoverConfig.CODEC.encodeStart(JsonOps.INSTANCE, manual).result().orElseThrow();
		verifyTrack(!saved.getAsJsonObject().get("automatic").getAsBoolean()
				&& MoverConfig.CODEC.parse(JsonOps.INSTANCE, saved).result().orElseThrow().equals(manual),
				"manual handles round trip through the unified curve");
		var oldCurve = new BezierMover(Vec3.ZERO, new Vec3(-3, 0, 5), new Vec3(3, 0, 10), new Vec3(0, 0, 15), 40);
		var unified = (MultiBezierMover) manual.create(Vec3.ZERO, axis);
		for (int tick = 0; tick <= 45; tick++)
			verifyTrack(oldCurve.pos(tick).distanceTo(unified.pos(tick)) < 1e-8, "manual path matches single curve " + tick);

		var automatic = new BezierMoverConfig(manual.segments(), true, zero, NumberProvider.constant(2));
		var json = MoverConfig.CODEC.encodeStart(JsonOps.INSTANCE, automatic).result().orElseThrow();
		var decoded = MoverConfig.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
		var arc = (MultiBezierMover) decoded.create(Vec3.ZERO, axis);
		verifyTrack(arc.pos(20).distanceTo(new Vec3(0, 2, 7.5)) < 1e-8, "single curve bends at its midpoint");
		var joined = automatic.withSegments(List.of(new BezierSegment(1, 2, 3, 4, 5, 6, 6, 0, 2, 10),
				new BezierSegment(1, 2, 3, 4, 5, 6, 9, 0, -2, 30)));
		var sibling = new MoverConfigs.ZeroMoverConfig();
		var layers = new MoverConfigs.LayeredMoverConfig(List.of(sibling, manual));
		var timed = new MoverConfigs.CompositeMoverConfig(List.of(new MoverConfigs.CompositeMoverConfig.Segment(75, layers)));
		var fixed = new MoverConfigs.FacingConfig(timed, zero);
		var changed = fixed.withChild(0, fixed.childAt(0).withChild(1, joined));
		var nested = MoverConfig.CODEC.encodeStart(JsonOps.INSTANCE, changed).result().orElseThrow();
		verifyTrack(MoverConfig.CODEC.parse(JsonOps.INSTANCE, nested).result().orElseThrow().equals(changed)
				&& changed instanceof MoverConfigs.FacingConfig facing && facing.rate().equals(zero)
				&& changed.childAt(0).childAt(1).equals(joined)
				&& changed.childAt(0).childAt(0).equals(sibling)
				&& fixed.childAt(0).childAt(1).equals(manual)
				&& ((MoverConfigs.CompositeMoverConfig) changed.motion()).segments().get(0).duration()
						.equals(timed.segments().get(0).duration()), "nested edits preserve facing, siblings and duration");
		var path = (MultiBezierMover) joined.create(Vec3.ZERO, axis);
		verifyTrack(path.pos(10).distanceTo(new Vec3(0, 2, 6)) < 1e-8
				&& path.pos(40).distanceTo(new Vec3(0, 0, 15)) < 1e-8, "segments use relative endpoints");
		double dt = 0.00001;
		var entering = path.pos(10).subtract(path.pos(10 - dt)).scale(1 / dt);
		var leaving = path.pos(10 + dt).subtract(path.pos(10)).scale(1 / dt);
		verifyTrack(entering.distanceTo(leaving) < 1e-5, "unequal durations have continuous join velocity");
		var pause = joined.withSegments(List.of(joined.segments().get(0), new BezierSegment(1, 2, 3, 4, 5, 6, 0, 0, 0, 10)));
		var stopped = (MultiBezierMover) pause.create(Vec3.ZERO, axis);
		verifyTrack(stopped.pos(15).distanceTo(stopped.pos(10)) < 1e-8, "repeated waypoint holds position");
		var spiral = (OrbitalMover) MoverConfigs.OrbitalMoverConfig.spiral()
				.create(Vec3.ZERO, axis, axis);
		verifyTrack(spiral.pos(30).distanceTo(new Vec3(0, 1.2, 9)) < 1e-8
				&& spiral.pos(60).distanceTo(new Vec3(0, 2.4, 18)) < 1e-8, "forward expanding spiral");
	}

	private static MoverConfig decodePath(String data) {
		var parsed = MoverConfig.CODEC.parse(JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(data)).result().orElseThrow();
		var encoded = MoverConfig.CODEC.encodeStart(JsonOps.INSTANCE, parsed).result().orElseThrow();
		return MoverConfig.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow();
	}

	private static void testMotionControls() {
		var forward = new Vec3(0, 0, 1);
		var east = new Vec3(1, 0, 0);
		var up = new Vec3(0, 1, 0);
		var line = new SplineMover(List.of(Vec3.ZERO, east.scale(10)), 20, false);
		for (int tick = 0; tick <= 25; tick++)
			verifyTrack(line.pos(tick).distanceTo(east.scale(tick * .5)) < 1e-9, "uniform open spline " + tick);
		var uneven = new SplineMover(List.of(Vec3.ZERO, east.scale(3), east.scale(10), east.scale(10)), 20, false);
		verifyTrack(Math.abs(uneven.pos(10).x - 5) < .02 && Math.abs(uneven.pos(22).x - 11) < .01,
				"unequal spline spans use distance and duplicate endpoints preserve exit velocity");
		var loop = new SplineMover(List.of(Vec3.ZERO, up, east, Vec3.ZERO), 30, true);
		verifyTrack(loop.pos(37).distanceTo(loop.pos(7)) < 1e-8, "closed spline wraps");
		for (var invalid : List.of("{\"type\":\"bezier\",\"segments\":[]}",
				"{\"type\":\"spline\",\"waypoints\":[[0,0,0]]}", "{\"type\":\"unknown_path\"}")) {
			var json = com.google.gson.JsonParser.parseString(invalid);
			verifyTrack(MoverConfig.CODEC.parse(JsonOps.INSTANCE, json).result().isEmpty(), "reject invalid path " + invalid);
		}

		var horizontal = (OrbitalMover) decodePath("""
				{"type":"orbital","plane":"horizontal","initial_angle":90,"radius":2,"radial_accel":1,
				 "drift":"tick * 0.1","axial_speed":0.2}
				""").create(Vec3.ZERO, forward);
		verifyTrack(horizontal.pos(2).distanceTo(new Vec3(-4, .6, 0)) < 1e-8, "horizontal radius and additive drift");
		var launch = (OrbitalMover) decodePath("""
				{"type":"orbital","plane":"launch","angular_accel":45,"radius":1,"axial_speed":1}
				""").create(Vec3.ZERO, up);
		verifyTrack(launch.pos(2).distanceTo(new Vec3(2, 0, -1)) < 1e-8, "vertical launch plane");
		for (String space : List.of("local", "base", "world")) {
			var formula = (TranslateMover) decodePath("""
					{"type":"formula","space":"%s","x":"tick","y":"1","z":"0","aim":"forward","speed":0.5}
					""".formatted(space)).create(Vec3.ZERO, east, forward);
			var expected = switch (space) {
				case "local" -> new Vec3(4, 0, 3);
				case "base" -> new Vec3(-1, 0, 6);
				default -> new Vec3(4, 1, 2);
			};
			verifyTrack(formula.pos(4).distanceTo(expected) < 1e-8, "offset frame independent of drift " + space);
		}
		var fixed = (TranslateMover) decodePath("""
				{"type":"formula","x":"3","y":"4","aim":"fixed","speed":0.5}
				""").create(Vec3.ZERO, forward);
		verifyTrack(fixed.pos(10).distanceTo(new Vec3(3, 4, 0)) < 1e-8, "fixed direction normalized");
		for (boolean follow : List.of(false, true)) {
			var attached = decodePath("{\"type\":\"attached\",\"follow_facing\":" + follow + "}").create(Vec3.ZERO, forward);
			verifyTrack(follow ? attached instanceof AttachedFreeRotMover : attached instanceof AttachedMover, "attached facing");
		}
		var nested = decodePath("""
				{"type":"layered","layers":[{"type":"composite","segments":[
				  {"duration":5,"mover":{"type":"formula","x":"tick","facing_rate":0}},
				  {"duration":5,"mover":{"type":"formula","y":"tick","facing_rate":90}}]}]}
				""").create(Vec3.ZERO, forward);
		var step = nested.move(new MoverInfo(6, east.scale(5), east, null, null));
		verifyTrack(step.vec().distanceTo(up) < 1e-8 && step.rot().distanceTo(
				dev.xkmc.fastprojectileapi.entity.ProjectileMovement.of(east.scale(-1)).rot()) < 1e-6,
				"layered sequence keeps distance and turns using segment time");
		var trace = decodePath("""
				{"type":"tracing","speed":1,"turn_rate":30,"delay":2,"retarget":false,"offset_space":"target_facing"}
				""").create(Vec3.ZERO, forward, forward, east.scale(20), Vec3.ZERO);
		verifyTrack(trace.move(new MoverInfo(2, Vec3.ZERO, forward, null, null)).vec().distanceTo(forward) < 1e-8
				&& Math.abs(trace.move(new MoverInfo(3, Vec3.ZERO, forward, null, null)).vec().x - .5) < 1e-7,
				"steering respects delay and turn rate");

		String raw = """
				{"id":"test:curves","display":{"name":"Curves"},"entry_phase":"test:main","phases":{"test:main":{
				"id":"test:main","on_tick":[{"type":"fire_danmaku","bullet":"ball","color":"red","count":1,
				"speed":0.4,"lifetime":60,"mover":{"type":"layered","layers":[
				  {"type":"orbital","plane":"cross","angular_speed":12,"radial_speed":0.04,"axial_speed":0.3},
				  {"type":"bezier","automatic":true,"segments":[{"end_forward":15,"duration":40}],"bend_up":2}
				]}}]}}}
				""";
		var diagnostic = dev.xkmc.youkaishomecoming.content.spell.definition.SpellJsonChecker.check(raw);
		verifyTrack(diagnostic.clean(), "explicit mover defaults " + diagnostic.feedback());
		verifyTrack(!dev.xkmc.youkaishomecoming.content.spell.definition.SpellJsonChecker.check(raw.replace("bend_up", "bend_typo")).clean(),
				"typos remain visible");
		StageWaveSpells.registerDefaults();
		for (var card : List.of(MigratedSpellCards.doremi(), MigratedSpellCards.yukari(),
				SpellRegistry.getDefault(StageWaveSpells.WING_FAN), SpellRegistry.getDefault(StageWaveSpells.MIDBOSS_TURRET))) {
			var json = SpellDefinition.CODEC.encodeStart(JsonOps.INSTANCE, card).result().orElseThrow();
			var restored = SpellDefinition.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
			verifyTrack(SpellHash.canonicalHash(card).equals(SpellHash.canonicalHash(restored)), "built-in path " + card.id);
		}
	}

	private static void testTrackContract(SpellDefinition definition) {
		testCurveMovers();
		testMotionControls();
		for (String name : dev.xkmc.youkaishomecoming.content.spell.template.SpellTemplates.names()) {
			var template = dev.xkmc.youkaishomecoming.content.spell.template.SpellTemplates.create(definition.id, name);
			verifyTrack(SpellHash.canonicalHash(template).length() == 64, "template re-encodes: " + name);
		}
		checkTrackFormulas(definition.getPhase(definition.entryPhase).onTick);
		var oldJson = com.google.gson.JsonParser.parseString("{\"type\":\"marisa_pattern\",\"pattern\":\"advance\"}");
		verifyTrack(SpellAction.CODEC.parse(JsonOps.INSTANCE, oldJson).result().orElseThrow().equals(MarisaPatternAction.ADVANCE),
				"legacy pattern action remains readable");
		var limits = SpellAnalysisLimits.certificationDefaults();
		verifyTrack(SpellHash.canonicalHash(definition).length() == 64, "stable Codec and canonical hash");
		verifyTrack(SpellAnalyzer.analyzePreview(definition, limits).maxSpawnPerTick() >= 20, "projection sees nested emission");
		for (var expression : List.of("if_le($health_fraction, 0.05, 0.5, 1)", "if_lt($track_tick, 40, 0.1, 0.8)",
				"sin_rad((($track_tick * 0.1) + $arm), 0.15)", "$mirror_speed", "gaussian(0, 10)")) {
			var value = NumberExprParser.parse(expression);
			verifyTrack(value != null && value.equals(NumberExprParser.parse(NumberExprParser.unparse(value))), "expression " + expression);
		}
		var id = definition.entryPhase;
		var vortex = definition.getPhase(id).onTick.stream().filter(TrackActions.Track.class::isInstance)
				.map(TrackActions.Track.class::cast).filter(t -> t.name().equals("black_hole")).findFirst().orElseThrow();
		var one = NumberProvider.constant(1);
		var start = new TrackActions.Start(vortex.name(), one, one);
		var phase = new PhaseDefinition(id, List.of(), List.of(start, start, vortex), List.of(), List.of(), List.of());
		var reusable = new SpellDefinition(definition.id, definition.display, definition.itemForm, id,
				java.util.Map.of(id, phase), definition.difficulty);
		var analysis = SpellAnalyzer.analyze(reusable, SpellAnalysisProfile.CERTIFICATION, limits,
				java.util.Set.of(SpellCapability.EXPERIMENTAL_FIRE));
		verifyTrack(analysis.maxSpawnPerTick() == 20 && analysis.totalSpawnUpperBound() == 20L * limits.certificationWindowTicks(),
				"same-name starts share one bounded body for player casts");
		var zero = NumberProvider.constant(0);
		var arm = (SpellActions.RepeatAction) vortex.body().get(3);
		var pair = (SpellActions.RepeatAction) arm.body().get(0);
		var ray = (SpellActions.RepeatAction) pair.body().get(2);
		var shot = (FireDanmakuAction) ray.body().get(1);
		verifyTrack(shot.launchVectors().orElseThrow().equals(new FireDanmakuAction.LaunchVectors("pos", "vel"))
				&& shot.mover().orElseThrow() instanceof MoverConfigs.AccelerationConfig acceleration
				&& acceleration.vector().orElseThrow().equals("acc"), "vortex uses standard bullet + acceleration");
		var edited = shot.withLifetime(one).withRandomAxis(false).withYsmProjectile(java.util.Optional.empty())
				.withMover(java.util.Optional.of(new MoverConfigs.FacingConfig(new MoverConfigs.ZeroMoverConfig(), one)));
		var editedJson = SpellAction.CODEC.encodeStart(JsonOps.INSTANCE, edited).result().orElseThrow();
		var restored = (FireDanmakuAction) SpellAction.CODEC.parse(JsonOps.INSTANCE, editedJson).result().orElseThrow();
		verifyTrack(restored.launchVectors().equals(shot.launchVectors())
				&& restored.mover().orElseThrow() instanceof MoverConfigs.FacingConfig, "ordinary edits and mover swaps retain vector launch");
		var ordinary = shot.withLaunchVectors(java.util.Optional.empty()).withMover(java.util.Optional.empty());
		verifyTrack(!SpellAction.CODEC.encodeStart(JsonOps.INSTANCE, ordinary).result().orElseThrow()
				.getAsJsonObject().has("launch_vectors"), "ordinary bullets omit optional vector data");
		verifyTrack(dev.xkmc.youkaishomecoming.content.spell.certification.SpellColorExtractor.extract(reusable) != null,
				"certification reads indexed spiral palette");
		var hiddenOrigin = new dev.xkmc.youkaishomecoming.content.spell.definition.OriginConfig(
				dev.xkmc.youkaishomecoming.content.spell.definition.OriginConfig.OriginMode.TARGET, zero, zero, zero, zero);
		verifyTrack(!dev.xkmc.youkaishomecoming.content.spell.analysis.SpecialNodeCounter.capabilities(shot.withOrigin(hiddenOrigin))
				.contains(SpellCapability.ORIGIN_TARGET), "inactive pattern origin does not require target permission");
		var triple = restored.withLaunchVectors(java.util.Optional.of(new FireDanmakuAction.LaunchVectors("center", "forward")))
				.withCount(NumberProvider.constant(3)).withSpeed(NumberProvider.constant(2))
				.withOrigin(hiddenOrigin).withOuterCount(java.util.Optional.of(NumberProvider.constant(12)));
		var triplePhase = new PhaseDefinition(id, List.of(), List.of(start, vortex.withBody(List.of(triple))),
				List.of(), List.of(), List.of());
		var tripleCard = new SpellDefinition(definition.id, definition.display, definition.itemForm, id,
				java.util.Map.of(id, triplePhase), definition.difficulty);
		verifyTrack(SpellAnalyzer.analyze(tripleCard, SpellAnalysisProfile.CERTIFICATION, limits,
				java.util.Set.of(SpellCapability.EXPERIMENTAL_FIRE)).maxSpawnPerTick() == 3,
				"track launches count shots once, independent of inactive pattern settings");
		var coord = new dev.xkmc.youkaishomecoming.content.spell.definition.NumberProviders.TargetX();
		var curve = new BezierMoverConfig(List.of(new BezierSegment(coord, zero, zero, zero, zero, zero,
				one, zero, zero, one)), true, zero, zero);
		for (var active : List.of(curve, new BezierMoverConfig(curve.segments()),
				new BezierMoverConfig(curve.segments(), true, coord, zero))) {
			var caps = dev.xkmc.youkaishomecoming.content.spell.analysis.SpecialNodeCounter.capabilities(
					shot.withMover(java.util.Optional.of(active)));
			verifyTrack(caps.contains(SpellCapability.TARGET_COORDINATE) == (active != curve),
					"only active curve controls require target coordinate permission");
		}
		var tracking = decodePath("""
				{"type":"composite","facing_rate":0,"segments":[{"duration":12,"mover":
				  {"type":"tracing","speed":0.5,"offset_x":"tx - ox"}}]}
				""");
		var trackingCaps = dev.xkmc.youkaishomecoming.content.spell.analysis.SpecialNodeCounter.capabilities(
				ordinary.withMover(java.util.Optional.of(tracking)));
		verifyTrack(trackingCaps.containsAll(List.of(SpellCapability.TRACKING_MOVER, SpellCapability.TARGET_COORDINATE)),
				"inline facing preserves tracking and target permissions");
		for (String term : List.of("dx", "ty", "targetZ", "dist", "$dx", "tick")) {
			var formula = MoverConfigs.FormulaMoverConfig.local(term, "0", "0", 0);
			var caps = dev.xkmc.youkaishomecoming.content.spell.analysis.SpecialNodeCounter.capabilities(ordinary.withMover(java.util.Optional.of(formula)));
			verifyTrack(caps.contains(SpellCapability.TARGET_COORDINATE) == !List.of("$dx", "tick").contains(term),
					"only active target terms require coordinate permission: " + term);
		}
		var targetShot = shot.withLaunchVectors(java.util.Optional.of(new FireDanmakuAction.LaunchVectors("target", "forward")))
				.withMover(java.util.Optional.of(new MoverConfigs.FacingConfig(
						new MoverConfigs.AccelerationConfig(zero, zero, zero).withVector("target"), zero)));
		var permissions = dev.xkmc.youkaishomecoming.content.spell.analysis.SpecialNodeCounter.capabilities(targetShot);
		verifyTrack(permissions.containsAll(List.of(SpellCapability.EXPERIMENTAL_FIRE, SpellCapability.ORIGIN_TARGET,
				SpellCapability.TARGET_COORDINATE)), "origin and nested mover respect target permissions");
		var timed = new TrackActions.Laser("yellow", TrackActions.Selection.INDEX, zero, one, one,
				"center", "target", TrackActions.Attachment.NONE, NumberProvider.constant(199), one, one, one);
		var capabilities = dev.xkmc.youkaishomecoming.content.spell.analysis.SpecialNodeCounter.capabilities(timed);
		verifyTrack(capabilities.contains(SpellCapability.LONG_LIFETIME) && capabilities.contains(SpellCapability.TARGET_COORDINATE),
				"timing segments and vector direction are subject to permission checks");
		for (var bad : List.of(List.<SpellAction>of(start), List.<SpellAction>of(vortex, vortex),
				List.<SpellAction>of(start, vortex.withBody(List.of(edited))), // pos and vel are undefined here
				List.<SpellAction>of(edited), List.<SpellAction>of(targetShot.withLaunchVectors(java.util.Optional.empty())),
				List.<SpellAction>of(new TrackActions.End()), List.<SpellAction>of(new SpellActions.SequenceAction(List.of(vortex))))) {
			var invalid = new PhaseDefinition(id, List.of(), bad, List.of(), List.of(), List.of());
			try {
				SpellAnalyzer.analyzePreview(new SpellDefinition(definition.id, definition.display, definition.itemForm,
						id, java.util.Map.of(id, invalid), definition.difficulty), limits);
				throw new AssertionError("invalid track layout accepted");
			} catch (SpellAnalysisException expected) {
				verifyTrack(expected.getMessage().toLowerCase(java.util.Locale.ROOT).contains("track"), "invalid track layout diagnosed");
			}
		}
		var forbidden = new SpellActions.DisabledAction(vortex.withBody(List.of(new TrackActions.Velocity("aim", one))));
		var disabled = new PhaseDefinition(id, List.of(), List.of(forbidden), List.of(), List.of(), List.of());
		try {
			SpellAnalyzer.analyze(new SpellDefinition(definition.id, definition.display, definition.itemForm, id,
					java.util.Map.of(id, disabled), definition.difficulty), SpellAnalysisProfile.MARKET);
			throw new AssertionError("market admitted hidden movement");
		} catch (SpellAnalysisException expected) {
			verifyTrack(expected.getMessage().contains("set_velocity"), "market walks disabled track bodies");
		}
	}

	private static void verifyTrack(boolean yes, String description) {
		check(description, yes);
	}

	private static void testMarisaMigration(TestLevel level) throws Exception {
		var definition = MigratedSpellCards.marisa();
		var encoded = SpellDefinition.CODEC.encodeStart(JsonOps.INSTANCE, definition).getOrThrow(false,
				error -> { throw new AssertionError(error); });
		definition = SpellDefinition.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow(false,
				error -> { throw new AssertionError(error); });
		check("migrated Marisa definition survives export and import", !definition.hasLegacyTicker()
				&& encoded.toString().contains("\"fire_danmaku\"") && encoded.toString().contains("\"launch_vectors\"")
				&& !encoded.toString().contains("vector_bullet") && !encoded.toString().contains("marisa_pattern") && !encoded.toString().contains("legacy_ticker")
				&& definition.getPhase(definition.entryPhase).onTick.stream().filter(TrackActions.Track.class::isInstance).count() == 4);
		check("editor accepts the encoded Marisa definition",
				dev.xkmc.youkaishomecoming.content.spell.definition.SpellJsonChecker.check(encoded.toString()).clean());
		testTrackContract(definition);
		testIndependentTracks(level, definition);

		// The last phase opens with a 50-tick cooldown. Its first attack is a
		// Black Hole and an Ultimate Spark on the same tick.
		TestActor legacyActor = actor(level, Vec3.ZERO);
		TestActor migratedActor = actor(level, Vec3.ZERO);
		legacyActor.enemy = actor(level, new Vec3(11, 4, -18));
		migratedActor.enemy = actor(level, new Vec3(11, 4, -18));
		legacyActor.health = migratedActor.health = 4;
		legacyActor.captureAcceleration = migratedActor.captureAcceleration = true;
		var legacy = new MarisaSpell();
		var runtime = new SpellRuntime(definition);
		for (int age = 0; age < 204; age++) {
			Vec3 target = new Vec3(11 + age * 0.07, 4 - age * 0.02, -18 + age * 0.04);
			position(legacyActor.enemy, target);
			position(migratedActor.enemy, target);
			if (age == 95) legacyActor.health = migratedActor.health = 2;
			legacy.tick(legacyActor);
			runtime.tick(migratedActor);
			check("legacy and migrated emissions match at tick " + age,
					legacyActor.bullets == migratedActor.bullets && legacyActor.lasers == migratedActor.lasers
							&& legacyActor.emissionHash == migratedActor.emissionHash);
			if (age == 51) check("the first active frames follow the final-phase charge",
					migratedActor.bullets == 0 && migratedActor.lasers == 0);
			if (age == 52) check("the opening tick emits 20 vortex bullets and one warning laser",
					migratedActor.bullets == 20 && migratedActor.lasers == 1);
			if (age == 94) {
				var saved = runtime.saveToTag();
				check("an in-progress migration stores its pending patterns", saved.getList("ActionTracks", 10).size() == 2);
				runtime = new SpellRuntime(definition);
				runtime.loadFromTag(saved);
			}
		}
		check("the complete vortex and ultimate spark retain their counts",
				migratedActor.bullets == 121 * 20 + 130 * 20 && migratedActor.lasers == 1);

		// Compare an independently queued Earth Light to its legacy ticker
		// against a ground height different from the caster and target heights.
		var earth = new MarisaSpell.EarthLight();
		legacyActor.emissionHash = migratedActor.emissionHash = 0;
		legacyActor.lasers = migratedActor.lasers = 0;
		runtime = new SpellRuntime(definition);
		startTrack(runtime, migratedActor, "earth_light", 1);
		for (int age = 0; age < 103; age++) {
			if (age <= 100) earth.tick(legacyActor, null);
			runtime.tick(migratedActor);
			check("Earth Light terrain and directions match at tick " + age,
					legacyActor.emissionHash == migratedActor.emissionHash && legacyActor.lasers == migratedActor.lasers);
		}
		check("Earth Light emits two lasers each tick for 101 ticks", migratedActor.lasers == 202);

		runtime.startMarisaPattern(migratedActor, MarisaPatternAction.Pattern.BLACK_HOLE);
		runtime.reset();
		int bullets = migratedActor.bullets;
		runtime.advanceMarisaPatterns(migratedActor);
		check("reset discards queued attacks", migratedActor.bullets == bullets);

		// A preview spell switch can preserve the projectiles already on screen,
		// but the previous runtime must still retire its independent mirror.
		migratedActor.health = 20;
		var outgoing = new SpellRuntime(definition);
		startTrack(outgoing, migratedActor, "master_spark", 1);
		outgoing.tick(migratedActor);
		var mirror = migratedActor.mirrorShooter;
		check("outgoing spell owns an active mirror before switching", mirror != null && !mirror.isRemoved());
		var scene = allocate(dev.xkmc.youkaishomecoming.content.spell.preview.VirtualSpellScene.class);
		var holder = allocate(dev.xkmc.youkaishomecoming.content.spell.preview.PreviewCardHolder.class);
		set(scene.getClass(), scene, "holder", holder);
		set(scene.getClass(), scene, "runtime", outgoing);
		set(scene.getClass(), scene, "liveShooterTrails", new java.util.IdentityHashMap<>());
		scene.switchSpellDefinition(definition, false);
		check("switching without clearing retires the old mirror",
				mirror.isRemoved() && mirror.getDanmakuDeathMode() == DanmakuDeathMode.CLEAR);
		check("switching installs a fresh runtime and clears the outgoing pattern state",
				scene.getRuntime() != outgoing && !outgoing.saveToTag().contains("ActionTracks"));
	}

	private static void startTrack(SpellRuntime runtime, TestActor actor, String name, int cycles) {
		runtime.setVariable("cooldown", 1000);
		runtime.setVariable("entered_final", 1);
		var count = NumberProvider.constant(cycles);
		new TrackActions.Start(name, count, count).execute(new SpellContext(actor, runtime.getDefinition(), runtime, DifficultyModifiers.DEFAULT));
	}

	private static void testIndependentTracks(TestLevel level, SpellDefinition definition) throws Exception {
		for (String name : new String[]{"dash_star", "master_spark", "double", "threshold"}) {
			var old = actor(level, Vec3.ZERO);
			var now = actor(level, Vec3.ZERO);
			old.enemy = actor(level, new Vec3(12, 0, 0));
			now.enemy = actor(level, new Vec3(12, 0, 0));
			boolean dash = name.equals("dash_star");
			boolean mirror = name.equals("double");
			if (mirror) old.health = now.health = 20;
			boolean threshold = name.equals("threshold");
			if (threshold) old.health = now.health = 4.8f;
			var runtime = new SpellRuntime(definition);
			var aim = old.target().subtract(old.center()).normalize();
			var rush = new MarisaSpell.DashStarSpell(aim);
			set(MarisaSpell.DashStarSpell.class, rush, "maxDashCount", 2);
			var beam = new MarisaSpell.MasterSpark(aim);
			startTrack(runtime, now, mirror || threshold ? "master_spark" : name, dash ? 2 : 1);
			for (int tick = 0; tick < (dash ? 82 : threshold ? 151 : 101); tick++) {
				var pos = new Vec3(11 + tick * .1, 2, -tick * .15);
				position(old.enemy, pos);
				position(now.enemy, pos);
				if (dash) rush.tick(old, null);
				else beam.tick(old, null);
				runtime.tick(now);
				check(name + " exact motion and output at " + tick, now.velocity.equals(old.velocity)
						&& now.bullets == old.bullets && now.lasers == old.lasers && now.emissionHash == old.emissionHash);
				if (mirror) {
					check("emitter output, orientation and retirement " + tick,
							now.mirrorBullets == old.mirrorBullets && now.mirrorShooter.output.emissionHash == old.mirrorShooter.output.emissionHash
							&& now.mirrorShooter.isRemoved() == old.mirrorShooter.isRemoved()
							&& now.mirrorShooter.getYRot() == old.mirrorShooter.getYRot());
					old.mirrorShooter.stepOrbit();
					now.mirrorShooter.stepOrbit();
				}
				if (tick == 38) {
					var saved = runtime.saveToTag();
					runtime = new SpellRuntime(definition);
					runtime.loadFromTag(saved);
				}
			}
			check(name + " completed", !runtime.saveToTag().contains("ActionTracks"));
		}

		var caster = actor(level, Vec3.ZERO);
		caster.enemy = actor(level, new Vec3(8, 0, 0));
		var id = definition.entryPhase;
		var one = NumberProvider.constant(1);
		var begin = new TrackActions.Start("local", one, one, true);
		var counter = new TrackActions.Track("local", NumberProvider.constant(5), false,
				List.of(new SpellActions.AddVariable("count", 1)));
		var phase = new PhaseDefinition(id, List.of(), List.of(begin, counter), List.of(), List.of(), List.of());
		var overlapping = new SpellRuntime(new SpellDefinition(definition.id, definition.display, definition.itemForm,
				id, java.util.Map.of(id, phase), definition.difficulty));
		for (int i = 0; i < 3; i++) overlapping.tick(caster);
		var frames = overlapping.saveToTag().getList("ActionTracks", 10);
		check("each overlapping cast retains its local clock and variables", frames.size() == 3
				&& frames.getCompound(0).getCompound("Values").getDouble("count") == 2
				&& frames.getCompound(1).getCompound("Values").getDouble("count") == 1
				&& overlapping.getVariable("count") == 0);
		overlapping.reset();
		overlapping.setPermissionLevel(4);
		overlapping.tick(caster);
		check("player spell cannot request overlapping instances", !overlapping.saveToTag().contains("ActionTracks"));
		var oldSave = new SpellRuntime(definition);
		oldSave.setVariable("cooldown", 100);
		oldSave.startMarisaPattern(caster, MarisaPatternAction.Pattern.BLACK_HOLE);
		oldSave.advanceMarisaPatterns(caster);
		var resumed = new SpellRuntime(definition);
		resumed.loadFromTag(oldSave.saveToTag());
		resumed.tick(caster);
		check("pre-track save advances the old ticker exactly once", caster.bullets == 40);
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

	private static void testReverseObstacleAhead(TestLevel level) throws Exception {
		TestActor actor = actor(level, new Vec3(16, 0, 0));
		var follower = new FlightFollower(new FlightPath(Vec3.ZERO, Vec3.ZERO,
				List.of(new Vec3(40, 0, 0), new Vec3(80, 0, 0))), actor.position(), FlightFollower.Pacing.COMBAT);
		set(FlightFollower.class, follower, "distance", 16.0);
		var settings = new FlightSettings(.35, 3.2, .2, 4, 1, 32, .12, FlightSettings.Facing.TARGET);
		var desired = follower.desiredVelocity(actor.position(), Vec3.ZERO, settings, new Vec3(-100, 0, 0));
		level.wall = new AABB(12, -20, -4, 13, 20, 4);
		try {
			check("reverse guidance is active and the rear wall is beyond the next step", desired.x < 0
					&& level.noCollision(actor, actor.getBoundingBox().expandTowards(new Vec3(-.2, 0, 0))));
			String obstruction = new FlightAvoidance().obstruction(follower, actor.position(), Vec3.ZERO, actor.getBoundingBox(),
					settings, box -> level.noCollision(actor, box) ? null : "BLOCKED_TERRAIN", level, level.getGameTime(), false);
			check("reverse guidance checks the rear wall before physically reaching it", "BLOCKED_TERRAIN".equals(obstruction));
		} finally { level.wall = null; }
	}

	private static FlightPath combatPlan(TestLevel level, double targetX) throws Exception {
		TestActor actor = actor(level, Vec3.ZERO);
		actor.enemy = actor(level, new Vec3(targetX, 0, 0));
		return new CombatProbeGoal(actor).plan(actor.enemy);
	}

	private static void testCombatClearance(TestLevel level) throws Exception {
		double original = YHModConfig.COMMON.flightCombatClearance.get();
		try {
			YHModConfig.COMMON.flightCombatClearance.set(0.0);
			FlightPath first = combatPlan(level, 32);
			double sign = Math.signum(first.waypoint(0).z), extreme = 0;
			for (double s = 0; s <= first.length() + .025; s += .025)
				extreme = Math.max(extreme, first.sample(s).position().z * sign);
			level.wall = sign > 0 ? new AABB(-100, -20, extreme + .45, 100, 20, extreme + 1.45)
					: new AABB(-100, -20, -extreme - 1.45, 100, 20, -extreme - .45);
			FlightPath unranked = combatPlan(level, 32);
			check("nearby wall still allows the old first candidate", unranked != null && unranked.waypoint(0).equals(first.waypoint(0)));
			YHModConfig.COMMON.flightCombatClearance.set(2.0);
			FlightPath open = combatPlan(level, 32);
			check("orbit selects the open side instead of the first wall-hugging candidate", open != null && open.waypoint(0).z * sign < 0);
			check("clearance selection does not raise combat altitude", open.waypoint(0).y == first.waypoint(0).y);
			level.wall = null;
			check("fully open space retains the original first candidate", combatPlan(level, 32).waypoint(0).equals(first.waypoint(0)));

			YHModConfig.COMMON.flightCombatClearance.set(0.0);
			level.wall = new AABB(-10, -20, .8, 200, 20, 1.8);
			FlightPath direct = combatPlan(level, 100);
			check("clearance disabled keeps the safe direct pursuit", direct != null && direct.waypoint(0).z == 0);
			YHModConfig.COMMON.flightCombatClearance.set(2.0);
			FlightPath pursuit = combatPlan(level, 100);
			check("pursuit bends away from an adjacent wall", pursuit != null && pursuit.waypoint(0).z < 0);
			check("pursuit clearance preserves its intended destination", pursuit.waypoint(2).equals(direct.waypoint(2)));
			check("pursuit clearance preserves waypoint altitude", pursuit.waypoint(0).y == direct.waypoint(0).y);
			level.otherWall = new AABB(-10, -20, -1.8, 200, 20, -.8);
			FlightPath narrow = combatPlan(level, 100);
			check("soft clearance still allows a narrow traversable corridor", narrow != null && narrow.waypoint(0).z == 0);
			level.loaded = false;
			check("candidate ranking cannot treat unloaded terrain as open space", combatPlan(level, 100) == null);
		} finally {
			YHModConfig.COMMON.flightCombatClearance.set(original);
			level.wall = level.otherWall = null;
			level.loaded = true;
		}
	}

	private static final class CombatProbeGoal extends YoukaiFlightGoal {
		CombatProbeGoal(YoukaiEntity actor) { super(actor); settings = combatSettings(); }
		FlightPath plan(LivingEntity target) { return planCombat(target); }
	}

	private static void testObstacleDetour(TestLevel level) throws Exception {
		TestActor actor = actor(level, new Vec3(.5, 0, .5));
		actor.enemy = actor(level, new Vec3(60, 0, .5));
		level.wall = new AABB(4, -20, -4, 5, 8, 5);
		actor.nav.detour = List.of(new Node(0, 0, 0), new Node(2, 0, 6), new Node(6, 0, 6), new Node(12, 0, 0));
		YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
		goal.start();
		for (int i = 0; i < 500 && actor.getX() < 7; i++) {
			advance(actor); goal.tick();
			check("detour output never crosses wall", !actor.getBoundingBox().expandTowards(actor.velocity).intersects(level.wall));
			travel(actor);
		}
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
				check("script route actually uses shared obstacle guidance", avoiding);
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

	private static void testTerrainScenes(TestLevel level) throws Exception {
		try {
			for (var scene : FlightTerrainScenarios.create()) {
				level.scene = scene;
				TestActor actor = actor(level, scene.start);
				actor.followRange = 128;
				NativeNavigation navigation = nativeNavigation(actor, level);
				var goal = new YoukaiFlightGoal(actor);
				set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
				goal.activate("terrain-scene", new FlightRouteRequest(Level.OVERWORLD.location(), scene.waypoints, SETTINGS));
				goal.start();
				int reached = 0, tick = 0, stationary = 0, longestWait = 0;
				double highest = actor.getY();
				for (; tick < 2800 && goal.hasRoute(); tick++) {
					scene.update(tick, actor.position());
					advance(actor); goal.tick();
					check(scene.name + " NPC complete-body collision", scene.clear(actor.getBoundingBox().expandTowards(actor.velocity)));
					int next = Integer.parseInt(status(goal, "reached_waypoints"));
					check(scene.name + " NPC ordered receipts", next >= reached && next <= reached + 1);
					reached = next;
					stationary = actor.velocity.lengthSqr() < 1e-8 ? stationary + 1 : 0;
					longestWait = Math.max(longestWait, stationary);
					travel(actor); highest = Math.max(highest, actor.getY());
				}
				System.out.println("NPC scene=" + scene.name + " ticks=" + tick + " searches=" + navigation.pathCalls + " maxY=" + highest
						+ " longestWait=" + longestWait + " doorChanges=" + scene.changes + " end=" + actor.position() + " status=" + goal.statusJson());
				check(scene.name + " NPC completes", status(goal, "route_status").equals("COMPLETED") && reached == scene.waypoints.size());
				check(scene.name + " NPC no upward drift", highest < 66);
				check(scene.name + " NPC retries stay bounded", navigation.pathCalls <= tick / YHModConfig.COMMON.flightCombatObstacleRetryTicks.get() + 2);
				if (scene.dynamic) check("NPC changes doorway and resumes after temporary full closure", scene.changes == 4 && scene.allClosedTicks >= 80);
				goal.stop();
			}
		} finally { level.scene = null; }
	}

	/** Reuses terrain and moving-target stimuli, but leaves the boss on automatic combat AI. */
	private static void testAutomaticCombatTerrainScenes(TestLevel level) throws Exception {
		double originalHeight = YHModConfig.COMMON.flightCombatHeight.get();
		try {
			testAvoidanceFollowerLooksThroughSamples();
			YHModConfig.COMMON.flightCombatHeight.set(0.0);
			for (var scene : FlightTerrainScenarios.create()) {
				level.scene = scene;
				TestActor boss = actor(level, scene.start);
				boss.followRange = 256;
				boolean tunnel = scene.name.contains("tunnel");
				double targetX = scene.name.equals("city-tower-slalom") ? 104.5 : tunnel ? 73.6 : 70.5;
				double targetZ = tunnel ? 18 : .5;
				TestActor target = actor(level, new Vec3(targetX, 64, targetZ));
				boss.enemy = target;
				nativeNavigation(boss, level);
				var goal = new YoukaiFlightGoal(boss);
				set(GeneralYoukaiEntity.class, boss, "flightGoal", goal);
				goal.start();
				var speeds = new java.util.ArrayList<Double>();
				var turns = new java.util.ArrayList<Double>();
				int nearWallSteps = 0;
				var speedEvents = new java.util.ArrayList<String>();
				var pauseWindows = new java.util.ArrayList<String>();
				int hardStops = 0, unsafeHardStops = 0, abruptDrops = 0, unsafeAbruptDrops = 0;
				int closedHardStops = 0, closedStationaryTicks = 0, pausedTicks = 0, stationary = 0, longestPause = 0;
				int openStationary = 0, longestOpenPause = 0;
				int planningTicks = 0, avoidingTicks = 0, tick = 0;
				int pauseStart = -1;
				double peakSpeed = 0, maxVelocityChange = 0, highest = boss.getY();
				double exitX = scene.name.equals("city-tower-slalom") ? 70 : tunnel ? 40 : 34;
				for (; tick < 1600 && (boss.getX() < exitX || tunnel && boss.getZ() < 8.5); tick++) {
					scene.update(tick, boss.position());
					position(target, new Vec3(targetX + tick * .1, 64, targetZ + Math.sin(tick * .02) * .2));
					advance(boss);
					Vec3 before = boss.getDeltaMovement();
					goal.tick();
					check(scene.name + " automatic boss uses no authored route", !goal.hasRoute() && status(goal, "mode").equals("COMBAT"));
					check(scene.name + " automatic boss full-body sweep is collision safe", scene.clear(boss.getBoundingBox().expandTowards(boss.getDeltaMovement())));
					double speed = boss.getDeltaMovement().length();
					double change = boss.getDeltaMovement().distanceTo(before);
					speeds.add(speed);
					Vec3 after = boss.getDeltaMovement();
					if (before.horizontalDistance() >= .25 && after.horizontalDistance() >= .25) {
						double dot = before.multiply(1, 0, 1).normalize().dot(after.multiply(1, 0, 1).normalize());
						turns.add(Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot)))));
					}
					if (speed >= .25 && !scene.clear(boss.getBoundingBox().expandTowards(after).inflate(.5, 0, .5))) nearWallSteps++;
					peakSpeed = Math.max(peakSpeed, speed);
					maxVelocityChange = Math.max(maxVelocityChange, change);
					String movement = status(goal, "movement_status");
					boolean closed = scene.allDoorsClosed();
					if (before.length() > .5 && speed < .05) {
						hardStops++;
						if (closed) closedHardStops++; else unsafeHardStops++;
						speedEvents.add("hard-stop@" + tick + " pos=" + boss.position() + " before=" + before.length()
								+ " after=" + speed + " state=" + movement + "/" + status(goal, "avoidance_path_status")
								+ (closed ? " all-doors-closed" : ""));
					}
					if (before.length() - speed > YHModConfig.COMMON.flightCombatMaxAcceleration.get() + .05) {
						abruptDrops++;
						if (!closed) unsafeAbruptDrops++;
						speedEvents.add("speed-drop@" + tick + " pos=" + boss.position() + " before=" + before.length()
								+ " after=" + speed + " state=" + movement + "/" + status(goal, "avoidance_path_status")
								+ (closed ? " all-doors-closed" : ""));
					}
					if (closed && speed < .1) closedStationaryTicks++;
					if (speed < .1) {
						pausedTicks++; stationary++;
						if (!closed) openStationary++;
						else {
							longestOpenPause = Math.max(longestOpenPause, openStationary);
							openStationary = 0;
						}
						if (pauseStart < 0) pauseStart = tick;
					} else {
						if (pauseStart >= 0) pauseWindows.add(pauseStart + "-" + (tick - 1));
						pauseStart = -1; stationary = 0;
						longestOpenPause = Math.max(longestOpenPause, openStationary);
						openStationary = 0;
					}
					longestPause = Math.max(longestPause, stationary);
					if (movement.equals("PLANNING_ROUTE")) planningTicks++;
					if (movement.equals("AVOIDING_TERRAIN")) avoidingTicks++;
					travel(boss);
					highest = Math.max(highest, boss.getY());
				}
				if (pauseStart >= 0) pauseWindows.add(pauseStart + "-" + (tick - 1));
				longestOpenPause = Math.max(longestOpenPause, openStationary);
				speeds.sort(Double::compare);
				turns.sort(Double::compare);
				double turnP95 = turns.isEmpty() ? 0 : turns.get((turns.size() - 1) * 95 / 100);
				double p10 = speeds.isEmpty() ? 0 : speeds.get((speeds.size() - 1) / 10);
				System.out.println("Automatic combat terrain=" + scene.name + " ticks=" + tick + " x=" + boss.getX()
						+ " targetDistance=" + boss.distanceTo(target) + " speedP10=" + p10 + " peakSpeed=" + peakSpeed
						+ " hardStops=" + hardStops + " unsafeHardStops=" + unsafeHardStops + " closedHardStops=" + closedHardStops
						+ " abruptDrops=" + abruptDrops + " unsafeAbruptDrops=" + unsafeAbruptDrops + " pausedTicks=" + pausedTicks
						+ " closedStationaryTicks=" + closedStationaryTicks
						+ " longestPause=" + longestPause + " longestOpenPause=" + longestOpenPause
						+ " planningTicks=" + planningTicks + " avoidingTicks=" + avoidingTicks
						+ " maxVelocityChange=" + maxVelocityChange + " maxY=" + highest + " doorChanges=" + scene.changes
						+ " turnP95=" + turnP95 + " nearWallSteps=" + nearWallSteps
						+ " pauseWindows=" + pauseWindows + " speedEvents=" + speedEvents);
				check(scene.name + " automatic boss makes terrain progress without route orders",
						boss.getX() >= exitX && (!tunnel || boss.getZ() >= 8.5));
				check(scene.name + " automatic boss never teleports through the terrain", boss.getX() - scene.start.x < tick * YHModConfig.COMMON.flightCombatMaxSpeed.get() + 1);
				if (scene.dynamic) {
					check("dynamic doors switch and reopen through all four transitions", scene.changes == 4 && scene.routeSwitchDistance.size() == 2
							&& scene.routeSwitchDistance.get(0) >= 6 && scene.routeSwitchDistance.get(0) <= 8
							&& scene.routeSwitchDistance.get(1) >= 6 && scene.routeSwitchDistance.get(1) <= 8);
					check("dynamic open-route changes do not hard-stop or exceed deceleration", unsafeHardStops == 0 && unsafeAbruptDrops == 0);
					check("dynamic open routes never stall for more than ten ticks", longestOpenPause <= 10);
					check("fully closed doors still force a safe stop", scene.allClosedTicks >= 80 && closedStationaryTicks >= 60);
				} else {
					check(scene.name + " traversable combat route has no hard stop", hardStops == 0);
					check(scene.name + " traversable combat route respects acceleration on speed drops", abruptDrops == 0);
					if (scene.name.equals("city-tower-slalom")) {
						check("a truncated route across the city does not stall at a building", longestOpenPause <= 6);
						check("urban detours distribute horizontal turning over several flight steps", turnP95 <= 8.5);
						check("urban detours keep lateral room around the tower corners", nearWallSteps <= 2);
					}
				}
				goal.stop();
			}
		} finally {
			level.scene = null;
			YHModConfig.COMMON.flightCombatHeight.set(originalHeight);
		}
	}

	private static void testCityPressureAndReversal(TestLevel level) throws Exception {
		var scene = FlightTerrainScenarios.create().get(0);
		level.scene = scene;
		try {
			TestActor boss = actor(level, scene.start);
			TestActor player = actor(level, new Vec3(-14, 64, -11.5));
			boss.enemy = player;
			boss.followRange = 256;
			nativeNavigation(boss, level);
			var goal = new YoukaiFlightGoal(boss);
			set(GeneralYoukaiEntity.class, boss, "flightGoal", goal);
			goal.start();
			int retreatTicks = 0, pursuitTicks = 0, lowSpeed = 0, longestPause = 0, nearWallTicks = 0;
			double maximumHeight = boss.getY(), previousSpeed = 0;
			for (int tick = 0; tick < 100; tick++) {
				// The target flies down a clear parallel street, then reverses and pulls away.
				double x = tick < 25 ? -14 + tick * .65 : 1.6 - (tick - 24) * 1.1;
				position(player, new Vec3(x, 64, -11.5));
				advance(boss);
				Vec3 before = boss.getDeltaMovement();
				goal.tick();
				Vec3 motion = boss.getDeltaMovement();
				double speed = motion.length();
				Vec3 radial = boss.position().subtract(player.position()).multiply(1, 0, 1).normalize();
				AABB sweep = boss.getBoundingBox().expandTowards(motion);
				check("city pursuit and retreat keep the whole body clear", scene.clear(sweep));
				check("city turn obeys the acceleration limit", motion.distanceTo(before) <= YHModConfig.COMMON.flightCombatMaxAcceleration.get() + 1e-8);
				if (tick >= 10 && tick < 25 && motion.dot(radial) > .1) retreatTicks++;
				if (tick >= 46 && motion.dot(radial) < -.1) pursuitTicks++;
				if (tick >= 10) {
					check("city pursuit and retreat do not hit an emergency stop", previousSpeed < .5 || speed >= .05);
					lowSpeed = speed < .1 ? lowSpeed + 1 : 0;
					longestPause = Math.max(longestPause, lowSpeed);
					if (speed >= .1 && !scene.clear(sweep.inflate(.25, 0, .25))) nearWallTicks++;
				}
				previousSpeed = speed;
				travel(boss);
				maximumHeight = Math.max(maximumHeight, boss.getY());
			}
			System.out.println("City pressure and reversal: retreatTicks=" + retreatTicks + ", pursuitTicks=" + pursuitTicks
					+ ", longestPause=" + longestPause + ", nearWallTicks=" + nearWallTicks + ", maxY=" + maximumHeight);
			check("boss retreats from a closing target in the city", retreatTicks >= 10);
			check("boss turns and chases a withdrawing target in the city", pursuitTicks >= 35);
			check("boss stays in motion through the city turn", longestPause <= 6);
			check("boss keeps room from skyscrapers where the streets are open", nearWallTicks == 0);
			check("floor-constrained boss keeps an altitude advantage", maximumHeight >= 71 && maximumHeight <= 78);
			goal.stop();
		} finally { level.scene = null; }
	}

	private static void testDelayedDetourJoin() {
		Vec3 position = new Vec3(18, 0, 0);
		var route = new FlightPath(Vec3.ZERO, new Vec3(1, 0, 0), List.of(new Vec3(40, 0, 0)));
		var follower = new FlightFollower(route, position, FlightFollower.Pacing.ROUTE, false);
		check("reject delayed curve across an obstruction", !follower.joinValidatedDetour(position, 4, .5, point -> false));
		check("reject curve after diverging into another lane", !follower.joinValidatedDetour(position.add(0, 0, 3), 4, .5, point -> true));
		check("join at current position after crossing the old preview", follower.joinValidatedDetour(position, 4, .5, point -> true));
		check("first commanded motion still advances", follower.desiredVelocity(position, new Vec3(1, 0, 0), SETTINGS, null).x > 0);
	}

	private static void testCanopyBypass() {
		Vec3 start = new Vec3(0, 68, 0), end = start.add(32, 0, 0);
		AABB body = new AABB(-.3, 68, -.3, .3, 69.8, .3);
		for (int open : new int[]{1, -1, 0}) {
			AABB canopy = new AABB(12, open == 1 ? 40 : 67, -28, 20, open == -1 ? 96 : 70, 28);
			var planner = new FlightAvoidance().combatPlanner();
			planner.begin(start, Vec3.ZERO, body, List.of(start.lerp(end, .33), start.lerp(end, .67), end),
					List.of(), false, Vec3.ZERO, SETTINGS, 0);
			FlightPath path = null;
			for (int tick = 0; planner.pending() && tick < 25; tick++) path = planner.advance(start, Vec3.ZERO, body,
					SETTINGS, box -> box.intersects(canopy) ? "BLOCKED_TERRAIN" : null, null, canopy, tick);
			check("canopy main planner finds a vertical route", path != null);
			Vec3 previous = start;
			for (double d = 0; d <= path.length(); d += .25) {
				Vec3 next = path.sample(d).position();
				check("canopy flight clears the solid slab", !body.move(previous.subtract(start)).expandTowards(next.subtract(previous)).intersects(canopy));
				previous = next;
			}
			check("canopy bypass returns to encounter altitude", path.waypoint(path.size() - 1).equals(end));
		}
	}

	private static void testCombatAnchorVisibility(TestLevel level) throws Exception {
		var scene = new FlightTerrainScenarios.Scene("combat-anchor-sight", Vec3.ZERO, List.of(), false);
		level.scene = scene;
		double clearance = YHModConfig.COMMON.flightCombatClearance.get();
		YHModConfig.COMMON.flightCombatClearance.set(0.0);
		try {
			FlightPath clear = combatPlan(level, 32);
			check("open combat space has a curve", clear != null);
			int side = clear.waypoint(0).z > 0 ? 1 : -1;
			// Both arcs fit. Only rays beyond the actor's orbit toward its enemy hit this wall.
			scene.fill(24, -1, side > 0 ? 1 : -30, 24, 8, side > 0 ? 30 : -1, true);
			FlightPath visible = combatPlan(level, 32);
			check("equal combat curves prefer the anchors visible to both opponents", visible != null && visible.waypoint(0).z * side < 0);
			scene.fill(24, -1, -30, 24, 8, 30, true);
			check("opaque enemy cover does not forbid a collision-free transit curve", combatPlan(level, 32) != null);
			scene.solids.clear();
			// A block inside the orbit, between the actor and the final anchor, misses the arc itself.
			scene.solids.add(BlockPos.containing(clear.waypoint(2).scale(.5)));
			FlightPath fromActor = combatPlan(level, 32);
			check("the actor-to-anchor ray influences the choice independently of the target ray",
					fromActor != null && fromActor.waypoint(0).z * side < 0);
		} finally {
			YHModConfig.COMMON.flightCombatClearance.set(clearance);
			level.scene = null;
		}
	}

	private static void testCombatFacadeAndHighPursuer(TestLevel level) throws Exception {
		double oldHeight = YHModConfig.COMMON.flightCombatHeight.get();
		YHModConfig.COMMON.flightCombatHeight.set(0.0);
		try {
			// A stationary pursuer destination behind a facade wider than one wall-exit leg.
			var broad = new FlightTerrainScenarios.Scene("successive-wall-exits", new Vec3(.5, 68, .5), List.of(), false);
			broad.fill(10, 40, -42, 33, 104, 42, true);
			level.scene = broad;
			TestActor chaser = actor(level, broad.start);
			chaser.enemy = flightTestPlayer(level, new Vec3(90, 68, .5));
			chaser.followRange = 256;
			nativeNavigation(chaser, level);
			var pursuit = new YoukaiFlightGoal(chaser);
			set(GeneralYoukaiEntity.class, chaser, "flightGoal", pursuit);
			pursuit.start();
			double chosenSide = 0, furthest = 0;
			for (int tick = 0; tick < 320 && chaser.getX() < 35; tick++) {
				advance(chaser);
				pursuit.tick();
				check("successive detours clear the facade", broad.clear(chaser.getBoundingBox().expandTowards(chaser.velocity)));
				travel(chaser);
				double lateral = chaser.getZ() - .5;
				if (chosenSide == 0 && Math.abs(lateral) > 6) chosenSide = Math.signum(lateral);
				if (furthest < 42 && chosenSide != 0) {
					check("do not retrace a whole lateral leg before clearing wall", lateral * chosenSide >= furthest - 8);
					furthest = Math.max(furthest, lateral * chosenSide);
				}
			}
			check("reach far side of multi-leg facade", chaser.getX() >= 35);
			for (int scenario = 0; scenario < 4; scenario++) {
				boolean retreat = scenario == 2;
				boolean near = scenario == 3;
				var scene = new FlightTerrainScenarios.Scene("perpendicular-facade", new Vec3(near ? 11.25 : .5, 68, .5), List.of(), false);
				scene.fill(-32, 63, -32, 64, 63, 32, true);
				scene.fill(12, 64, -14, 33, 108, 14, true);
				level.scene = scene;
				TestActor boss = actor(level, scene.start);
				set(Entity.class, boss, "eyeHeight", 1.62f);
				TestPlayer player = flightTestPlayer(level, new Vec3(retreat ? -5 : scenario == 0 ? 56 : 90, 68, .5));
				boss.enemy = player;
				boss.followRange = 256;
				nativeNavigation(boss, level);
				var goal = new YoukaiFlightGoal(boss);
				set(GeneralYoukaiEntity.class, boss, "flightGoal", goal);
				goal.start();
				boss.velocity = near ? Vec3.ZERO : new Vec3(1.2, 0, 0);
				double nearest = Double.POSITIVE_INFINITY, side = 0;
				int stops = 0;
				for (int tick = 0; tick < 135 && boss.getX() < (retreat ? 20 : 35); tick++) {
					if (retreat) position(player, new Vec3(-5 + Math.min(tick, 24) * .18, 68, .5));
					advance(boss);
					Vec3 before = boss.velocity;
					goal.tick();
					if (before.length() > .5 && boss.velocity.length() < .05) stops++;
					AABB sweep = boss.getBoundingBox().expandTowards(boss.velocity);
					check("facade flight respects the complete collision box", scene.clear(sweep));
					if (Math.abs(boss.getZ() - .5) < 13) nearest = Math.min(nearest, 12 - sweep.maxX);
					travel(boss);
					side = Math.max(side, Math.abs(boss.getZ() - .5));
				}
				System.out.println("Perpendicular facade scenario=" + scenario + " retreat=" + retreat + " position=" + boss.position() + " side=" + side + " room=" + nearest + " hardStops=" + stops);
				check("free combat leaves the obstructed line rather than waiting at the facade", side >= 15);
				check("free combat avoids an emergency stop at the facade", stops == 0);
				check("flight steers before the full body is flush with the facade", nearest >= (near ? .3 : 1));
				check("pursuit rounds the building and crosses its far side", scenario == 0 || retreat || boss.getX() >= 35);
				goal.stop();
			}
			level.scene = null;
			for (boolean floor : new boolean[]{false, true}) {
				if (floor) level.wall = new AABB(-128, 60, -128, 128, 68, 128);
				TestActor boss = actor(level, new Vec3(0, 68, 0));
				set(Entity.class, boss, "eyeHeight", 1.62f);
				TestPlayer player = flightTestPlayer(level, new Vec3(-1, 78, 0));
				boss.enemy = player;
				boss.followRange = 256;
				var goal = new YoukaiFlightGoal(boss);
				set(GeneralYoukaiEntity.class, boss, "flightGoal", goal);
				goal.start();
				double minY = boss.getY(), maxY = minY;
				for (int tick = 0; tick < 48; tick++) {
					position(player, new Vec3(boss.getX() - 1, 78, boss.getZ()));
					advance(boss);
					goal.tick();
					check("retreat under the pursuer remains collision safe", level.noCollision(boss, boss.getBoundingBox().expandTowards(boss.velocity)));
					travel(boss);
					minY = Math.min(minY, boss.getY());
					maxY = Math.max(maxY, boss.getY());
				}
				System.out.println("High pursuer floor=" + floor + " minY=" + minY + " maxY=" + maxY + " x=" + boss.getX());
				check("retreat does not dive toward an overhead pursuer",
						floor ? maxY > player.getY() : minY >= 67);
				check("retreat honors ground clearance while maintaining escape motion",
						maxY >= player.getY() - 2 && boss.getX() > 12);
				if (!floor) {
					for (int tick = 0; tick < 50; tick++) {
						position(player, new Vec3(boss.getX() - 1, 63, boss.getZ()));
						advance(boss); goal.tick(); travel(boss);
					}
					check("retreat follows a descending pursuer while maintaining horizontal flight", boss.getY() < 69 && boss.getX() > 24);
				}
				goal.stop();
				level.wall = null;
			}
			level.wall = new AABB(-128, 60, -128, 128, 68, 128);
			TestActor pursuingBoss = actor(level, new Vec3(0, 68, 0));
			set(Entity.class, pursuingBoss, "eyeHeight", 1.62f);
			TestPlayer pursuedPlayer = flightTestPlayer(level, new Vec3(80, 68, 0));
			pursuingBoss.enemy = pursuedPlayer;
			pursuingBoss.followRange = 256;
			var pursuitGoal = new YoukaiFlightGoal(pursuingBoss);
			set(GeneralYoukaiEntity.class, pursuingBoss, "flightGoal", pursuitGoal);
			pursuitGoal.start();
			double maxPursuitY = pursuingBoss.getY();
			for (int tick = 0; tick < 180; tick++) {
				advance(pursuingBoss);
				pursuitGoal.tick();
				check("low-ground pursuit remains collision safe", level.noCollision(pursuingBoss,
						pursuingBoss.getBoundingBox().expandTowards(pursuingBoss.velocity)));
				travel(pursuingBoss);
				maxPursuitY = Math.max(maxPursuitY, pursuingBoss.getY());
			}
			System.out.println("Low-ground pursuit maxY=" + maxPursuitY + " boss=" + pursuingBoss.position());
			check("low-ground pursuit gains a clear altitude advantage", maxPursuitY >= pursuedPlayer.getY() + 6);
			check("low-ground pursuit descends back near player altitude",
					Math.abs(pursuingBoss.getY() - pursuedPlayer.getY()) <= 2.5);
			check("low-ground pursuit keeps closing horizontal distance", pursuingBoss.getX() > 0);
			pursuitGoal.stop();
			level.wall = null;

			TestActor groundedBoss = actor(level, new Vec3(0, 68, 0));
			set(Entity.class, groundedBoss, "onGround", true);
			set(Entity.class, groundedBoss, "eyeHeight", 1.62f);
			TestPlayer groundedTarget = flightTestPlayer(level, new Vec3(80, 68, 0));
			groundedBoss.enemy = groundedTarget;
			groundedBoss.followRange = 256;
			var groundedGoal = new YoukaiFlightGoal(groundedBoss);
			set(GeneralYoukaiEntity.class, groundedBoss, "flightGoal", groundedGoal);
			groundedGoal.start();
			double groundedPeakY = groundedBoss.getY();
			for (int tick = 0; tick < 48; tick++) {
				advance(groundedBoss);
				groundedGoal.tick();
				travel(groundedBoss);
				groundedPeakY = Math.max(groundedPeakY, groundedBoss.getY());
				}
			check("native grounded state triggers an ascent even when the floor probe is clear",
				groundedPeakY >= groundedTarget.getY() + 6);
			groundedGoal.stop();
		} finally {
			level.scene = null;
			level.wall = null;
			YHModConfig.COMMON.flightCombatHeight.set(oldHeight);
		}
	}

	private static void testRetreatBehindFacade(TestLevel level) throws Exception {
		var scene = new FlightTerrainScenarios.Scene("retreat-behind-facade", new Vec3(.5, 68, .5), List.of(), false);
		scene.fill(-12, 67, -40, 70, 67, 40, true);
		scene.fill(12, 68, -14, 33, 108, 14, true);
		level.scene = scene;
		try {
			TestActor boss = actor(level, scene.start);
			set(Entity.class, boss, "eyeHeight", 1.62f);
			TestPlayer player = flightTestPlayer(level, new Vec3(-7, 68, .5));
			boss.enemy = player;
			boss.followRange = 256;
			nativeNavigation(boss, level);
			var goal = new YoukaiFlightGoal(boss);
			set(GeneralYoukaiEntity.class, boss, "flightGoal", goal);
			goal.start();
			boss.velocity = new Vec3(1.2, 0, 0);
			double maxHeight = boss.getY();
			int tick = 0;
			for (; tick < 150 && boss.getX() < 35; tick++) {
				// Keep pressing from the front of the facade; neither combatant needs to go through the wall.
				double z = player.getZ() + Math.max(-.7, Math.min(.7, boss.getZ() * .55 - player.getZ()));
				position(player, new Vec3(Math.min(10.5, player.getX() + .55), 68, z));
				advance(boss);
				Vec3 before = boss.velocity;
				goal.tick();
				check("retreat to building cover remains collision safe", scene.clear(boss.getBoundingBox().expandTowards(boss.velocity)));
				check("escape around the facade never emergency-stops", before.length() < .5 || boss.velocity.length() >= .05);
				travel(boss);
				maxHeight = Math.max(maxHeight, boss.getY());
			}
			System.out.println("Retreat behind facade ticks=" + tick + " boss=" + boss.position() + " pursuer=" + player.position() + " maxY=" + maxHeight);
			check("a pursued boss makes progress beyond the back of the building", boss.getX() >= 35);
			check("a floor-constrained retreat climbs above a same-height pursuer", maxHeight >= player.getY() + 2.5);
			goal.stop();
		} finally { level.scene = null; }
	}

	private static TestPlayer flightTestPlayer(TestLevel level, Vec3 start) throws Exception {
		TestPlayer player = allocate(TestPlayer.class);
		player.testLevel = level;
		player.setUUID(UUID.randomUUID());
		player.setDeltaMovement(Vec3.ZERO);
		set(Entity.class, player, "eyeHeight", 1.62f);
		position(player, start);
		return player;
	}

	private static void testAvoidanceFollowerLooksThroughSamples() {
		var path = new FlightPath(Vec3.ZERO, Vec3.ZERO, List.of(
				new Vec3(2, 0, 0), new Vec3(2, 0, 2), new Vec3(4, 0, 2)));
		var settings = new FlightSettings(1, 3.2, .2, 4, .3, 24, 0, FlightSettings.Facing.TRAVEL);
		var authored = new FlightFollower(path, Vec3.ZERO, FlightFollower.Pacing.ROUTE);
		var detour = new FlightFollower(path, Vec3.ZERO, FlightFollower.Pacing.ROUTE, false);
		Vec3 authoredVelocity = authored.desiredVelocity(Vec3.ZERO, Vec3.ZERO, settings, null);
		Vec3 detourVelocity = detour.desiredVelocity(Vec3.ZERO, Vec3.ZERO, settings, null);
		check("authored waypoint following retains sequential turns", Math.abs(authoredVelocity.z) < 1e-8);
		check("local avoidance follows its validated curve beyond sample points", detourVelocity.z > .1);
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
		AABB otherWall;
		Set<BlockPos> solids;
		FlightTerrainScenarios.Scene scene;
		boolean loaded = true;
		WorldBorder border;
		TestPlayer player;
		TestMirrorShooter mirror;
		long gameTime;
		private TestLevel() { super(null, null, null, null, null, null, null, false, 0, null, false, null); }
		@Override public boolean hasChunk(int x, int z) { return loaded; }
		@Override public long getGameTime() { return gameTime; }
		@Override public int getHeight(Heightmap.Types type, int x, int z) { return 2; }
		@Override public boolean hasChunkAt(BlockPos pos) { return loaded; }
		@Override public Player getPlayerByUUID(UUID id) { return player != null && player.getUUID().equals(id) ? player : null; }
		@Override public Entity getEntity(UUID id) { return mirror != null && mirror.getUUID().equals(id) ? mirror : null; }
		@Override public void broadcastEntityEvent(Entity entity, byte event) {}
		@Override public void gameEvent(GameEvent event, Vec3 position, GameEvent.Context context) {}
		@Override public boolean isPositionEntityTicking(BlockPos pos) { return loaded; }
		@Override public boolean noCollision(Entity entity, AABB box) {
			if (scene != null && !scene.clear(box)) return false;
			if (blocked || wall != null && box.intersects(wall) || otherWall != null && box.intersects(otherWall)) return false;
			if (solids != null) for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ)))
				if (solids.contains(pos) && box.intersects(new AABB(pos))) return false;
			return true;
		}
		@Override public BlockState getBlockState(BlockPos pos) { return scene != null ? scene.state(pos) : solids != null && solids.contains(pos) ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(); }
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
		LivingEntity enemy;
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
		boolean beaten, noAi, noGravity, captureAcceleration;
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
			else if (projectile instanceof ItemDanmakuEntity bullet) {
				bullets++;
				if (captureAcceleration && bullet.mover instanceof RectMover mover) {
					Vec3 sample = mover.pos(17);
					recordEmission(sample.x, sample.y, sample.z);
				}
			}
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
		@Override public boolean isSleeping() { return false; }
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
		void registerCombatGoalsForTest(boolean automatic) { super.registerCombatGoals(automatic); goalSelector.setNewGoalRate(1); }
		boolean legacyAttackRunning() { return goalSelector.getAvailableGoals().stream().anyMatch(g ->
				g.getGoal().getClass() == YoukaiAttackGoal.class && g.isRunning()); }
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
		// The fixture has no entity data or dimensions. Record shots without refreshing the hitbox.
		@Override public void configureVisualScale(float scale, NumberProvider function) {
			if (scale != 1 || function != null) throw new AssertionError("unexpected Marisa scale");
		}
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
		@Override public boolean isSleeping() { return false; }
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
