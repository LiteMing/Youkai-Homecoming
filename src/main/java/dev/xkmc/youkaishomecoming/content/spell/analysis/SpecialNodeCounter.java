package dev.xkmc.youkaishomecoming.content.spell.analysis;

import dev.xkmc.youkaishomecoming.content.spell.action.PerformanceExemptAction;
import dev.xkmc.youkaishomecoming.content.spell.action.BurstAction;
import dev.xkmc.youkaishomecoming.content.spell.action.ConfineTargetAction;
import dev.xkmc.youkaishomecoming.content.spell.action.BodyAction;
import dev.xkmc.youkaishomecoming.content.spell.action.DelayAction;
import dev.xkmc.youkaishomecoming.content.spell.action.EraseEnemyDanmakuAction;
import dev.xkmc.youkaishomecoming.content.spell.action.FireDanmakuAction;
import dev.xkmc.youkaishomecoming.content.spell.action.FireLaserAction;
import dev.xkmc.youkaishomecoming.content.spell.action.FireTextDanmakuAction;
import dev.xkmc.youkaishomecoming.content.spell.action.FreezeOnTickAction;
import dev.xkmc.youkaishomecoming.content.spell.action.HoldSourceAction;
import dev.xkmc.youkaishomecoming.content.spell.action.LegacyTickerAction;
import dev.xkmc.youkaishomecoming.content.spell.action.MarisaPatternAction;
import dev.xkmc.youkaishomecoming.content.spell.action.TrackActions;
import dev.xkmc.youkaishomecoming.content.spell.action.RunCommandAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SetEntityNbtAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SetInvulnerableAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SetSpellCircleAction;
import dev.xkmc.youkaishomecoming.content.spell.action.ShowSpellTitleAction;
import dev.xkmc.youkaishomecoming.content.spell.action.ShowSpellCardAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpawnShooterAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellActions;
import dev.xkmc.youkaishomecoming.content.spell.action.TeleportAction;
import dev.xkmc.youkaishomecoming.content.spell.action.TeleportRandomAction;
import dev.xkmc.youkaishomecoming.content.spell.action.YsmRenderAction;
import dev.xkmc.youkaishomecoming.content.spell.definition.PhaseDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.BulletProvider;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfig;
import dev.xkmc.youkaishomecoming.content.spell.definition.MoverConfigs;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProviders;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.TextDanmakuEntity;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Counts ordinary, advanced-hook, experimental and privileged spell nodes. */
public final class SpecialNodeCounter {

	public record Summary(int actionNodes, int ordinaryNodes, int advancedHookNodes,
			int experimentalNodes, int operatorOnlyNodes, int deniedNodes, int brokenNodes,
			Map<SpellCapability, Integer> experimentalByCapability) {

		public Summary {
			experimentalByCapability = Map.copyOf(experimentalByCapability);
		}

		public int experimentalCount(SpellCapability capability) {
			return experimentalByCapability.getOrDefault(capability, 0);
		}

		public Summary plus(Summary other) {
			EnumMap<SpellCapability, Integer> counts = new EnumMap<>(SpellCapability.class);
			for (SpellCapability cap : SpellCapability.values()) {
				counts.put(cap, experimentalCount(cap) + other.experimentalCount(cap));
			}
			return new Summary(actionNodes + other.actionNodes,
					ordinaryNodes + other.ordinaryNodes,
					advancedHookNodes + other.advancedHookNodes,
					experimentalNodes + other.experimentalNodes,
					operatorOnlyNodes + other.operatorOnlyNodes,
					deniedNodes + other.deniedNodes,
					brokenNodes + other.brokenNodes, counts);
		}
	}

	private SpecialNodeCounter() {
	}

	public static int count(SpellDefinition definition) {
		return summarize(definition).experimentalNodes();
	}

	public static Summary summarize(SpellDefinition definition) {
		MutableSummary summary = new MutableSummary();
		for (PhaseDefinition phase : definition.phases.values()) {
			accumulate(summary, phase);
		}
		return summary.freeze();
	}

	public static Summary summarize(Iterable<SpellDefinition> definitions) {
		return summarize(definitions, SpellCapabilityPolicies::currentPolicy);
	}

