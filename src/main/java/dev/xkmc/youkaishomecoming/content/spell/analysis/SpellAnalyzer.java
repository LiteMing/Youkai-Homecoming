package dev.xkmc.youkaishomecoming.content.spell.analysis;

import dev.xkmc.youkaishomecoming.content.entity.danmaku.HitBehavior;
import dev.xkmc.youkaishomecoming.content.spell.action.BurstAction;
import dev.xkmc.youkaishomecoming.content.spell.action.ConfineTargetAction;
import dev.xkmc.youkaishomecoming.content.spell.action.BodyAction;
import dev.xkmc.youkaishomecoming.content.spell.action.DelayAction;
import dev.xkmc.youkaishomecoming.content.spell.action.PerformanceExemptAction;
import dev.xkmc.youkaishomecoming.content.spell.action.EraseEnemyDanmakuAction;
import dev.xkmc.youkaishomecoming.content.spell.action.FireDanmakuAction;
import dev.xkmc.youkaishomecoming.content.spell.action.FireLaserAction;
import dev.xkmc.youkaishomecoming.content.spell.action.FireTextDanmakuAction;
import dev.xkmc.youkaishomecoming.content.spell.action.FreezeOnTickAction;
import dev.xkmc.youkaishomecoming.content.spell.action.LegacyTickerAction;
import dev.xkmc.youkaishomecoming.content.spell.action.MarisaPatternAction;
import dev.xkmc.youkaishomecoming.content.spell.action.TrackActions;
import dev.xkmc.youkaishomecoming.content.spell.action.RunCommandAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SetEntityNbtAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SetInvulnerableAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SetSpellCircleAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SetSpellHealthAction;
import dev.xkmc.youkaishomecoming.content.spell.action.ShowSpellTitleAction;
import dev.xkmc.youkaishomecoming.content.spell.action.ShowSpellCardAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpawnShooterAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellActions;
import dev.xkmc.youkaishomecoming.content.spell.action.TeleportAction;
import dev.xkmc.youkaishomecoming.content.spell.action.TeleportRandomAction;
import dev.xkmc.youkaishomecoming.content.spell.action.YsmRenderAction;
import dev.xkmc.youkaishomecoming.content.spell.condition.SpellCondition;
import dev.xkmc.youkaishomecoming.content.spell.condition.SpellConditions;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfig;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfigs;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProviders;
import dev.xkmc.youkaishomecoming.content.spell.definition.OriginConfig;
import dev.xkmc.youkaishomecoming.content.spell.definition.PatternType;
import dev.xkmc.youkaishomecoming.content.spell.definition.PhaseDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.util.SpellTextResolver;
import dev.xkmc.youkaishomecoming.content.spell.definition.Transition;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Static analyzer for untrusted spell definitions (design doc §10, §11, §12).
 * <p>
 * Pipeline order matters (D9):
 * <ol>
 *   <li>structural eligibility scan (phase count / entry / key-id, legacy precheck);</li>
 *   <li>generic walk: nesting depth, string/expression length, lifetime/duration/health
 *   number fields, wide action count;</li>
 *   <li>semantic walk: capability collection, amplification math
 *   (repeat × burst × count × outer × shooter × hook), bounded NumberProvider analysis;</li>
 *   <li>finalize: profile-specific hard-limit checks and capability policy check.</li>
 * </ol>
 * Hard rejections throw {@link SpellAnalysisException} carrying diagnostics.
 * <p>
 * MARKET profile reproduces the historical SpellMarketValidator budget behavior
 * (including its error messages) so market imports do not regress.
 */
public final class SpellAnalyzer {

	private final SpellDefinition definition;
	private final SpellAnalysisProfile profile;
	private final SpellAnalysisLimits limits;
	/** Only non-spell counts share the current power with their dynamic budget. */
	@Nullable
	private final NumberBounds countCasterPower;

	// semantic counters
	private final EnumSet<SpellCapability> capabilities = EnumSet.noneOf(SpellCapability.class);
	private final List<SpellDiagnostic> diagnostics = new ArrayList<>();
	private final ArrayDeque<String> segments = new ArrayDeque<>();

	private int wideActions;
	private int actions;
	private long marketProjectiles;
	private long marketShooters;
	private long certShooters;
	private long certOneShotSpawns;
	private long certPerTickSpawns;
	private long certMaxDirectOneShotBurst;
	/** Sum of every one-shot hook batch across groups: batches created at different
	 * times can still expire on the same future tick (creation tick + lifetime), and
	 * without a full event scheduler we cannot prove exclusivity — fail closed by
	 * summing (acceptance review round 5, A3). */
	private long certPotentialOneShotDeferredBurst;
	/** Sum of every Delay body burst: equal delays fire in the same scheduled tick
	 * and cannot be proven exclusive (round 5, A1). */
	private long delayedBurstSum;
	private long certShooterTotalSpawns;
	private long certShooterTickSpawns;
	private long certRecurringShooterEntitySpawns;
	private long certShooterPeakAlive;
	private long certPeakShooters;
	/** Direct one-shot burst of each phase's on_enter/on_exit, for transition-edge
	 * summation: on_exit of the old phase and on_enter of the new phase run in the
	 * same doTransition tick (round 5, A2). */
	private final Map<ResourceLocation, Long> enterBurstByPhase = new HashMap<>();
	private final Map<ResourceLocation, Long> exitBurstByPhase = new HashMap<>();
	private long hookExecutionsOnce;
	/** Recurring hook executions already projected across the active window. */
	private long hookExecutionsRecurringTotal;
	/** Direct recurring spawn totals projected over the active certification window. */
	private long certRecurringSpawnTotal;
	private long certRecurringProjectileTicks;
	private long certRecurringPeakAlive;
	private long certOneShotProjectileTicks;
	private long lifetimeUpperMax;
	private long expressionOps;
	private long totalClientCues;
	private int maxClientCuesPerTick;
	private boolean inOneShotGroup;
	private long burstAccum;
	private int hookDepth;
	private String currentHookLabel = "";
	/** Number of event-driven callback executions that write each variable. */
	private final Map<String, Long> eventVariableExecutions = new HashMap<>();
	private final Map<String, Set<Double>> eventVariableValues = new HashMap<>();
	private final Map<String, Set<Double>> ordinaryVariableValues = new HashMap<>();
	private final Set<String> ordinaryVariableUnknown = new HashSet<>();

	/** Capabilities allowed beyond their default policy (draft op-node quota path). */
	private final java.util.Set<SpellCapability> extraAllowed;
	/** Explicitly authorized /yhdev path; certification limits still apply. */
	private final boolean operatorTest;
	/** Player casts filter capabilities at execution time, after shared structural/performance checks. */
	private final boolean runtimePermissionGate;
	@Nullable
	private Integer playerPermissionLevel;

	private SpellAnalyzer(SpellDefinition definition, SpellAnalysisProfile profile, SpellAnalysisLimits limits) {
		this(definition, profile, limits, java.util.Set.of());
	}

	private SpellAnalyzer(SpellDefinition definition, SpellAnalysisProfile profile, SpellAnalysisLimits limits,
						  java.util.Set<SpellCapability> extraAllowed) {
		this(definition, profile, limits, extraAllowed, false);
	}

	private SpellAnalyzer(SpellDefinition definition, SpellAnalysisProfile profile, SpellAnalysisLimits limits,
						  java.util.Set<SpellCapability> extraAllowed, boolean operatorTest) {
		this(definition, profile, limits, extraAllowed, operatorTest, null);
	}

	private SpellAnalyzer(SpellDefinition definition, SpellAnalysisProfile profile, SpellAnalysisLimits limits,
			java.util.Set<SpellCapability> extraAllowed, boolean operatorTest,
			@Nullable NumberBounds countCasterPower) {
		this(definition, profile, limits, extraAllowed, operatorTest, countCasterPower, false);
	}

	private SpellAnalyzer(SpellDefinition definition, SpellAnalysisProfile profile, SpellAnalysisLimits limits,
			java.util.Set<SpellCapability> extraAllowed, boolean operatorTest,
			@Nullable NumberBounds countCasterPower, boolean runtimePermissionGate) {
		this.definition = definition;
		this.profile = profile;
		this.limits = limits;
		this.extraAllowed = extraAllowed;
		this.operatorTest = operatorTest;
		this.countCasterPower = countCasterPower;
		this.runtimePermissionGate = runtimePermissionGate;
	}

	public static SpellAnalysis analyze(SpellDefinition definition) {
		return analyze(definition, SpellAnalysisProfile.CERTIFICATION);
	}

	public static SpellAnalysis analyze(SpellDefinition definition, SpellAnalysisProfile profile) {
		return analyze(definition, profile, profile == SpellAnalysisProfile.MARKET
				? SpellAnalysisLimits.market() : SpellAnalysisLimits.certification());
	}

	public static SpellAnalysis analyze(SpellDefinition definition, SpellAnalysisProfile profile, SpellAnalysisLimits limits) {
		return new SpellAnalyzer(definition, profile, limits).run();
	}

	/**
	 * Analyze with extra capabilities allowed despite their default policy.
	 * Used by the certification path when a draft card's op-node quota covers
	 * the definition's run_command count.
	 */
	public static SpellAnalysis analyze(SpellDefinition definition, SpellAnalysisProfile profile,
										SpellAnalysisLimits limits, java.util.Set<SpellCapability> extraAllowed) {
		return new SpellAnalyzer(definition, profile, limits, extraAllowed).run();
	}

	/** Certification-grade analysis with OP-only actions enabled for /yhdev. */
	public static SpellAnalysis analyzeOperatorTest(SpellDefinition definition, SpellAnalysisLimits limits) {
		return new SpellAnalyzer(definition, SpellAnalysisProfile.CERTIFICATION, limits,
				java.util.Set.of(), true).run();
	}

	/** Count bounds and the caller's non-spell ceiling must use the same power. */
	public static SpellAnalysis analyzeNonSpell(SpellDefinition definition, SpellAnalysisLimits limits, double power) {
		return analyzeNonSpell(definition, limits, power, java.util.Set.of());
	}

	/**
	 * Non-spell analysis with capability policy exceptions supplied by the cast
	 * boundary. Structural and performance limits remain unchanged; the runtime
	 * still filters capabilities the current player cannot execute.
	 */
	public static SpellAnalysis analyzeNonSpell(SpellDefinition definition, SpellAnalysisLimits limits, double power,
			java.util.Set<SpellCapability> allowedCapabilities) {
		return new SpellAnalyzer(definition, SpellAnalysisProfile.CERTIFICATION, limits,
				allowedCapabilities == null ? java.util.Set.of() : java.util.Set.copyOf(allowedCapabilities),
				false, NumberBounds.of(power)).run();
	}

