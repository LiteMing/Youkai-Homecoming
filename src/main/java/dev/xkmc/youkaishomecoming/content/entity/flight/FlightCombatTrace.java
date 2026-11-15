package dev.xkmc.youkaishomecoming.content.entity.flight;

import dev.xkmc.youkaishomecoming.content.spell.pilot.debug.PilotDebugView;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** One temporary server-side flight trace. Only its observer receives geometry. */
public final class FlightCombatTrace {
	public static final int MAX_CANDIDATES = 64;

	private static final int SAMPLE_TICKS = 5;
	private final UUID observer;
	private final long endTick;
	private long nextSample;
	private Vec3 desired, issued, dodgeInput, dodgeOutput;
	private String motionBlock;
	private boolean dodgeAccepted;
	private PilotDebugView pilot;
	private final java.util.ArrayDeque<Vec3> trail = new java.util.ArrayDeque<>();
	private List<Vec3> failedRoute = List.of(), failedCandidate = List.of();
	private long failedUntil, candidateUntil;
	private Vec3 candidateHit;
	final int extraCandidates;
	final double horizontalJitter, verticalJitter;
	public record RouteShape(double near, double far, int intermediate, double temperature) {
		double sampleDistance(java.util.SplittableRandom random) { return near + random.nextDouble() * (far - near); }
		public List<Vec3> generate(FlightPath reference, Vec3 start, double distance, Vec3 side, double lateral, double vertical,
				java.util.SplittableRandom random) {
			Vec3 endpoint = reference.waypoint(reference.size() - 1);
			double span = start.distanceTo(endpoint);
			if (span < 1e-6) return List.of(endpoint);
			double scale = distance / span;
			var points = new ArrayList<Vec3>(intermediate + 1);
			for (int i = 1; i <= intermediate; i++) {
				double fraction = (double) i / (intermediate + 1);
				Vec3 base = reference.sample(reference.length() * fraction).position().subtract(start).scale(scale);
				double amplitude = temperature * Math.sin(Math.PI * fraction);
				points.add(start.add(base).add(side.scale(random.nextDouble(-1, 1) * lateral * amplitude))
						.add(0, random.nextDouble(-1, 1) * vertical * amplitude, 0));
			}
			points.add(start.add(endpoint.subtract(start).scale(scale)));
			return points;
		}
	}
	public RouteShape shape;
	private final List<FlightTraceToClient.Stroke> alternatives = new ArrayList<>();
	private int attempted, scored;
	public String obstruction;

	public FlightCombatTrace(ServerPlayer observer, LivingEntity actor, int seconds, int extraCandidates, double horizontalJitter, double verticalJitter) {
		this.extraCandidates = extraCandidates;
		this.horizontalJitter = horizontalJitter;
		this.verticalJitter = verticalJitter;
		this.observer = observer.getUUID();
		nextSample = actor.level().getGameTime();
		endTick = nextSample + seconds * 20L;
		YoukaisHomecoming.LOGGER.info("[YH flight] start actor={} observer={} dimension={} ticks={}",
				actor.getUUID(), this.observer, actor.level().dimension().location(), seconds * 20L);
	}

	@Nullable
	private ServerPlayer observer(LivingEntity actor) {
		if (!(actor.level() instanceof ServerLevel level)) return null;
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(observer);
		return player != null && player.level() == level ? player : null;
	}

	public boolean expired(LivingEntity actor) {
		return actor.level().getGameTime() >= endTick || observer(actor) == null || !actor.isAlive();
	}

	public boolean due(LivingEntity actor) { return actor.level().getGameTime() >= nextSample; }

	public void stop(LivingEntity actor) {
		ServerPlayer player = observer(actor);
		if (player != null) YoukaisHomecoming.HANDLER.toClientPlayer(FlightTraceToClient.clear(actor.getId()), player);
		YoukaisHomecoming.LOGGER.info("[YH flight] stop actor={} observer={}", actor.getUUID(), observer);
	}

	public void beginMovement() {
		desired = issued = dodgeInput = dodgeOutput = null;
		obstruction = motionBlock = null;
		dodgeAccepted = false;
		pilot = null;
	}

	public void rejected(FlightFollower follower, long tick) {
		if (follower != null) rejected(follower.traceCurve(), tick);
	}

	void rejected(List<Vec3> points, long tick) {
		if (points.size() < 2) return;
		failedRoute = points;
		failedUntil = tick + 60;
	}

	void candidate(FlightPath curve, Vec3 hit, long tick) {
		failedCandidate = new FlightFollower(curve, curve.sample(0).position(), FlightFollower.Pacing.ROUTE).traceCurve();
		candidateHit = hit;
		candidateUntil = tick + 60;
	}

	void beginPlan() {
		alternatives.clear();
		attempted = scored = 0;
	}

	void attempted() { attempted++; }

	void scored(FlightPath curve) {
		scored++;
		if (alternatives.size() >= MAX_CANDIDATES) return;
		var points = new ArrayList<Vec3>();
		for (int i = 0; i <= 24; i++) points.add(curve.sample(curve.length() * i / 24).position());
		alternatives.add(new FlightTraceToClient.Stroke(0x858898, points, false));
	}

	public void recordPosition(Vec3 position) {
		if (!trail.isEmpty() && trail.getLast().distanceToSqr(position) > 256) trail.clear();
		if (trail.size() == 60) trail.removeFirst();
		trail.addLast(position);
	}

	public void dodge(Vec3 preferred, Vec3 advised, boolean accepted, PilotDebugView view) {
		dodgeInput = preferred;
		dodgeOutput = advised;
		dodgeAccepted = accepted;
		pilot = view;
	}