	/** Editor snapshots must use the server's policy table, not local COMMON config. */
	public static Summary summarize(Iterable<SpellDefinition> definitions,
			java.util.function.Function<SpellCapability, SpellCapabilityPolicy> policies) {
		MutableSummary summary = new MutableSummary(policies);
		for (SpellDefinition definition : definitions) {
			for (PhaseDefinition phase : definition.phases.values()) accumulate(summary, phase);
		}
		return summary.freeze();
	}

	public static Summary summarize(PhaseDefinition phase) {
		MutableSummary summary = new MutableSummary();
		accumulate(summary, phase);
		return summary.freeze();
	}

	/** All capability markers present anywhere in a definition, including nested callbacks. */
	public static Set<SpellCapability> capabilities(SpellDefinition definition) {
		EnumSet<SpellCapability> result = EnumSet.noneOf(SpellCapability.class);
		if (definition == null) return Set.of();
		for (PhaseDefinition phase : definition.phases.values()) {
			collectCapabilities(result, phase.onEnter);
			collectCapabilities(result, phase.onTick);
			collectCapabilities(result, phase.onExit);
			if (!phase.onDamage.isEmpty()) result.add(SpellCapability.BOSS_ON_DAMAGE);
			collectCapabilities(result, phase.onDamage);
		}
		return Set.copyOf(result);
	}

	private static void collectCapabilities(Set<SpellCapability> result, List<SpellAction> actions) {
		for (SpellAction action : actions) {
			if (action instanceof SpellActions.DisabledAction) continue;
			result.addAll(capabilities(action));
			SpellAction inner = unwrap(action);
			if (inner instanceof SpellActions.ConditionalAction conditional) {
				collectCapabilities(result, conditional.ifTrue());
				collectCapabilities(result, conditional.ifFalse());
			} else if (inner instanceof SpellActions.SequenceAction sequence) {
				collectCapabilities(result, sequence.actions());
			} else if (inner instanceof SpellActions.RepeatAction repeat) {
				collectCapabilities(result, repeat.body());
			} else if (inner instanceof PerformanceExemptAction exempt) {
				collectCapabilities(result, exempt.body());
			} else if (inner instanceof BodyAction delay) {
				collectCapabilities(result, delay.body());
			} else if (inner instanceof BurstAction burst) {
				collectCapabilities(result, burst.body());
			} else if (inner instanceof SpawnShooterAction shooter) {
				collectCapabilities(result, shooter.body());
			} else if (inner instanceof HoldSourceAction hold) {
				collectCapabilities(result, hold.onRelease());
			}
			if (inner instanceof FireDanmakuAction danmaku) {
				if (danmaku.onExpiry().filter(list -> !list.isEmpty()).isPresent()) result.add(SpellCapability.HOOK_ON_EXPIRY);
				if (danmaku.onTrail().filter(list -> !list.isEmpty()).isPresent()) result.add(SpellCapability.HOOK_ON_TRAIL);
				if (danmaku.onHitEntity().filter(list -> !list.isEmpty()).isPresent()
						|| danmaku.onHitBlock().filter(list -> !list.isEmpty()).isPresent()) {
					result.add(SpellCapability.HOOK_ON_HIT);
				}
				danmaku.onExpiry().ifPresent(callback -> collectCapabilities(result, callback));
				danmaku.onTrail().ifPresent(callback -> collectCapabilities(result, callback));
				danmaku.onHitEntity().ifPresent(callback -> collectCapabilities(result, callback));
				danmaku.onHitBlock().ifPresent(callback -> collectCapabilities(result, callback));
			} else if (inner instanceof FireLaserAction laser) {
				if (laser.onExpiry().filter(list -> !list.isEmpty()).isPresent()) result.add(SpellCapability.HOOK_ON_EXPIRY);
				if (laser.onTrail().filter(list -> !list.isEmpty()).isPresent()) result.add(SpellCapability.HOOK_ON_TRAIL);
				if (laser.onHitEntity().filter(list -> !list.isEmpty()).isPresent()
						|| laser.onHitBlock().filter(list -> !list.isEmpty()).isPresent()) {
					result.add(SpellCapability.HOOK_ON_HIT);
				}
				laser.onExpiry().ifPresent(callback -> collectCapabilities(result, callback));
				laser.onTrail().ifPresent(callback -> collectCapabilities(result, callback));
				laser.onHitEntity().ifPresent(callback -> collectCapabilities(result, callback));
				laser.onHitBlock().ifPresent(callback -> collectCapabilities(result, callback));
			}
		}
	}