	/**
	 * Shared cast analysis: use the same structure and performance rules as ordinary
	 * certification, with capabilities enforced by the player's runtime. A current
	 * Power is supplied only when the caller's per-tick budget depends on it.
	 */
	public static SpellAnalysis analyzePlayerCast(SpellDefinition definition, SpellAnalysisLimits limits,
			@Nullable Double power) {
		return new SpellAnalyzer(definition, SpellAnalysisProfile.CERTIFICATION, limits,
				Set.of(), false, power == null ? null : NumberBounds.of(power), true).run();
	}

	/** Project only output that the player can execute, using the same gate as SpellContext. */
	public static SpellAnalysis analyzePlayerCast(SpellDefinition definition, SpellAnalysisLimits limits,
			double power, int permissionLevel) {
		SpellAnalyzer analyzer = new SpellAnalyzer(definition, SpellAnalysisProfile.CERTIFICATION, limits,
				Set.of(), false, NumberBounds.of(power), true);
		analyzer.playerPermissionLevel = SpellPermissionService.clamp(permissionLevel);
		return analyzer.run();
	}

	/**
	 * Certification projection for editor feedback. Structural and bounded-value
	 * checks remain active, while the four configurable performance ceilings and
	 * shooter count are relaxed so the UI can display an over-budget value instead
	 * of losing the projection at the point where it matters most.
	 */
	public static SpellAnalysis analyzePreview(SpellDefinition definition, SpellAnalysisLimits configuredLimits) {
		return analyzePreview(definition, configuredLimits, null);
	}

	public static SpellAnalysis analyzeNonSpellPreview(SpellDefinition definition,
			SpellAnalysisLimits configuredLimits, double power) {
		return analyzePreview(definition, configuredLimits, NumberBounds.of(power));
	}

	private static SpellAnalysis analyzePreview(SpellDefinition definition, SpellAnalysisLimits configuredLimits,
			@Nullable NumberBounds countCasterPower) {
		SpellAnalysisLimits previewLimits = new SpellAnalysisLimits(
				configuredLimits.maxPhases(), configuredLimits.maxActions(), configuredLimits.maxDepth(),
				configuredLimits.maxRepeat(), Long.MAX_VALUE, Integer.MAX_VALUE,
				configuredLimits.maxLifetime(), configuredLimits.maxExpressionLength(),
				Integer.MAX_VALUE, Integer.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE,
				configuredLimits.maxHitsPerProjectile(), configuredLimits.certificationWindowTicks());
		return new SpellAnalyzer(definition, SpellAnalysisProfile.CERTIFICATION, previewLimits,
				java.util.Set.of(), true, countCasterPower).run();
	}

	// ------------------------------------------------------------------ pipeline

	private SpellAnalysis run() {
		checkStructural();
		if (profile == SpellAnalysisProfile.CERTIFICATION && SpellEligibility.hasLegacyTicker(definition)) {
			throw rejected("legacy_ticker", "LegacyTickerAction definitions cannot be serialized or certified (D9 precheck)");
		}
		genericWalk(definition, 0);
		for (var entry : definition.phases.entrySet()) {
			push("phase/" + entry.getKey());
			PhaseDefinition phase = entry.getValue();
			validateTracks(phase);
			enterBurstByPhase.put(entry.getKey(), walkList("on_enter", phase.onEnter, false, 1, GroupKind.ROOT));
			walkList("on_tick", phase.onTick, true, 1, GroupKind.ROOT);
			exitBurstByPhase.put(entry.getKey(), walkList("on_exit", phase.onExit, false, 1, GroupKind.ROOT));
			if (!phase.onDamage.isEmpty()) {
				addCap(SpellCapability.BOSS_ON_DAMAGE);
			}
			if (allowsPlayerCapability(SpellCapability.BOSS_ON_DAMAGE)) {
				walkList("on_damage", phase.onDamage, false, 1, GroupKind.ROOT);
			}
			checkTransitions(phase);
			pop();
		}
		detectPhaseCycles();
		rejectCyclicPhaseSpawns();
		return finish();
	}

	/** Syntax and scope only. Raw drafts must not depend on server permissions or budget. */
	public static void validateWiring(SpellDefinition definition) {
		var validator = new SpellAnalyzer(definition, SpellAnalysisProfile.CERTIFICATION, SpellAnalysisLimits.certificationDefaults());
		for (var phase : definition.phases.values()) validator.validateTracks(phase);
	}

	private void validateTracks(PhaseDefinition phase) {
		var names = new java.util.HashSet<String>();
		for (var action : phase.onTick) {
			if (action instanceof TrackActions.Track t && (t.name().isBlank() || !names.add(t.name())))
				throw rejected("invalid_track", "Expected a unique non-empty on_tick track name: " + t.name());
		}
		validateTrackList(phase.onTick, names, true, null, false);
		validateTrackList(phase.onEnter, names, false, null, false);
		validateTrackList(phase.onExit, names, false, null, false);
		validateTrackList(phase.onDamage, names, false, null, false);
	}

	public static boolean synchronousBody(SpellAction action) {
		return action instanceof SpellActions.SequenceAction || action instanceof SpellActions.RepeatAction
				|| action instanceof SpellActions.ConditionalAction || action instanceof PerformanceExemptAction
				|| action instanceof BurstAction burst && burst.interval() == 0;
	}

	/** Include conditional outputs: a previous tick may have initialized them. */
	public static java.util.Set<String> vectorNames(TrackActions.Track track) {
		var names = new java.util.LinkedHashSet<>(TrackActions.BUILTIN_VECTORS);
		collectVectors(track.body(), names);
		return names;
	}

	private static void collectVectors(List<SpellAction> body, java.util.Set<String> names) {
		for (var action : body) {
			if (action instanceof TrackActions.Vector v) names.add(v.out());
			if (synchronousBody(action) || action instanceof TrackActions.Orbit)
				collectVectors(containerChildrenIncludingHooks(action), names);
		}
	}

	private void requireVector(java.util.Set<String> vectors, String key) {
		if (vectors == null || key.isBlank() || !vectors.contains(key))
			throw rejected("invalid_track", "Unknown track vector: " + key);
	}

	private void formula(String field, String expression) {
		if (!MoverConfigs.validFormula(expression))
			throw rejected("invalid_mover", "Invalid formula at " + field + ": " + expression);
	}

	private void validateMover(MoverConfig config, String field, boolean layered, java.util.Set<String> vectors) {
		var m = config.motion();
		if (m instanceof MoverConfigs.FormulaMoverConfig f) {
			if (!List.of("world", "local", "base").contains(f.space()))
				throw rejected("invalid_mover", "Unknown " + field + ".space: " + f.space());
			if (!List.of("none", "forward", "velocity", "target", "caster_to_target", "fixed").contains(f.aim()))
				throw rejected("invalid_mover", "Unknown " + field + ".aim: " + f.aim());
			formula(field + ".x", f.x());
			formula(field + ".y", f.y());
			formula(field + ".z", f.z());
		} else if (m instanceof MoverConfigs.OrbitalMoverConfig o) {
			if (!List.of("cross", "launch", "horizontal").contains(o.plane()))
				throw rejected("invalid_mover", "Unknown " + field + ".plane: " + o.plane());
			formula(field + ".radius", o.radius());
			formula(field + ".drift", o.drift());
		} else if (m instanceof MoverConfigs.TracingConfig t) {
			if (layered) throw rejected("invalid_mover", "Tracking requires the whole projectile at " + field);
			formula(field + ".offset_x", t.offsetX());
			formula(field + ".offset_y", t.offsetY());
			formula(field + ".offset_z", t.offsetZ());
		} else if (m instanceof MoverConfigs.AccelerationConfig a) {
			a.vector().ifPresent(key -> requireVector(vectors, key));
			if (!List.of("world", "local").contains(a.space().orElse("world")))
				throw rejected("invalid_mover", "Unknown " + field + ".space");
		} else if (m instanceof MoverConfigs.LayeredMoverConfig group) {
			for (int i = 0; i < group.layers().size(); i++)
				validateMover(group.layers().get(i), field + ".layers[" + i + "]", true, vectors);
		} else if (m instanceof MoverConfigs.CompositeMoverConfig group) {
			for (int i = 0; i < group.segments().size(); i++)
				validateMover(group.segments().get(i).mover(), field + ".segments[" + i + "].mover", layered, vectors);
		}
	}

	private void validateInputs(SpellAction action, java.util.Set<String> vectors) {
		Optional<MoverConfig> mover = Optional.empty();
		if (action instanceof FireDanmakuAction fire) {
			mover = fire.mover();
			fire.launchVectors().ifPresent(v -> {
				requireVector(vectors, v.position());
				requireVector(vectors, v.velocity());
			});
		} else if (action instanceof FireLaserAction laser) {
			mover = laser.mover();
			if (laser.delayedV0().isPresent() != laser.delayedV1().isPresent()
					|| laser.delayedV0().isPresent() && mover.isPresent())
				throw rejected("invalid_mover", "Set both delayed_v0 and delayed_v1, or use mover exclusively");
			validateTiming(laser.setupPrepare(), laser.setupStart(), laser.setupEnd());
		} else if (action instanceof FireTextDanmakuAction text) {
			mover = text.mover();
			validateTiming(text.setupPrepare(), text.setupStart(), text.setupEnd());
		} else if (action instanceof SpawnShooterAction shooter) mover = shooter.mover();
		else if (action instanceof TrackActions.Vector v) {
			if (v.out().isBlank() || TrackActions.readOnlyVector(v.out()))
				throw rejected("invalid_track", "Invalid track output: " + v.out());
			requireVector(vectors, v.source());
			if (v.operation() == TrackActions.Operation.ADD || v.operation() == TrackActions.Operation.APPROACH)
				requireVector(vectors, v.other());
		} else if (action instanceof TrackActions.Laser laser) {
			requireVector(vectors, laser.position());
			requireVector(vectors, laser.direction());
		} else if (action instanceof TrackActions.Velocity v) requireVector(vectors, v.direction());
		else if (action instanceof TrackActions.Orbit orbit) requireVector(vectors, orbit.direction());
		mover.ifPresent(m -> validateMover(m, "mover", false, vectors));
	}