	public void motion(Vec3 desired, Vec3 issued, @Nullable String blocked) {
		this.desired = desired;
		this.issued = issued;
		motionBlock = blocked;
	}

	public void hold(String reason) {
		issued = Vec3.ZERO;
		motionBlock = reason;
	}

	public void sample(LivingEntity actor, @Nullable LivingEntity target, Vec3 before, String intent, String status,
			boolean climbing, boolean ascentComplete, double wantedY, double climbY, String floor, String ceiling,
			@Nullable Vec3 destination, boolean combatPending, FlightAvoidance avoidance, boolean avoiding,
			@Nullable FlightFollower guide, boolean spellOwnsMovement, double lookAhead) {
		long tick = actor.level().getGameTime();
		nextSample = tick + SAMPLE_TICKS;
		Vec3 position = actor.position(), actual = position.subtract(before);
		Vec3 guidance = guide == null ? null : guide.guidancePosition(lookAhead);
		Vec3 detourFocus = avoiding ? avoidance.focus() : null;
		YoukaisHomecoming.LOGGER.info("[YH flight] t={} actor={} pos={} target={} targetPos={} dy={} intent={} state={} "
						+ "ground={} collisions={}/{} ascent={}/{} wantedY={} climbY={} floor={} above={} "
						+ "destination={} lookAhead={} detourFocus={} planner={}/{}/{} obstruction={} motionBlock={} "
						+ "desired={} issued={} actual={} speed={} dodge={}->{}, accepted={} threats={} dodgeSearch={}/{}",
				tick, actor.getUUID(), vector(position), target == null ? "-" : target.getUUID(),
				vector(target == null ? null : target.position()), target == null ? "-" : number(target.getY() - position.y),
				intent, status, actor.onGround(), actor.horizontalCollision, actor.verticalCollision, climbing, ascentComplete,
				number(wantedY), climbing || ascentComplete ? number(climbY) : "-", clear(floor), clear(ceiling),
				vector(destination), vector(guidance), vector(detourFocus), combatPending, avoidance.status(), avoidance.lastBudget(),
				clear(obstruction), clear(motionBlock), vector(desired), vector(issued), vector(actual), number(actual.length()),
				vector(dodgeInput), vector(dodgeOutput), dodgeAccepted, pilot == null ? 0 : pilot.threatCount,
				pilot != null && pilot.searchMode, pilot == null ? 0 : pilot.searchNodes);
		ServerPlayer viewer = observer(actor);
		if (viewer == null) return;
		var lines = new ArrayList<FlightTraceToClient.Stroke>();
		lines.addAll(alternatives);
		YoukaisHomecoming.LOGGER.info("[YH flight candidates] t={} actor={} extra={} jitterXZ={} jitterY={} attempted={} scored={}", tick, actor.getUUID(), extraCandidates, horizontalJitter, verticalJitter, attempted, scored);
		lines.add(new FlightTraceToClient.Stroke(0xF4FAFF, List.copyOf(trail), false));
		if (tick < failedUntil) lines.add(new FlightTraceToClient.Stroke(0xFF3030, failedRoute, false));
		if (tick < candidateUntil) {
			lines.add(new FlightTraceToClient.Stroke(0xDB7490, failedCandidate, false));
			lines.add(new FlightTraceToClient.Stroke(0xDB7490, List.of(candidateHit), true));
		}
		if (guide != null) {
			lines.add(new FlightTraceToClient.Stroke(0x639BFF, guide.traceCurve(), false));
			lines.add(new FlightTraceToClient.Stroke(0x639BFF, guide.traceWaypoints(), true));
		}
		if (avoiding && guide == null && !spellOwnsMovement) {
			lines.add(new FlightTraceToClient.Stroke(0x639BFF, avoidance.traceLine(position), false));
			lines.add(new FlightTraceToClient.Stroke(0xFF9B3D, avoidance.traceWaypoints(), true));
		}
		if (destination != null) lines.add(new FlightTraceToClient.Stroke(0xFFE86A, List.of(destination), true));
		if (guidance != null && !avoiding) lines.add(new FlightTraceToClient.Stroke(0xFFFFFF, List.of(guidance), true));
		if (pilot != null) {
			for (var trajectory : pilot.trajectories)
				lines.add(new FlightTraceToClient.Stroke(0x4DE6FF, trajectory, false));
		}
		addVector(lines, before, issued, 0x72FF54);
		if (dodgeOutput != null && dodgeOutput.distanceToSqr(dodgeInput) > 1.0e-8)
			addVector(lines, before, dodgeOutput, 0xFF36DF);
		YoukaisHomecoming.HANDLER.toClientPlayer(new FlightTraceToClient(actor.getId(), lines), viewer);
	}

	private static void addVector(List<FlightTraceToClient.Stroke> lines, Vec3 start, @Nullable Vec3 velocity, int color) {
		if (velocity != null && velocity.lengthSqr() > 1.0e-8)
			lines.add(new FlightTraceToClient.Stroke(color, List.of(start, start.add(velocity.scale(5))), false));
	}

	private static String clear(@Nullable String reason) { return reason == null ? "CLEAR" : reason; }
	private static String number(double value) { return String.format(Locale.ROOT, "%.3f", value); }
	private static String vector(@Nullable Vec3 value) {
		return value == null ? "-" : String.format(Locale.ROOT, "(%.3f,%.3f,%.3f)", value.x, value.y, value.z);
	}
}