	/** Policy of the action node itself. Nested branches are classified separately. */
	public static SpellCapabilityPolicy policy(SpellAction action) {
		return policy(action, SpellCapabilityPolicies::currentPolicy);
	}

	static SpellCapabilityPolicy policy(SpellAction action,
			java.util.function.Function<SpellCapability, SpellCapabilityPolicy> policies) {
		SpellCapabilityPolicy result = SpellCapabilityPolicy.ALLOW;
		for (SpellCapability capability : capabilities(unwrap(action))) {
			result = stricter(result, policies.apply(capability));
		}
		return result;
	}

	/** Compatibility alias: direct experimental nodes consume the legacy quota. */
	public static boolean consumesQuota(SpellAction action) {
		return policy(action) == SpellCapabilityPolicy.EXPERIMENTAL;
	}

	private static void accumulate(MutableSummary summary, PhaseDefinition phase) {
		accumulate(summary, phase.onEnter);
		accumulate(summary, phase.onTick);
		accumulate(summary, phase.onExit);
		if (!phase.onDamage.isEmpty()) {
			summary.addExperimental(SpellCapability.BOSS_ON_DAMAGE);
		}
		accumulate(summary, phase.onDamage);
	}

	private static void accumulate(MutableSummary summary, List<SpellAction> actions) {
		for (SpellAction action : actions) {
			accumulate(summary, action);
		}
	}

	private static void accumulate(MutableSummary summary, SpellAction action) {
		summary.actionNodes++;
		SpellAction inner = unwrap(action);
		SpellCapabilityPolicy policy = policy(inner, summary.policies);
		SpellCapability capability = primaryCapability(inner, policy, summary.policies);
		if (policy == SpellCapabilityPolicy.EXPERIMENTAL) summary.addExperimental(capability);
		else if (policy == SpellCapabilityPolicy.OP_ONLY) summary.operatorOnlyNodes++;
		else if (policy == SpellCapabilityPolicy.DENY) summary.deniedNodes++;
		else summary.ordinaryNodes++;
		// Broken nodes are a subset of denied ones; counted separately so the editor
		// can tell "you salvaged an unreadable fragment" from "you used a banned node".
		if (capabilities(inner).contains(SpellCapability.BROKEN_NODE)) summary.brokenNodes++;

		if (inner instanceof SpellActions.ConditionalAction cond) {
			accumulate(summary, cond.ifTrue());
			accumulate(summary, cond.ifFalse());
		}
		if (inner instanceof SpellActions.SequenceAction seq) {
			accumulate(summary, seq.actions());
		}
		if (inner instanceof SpellActions.RepeatAction rep) {
			accumulate(summary, rep.body());
		}
		if (inner instanceof PerformanceExemptAction exempt) {
			accumulate(summary, exempt.body());
		}
		if (inner instanceof BodyAction delay) {
			accumulate(summary, delay.body());
		}
		if (inner instanceof BurstAction burst) {
			accumulate(summary, burst.body());
		}
		if (inner instanceof SpawnShooterAction shooter) {
			accumulate(summary, shooter.body());
		}
		if (inner instanceof FireDanmakuAction danmaku) {
			accumulateHook(summary, danmaku.onExpiry());
			accumulateHook(summary, danmaku.onTrail());
			accumulateHook(summary, danmaku.onHitEntity());
			accumulateHook(summary, danmaku.onHitBlock());
		}
		if (inner instanceof FireLaserAction laser) {
			accumulateHook(summary, laser.onExpiry());
			accumulateHook(summary, laser.onTrail());
			accumulateHook(summary, laser.onHitEntity());
			accumulateHook(summary, laser.onHitBlock());
		}
	}

	private static void accumulateHook(MutableSummary summary, Optional<List<SpellAction>> hook) {
		if (hook.isPresent() && !hook.get().isEmpty()) {
			summary.ordinaryNodes++;
			summary.advancedHookNodes++;
			accumulate(summary, hook.get());
		}
	}

	private static SpellAction unwrap(SpellAction action) {
		while (action instanceof SpellActions.DisabledAction disabled) {
			action = disabled.inner();
		}
		return action;
	}

	/** Capability of the action itself; nested actions are counted separately. */
	static SpellCapability capability(SpellAction action) {
		return directCapability(unwrap(action));
	}