	private void validateTiming(int prepare, int expand, int fade) {
		if (dev.xkmc.youkaishomecoming.content.spell.action.LaserTiming.total(1, prepare, expand, fade) < 0)
			throw rejected("invalid_laser_time", "Invalid setup_prepare, setup_start or setup_end");
	}

	private void validateTrackList(List<SpellAction> actions, java.util.Set<String> names,
			boolean top, java.util.Set<String> vectors, boolean emitter) {
		boolean local = vectors != null;
		for (var action : actions) {
			if (action instanceof SpellActions.DisabledAction) continue;
			if (action instanceof TrackActions.Track t) {
				if (!top) throw rejected("invalid_track", "Track must be a top-level on_tick declaration: " + t.name());
				validateTrackList(t.body(), names, false, vectorNames(t), false);
			} else if (action instanceof TrackActions.Start start) {
				if (local || !names.contains(start.name()))
					throw rejected("invalid_track", "Expected a start outside the track and a matching declaration: " + start.name());
			} else if (!local && action instanceof TrackActions) {
				throw rejected("invalid_track", "Track operation outside a track body: " + action.getClass().getSimpleName());
			} else if (action instanceof TrackActions.Orbit orbit) {
				if (emitter) throw rejected("invalid_track", "An orbit emitter cannot contain another emitter");
				validateInputs(orbit, vectors);
				validateTrackList(orbit.body(), names, false, vectors, true);
			} else {
				validateInputs(action, vectors);
				boolean inline = synchronousBody(action);
				var children = containerChildrenIncludingHooks(action);
				if (!children.isEmpty()) validateTrackList(children, names, false, inline ? vectors : null, inline && emitter);
			}
		}
	}

	private void checkStructural() {
		if (definition.phases.isEmpty() || definition.phases.size() > limits.maxPhases()) {
			throw new SpellAnalysisException("Spell phase count must be between 1 and " + limits.maxPhases());
		}
		if (!definition.phases.containsKey(definition.entryPhase)) {
			throw new SpellAnalysisException("Entry phase is not present in phases: " + definition.entryPhase);
		}
		definition.phases.forEach((id, phase) -> {
			if (!id.equals(phase.id)) {
				throw new SpellAnalysisException("Phase key/id mismatch: " + id + " != " + phase.id);
			}
		});
	}

	/**
	 * Legacy precheck lives in {@link SpellEligibility} — the single shared recursive
	 * scan (D9). It is implemented with instanceof only: calling
	 * SpellDefinition.hasLegacyTicker() would initialize the CODEC chain
	 * (SpellActions → YHDanmaku), which is not safe outside FML.
	 */
	private void checkTransitions(PhaseDefinition phase) {
		if (profile != SpellAnalysisProfile.CERTIFICATION) return;
		for (Transition transition : phase.transitions) {
			if (!definition.phases.containsKey(transition.targetPhase())) {
				throw rejected("missing_transition_target",
						"Transition target phase missing: " + transition.targetPhase());
			}
		}
	}

	/** Phase cycles are normal (certification Runtime loops a spell; design §5.4), reported as INFO only. */
	/**
	 * Phase cycles are normal for certification Runtime loops (design §5.4), reported
	 * as INFO only. Cyclic membership is computed per node via reachability:
	 * O(V x (V+E)) with ≤64 phases — a back-edge path walk misses SCC members joined
	 * through cross edges (acceptance review round 7).
	 */
	private void detectPhaseCycles() {
		if (profile != SpellAnalysisProfile.CERTIFICATION) return;
		for (ResourceLocation id : definition.phases.keySet()) {
			if (canReachSelf(id)) {
				cyclicPhases.add(id);
				diagnostics.add(SpellDiagnostic.info("phase_cycle", "phase/" + id,
						"Phase transition cycle detected: " + id));
			}
		}
	}

	private final Set<ResourceLocation> cyclicPhases = new HashSet<>();

	/** True when any transition path from start leads back to start. */
	private boolean canReachSelf(ResourceLocation start) {
		PhaseDefinition phase = definition.phases.get(start);
		if (phase == null) return false;
		Set<ResourceLocation> visited = new HashSet<>();
		for (Transition transition : phase.transitions) {
			if (canReach(transition.targetPhase(), start, visited)) return true;
		}
		return false;
	}

	private boolean canReach(ResourceLocation from, ResourceLocation target, Set<ResourceLocation> visited) {
		if (from.equals(target)) return true;
		if (!visited.add(from)) return false;
		PhaseDefinition phase = definition.phases.get(from);
		if (phase == null) return false;
		for (Transition transition : phase.transitions) {
			if (canReach(transition.targetPhase(), target, visited)) return true;
		}
		return false;
	}

	/**
	 * Cyclic phases re-run on_enter/on_exit on every transition tick; the one-shot
	 * accounting would understate their spawn totals, hook executions, shooter
	 * cohorts and peaks. Without a full scheduler we cannot recur-cycle them
	 * accurately, so certification fails closed (acceptance review round 7, plan B):
	 * a cycle whose on_enter/on_exit produces projectiles is rejected with an
	 * explicit diagnostic; pure on_tick cycles and spawn-free enter/exit pass.
	 */
	private void rejectCyclicPhaseSpawns() {
		if (profile != SpellAnalysisProfile.CERTIFICATION) return;
		for (ResourceLocation id : cyclicPhases) {
			PhaseDefinition phase = definition.phases.get(id);
			if (phase != null && (actionsProduceSpawns(phase.onEnter) || actionsProduceSpawns(phase.onExit))) {
				throw rejected("cyclic_phase_spawn",
						"Cyclic phase " + id + " spawns projectiles from on_enter/on_exit; move spawning into on_tick");
			}
		}
	}

	private static boolean actionsProduceSpawns(List<SpellAction> actions) {
		for (SpellAction action : actions) {
			if (actionProducesSpawns(action)) return true;
		}
		return false;
	}

	private static boolean actionProducesSpawns(SpellAction action) {
		if (action instanceof FireDanmakuAction
				|| action instanceof FireLaserAction
				|| action instanceof FireTextDanmakuAction
				|| action instanceof SpawnShooterAction
				|| action instanceof DelayAction || action instanceof TrackActions.Start
				|| action instanceof TrackActions.Laser) {
			return true;
		}
		if (action instanceof SpellActions.ConditionalAction c) {
			return actionsProduceSpawns(c.ifTrue()) || actionsProduceSpawns(c.ifFalse());
		}
		if (action instanceof SpellActions.SequenceAction s) return actionsProduceSpawns(s.actions());
		if (action instanceof SpellActions.RepeatAction r) return actionsProduceSpawns(r.body());
		if (action instanceof BurstAction b) return actionsProduceSpawns(b.body());
		// PerformanceExemptAction emissions are intentionally outside this budget check.
		// DisabledAction never executes: its contents do not spawn
		return false;
	}

	// ------------------------------------------------------------ generic walk

	private void genericWalk(Object node, int depth) {
		if (node == null) return;
		if (depth > limits.maxDepth()) {
			throw new SpellAnalysisException("Spell nesting exceeds " + limits.maxDepth());
		}
		Class<?> clazz = node.getClass();
		if (clazz == String.class) {
			if (((String) node).length() > limits.maxExpressionLength()) {
				throw new SpellAnalysisException("Spell string/expression exceeds " + limits.maxExpressionLength() + " characters");
			}
			return;
		}
		if (node instanceof Optional<?> opt) {
			if (opt.isPresent()) genericWalk(opt.get(), depth + 1);
			return;
		}
		if (node instanceof List<?> list) {
			for (Object child : list) genericWalk(child, depth + 1);
			return;
		}
		if (node instanceof Map<?, ?> map) {
			for (var entry : map.entrySet()) {
				genericWalk(entry.getKey(), depth + 1);
				genericWalk(entry.getValue(), depth + 1);
			}
			return;
		}
		if (node instanceof Number || node instanceof Boolean || clazz.isEnum()) return;
		if (node instanceof LegacyTickerAction) return; // runtime-only factory/card, never walk
		if (node instanceof SpellAction) wideActions++;
		if (node instanceof PerformanceExemptAction exempt) {
			boolean previous = performanceExempt;
			performanceExempt = true;
			try {
				genericWalk(exempt.body(), depth + 1);
			} finally {
				performanceExempt = previous;
			}
			return;
		}
		if (node instanceof NumberProvider p) {
			expressionOps++;
			// historical market counting only counted JSON objects with a "type" key;
			// bare numeric literals decode to Constant and must NOT inflate the action
			// budget (acceptance review issue 1b)
			if (!(p instanceof NumberProviders.Constant)) wideActions++;
		}
		if (node instanceof SpellCondition || node instanceof MoverConfig) wideActions++;
		// only walk mod-owned data types; registries/RLs/Components are opaque
		if (!clazz.getName().startsWith("dev.xkmc.youkaishomecoming")) return;
		for (Field field : clazz.getDeclaredFields()) {
			if (Modifier.isStatic(field.getModifiers())) continue;
			field.setAccessible(true);
			Object value;
			try {
				value = field.get(node);
			} catch (IllegalAccessException e) {
				continue;
			}
			if (!performanceExempt && value instanceof Number n && isLifetimeField(field.getName())
					&& n.doubleValue() > limits.maxLifetime()) {
				throw new SpellAnalysisException(field.getName() + " exceeds " + limits.maxLifetime());
			}
			genericWalk(value, depth + 1);
		}
	}

	private static boolean isLifetimeField(String name) {
		return name.equals("lifetime") || name.equals("duration") || name.equals("health");
	}

	// ------------------------------------------------------------ semantic walk

	/**
	 * Execution-group aware list walk. A "group" is one server tick in which the
	 * listed actions run together:
	 * <ul>
	 *   <li>phase root lists (on_enter/on_tick/on_exit/on_damage) start a new group;</li>
	 *   <li>immediate containers (Sequence/Repeat/Burst/Conditional/Disabled bodies)
	 *   inherit the current group — lexical nesting is NOT a runtime time boundary;</li>
	 *   <li>Delay bodies start a new group (they fire at a later tick);</li>
	 *   <li>hook callbacks inherit the group for spawn accounting (their batches are
	 *   aggregated globally for the deferred burst instead).</li>
	 * </ul>
	 * Returns the committed direct-spawn burst of a new one-shot group (0 otherwise),
	 * used for phase enter/exit and delay burst accounting (round 5/6).
	 * <p>
	 * Group kinds (round 6): ROOT groups (phase on_enter/on_exit/on_damage) commit to
	 * the direct one-shot bucket; DELAY groups commit to the delay bucket only (their
	 * burst must not inflate the direct maximum, otherwise the final sum would double
	 * count the largest delay — acceptance review round 5, bucket boundary).
	 */
	private boolean performanceExempt;

