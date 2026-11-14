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
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.sensing.Sensing;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

/** Real Goal ticks and request lifecycle, with terrain/target fixtures; no Minecraft process. */
public final class FlightGoalTest {
	private static int checks;
	private static final FlightSettings SETTINGS = new FlightSettings(.4, .85, .05, 4, 1, 16, 0, FlightSettings.Facing.TARGET);

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(FlightGoalTest.class, args)) return;
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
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
		testActiveNoAi(level);
		testCompanionCombat(level);
		check("certification seed reproduces the shared flight trajectory", certificationFlight(level).equals(certificationFlight(level)));
		reject("unknown route fields", () -> FlightRouteRequest.parse("{\"dimension\":\"minecraft:overworld\",\"waypoints\":[{\"x\":20,\"y\":0,\"z\":0}],\"speed\":1}"));
		reject("missing waypoint coordinate", () -> FlightRouteRequest.parse("{\"dimension\":\"minecraft:overworld\",\"waypoints\":[{\"x\":20,\"z\":0}]}"));
		reject("string coordinates", () -> FlightRouteRequest.parse("{\"dimension\":\"minecraft:overworld\",\"waypoints\":[{\"x\":\"20\",\"y\":0,\"z\":0}]}"));
		check("JSON contract resolves current config defaults", FlightRouteRequest.parse("{\"dimension\":\"minecraft:overworld\",\"waypoints\":[{\"x\":20,\"y\":0,\"z\":0}]}").settings().maxAcceleration() > 0);
		System.out.println("FlightGoalTest: " + checks + " checks passed");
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

	private static void testActiveNoAi(TestLevel level) throws Exception {
		TestActor actor = actor(level, Vec3.ZERO);
		YoukaiFlightGoal goal = new YoukaiFlightGoal(actor);
		set(GeneralYoukaiEntity.class, actor, "flightGoal", goal);
		actor.attach(goal);
		goal.activate("running", new FlightRouteRequest(Level.OVERWORLD.location(), List.of(new Vec3(30, 0, 0)), SETTINGS));
		actor.wrappedFlight().start();
		goal.tick();
		check("wrapper starts actual flying movement", actor.wrappedFlight().isRunning() && actor.noGravity && actor.velocity.length() > 0);
		actor.noAi = true;
		goal.checkLifecycle();
		check("active NoAI stops wrapper without selector tick", !actor.wrappedFlight().isRunning());
		check("active NoAI restores gravity and stops drift", !actor.noGravity && actor.velocity.lengthSqr() == 0);
		actor.noAi = false;
		check("active NoAI does not restart old route", !goal.canUse() && status(goal, "route_status").equals("INTERRUPTED"));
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
		actor.setUUID(UUID.randomUUID());
		position(actor, position);
		set(Entity.class, actor, "dimensions", EntityDimensions.fixed(.6f, 1.8f));
		actor.nav = allocate(TestNavigation.class);
		actor.control = new MoveControl(actor);
		actor.sensing = new TestSensing(actor);
		actor.look = new LookControl(actor);
		set(Mob.class, actor, "goalSelector", new GoalSelector(() -> InactiveProfiler.INSTANCE));
		set(YoukaiEntity.class, actor, "targets", new EmptyTargets(actor));
		return actor;
	}

	private static void position(Entity actor, Vec3 point) throws Exception {
		set(Entity.class, actor, "position", point);
		actor.setBoundingBox(new AABB(point.x - .3, point.y, point.z - .3, point.x + .3, point.y + 1.8, point.z + .3));
	}

	private static void advance(YoukaiEntity actor) {
		actor.tickCount++;
		((TestLevel) actor.level()).gameTime++;
	}

	private static final class TestLevel extends ServerLevel {
		boolean blocked;
		boolean loaded = true;
		WorldBorder border;
		TestPlayer player;
		long gameTime;
		private TestLevel() { super(null, null, null, null, null, null, null, false, 0, null, false, null); }
		@Override public boolean hasChunk(int x, int z) { return loaded; }
		@Override public long getGameTime() { return gameTime; }
		@Override public boolean hasChunkAt(BlockPos pos) { return loaded; }
		@Override public Player getPlayerByUUID(UUID id) { return player != null && player.getUUID().equals(id) ? player : null; }
		@Override public void broadcastEntityEvent(Entity entity, byte event) {}
		@Override public void gameEvent(GameEvent event, Vec3 position, GameEvent.Context context) {}
		@Override public boolean isPositionEntityTicking(BlockPos pos) { return loaded; }
		@Override public boolean noCollision(Entity entity, AABB box) { return !blocked; }
		@Override public int getMinBuildHeight() { return -64; }
		@Override public int getHeight() { return 384; }
		@Override public WorldBorder getWorldBorder() { return border; }
	}

	private static final class TestNavigation extends GroundPathNavigation {
		int moveCalls;
		private TestNavigation() { super(null, null); }
		@Override public void stop() {}
		@Override public boolean isDone() { return true; }
		@Override public boolean moveTo(double x, double y, double z, double speed) { moveCalls++; return true; }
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
		boolean beaten, noAi, noGravity;
		private TestActor() { super(null, null); }
		@Override public Level level() { return testLevel; }
		@Override public boolean isAlive() { return true; }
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
		@Override public double getAttributeValue(Attribute attribute) { return 48; }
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