	/** All capability markers contributed by one action, including data-shape rules. */
	public static Set<SpellCapability> capabilities(SpellAction action) {
		SpellAction inner = unwrap(action);
		EnumSet<SpellCapability> result = EnumSet.noneOf(SpellCapability.class);
		SpellCapability direct = directCapability(inner);
		if (direct != null) result.add(direct);
		if (inner instanceof TrackActions.Track track) {
			if (containsTargetCoordinate(track.duration())) result.add(SpellCapability.TARGET_COORDINATE);
		} else if (inner instanceof TrackActions && containsTargetCoordinate(inner)) {
			result.add(SpellCapability.TARGET_COORDINATE);
		}
		if (inner instanceof TrackActions.Vector v && ("target".equals(v.source()) || "target".equals(v.other()))
				|| inner instanceof TrackActions.Laser l && "target".equals(l.direction())
				|| inner instanceof TrackActions.Velocity m && "target".equals(m.direction())
				|| inner instanceof TrackActions.Orbit o && "target".equals(o.direction()))
			result.add(SpellCapability.TARGET_COORDINATE);
		if (inner instanceof TrackActions.Laser l && lifetimeExceeds200(l.lifetimeBound()))
			result.add(SpellCapability.LONG_LIFETIME);
		if (inner instanceof TrackActions.Laser l && "target".equals(l.position()))
			result.add(SpellCapability.ORIGIN_TARGET);
		if (inner instanceof SpellActions.SetVariable set && containsTargetCoordinate(set.value())) {
			result.add(SpellCapability.TARGET_COORDINATE);
		} else if (inner instanceof SpellActions.ConditionalAction conditional
				&& containsTargetCoordinate(conditional.condition())) {
			result.add(SpellCapability.TARGET_COORDINATE);
		} else if (inner instanceof SpellActions.RepeatAction repeat
				&& containsTargetCoordinate(repeat.count())) {
			result.add(SpellCapability.TARGET_COORDINATE);
		} else if (inner instanceof DelayAction delay && containsTargetCoordinate(delay.delayTicks())) {
			result.add(SpellCapability.TARGET_COORDINATE);
		} else if (inner instanceof dev.xkmc.youkaishomecoming.content.spell.action.HoldSourceAction hold
				&& containsTargetCoordinate(hold.duration())) {
			result.add(SpellCapability.TARGET_COORDINATE);
		}
		if (inner instanceof FireDanmakuAction danmaku) {
			if (danmaku.launchVectors().isPresent()) {
				var launch = danmaku.launchVectors().get();
				if ("target".equals(launch.position())) result.add(SpellCapability.ORIGIN_TARGET);
				if ("target".equals(launch.velocity()) || containsTargetCoordinate(danmaku.color()))
					result.add(SpellCapability.TARGET_COORDINATE);
				addEmitterCapabilities(result, null, danmaku.mover(), danmaku.lifetime(),
						danmaku.size(), 1.0, danmaku.count(), danmaku.speed());
			} else {
				addEmitterCapabilities(result, danmaku.origin(), danmaku.mover(), danmaku.lifetime(),
						danmaku.size(), 1.0, danmaku.count(), danmaku.speed(), danmaku.angleOffset(),
						danmaku.spread(), danmaku.elevation(), danmaku.outerCount().orElse(null),
						danmaku.tiltAngle().orElse(null));
			}
			if (danmaku.ysmProjectile().filter(config -> config.enabled()).isPresent()) {
				result.add(SpellCapability.YSM_PROJECTILE);
			}
		} else if (inner instanceof FireLaserAction laser) {
			addEmitterCapabilities(result, laser.origin(), laser.mover(),
					flightLifetime(laser.lifetime(), laser.setupPrepare(), laser.setupStart(), laser.setupEnd()),
					laser.thickness(), 1.0, laser.length(), laser.angleOffset(), laser.elevation());
			if (laser.ysmProjectile().filter(config -> config.enabled()).isPresent()) {
				result.add(SpellCapability.YSM_PROJECTILE);
			}
		} else if (inner instanceof FireTextDanmakuAction text) {
			addEmitterCapabilities(result, text.origin(), text.mover(),
					flightLifetime(text.lifetime(), text.setupPrepare(), text.setupStart(), text.setupEnd()),
					text.size(), TextDanmakuEntity.DEFAULT_SIZE, text.angleOffset(), text.elevation(), text.roll());
		} else if (inner instanceof SpawnShooterAction shooter) {
			NumberProvider lifetime = NumberProvider.constant(shooter.lifetime());
			addEmitterCapabilities(result, shooter.origin(), shooter.mover(), lifetime, null,
					1.0, shooter.count(), shooter.speed(), shooter.angleOffset(), shooter.spread(), shooter.elevation());
			if (shooter.mover().isEmpty()
					&& shooter.facing().mode() == dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterFacing.Mode.FIXED
					&& (containsTargetCoordinate(shooter.facing().yaw()) || containsTargetCoordinate(shooter.facing().pitch()))) {
				result.add(SpellCapability.TARGET_COORDINATE);
			}
		}
		return Set.copyOf(result);
	}