	private long walkList(String label, List<SpellAction> list, boolean perTick, long mult, GroupKind kind) {
		long window = profile == SpellAnalysisProfile.CERTIFICATION ? limits.certificationWindowTicks() : 1;
		return walkList(label, list, perTick ? TickProjection.every(window) : TickProjection.ONE_SHOT,
				mult, kind);
	}

	private long walkList(String label, List<SpellAction> list, TickProjection projection, long mult, GroupKind kind) {
		boolean startsGroup = !projection.recurring() && kind != GroupKind.NONE;
		long savedBurst = 0;
		boolean savedInGroup = inOneShotGroup;
		long committed = 0;
		if (startsGroup) {
			savedBurst = burstAccum;
			burstAccum = 0;
			inOneShotGroup = true;
		}
		push(label);
		int index = 0;
		for (SpellAction action : list) {
			push(Integer.toString(index));
			walkAction(action, projection, mult, false);
			pop();
			index++;
		}
		pop();
		if (startsGroup) {
			if (kind == GroupKind.ROOT && burstAccum > certMaxDirectOneShotBurst) {
				certMaxDirectOneShotBurst = burstAccum;
			}
			committed = burstAccum;
			burstAccum = savedBurst;
			inOneShotGroup = savedInGroup;
		}
		return committed;
	}

	/** Number of phase ticks matching {@code phaseTick % interval == offset}. */
	private static long periodicTicks(long window, int interval, int offset) {
		if (window <= 0 || interval <= 0 || offset < 0 || offset >= interval) return 0;
		if (offset >= window) return 0;
		return 1 + (window - 1 - offset) / interval;
	}

	private record TickProjection(boolean recurring, long executions, int period) {
		private static final TickProjection ONE_SHOT = new TickProjection(false, 0, 0);

		private static TickProjection every(long executions) {
			return new TickProjection(true, Math.max(0, executions), 1);
		}

		private TickProjection with(long executions, int period) {
			return new TickProjection(recurring, Math.max(0, executions), Math.max(1, period));
		}
	}

	private TickProjection conditionalProjection(SpellCondition condition, List<SpellAction> trueActions,
			TickProjection parent, boolean trueBranch) {
		if (!parent.recurring() || profile != SpellAnalysisProfile.CERTIFICATION) return parent;
		if (condition instanceof SpellConditions.TickInterval interval) {
			long matches = periodicTicks(limits.certificationWindowTicks(), interval.interval(), interval.offset());
			// A nested condition may already describe a subset of the window.  Its exact
			// intersection with another interval is not statically known, so clamp to the
			// parent count and keep the false branch fail-closed.
			matches = Math.min(matches, parent.executions());
			return trueBranch
					? parent.with(matches, Math.max(1, interval.interval()))
					: parent.with(parent.executions() - matches, 1);
		}
		if (hookDepth == 0) {
			VariablePredicate predicate = variablePredicate(condition);
			if (predicate != null) {
				Long eventExecutions = eventVariableExecutions.get(predicate.key());
				if (eventExecutions != null && eventExecutions > 0
						&& predicate.opMatchesKnownValue(eventVariableValues.get(predicate.key()))
						&& !ordinaryVariableUnknown.contains(predicate.key())
						&& !predicate.opMatchesKnownValue(ordinaryVariableValues.get(predicate.key()))
						&& !predicate.matches(0)
						&& trueBranchConsumesLatch(trueActions, predicate)) {
					return trueBranch ? parent.with(eventExecutions, 1) : parent.with(parent.executions(), 1);
				}
			}
		}
		return parent;
	}

	private record VariablePredicate(String key, String op, double value) {
		private boolean matches(double candidate) {
			return switch (op) {
				case "=", "==" -> Math.abs(candidate - value) < 1e-9;
				case "!=" -> Math.abs(candidate - value) >= 1e-9;
				case "<" -> candidate < value;
				case "<=" -> candidate <= value;
				case ">" -> candidate > value;
				case ">=" -> candidate >= value;
				default -> false;
			};
		}

		private boolean opMatchesKnownValue(Set<Double> knownValues) {
			if (knownValues == null || knownValues.isEmpty()) return false;
			return knownValues.stream().anyMatch(this::matches);
		}
	}

	private static VariablePredicate variablePredicate(SpellCondition condition) {
		if (condition instanceof SpellConditions.VariableCheck check) {
			return new VariablePredicate(check.key(), check.op(), check.value());
		}
		if (condition instanceof SpellConditions.CompareNumbers compare
				&& compare.left() instanceof NumberProviders.Variable variable
				&& compare.right() instanceof NumberProviders.Constant constant) {
			return new VariablePredicate(variable.key(), compare.op(), constant.value());
		}
		return null;
	}

	private static boolean trueBranchConsumesLatch(List<SpellAction> actions, VariablePredicate predicate) {
		for (int i = actions.size() - 1; i >= 0; i--) {
			SpellAction action = actions.get(i);
			if (!mayWriteVariable(action, predicate.key())) continue;
			return action instanceof SpellActions.SetVariable set
					&& set.value() instanceof NumberProviders.Constant constant
					&& !predicate.matches(constant.value());
		}
		return false;
	}

	private static boolean mayWriteVariable(SpellAction action, String key) {
		if (action instanceof SpellActions.DisabledAction) return false;
		if (action instanceof SpellActions.SetVariable set) return set.key().equals(key);
		if (action instanceof SpellActions.AddVariable add) return add.key().equals(key);
		for (SpellAction child : containerChildrenIncludingHooks(action)) {
			if (mayWriteVariable(child, key)) return true;
		}
		return false;
	}

	private enum GroupKind {
		NONE, ROOT, DELAY
	}