	private static void addEmitterCapabilities(EnumSet<SpellCapability> result,
			dev.xkmc.youkaishomecoming.content.spell.definition.OriginConfig origin,
			Optional<MoverConfig> mover, NumberProvider lifetimeProvider,
			NumberProvider sizeProvider, double sizeDefault, NumberProvider... providers) {
		if (origin != null) {
			if (origin.mode() == dev.xkmc.youkaishomecoming.content.spell.definition.OriginConfig.OriginMode.TARGET
					|| origin.mode() == dev.xkmc.youkaishomecoming.content.spell.definition.OriginConfig.OriginMode.TARGET_FACING) {
				result.add(SpellCapability.ORIGIN_TARGET);
			}
			if (containsTargetCoordinate(origin.offsetX()) || containsTargetCoordinate(origin.offsetY())
					|| containsTargetCoordinate(origin.offsetZ()) || containsTargetCoordinate(origin.rotation())) {
				result.add(SpellCapability.TARGET_COORDINATE);
			}
		}
		for (NumberProvider provider : providers) {
			if (containsTargetCoordinate(provider)) result.add(SpellCapability.TARGET_COORDINATE);
		}
		if (sizeProvider != null && containsTargetCoordinate(sizeProvider)) {
			result.add(SpellCapability.TARGET_COORDINATE);
		}
		if (containsTargetCoordinate(lifetimeProvider)) result.add(SpellCapability.TARGET_COORDINATE);
		if (lifetimeExceeds200(lifetimeProvider)) result.add(SpellCapability.LONG_LIFETIME);
		if (sizeProvider != null && differsFromDefault(sizeProvider, sizeDefault)) {
			result.add(SpellCapability.SIZED_PROJECTILE);
		}
		if (mover != null && mover.isPresent()) {
			MoverConfig config = mover.get();
			if (containsTrackingMover(config)) result.add(SpellCapability.TRACKING_MOVER);
			if (config.usesTrackVector(name -> true)) result.add(SpellCapability.EXPERIMENTAL_FIRE);
			if (config.usesTrackVector("target"::equals) || containsTargetCoordinate(config))
				result.add(SpellCapability.TARGET_COORDINATE);
		}
	}

	private static boolean differsFromDefault(NumberProvider provider, double defaultValue) {
		if (provider instanceof NumberProviders.Constant constant) {
			return Math.abs(constant.value() - defaultValue) > 1.0e-6;
		}
		return true;
	}

	private static NumberProvider flightLifetime(NumberProvider active, int prepare, int expand, int fade) {
		return new NumberProviders.Add(active, NumberProvider.constant((long) prepare + expand + fade));
	}

	private static boolean lifetimeExceeds200(NumberProvider provider) {
		NumberBounds bounds = NumberBounds.resolve(provider);
		return !bounds.bounded() || bounds.max() > 200;
	}

	private static final java.util.regex.Pattern TARGET_TERM = java.util.regex.Pattern.compile(
			"(?<![$\\w])(?:target[XYZ]|t[xyz]|d[xyz]|dist)\\b");

	private static boolean usesTargetTerm(String x, String y, String z) {
		return TARGET_TERM.matcher(x).find() || TARGET_TERM.matcher(y).find() || TARGET_TERM.matcher(z).find();
	}

	private static boolean containsTargetCoordinate(Object value) {
		return containsTargetCoordinate(value, java.util.Collections.newSetFromMap(new IdentityHashMap<>()));
	}

	private static boolean containsTargetCoordinate(Object value, Set<Object> seen) {
		if (value == null || !seen.add(value)) return false;
		if (value instanceof NumberProviders.TargetX || value instanceof NumberProviders.TargetY
				|| value instanceof NumberProviders.TargetZ || value instanceof NumberProviders.TargetHeight) return true;
		if (value instanceof String text) {
			String normalized = text.replace("_", "").toLowerCase(java.util.Locale.ROOT);
			return normalized.contains("targetx") || normalized.contains("targety")
					|| normalized.contains("targetz") || normalized.contains("targetxyz");
		}
		if (value instanceof MoverConfigs.OrbitalMoverConfig orbit
				&& usesTargetTerm(orbit.radius(), orbit.drift(), "")) return true;
		if (value instanceof MoverConfigs.FormulaMoverConfig formula) {
			return (!"none".equals(formula.aim()) && containsTargetCoordinate(formula.speed(), seen))
					|| usesTargetTerm(formula.x(), formula.y(), formula.z());
		}
		if (value instanceof MoverConfigs.TracingConfig trace
				&& usesTargetTerm(trace.offsetX(), trace.offsetY(), trace.offsetZ())) return true;
		// Only providers actually sampled on launch require coordinate permission.
		if (value instanceof MoverConfigs.BezierMoverConfig curve) {
			if (!curve.automatic()) return containsTargetCoordinate(curve.segments(), seen);
			if (curve.segments().size() == 1 && (containsTargetCoordinate(curve.bendRight(), seen)
					|| containsTargetCoordinate(curve.bendUp(), seen))) return true;
			for (var segment : curve.segments()) {
				if (containsTargetCoordinate(segment.endForward(), seen) || containsTargetCoordinate(segment.endRight(), seen)
						|| containsTargetCoordinate(segment.endUp(), seen) || containsTargetCoordinate(segment.duration(), seen)) return true;
			}
			return false;
		}
		if (value instanceof MoverConfigs.AccelerationConfig acceleration && acceleration.vector().isPresent()) {
			return containsTargetCoordinate(acceleration.terminalVx(), seen)
					|| containsTargetCoordinate(acceleration.terminalVy(), seen)
					|| containsTargetCoordinate(acceleration.terminalVz(), seen);
		}
		if (value instanceof Optional<?> optional) return optional.isPresent() && containsTargetCoordinate(optional.get(), seen);
		if (value instanceof Iterable<?> iterable) {
			for (Object child : iterable) if (containsTargetCoordinate(child, seen)) return true;
			return false;
		}
		Class<?> type = value.getClass();
		if (!type.getName().startsWith("dev.xkmc.youkaishomecoming")) return false;
		for (Field field : type.getDeclaredFields()) {
			if (Modifier.isStatic(field.getModifiers())) continue;
			try {
				field.setAccessible(true);
				if (containsTargetCoordinate(field.get(value), seen)) return true;
			} catch (ReflectiveOperationException ignored) {
			}
		}
		return false;
	}

	private static boolean containsTrackingMover(MoverConfig mover) {
		var path = mover.motion();
		if (path instanceof MoverConfigs.CompositeMoverConfig sequence)
			return sequence.segments().stream().anyMatch(segment -> containsTrackingMover(segment.mover()));
		if (path instanceof MoverConfigs.LayeredMoverConfig layered)
			return layered.layers().stream().anyMatch(SpecialNodeCounter::containsTrackingMover);
		return path instanceof MoverConfigs.TracingConfig;
	}

	private static SpellCapability primaryCapability(SpellAction action, SpellCapabilityPolicy policy) {
		return primaryCapability(action, policy, SpellCapabilityPolicies::currentPolicy);
	}

	static SpellCapability primaryCapability(SpellAction action, SpellCapabilityPolicy policy,
			java.util.function.Function<SpellCapability, SpellCapabilityPolicy> policies) {
		for (SpellCapability capability : capabilities(action)) {
			if (policies.apply(capability) == policy) return capability;
		}
		return directCapability(action);
	}

	private static SpellCapabilityPolicy stricter(SpellCapabilityPolicy left, SpellCapabilityPolicy right) {
		return rank(right) > rank(left) ? right : left;
	}

	private static int rank(SpellCapabilityPolicy policy) {
		return switch (policy) {
			case ALLOW -> 0;
			case EXPERIMENTAL -> 1;
			case OP_ONLY -> 2;
			case DENY -> 3;
		};
	}