	private void walkAction(SpellAction action, TickProjection projection, long mult, boolean insideDisabled) {
		if (action instanceof SpellActions.DisabledAction disabled) {
			// Disabled nodes never execute: no budgets, no capabilities (cert).
			// Market keeps its historical behavior of rejecting banned actions
			// anywhere in the JSON, including inside disabled subtrees.
			if (profile == SpellAnalysisProfile.MARKET) {
				walkAction(disabled.inner(), projection, mult, true);
			}
			return;
		}
		if (playerPermissionLevel != null && !(action instanceof SpellActions.BrokenAction)
				&& !SpellCapabilityPolicies.allowsAction(action, playerPermissionLevel)) {
			if (action instanceof SpellActions.ConditionalAction conditional && playerPermissionLevel > 0) {
				walkList("if_false", conditional.ifFalse(), projection, mult, GroupKind.NONE);
			}
			return;
		}
		if (insideDisabled) {
			if (isMarketBanned(action)) {
				throw banned(bannedTypeName(action));
			}
			for (SpellAction child : containerChildrenIncludingHooks(action)) {
				walkAction(child, projection, mult, true);
			}
			return;
		}
		actions++;
		if (actions > limits.maxActions()) {
			throw new SpellAnalysisException("Spell contains too many actions: " + actions);
		}
		// Keep capability classification identical to the editor's node counter,
		// including provider- and condition-based EXP/OP rules.
		SpecialNodeCounter.capabilities(action).forEach(this::addCap);
		recordClientCue(action, projection, mult);
		boolean handled = true;
		if (action instanceof FireDanmakuAction a) {
			handleFire(a, projection, mult);
		} else if (action instanceof FireLaserAction a) {
			handleLaser(a, projection, mult);
		} else if (action instanceof FireTextDanmakuAction a) {
			handleText(a, projection, mult);
		} else if (action instanceof SpawnShooterAction a) {
			handleShooter(a, projection, mult);
		} else if (action instanceof PerformanceExemptAction a) {
			boolean previous = performanceExempt;
			performanceExempt = true;
			try {
				walkList("body", a.body(), projection, mult, GroupKind.NONE);
			} finally {
				performanceExempt = previous;
			}
		} else if (action instanceof SpellActions.RepeatAction a) {
			long count = boundCount(a.count(), "repeat count");
			walkList("body", a.body(), projection, satMul(mult, count), GroupKind.NONE);
		} else if (action instanceof BurstAction a) {
			// conservative: all waves counted within the same tick accounting
			walkList("body", a.body(), projection, satMul(mult, a.waves()), GroupKind.NONE);
		} else if (action instanceof DelayAction a) {
			if (profile == SpellAnalysisProfile.CERTIFICATION
					&& !NumberBounds.resolve(a.delayTicks()).bounded()) {
				diagnostics.add(SpellDiagnostic.warning("unbounded_delay", path(),
						"delay_ticks cannot be bounded statically"));
			}
			// equal delays run in the same scheduled tick; without a full scheduler we
			// cannot prove exclusivity, so delay groups are SUMMED (round 5, A1)
			String prevHook = currentHookLabel;
			// Crossing a positive delay boundary clears the hit context label
			NumberBounds b = NumberBounds.resolve(a.delayTicks());
			if (!b.bounded() || b.max() > 0) {
				currentHookLabel = "";
			}
			try {
				delayedBurstSum = satAdd(delayedBurstSum, walkList("body", a.body(), projection, mult, GroupKind.DELAY));
			} finally {
				currentHookLabel = prevHook;
			}
		} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.HoldSourceAction a) {
			NumberBounds bounds = NumberBounds.resolve(a.duration());
			if (profile == SpellAnalysisProfile.CERTIFICATION) {
				if (!"on_hit_block".equals(currentHookLabel) && !"on_hit_entity".equals(currentHookLabel)) {
					throw rejected("invalid_hit_control",
							"HoldSourceAction may only be placed inside on_hit callbacks");
				}
				if (!bounds.bounded()) {
					throw rejected("unbounded_hit_hold",
							"Hold duration inside an on-hit callback must have a finite upper bound");
				}
				if (bounds.max() > 200) {
					throw rejected("hit_hold_too_long",
							"Hold duration inside an on-hit callback exceeds maximum limit of 200 ticks: " + (int) bounds.max());
				}
			}
			delayedBurstSum = satAdd(delayedBurstSum, walkList("on_release", a.onRelease(), projection, mult, GroupKind.DELAY));
		} else if (action instanceof SpellActions.ConditionalAction a) {
			TickProjection trueProjection = conditionalProjection(a.condition(), a.ifTrue(), projection, true);
			TickProjection falseProjection = conditionalProjection(a.condition(), a.ifTrue(), projection, false);
			walkList("if_true", a.ifTrue(), trueProjection, mult, GroupKind.NONE);
			walkList("if_false", a.ifFalse(), falseProjection, mult, GroupKind.NONE);
		} else if (action instanceof SpellActions.SequenceAction a) {
			walkList("actions", a.actions(), projection, mult, GroupKind.NONE);
		} else if (action instanceof TeleportAction || action instanceof TeleportRandomAction) {
			addCap(SpellCapability.TELEPORT);
		} else if (action instanceof ConfineTargetAction) {
			addCap(SpellCapability.CONFINED_TARGET);
		} else if (action instanceof EraseEnemyDanmakuAction) {
			addCap(SpellCapability.ERASE_ENEMY_DANMAKU);
		} else if (action instanceof SpellActions.ClearScreen) {
			addCap(SpellCapability.CLEAR_SCREEN);
		} else if (action instanceof SetEntityNbtAction) {
			addCap(SpellCapability.SET_ENTITY_NBT);
		} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.SetDanmakuProtectionAction) {
			addCap(SpellCapability.SET_DANMAKU_PROTECTION);
		} else if (action instanceof SetInvulnerableAction) {
			addCap(SpellCapability.SET_INVULNERABLE);
		} else if (action instanceof FreezeOnTickAction) {
			addCap(SpellCapability.FREEZE_ON_TICK);
		} else if (action instanceof SpellActions.ForcePhase) {
			checkMarketBanned(action);
			addCap(SpellCapability.FORCE_PHASE);
		} else if (action instanceof SpellActions.ForceSpell) {
			checkMarketBanned(action);
			addCap(SpellCapability.FORCE_SPELL);
		} else if (action instanceof SpellActions.FireSpell) {
			checkMarketBanned(action);
			addCap(SpellCapability.FIRE_SPELL);
		} else if (action instanceof RunCommandAction) {
			checkMarketBanned(action);
			addCap(SpellCapability.RUN_COMMAND);
		} else if (action instanceof SetSpellHealthAction) {
			// CertificationService validates the complete health graph before this
			// analyzer runs. Completion targets stored inside this declaration are
			// plan data, not free-form force_phase/force_spell capabilities.
			handled = true;
		} else if (action instanceof SetSpellCircleAction) {
			addCap(SpellCapability.SET_SPELL_CIRCLE);
		} else if (action instanceof ShowSpellTitleAction) {
			addCap(SpellCapability.SHOW_SPELL_TITLE);
		} else if (action instanceof ShowSpellCardAction) {
			addCap(SpellCapability.SHOW_SPELL_CARD);
		} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction) {
			// Camera shake is a presentation cue; server-side sink still enforces runtime limits.
			handled = true;
		} else if (action instanceof YsmRenderAction) {
			addCap(SpellCapability.YSM_RENDER);
		} else if (action instanceof TrackActions.Track track) {
			// Charge a full window, independent of start conditions, cycles or duration.
			walkList("body", track.body(), true, mult, GroupKind.NONE);
		} else if (action instanceof TrackActions.Laser laser) {
			bucketSpawns(mult, projection, boundLifetimeUpper(laser.lifetimeBound()));
		} else if (TrackActions.privileged(action)) {
			checkMarketBanned(action);
			if (!operatorTest) throw rejected(bannedTypeName(action), "This action requires a trusted encounter");
			if (action instanceof TrackActions.Orbit orbit) walkList("body", orbit.body(), true, mult, GroupKind.NONE);
		} else if (action instanceof TrackActions) {
			handled = true;
		} else if (action instanceof MarisaPatternAction) {
			checkMarketBanned(action);
			if (!operatorTest) {
				throw rejected("marisa_pattern", "Marisa patterns are restricted to built-in boss spells");
			}
		} else if (action instanceof LegacyTickerAction) {
			// rejected by the certification precheck (D9); market keeps the historical
			// behavior of accepting it (runtime factory is lost → no-op)
			handled = true;
		} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.BounceAction ba) {
			if (profile == SpellAnalysisProfile.CERTIFICATION) {
				if (!"on_hit_block".equals(currentHookLabel)) {
					throw rejected("invalid_hit_control",
							"Bounce action may only be placed inside on_hit_block callbacks");
				}
				if (ba.normalFactor() > 0.0) {
					throw rejected("positive_normal_factor",
							"BounceAction normalFactor cannot be positive (got " + ba.normalFactor() + "); normalFactor must be in range [-5.0, 0.0]");
				}
			}
			handled = true;
		} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.ContinueSourceAction
				|| action instanceof dev.xkmc.youkaishomecoming.content.spell.action.ExpireSourceAction
				|| action instanceof dev.xkmc.youkaishomecoming.content.spell.action.DiscardSourceAction) {
			if (profile == SpellAnalysisProfile.CERTIFICATION) {
				if (!"on_hit_block".equals(currentHookLabel) && !"on_hit_entity".equals(currentHookLabel)) {
					throw rejected("invalid_hit_control",
							"Hit control action (" + action.getClass().getSimpleName() + ") cannot be placed outside on_hit callbacks");
				}
			}
			handled = true;
		} else if (action instanceof SpellActions.SetVariable set) {
			recordOrdinaryVariableWrite(set);
			handled = true;
		} else if (action instanceof SpellActions.AddVariable add) {
			if (hookDepth == 0) ordinaryVariableUnknown.add(add.key());
			handled = true;
		} else if (isSafeNoCostAction(action)) {
			// SetVariable / AddVariable / ForcePhase / Noop / PlaySoundAction:
			// explicitly whitelisted, no capability, no cost.
			handled = true;
		} else {
			handled = false;
		}
		if (!handled) {
			// unknown action: fail closed in certification — a future action type that
			// the analyzer does not understand must never pass as "safe" (reverse of
			// the unknown-capability default-DENY principle)
			if (profile == SpellAnalysisProfile.CERTIFICATION) {
				throw rejected("unknown_action",
						"Unsupported action in certification: " + action.getClass().getName());
			}
		}
	}

	private static boolean isSafeNoCostAction(SpellAction action) {
		return action instanceof SpellActions.SetVariable
				|| action instanceof SpellActions.AddVariable
				|| action instanceof SpellActions.ForcePhase
				|| action instanceof SpellActions.NoopAction
				|| action instanceof SpellActions.PlaySoundAction
				|| action instanceof dev.xkmc.youkaishomecoming.content.spell.action.CasterMovesAction
				|| action instanceof dev.xkmc.youkaishomecoming.content.spell.action.BounceAction
				|| action instanceof dev.xkmc.youkaishomecoming.content.spell.action.ContinueSourceAction
				|| action instanceof dev.xkmc.youkaishomecoming.content.spell.action.ExpireSourceAction
				|| action instanceof dev.xkmc.youkaishomecoming.content.spell.action.DiscardSourceAction;
	}

	/**
	 * All nested actions reachable from this action, including fire/laser hook lists.
	 * Used by the MARKET disabled penetration scan so banned actions cannot hide
	 * inside on_expiry / on_trail / on_hit subtrees.
	 */
	private static List<SpellAction> containerChildrenIncludingHooks(SpellAction action) {
		if (action instanceof SpellActions.ConditionalAction a) {
			List<SpellAction> out = new ArrayList<>(a.ifTrue());
			out.addAll(a.ifFalse());
			return out;
		}
		if (action instanceof SpellActions.SequenceAction a) return a.actions();
		if (action instanceof SpellActions.RepeatAction a) return a.body();
		if (action instanceof BodyAction a) return a.body();
		if (action instanceof PerformanceExemptAction a) return a.body();
		if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.HoldSourceAction a) return a.onRelease();
		if (action instanceof BurstAction a) return a.body();
		if (action instanceof SpawnShooterAction a) return a.body();
		if (action instanceof FireDanmakuAction f) return hookLists(f.onExpiry(), f.onTrail(), f.onHitEntity(), f.onHitBlock());
		if (action instanceof FireLaserAction f) return hookLists(f.onExpiry(), f.onTrail(), f.onHitEntity(), f.onHitBlock());
		return List.of();
	}

	private static List<SpellAction> hookLists(Optional<List<SpellAction>> expiry, Optional<List<SpellAction>> trail,
											   Optional<List<SpellAction>> hitEntity, Optional<List<SpellAction>> hitBlock) {
		List<SpellAction> out = new ArrayList<>();
		expiry.ifPresent(out::addAll);
		trail.ifPresent(out::addAll);
		hitEntity.ifPresent(out::addAll);
		hitBlock.ifPresent(out::addAll);
		return out;
	}

	// ------------------------------------------------------------ fire actions

	private void handleFire(FireDanmakuAction a, TickProjection projection, long mult) {
		SpecialNodeCounter.capabilities(a).forEach(this::addCap);
		if (a.launchVectors().isEmpty()) checkOrigin(a.origin());
		a.ysmProjectile().filter(config -> config.enabled()).ifPresent(config -> {
			if (!config.acknowledgeCost() && profile == SpellAnalysisProfile.CERTIFICATION && !operatorTest) {
				throw rejected("ysm_projectile_unacknowledged", "YSM projectile rendering requires creator acknowledgement");
			}
			diagnostics.add(SpellDiagnostic.warning("ysm_projectile_cost", path(),
					"YSM projectile path: model=" + config.model()
							+ ", max_instances=" + config.maxInstances() + ", fallback=yh(selected bullet)"));
		});
		long count;
		if (a.launchVectors().isPresent()) {
			count = boundCount(a.count(), "fire_danmaku count");
		} else if (countCasterPower != null) {
			count = boundNonSpellPatternCount(a.count(), a.pattern(), a.outerCount(), "fire_danmaku count");
		} else {
			count = boundCount(a.count(), "fire_danmaku count");
			long outer = profile == SpellAnalysisProfile.CERTIFICATION
					? boundOptionalCount(a.outerCount(), "outer_count") : 1;
			count = satMul(count, outer);
		}
		long contrib = satMul(mult, count);
		long lifetimeUpper = boundLifetimeUpper(a.lifetime());
		bucketSpawns(contrib, projection, lifetimeUpper);
		walkHooks(a.onExpiry(), a.onTrail(), a.trailInterval(),
				a.onHitEntity(), a.onHitBlock(),
				a.hitBehaviorEntity(), a.hitBehaviorBlock(),
				contrib, lifetimeUpper, projection, mult);
	}

	private void recordClientCue(SpellAction action, TickProjection projection, long mult) {
		if (!(action instanceof SpellActions.PlaySoundAction)
				&& !(action instanceof dev.xkmc.youkaishomecoming.content.spell.action.CameraShakeAction)) return;
		long perExecution = Math.max(0, mult);
		long total = projection.recurring()
				? satMul(perExecution, projection.executions()) : perExecution;
		totalClientCues = satAdd(totalClientCues, total);
		maxClientCuesPerTick = (int) Math.min(Integer.MAX_VALUE,
				Math.max(maxClientCuesPerTick, perExecution));
	}

	private void recordOrdinaryVariableWrite(SpellActions.SetVariable set) {
		if (hookDepth != 0) return;
		if (set.value() instanceof NumberProviders.Constant constant) {
			ordinaryVariableValues.computeIfAbsent(set.key(), key -> new HashSet<>()).add(constant.value());
		} else {
			ordinaryVariableUnknown.add(set.key());
		}
	}

	private void handleLaser(FireLaserAction a, TickProjection projection, long mult) {
		SpecialNodeCounter.capabilities(a).forEach(this::addCap);
		checkOrigin(a.origin());
		a.ysmProjectile().filter(config -> config.enabled()).ifPresent(config -> {
			if (!config.acknowledgeCost() && profile == SpellAnalysisProfile.CERTIFICATION && !operatorTest) {
				throw rejected("ysm_projectile_unacknowledged", "YSM projectile rendering requires creator acknowledgement");
			}
			diagnostics.add(SpellDiagnostic.warning("ysm_projectile_cost", path(),
					"YSM projectile path on laser: model=" + config.model()
							+ ", max_instances=" + config.maxInstances() + ", fallback=yh laser"));
		});
		long contrib = mult;
		long lifetimeUpper = laserLifetime(a.lifetime(), a.setupPrepare(), a.setupStart(), a.setupEnd());
		bucketSpawns(contrib, projection, lifetimeUpper);
		walkHooks(a.onExpiry(), a.onTrail(), a.trailInterval(),
				a.onHitEntity(), a.onHitBlock(),
				a.hitBehaviorEntity(), a.hitBehaviorBlock(),
				contrib, lifetimeUpper, projection, mult);
	}

	private void handleText(FireTextDanmakuAction a, TickProjection projection, long mult) {
		SpecialNodeCounter.capabilities(a).forEach(this::addCap);
		checkOrigin(a.origin());
		long contrib = mult;
		if (a.perChar() && !performanceExempt) {
			long glyphs = SpellTextResolver.codePointBound(a.text(), definition.id.toString())
					.orElseThrow(() -> rejected("unbounded_value", "per_char cannot bound {caster_name} statically"));
			contrib = satMul(mult, glyphs);
		}
		long lifetimeUpper = laserLifetime(a.lifetime(), a.setupPrepare(), a.setupStart(), a.setupEnd());
		bucketSpawns(contrib, projection, lifetimeUpper);
	}

	private void walkHooks(Optional<List<SpellAction>> onExpiry, Optional<List<SpellAction>> onTrail,
						   int trailInterval, Optional<List<SpellAction>> onHitEntity,
						   Optional<List<SpellAction>> onHitBlock,
						   HitBehavior hitBehaviorEntity, HitBehavior hitBehaviorBlock,
						   long contrib, long lifetimeUpper, TickProjection projection, long mult) {
		if (onExpiry.isPresent() && allowsPlayerCapability(SpellCapability.HOOK_ON_EXPIRY)) {
			addCap(SpellCapability.HOOK_ON_EXPIRY);
			walkHook("on_expiry", onExpiry.get(), contrib, projection, mult);
		}
		if (onTrail.isPresent() && allowsPlayerCapability(SpellCapability.HOOK_ON_TRAIL)) {
			addCap(SpellCapability.HOOK_ON_TRAIL);
			long perProjectile = ceilDiv(lifetimeUpper, Math.max(1, trailInterval));
			walkHook("on_trail", onTrail.get(), satMul(contrib, perProjectile), projection, mult);
		}
		boolean hasEntityHook = onHitEntity.filter(actions -> !actions.isEmpty()).isPresent();
		boolean hasBlockHook = onHitBlock.filter(actions -> !actions.isEmpty()).isPresent();
		if ((hasEntityHook || hasBlockHook) && allowsPlayerCapability(SpellCapability.HOOK_ON_HIT)) {
			addCap(SpellCapability.HOOK_ON_HIT);
			// CONTINUE may hit repeatedly up to the server hard cap (design §10).
			// Entity and block behaviors are independent: a spell with only an
			// on_hit_entity hook must not inherit the block default (CONTINUE)
			// — hit count is derived per hook list from its own behavior.
			// For BOUNCE, on_hit_block fires up to (max_bounces + 1) times.
			long maxHits = limits.maxHitsPerProjectile();
			if (hasEntityHook) {
				HitControlSummary entitySummary = summarizeHitControl(onHitEntity.get());
				long entityMultiplier = 1;
				if (entitySummary.mayContinue || hitBehaviorEntity == HitBehavior.CONTINUE) {
					entityMultiplier = maxHits;
				}
				long execs = satMul(contrib, entityMultiplier);
				walkHook("on_hit_entity", onHitEntity.get(), execs, projection, mult);
			}
			if (hasBlockHook) {
				HitControlSummary blockSummary = summarizeHitControl(onHitBlock.get());
				long blockMultiplier = 1;
				// A callback may contain both a default CONTINUE fallback and an explicit
				// Bounce/ Hold->Bounce path.  The old precedence picked CONTINUE first and
				// under-counted the bounce chain (e.g. default CONTINUE + max_bounces=30).
				// Take the larger reachable bound; the runtime's Last Writer Wins rule can
				// only reduce this when the final callback action is known statically.
				if (blockSummary.mayContinue || hitBehaviorBlock == HitBehavior.CONTINUE) {
					blockMultiplier = maxHits;
				}
				if (blockSummary.maxBounces > 0) {
					blockMultiplier = Math.max(blockMultiplier,
							Math.min(maxHits, blockSummary.maxBounces + 1L));
				}
				long execs = satMul(contrib, blockMultiplier);
				walkHook("on_hit_block", onHitBlock.get(), execs, projection, mult);
			}
		}
	}

	private record HitControlSummary(boolean mayContinue, int maxBounces) {}

	private HitControlSummary summarizeHitControl(List<SpellAction> actions) {
		boolean mayContinue = false;
		int maxBounces = 0;
		for (var action : actions) {
			if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.ContinueSourceAction) {
				mayContinue = true;
			} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.BounceAction ba) {
				maxBounces = Math.max(maxBounces, ba.sanitize().maxBounces());
			} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.DelayAction da) {
				var sub = summarizeHitControl(da.body());
				mayContinue |= sub.mayContinue;
				maxBounces = Math.max(maxBounces, sub.maxBounces);
			} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.HoldSourceAction hsa) {
				var sub = summarizeHitControl(hsa.onRelease());
				mayContinue |= sub.mayContinue;
				maxBounces = Math.max(maxBounces, sub.maxBounces);
			} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.SpellActions.RepeatAction ra) {
				var sub = summarizeHitControl(ra.body());
				mayContinue |= sub.mayContinue;
				maxBounces = Math.max(maxBounces, sub.maxBounces);
			} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.BurstAction ba) {
				var sub = summarizeHitControl(ba.body());
				mayContinue |= sub.mayContinue;
				maxBounces = Math.max(maxBounces, sub.maxBounces);
			} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.SpellActions.ConditionalAction ca) {
				var tSub = summarizeHitControl(ca.ifTrue());
				var fSub = summarizeHitControl(ca.ifFalse());
				mayContinue |= (tSub.mayContinue || fSub.mayContinue);
				maxBounces = Math.max(maxBounces, Math.max(tSub.maxBounces, fSub.maxBounces));
			} else if (action instanceof PerformanceExemptAction exempt) {
				var sub = summarizeHitControl(exempt.body());
				mayContinue |= sub.mayContinue;
				maxBounces = Math.max(maxBounces, sub.maxBounces);
			} else if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.SpellActions.SequenceAction sa) {
				var sub = summarizeHitControl(sa.actions());
				mayContinue |= sub.mayContinue;
				maxBounces = Math.max(maxBounces, sub.maxBounces);
			}
		}
		return new HitControlSummary(mayContinue, maxBounces);
	}

	private void walkHook(String label, List<SpellAction> list, long executions,
						  TickProjection projection, long mult) {
		long totalExecutions = projection.recurring()
				? satMul(executions, projection.executions()) : executions;
		if (profile == SpellAnalysisProfile.CERTIFICATION) {
			if (!performanceExempt) {
				if (projection.recurring()) hookExecutionsRecurringTotal = satAdd(hookExecutionsRecurringTotal, totalExecutions);
				else hookExecutionsOnce = satAdd(hookExecutionsOnce, executions);
			}
			collectEventVariableWrites(list, totalExecutions);
		}
		// market keeps the historical flat multiplier (no hook fanout); cert amplifies.
		// executions already carries the full path multiplier (mult × outer × count × hits),
		// so the child multiplier is executions itself — multiplying by mult again would
		// square the parent factor (acceptance review issue 4).
		long childMult = profile == SpellAnalysisProfile.MARKET ? mult : executions;
		hookDepth++;
		String prevHookLabel = currentHookLabel;
		currentHookLabel = label;
		long beforePerTick = certPerTickSpawns;
		long beforeOneShot = certOneShotSpawns;
		try {
			walkList(label, list, projection, childMult, GroupKind.NONE);
		} finally {
			currentHookLabel = prevHookLabel;
			hookDepth--;
		}
		// a single hook callback batch may fire in one tick: e.g. on_enter spawns 1000
		// projectiles with identical lifetimes and each on_expiry spawns 10 more — the
		// whole batch expires together. Conservative principle: all eligible projectiles
		// of the batch trigger together. Per-tick (recurring) hook spawns are already
		// inside certPerTickSpawns via the child multiplier, so they must NOT be added
		// again. One-shot batches are SUMMED globally: batches created at different
		// times can still expire on the same future tick (creation tick + lifetime),
		// which cannot be proven exclusive (round 5, A3).
		long hookBurst = satAdd(certPerTickSpawns - beforePerTick, certOneShotSpawns - beforeOneShot);
		if (!projection.recurring()) certPotentialOneShotDeferredBurst = satAdd(certPotentialOneShotDeferredBurst, hookBurst);
	}

	private void collectEventVariableWrites(List<SpellAction> list, long executions) {
		if (profile != SpellAnalysisProfile.CERTIFICATION || executions <= 0) return;
		for (SpellAction action : list) {
			if (action instanceof SpellActions.SetVariable set
					&& set.value() instanceof NumberProviders.Constant constant) {
				eventVariableExecutions.merge(set.key(), executions, SpellAnalyzer::satAdd);
				eventVariableValues.computeIfAbsent(set.key(), key -> new HashSet<>()).add(constant.value());
			}
		}
	}

	private void handleShooter(SpawnShooterAction a, TickProjection projection, long mult) {
		SpecialNodeCounter.capabilities(a).forEach(this::addCap);
		long count = countCasterPower == null ? boundCount(a.count(), "shooter count")
				: boundNonSpellPatternCount(a.count(), a.pattern(), a.outerCount(), "shooter count");
		long shooterCount = satMul(mult, count);
		if (performanceExempt) {
			walkList("body", a.body(), TickProjection.every(1), shooterCount, GroupKind.NONE);
			return;
		}
		if (profile == SpellAnalysisProfile.MARKET) {
			marketShooters = satAdd(marketShooters, shooterCount);
			walkList("body", a.body(), TickProjection.every(1), shooterCount, GroupKind.NONE);
			return;
		}
		certShooters = satAdd(certShooters, shooterCount);
		long lifetime = Math.max(0, a.lifetime());
		long window = limits.certificationWindowTicks();
		// body per single shooter per tick (multiplier 1: the body semantics are
		// "each shooter executes the body once per tick")
		long savedPerTick = certPerTickSpawns;
		long savedOneShot = certOneShotSpawns;
		long savedBurst = certMaxDirectOneShotBurst;
		long savedRecurringTotal = certRecurringSpawnTotal;
		long savedRecurringTicks = certRecurringProjectileTicks;
		long savedRecurringPeak = certRecurringPeakAlive;
		long savedOneShotTicks = certOneShotProjectileTicks;
		walkList("body", a.body(), TickProjection.every(1), 1, GroupKind.NONE);
		long bodyPerShooterTick = certPerTickSpawns - savedPerTick;
		certPerTickSpawns = savedPerTick;
		certOneShotSpawns = savedOneShot;
		certMaxDirectOneShotBurst = savedBurst;
		certRecurringSpawnTotal = savedRecurringTotal;
		certRecurringProjectileTicks = savedRecurringTicks;
		certRecurringPeakAlive = savedRecurringPeak;
		certOneShotProjectileTicks = savedOneShotTicks;
		// concurrency and totals depend on whether shooters are spawned once
		// (on_enter/on_exit) or recurring (on_tick). The recurring model multiplies by
		// the alive cohort count × window; it may slightly overestimate window edges
		// but must never underestimate.
		long shooterPeak;
		long bodyPerGlobalTick;
		long bodyTotal;
		if (projection.recurring()) {
			long activeCohorts = Math.min(projection.executions(),
					ceilDiv(lifetime, Math.max(1, projection.period())));
			shooterPeak = satMul(shooterCount, activeCohorts);
			bodyPerGlobalTick = satMul(bodyPerShooterTick, shooterPeak);
			bodyTotal = satMul(satMul(satMul(shooterCount, projection.executions()),
					bodyPerShooterTick), lifetime);
			// recurring shooter entities spawn every tick and join the ordinary tick burst
			certRecurringShooterEntitySpawns = satAdd(certRecurringShooterEntitySpawns, shooterCount);
		} else {
			shooterPeak = shooterCount;
			bodyPerGlobalTick = satMul(bodyPerShooterTick, shooterCount);
			bodyTotal = satMul(bodyPerGlobalTick, lifetime);
			// the shooter entities themselves are one-shot spawns of this tick group
			if (inOneShotGroup) burstAccum = satAdd(burstAccum, shooterCount);
		}
		// concurrent peak across actions sums (fail-closed: two shooters in one tick
		// group may coexist, even if cross-phase summation slightly overestimates)
		certPeakShooters = satAdd(certPeakShooters, shooterPeak);
		certShooterTickSpawns = satAdd(certShooterTickSpawns, bodyPerGlobalTick);
		// body totals must NOT feed the peak formula: window-total spawns are not
		// concurrently alive (acceptance review issue 3)
		certShooterTotalSpawns = satAdd(certShooterTotalSpawns, bodyTotal);
		// peak alive: shooter entities + body bullets alive at once
		certShooterPeakAlive = satAdd(certShooterPeakAlive, shooterPeak);
		certShooterPeakAlive = satAdd(certShooterPeakAlive,
				satMul(bodyPerGlobalTick, Math.min(Math.max(1, lifetimeUpperMax), window)));
	}

	// ------------------------------------------------------------ helpers

	private void bucketSpawns(long contrib, TickProjection projection, long lifetimeUpper) {
		if (performanceExempt) return;
		if (profile == SpellAnalysisProfile.MARKET) {
			marketProjectiles = satAdd(marketProjectiles, contrib);
			return;
		}
		if (projection.recurring()) {
			if (projection.executions() <= 0 || contrib <= 0) return;
			certPerTickSpawns = satAdd(certPerTickSpawns, contrib);
			long total = satMul(contrib, projection.executions());
			certRecurringSpawnTotal = satAdd(certRecurringSpawnTotal, total);
			long window = limits.certificationWindowTicks();
			long life = Math.max(0, lifetimeUpper);
			certRecurringProjectileTicks = satAdd(certRecurringProjectileTicks,
					satMul(total, Math.min(life, window)));
			long activeTicks = Math.min(projection.executions(),
					ceilDiv(life, Math.max(1, projection.period())));
			certRecurringPeakAlive = satAdd(certRecurringPeakAlive, satMul(contrib, activeTicks));
		} else {
			certOneShotSpawns = satAdd(certOneShotSpawns, contrib);
			certOneShotProjectileTicks = satAdd(certOneShotProjectileTicks,
					satMul(contrib, Math.min(Math.max(0, lifetimeUpper), limits.certificationWindowTicks())));
			// one-shot spawns of the same tick group (a full on_enter/on_exit list runs
			// in a single tick) count toward maxSpawnPerTick; hook-derived spawns are
			// spread over projectile lifetimes and must not join the same-tick group
			if (hookDepth == 0 && inOneShotGroup) burstAccum = satAdd(burstAccum, contrib);
		}
		if (lifetimeUpper > lifetimeUpperMax) lifetimeUpperMax = lifetimeUpper;
	}

	private void checkOrigin(OriginConfig origin) {
		if (origin == null) return;
		switch (origin.mode()) {
			case TARGET, TARGET_FACING -> addCap(SpellCapability.ORIGIN_TARGET);
			case ABSOLUTE, WORLD -> addCap(SpellCapability.ORIGIN_ABSOLUTE);
			default -> {
			}
		}
	}

	/**
	 * Market-banned detection uses instanceof only: type IDs would force
	 * SpellActions class init, which is not safe outside FML.
	 */
	private static boolean isMarketBanned(SpellAction action) {
		return action instanceof RunCommandAction
				|| action instanceof SpellActions.ForcePhase
				|| action instanceof SpellActions.ForceSpell
				|| action instanceof SpellActions.FireSpell
				|| TrackActions.privileged(action)
				|| action instanceof MarisaPatternAction
				// Salvaged placeholders must never be published — sharing a spell
				// with an undecodable fragment just spreads the breakage.
				|| action instanceof SpellActions.BrokenAction;
	}

	private static String bannedTypeName(SpellAction action) {
		if (action instanceof RunCommandAction) return "run_command";
		if (action instanceof SpellActions.ForcePhase) return "force_phase";
		if (action instanceof SpellActions.ForceSpell) return "force_spell";
		if (action instanceof SpellActions.FireSpell) return "fire_spell";
		if (action instanceof TrackActions.Start) return "start_track";
		if (action instanceof TrackActions.Vector) return "vector_math";
		if (action instanceof TrackActions.Velocity) return "set_velocity";
		if (action instanceof TrackActions.Orbit) return "orbit_emitter";
		if (action instanceof MarisaPatternAction) return "marisa_pattern";
		if (action instanceof SpellActions.BrokenAction) return "broken";
		return "unknown";
	}

	private void checkMarketBanned(SpellAction action) {
		if (profile == SpellAnalysisProfile.MARKET) {
			throw banned(bannedTypeName(action));
		}
	}

	private SpellAnalysisException banned(String typeId) {
		return new SpellAnalysisException("Automatic market imports may not use action: " + typeId);
	}

	/** Market: literal-only counts ≤ maxRepeat, truncated like the historical getAsLong (acceptance review issue 1c). Cert: any bounded provider. */
	private long boundCount(NumberProvider provider, String label) {
		if (performanceExempt) return exemptUpper(provider);
		if (profile == SpellAnalysisProfile.MARKET) {
			if (provider instanceof NumberProviders.Constant c) {
				long value = (long) c.value();
				if (value < 0 || value > limits.maxRepeat()) {
					throw new SpellAnalysisException(label + " exceeds " + limits.maxRepeat());
				}
				return value;
			}
			throw new SpellAnalysisException(label + " must be a bounded numeric literal");
		}
		NumberBounds bounds = countBounds(provider, label);
		return countCasterPower == null ? Math.max(0, (long) Math.ceil(bounds.max()))
				: Math.max(0, (int) bounds.max());
	}

	private NumberBounds countBounds(NumberProvider provider, String label) {
		NumberBounds bounds = NumberBounds.resolve(provider, countCasterPower);
		if (!bounds.bounded()) {
			throw rejected("unbounded_value", label + " cannot be bounded statically");
		}
		return bounds;
	}

	/** Match both PatternEmitter consumers, including empty inner/outer dimensions. */
	private long boundNonSpellPatternCount(NumberProvider provider, PatternType pattern,
			Optional<NumberProvider> outerCount, String label) {
		long count = boundEmitterCount(provider, label);
		long outer = switch (pattern) {
			case NESTED_RING -> outerCount.isPresent()
					? boundEmitterCount(outerCount.get(), "outer_count") : 1;
			case GRID -> outerCount.isPresent()
					? boundCount(outerCount.get(), "outer_count") : count;
			default -> 1;
		};
		return satMul(count, outer);
	}

	private long boundEmitterCount(NumberProvider provider, String label) {
		NumberBounds bounds = performanceExempt ? NumberBounds.resolve(provider, countCasterPower) : countBounds(provider, label);
		if (!bounds.bounded()) return Long.MAX_VALUE;
		var fullHealth = definition.difficulty.resolve(1);
		var emptyHealth = definition.difficulty.resolve(0);
		int lo = (int) bounds.min();
		int hi = (int) bounds.max();
		return Math.max(Math.max(fullHealth.adjustCount(lo), fullHealth.adjustCount(hi)),
				Math.max(emptyHealth.adjustCount(lo), emptyHealth.adjustCount(hi)));
	}

	private long boundOptionalCount(Optional<NumberProvider> provider, String label) {
		if (performanceExempt) return provider.map(this::exemptUpper).orElse(1L);
		if (provider.isEmpty()) return 1;
		NumberBounds bounds = NumberBounds.resolve(provider.get());
		if (!bounds.bounded()) {
			throw rejected("unbounded_value", label + " cannot be bounded statically");
		}
		return Math.max(0, (long) Math.ceil(bounds.max()));
	}

	/**
	 * Lifetime bound. MARKET: historical hard limits are exclusively enforced by the
	 * raw-JSON guard (HistoricalMarketJsonGuard); the analyzer must not add a second,
	 * stricter rule for object-form providers (e.g. random lifetime with max > 12000
	 * passed historically and must keep passing — acceptance review issue B). Only
	 * certification performs full boundedness analysis.
	 */
	private long exemptUpper(NumberProvider provider) {
		NumberBounds bounds = NumberBounds.resolve(provider, countCasterPower);
		return bounds.bounded() ? Math.max(0, (long) Math.ceil(bounds.max())) : Long.MAX_VALUE;
	}

	private long laserLifetime(NumberProvider active, int prepare, int expand, int fade) {
		long total = dev.xkmc.youkaishomecoming.content.spell.action.LaserTiming.total(boundLifetimeUpper(active), prepare, expand, fade);
		if (total < 0) throw rejected("invalid_laser_time", "Invalid laser timing");
		if (profile == SpellAnalysisProfile.MARKET) return 0;
		if (!performanceExempt && total > limits.maxLifetime()) throw rejected("invalid_laser_time", "Laser total lifetime exceeds " + limits.maxLifetime());
		return total;
	}

	private long boundLifetimeUpper(NumberProvider provider) {
		if (performanceExempt) return exemptUpper(provider);
		if (profile == SpellAnalysisProfile.MARKET) return 0;
		NumberBounds bounds = NumberBounds.resolve(provider);
		if (!bounds.bounded()) {
			throw rejected("unbounded_value", "lifetime cannot be bounded statically");
		}
		long upper = Math.max(0, (long) Math.ceil(bounds.max()));
		if (upper > limits.maxLifetime()) {
			throw new SpellAnalysisException("lifetime exceeds " + limits.maxLifetime());
		}
		return upper;
	}

	// ------------------------------------------------------------ finalize

	private SpellAnalysis finish() {
		long totalSpawnUpperBound;
		long projectileTicks;
		long peakAliveUpperBound;
		long maxSpawnPerTick;
		long hookExecutionUpperBound;
		if (profile == SpellAnalysisProfile.MARKET) {
			if (wideActions > limits.maxActions()) {
				throw new SpellAnalysisException("Spell contains too many actions: " + wideActions);
			}
			if (marketProjectiles > limits.maxTotalProjectiles()) {
				throw new SpellAnalysisException("Spell projectile budget exceeds " + limits.maxTotalProjectiles());
			}
			if (marketShooters > limits.maxShooters()) {
				throw new SpellAnalysisException("Spell shooter budget exceeds " + limits.maxShooters());
			}
			totalSpawnUpperBound = marketProjectiles;
			maxSpawnPerTick = marketProjectiles;
			peakAliveUpperBound = marketProjectiles;
			projectileTicks = marketProjectiles;
			hookExecutionUpperBound = 0;
		} else {
			if (actions > limits.maxActions()) {
				throw new SpellAnalysisException("Spell contains too many actions: " + actions);
			}
			// shooter budget covers both the total spawn count and the concurrent peak
			// (recurring shooters: count × min(lifetime, window) alive at once)
			long shooterBudget = Math.max(certShooters, certPeakShooters);
			if (shooterBudget > limits.maxShooters()) {
				throw new SpellAnalysisException("Spell shooter budget exceeds " + limits.maxShooters());
			}
			long window = limits.certificationWindowTicks();
			long life = Math.max(1, lifetimeUpperMax);
			// Layered conservative single-tick ceiling (round 6 closure). Buckets whose
			// events cannot be proven exclusive are ALL summed, never maxed:
			//   ordinaryTickBurst = top-level per-tick + shooter body + recurring entities
			//   maxDirectOneShotEvent = largest direct root group OR phase transition edge
			//     (old on_exit + new on_enter run in the same doTransition tick)
			//   delayedBurstSum = all Delay bodies (equal delays share the scheduled tick;
			//     delay <= 0 executes immediately in the current tick)
			//   certPotentialOneShotDeferredBurst = all one-shot hook batches (creation
			//     tick + lifetime can coincide)
			// Independent layers may overlap one tick (delay <= 0 with the entry burst,
			// scheduled delay with expiry batches, transition with ordinary, ...), so
			// every layer is saturated-added. This overestimates cross-phase pairs; the
			// intended fail-closed P0 model (round 6), refinable in Phase 6.
			long ordinaryTickBurst = satAdd(satAdd(certPerTickSpawns, certShooterTickSpawns),
					certRecurringShooterEntitySpawns);
			long maxDirectOneShotEvent = certMaxDirectOneShotBurst;
			long entryExitSum = enterBurstByPhase.getOrDefault(definition.entryPhase, 0L);
			for (var entry : definition.phases.entrySet()) {
				for (Transition transition : entry.getValue().transitions) {
					long edgeSum = satAdd(exitBurstByPhase.getOrDefault(entry.getKey(), 0L),
							enterBurstByPhase.getOrDefault(transition.targetPhase(), 0L));
					if (edgeSum > entryExitSum) entryExitSum = edgeSum;
				}
			}
			if (entryExitSum > maxDirectOneShotEvent) maxDirectOneShotEvent = entryExitSum;
			maxSpawnPerTick = satAdd(ordinaryTickBurst, maxDirectOneShotEvent);
			maxSpawnPerTick = satAdd(maxSpawnPerTick, delayedBurstSum);
			maxSpawnPerTick = satAdd(maxSpawnPerTick, certPotentialOneShotDeferredBurst);
			// totals: direct one-shot + recurring actions projected over their actual
			// execution cadence + shooter body totals.
			// Shooter body totals must NOT appear in the peak formula — window totals are
			// not concurrently alive (acceptance review issue 3).
			totalSpawnUpperBound = satAdd(satAdd(certOneShotSpawns, certShooterTotalSpawns),
					certRecurringSpawnTotal);
			peakAliveUpperBound = satAdd(satAdd(certOneShotSpawns,
					certRecurringPeakAlive), certShooterPeakAlive);
			// Direct projectiles carry their own lifetime bucket. Shooter body bullets
			// retain the historical conservative max-lifetime estimate.
			projectileTicks = satAdd(satAdd(certOneShotProjectileTicks, certRecurringProjectileTicks),
					satMul(certShooterTotalSpawns, life));
			hookExecutionUpperBound = satAdd(hookExecutionsOnce, hookExecutionsRecurringTotal);
			if (maxSpawnPerTick > limits.maxSpawnPerTick()) {
				throw new SpellAnalysisException("Certification rejected: maxSpawnPerTick " + maxSpawnPerTick
						+ " exceeds limit " + limits.maxSpawnPerTick());
			}
			if (peakAliveUpperBound > limits.maxPeakAlive()) {
				throw new SpellAnalysisException("Certification rejected: peakAliveUpperBound " + peakAliveUpperBound
						+ " exceeds limit " + limits.maxPeakAlive());
			}
			if (projectileTicks > limits.maxProjectileTicks()) {
				throw new SpellAnalysisException("Certification rejected: projectileTicks " + projectileTicks
						+ " exceeds limit " + limits.maxProjectileTicks());
			}
			if (hookExecutionUpperBound > limits.maxHookExecutions()) {
				throw new SpellAnalysisException("Certification rejected: hookExecutions " + hookExecutionUpperBound
						+ " exceeds limit " + limits.maxHookExecutions());
			}
			if (!operatorTest && !runtimePermissionGate) {
				for (SpellCapability cap : capabilities) {
					SpellCapabilityPolicy policy = SpellCapabilityPolicies.currentPolicy(cap);
					boolean grantedExperimental = policy == SpellCapabilityPolicy.EXPERIMENTAL
							&& extraAllowed.contains(cap);
					if (!policy.allowsCertification() && !grantedExperimental) {
						throw new SpellAnalysisException("Certification rejected: capability " + cap.id()
								+ " policy " + policy);
					}
				}
			}
		}
		return new SpellAnalysis(totalSpawnUpperBound, projectileTicks,
				(int) Math.min(peakAliveUpperBound, Integer.MAX_VALUE),
				(int) Math.min(maxSpawnPerTick, Integer.MAX_VALUE),
				hookExecutionUpperBound, expressionOps,
				(double) projectileTicks, (double) peakAliveUpperBound,
				(double) totalSpawnUpperBound + hookExecutionUpperBound,
				Set.copyOf(capabilities), List.copyOf(diagnostics), totalClientCues, maxClientCuesPerTick);
	}

	private void addCap(SpellCapability cap) {
		capabilities.add(cap);
	}

	private boolean allowsPlayerCapability(SpellCapability capability) {
		return playerPermissionLevel == null || SpellCapabilityPolicies.allowsForPlayer(capability, playerPermissionLevel);
	}

	private SpellAnalysisException rejected(String code, String message) {
		return new SpellAnalysisException(message, List.of(
				SpellDiagnostic.error(code, path(), message)));
	}

	private void push(String segment) {
		segments.addLast(segment);
	}

	private void pop() {
		segments.removeLast();
	}

	private String path() {
		return String.join("/", segments);
	}

	private static long satAdd(long a, long b) {
		try {
			return Math.addExact(a, b);
		} catch (ArithmeticException e) {
			return Long.MAX_VALUE;
		}
	}

	private static long satMul(long a, long b) {
		if (a == 0 || b == 0) return 0;
		try {
			return Math.multiplyExact(a, b);
		} catch (ArithmeticException e) {
			return Long.MAX_VALUE;
		}
	}

	private static long ceilDiv(long a, long b) {
		return b <= 0 ? 0 : (a + b - 1) / b;
	}
}