	private static SpellCapability directCapability(SpellAction action) {
		if (action instanceof SpellActions.BrokenAction) return SpellCapability.BROKEN_NODE;
		if (action instanceof FireDanmakuAction danmaku) {
			return danmaku.launchVectors().isPresent() || isExperimentalBullet(danmaku.bulletType())
					? SpellCapability.EXPERIMENTAL_FIRE : SpellCapability.BASE_FIRE;
		}
		if (action instanceof FireLaserAction || action instanceof FireTextDanmakuAction
				|| action instanceof SpawnShooterAction) return SpellCapability.EXPERIMENTAL_FIRE;
		if (action instanceof TeleportAction || action instanceof TeleportRandomAction) return SpellCapability.TELEPORT;
		if (action instanceof ConfineTargetAction) return SpellCapability.CONFINED_TARGET;
		if (action instanceof EraseEnemyDanmakuAction) return SpellCapability.ERASE_ENEMY_DANMAKU;
		if (action instanceof SpellActions.ClearScreen) return SpellCapability.CLEAR_SCREEN;
		if (action instanceof SetEntityNbtAction) return SpellCapability.SET_ENTITY_NBT;
		if (action instanceof PerformanceExemptAction) return SpellCapability.PERFORMANCE_EXEMPT;
		if (action instanceof SetInvulnerableAction) return SpellCapability.SET_INVULNERABLE;
		if (action instanceof dev.xkmc.youkaishomecoming.content.spell.action.SetDanmakuProtectionAction) return SpellCapability.SET_DANMAKU_PROTECTION;
		if (action instanceof FreezeOnTickAction) return SpellCapability.FREEZE_ON_TICK;
		if (action instanceof SpellActions.ForcePhase) return SpellCapability.FORCE_PHASE;
		if (action instanceof SpellActions.ForceSpell) return SpellCapability.FORCE_SPELL;
		if (action instanceof SpellActions.FireSpell) return SpellCapability.FIRE_SPELL;
		if (action instanceof RunCommandAction) return SpellCapability.RUN_COMMAND;
		if (action instanceof SetSpellCircleAction) return SpellCapability.SET_SPELL_CIRCLE;
		if (action instanceof ShowSpellTitleAction) return SpellCapability.SHOW_SPELL_TITLE;
		if (action instanceof ShowSpellCardAction) return SpellCapability.SHOW_SPELL_CARD;
		if (action instanceof YsmRenderAction) return SpellCapability.YSM_RENDER;
		if (TrackActions.privileged(action)) return SpellCapability.ENCOUNTER_CONTROL;
		if (action instanceof TrackActions.Laser) return SpellCapability.EXPERIMENTAL_FIRE;
		if (action instanceof LegacyTickerAction || action instanceof MarisaPatternAction)
			return SpellCapability.LEGACY_TICKER;
		return null;
	}

	private static boolean isExperimentalBullet(BulletProvider provider) {
		if (provider instanceof BulletProvider.Constant constant) {
			return !constant.bullet().isBillboard();
		}
		if (provider instanceof BulletProvider.Indexed indexed) {
			return indexed.palette().stream().anyMatch(bullet -> !bullet.isBillboard());
		}
		if (provider instanceof BulletProvider.RandomChoice random) {
			return random.palette().stream().anyMatch(bullet -> !bullet.isBillboard());
		}
		// Unknown providers must fail closed: a future provider may select geometry
		// that is not safe for the ordinary player-facing budget.
		return true;
	}

	private static final class MutableSummary {
		private final java.util.function.Function<SpellCapability, SpellCapabilityPolicy> policies;
		private MutableSummary() { this(SpellCapabilityPolicies::currentPolicy); }
		private MutableSummary(java.util.function.Function<SpellCapability, SpellCapabilityPolicy> policies) {
			this.policies = policies;
		}
		private int actionNodes;
		private int ordinaryNodes;
		private int advancedHookNodes;
		private int experimentalNodes;
		private int operatorOnlyNodes;
		private int deniedNodes;
		private int brokenNodes;
		private final EnumMap<SpellCapability, Integer> experimentalByCapability =
				new EnumMap<>(SpellCapability.class);

		private void addExperimental(SpellCapability capability) {
			experimentalNodes++;
			if (capability != null) experimentalByCapability.merge(capability, 1, Integer::sum);
		}

		private Summary freeze() {
			return new Summary(actionNodes, ordinaryNodes, advancedHookNodes,
					experimentalNodes, operatorOnlyNodes, deniedNodes, brokenNodes,
					experimentalByCapability);
		}
	}
}
