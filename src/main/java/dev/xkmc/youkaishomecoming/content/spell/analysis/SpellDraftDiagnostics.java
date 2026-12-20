package dev.xkmc.youkaishomecoming.content.spell.analysis;

import dev.xkmc.youkaishomecoming.content.spell.action.*;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Shared draft preflight. It explains existing certification rules without granting execution rights. */
public final class SpellDraftDiagnostics {
	public static final String LANG = "youkaishomecoming.spell.diagnostic.";
	private SpellDraftDiagnostics() { }

	public record Finding(boolean blocking, String path, Component message) { }
	public record Report(List<Finding> findings) {
		public static final Report EMPTY = new Report(List.of());
		public Report { findings = List.copyOf(findings); }
		public boolean blocked() { return findings.stream().anyMatch(Finding::blocking); }
		public List<Finding> at(String path) {
			return findings.stream().filter(f -> f.path().isEmpty() || related(f.path(), path)).toList();
		}
		private static boolean related(String a, String b) {
			return a.equals(b) || a.startsWith(b + "/") || b.startsWith(a + "/");
		}
	}

	private record Use(String path, SpellCapability capability, boolean quota, boolean active) { }
	private record Emitter(String path, boolean active) { }

	public static String phasePath(ResourceLocation spell, ResourceLocation phase) {
		return "spell/" + spell + "/phase/" + phase;
	}

	public static Report inspect(SpellDefinition root, SpellDraftContext context,
			Function<ResourceLocation, SpellDefinition> resolver) {
		if (root == null) return Report.EMPTY;
		List<Finding> findings = new ArrayList<>();
		boolean nonSpell = root.itemForm.cardType().isNonSpell();
		if (!context.hasDraft()) add(findings, !nonSpell, "", "missing_draft");
		List<SpellDefinition> definitions = List.of(root);
		long window = context.limits().certificationWindowTicks();
		if (!nonSpell) {
			try {
				SpellHealthPlan plan = SpellHealthPlan.analyze(root, resolver);
				definitions = new ArrayList<>(plan.definitions().values());
				if (plan.totalDurationTicks() > 0) window = Math.min(window, plan.totalDurationTicks());
			} catch (IllegalArgumentException e) {
				add(findings, true, "", "health", detail(e));
			}
		}
		SpecialNodeCounter.Summary nodes = SpecialNodeCounter.summarize(definitions, context::policy);
		List<Use> uses = new ArrayList<>(); List<Emitter> emitters = new ArrayList<>();
		List<SpellAnalysis> analyses = new ArrayList<>();
		for (SpellDefinition definition : definitions) {
			if (!nonSpell) try {
				CertificationActionPlacement.validate(definition);
			} catch (CertificationActionPlacement.PlacementException e) {
				add(findings, true, "spell/" + definition.id + "/phase/" + e.path(), "placement");
			}
			for (var entry : definition.phases.entrySet()) {
				String phase = phasePath(definition.id, entry.getKey());
				walk(entry.getValue().onEnter, phase + "/on_enter", true, false, context, uses, emitters);
				walk(entry.getValue().onTick, phase + "/on_tick", true, false, context, uses, emitters);
				walk(entry.getValue().onExit, phase + "/on_exit", true, false, context, uses, emitters);
				if (!entry.getValue().onDamage.isEmpty()) uses.add(new Use(phase + "/on_damage", SpellCapability.BOSS_ON_DAMAGE, true, true));
				walk(entry.getValue().onDamage, phase + "/on_damage", true, false, context, uses, emitters);
			}
			try {
				SpellAnalysisLimits limits = context.limits().withCertificationWindow(window);
				analyses.add(nonSpell ? SpellAnalyzer.analyzeNonSpellPreview(definition, limits, context.power())
						: SpellAnalyzer.analyzePreview(definition, limits));
			} catch (SpellAnalysisException e) {
				if (e.diagnostics().isEmpty()) add(findings, true, "", "analysis", detail(e));
				else for (SpellDiagnostic diagnostic : e.diagnostics()) {
					add(findings, diagnostic.isError(), "spell/" + definition.id + "/" + diagnostic.path(), "analysis", diagnostic.message());
				}
			}
		}
		for (Use use : uses) {
			SpellCapability cap = use.capability();
			SpellCapabilityPolicy policy = context.policy(cap);
			if (policy == SpellCapabilityPolicy.DENY || !nonSpell && policy == SpellCapabilityPolicy.OP_ONLY) {
				add(findings, !nonSpell || policy == SpellCapabilityPolicy.DENY, use.path(),
						policy == SpellCapabilityPolicy.DENY ? "denied" : "operator", capability(cap));
			}
			if (policy != SpellCapabilityPolicy.DENY && use.active() && context.permission() < context.requiredPermission(cap)) {
				add(findings, false, use.path(), "permission", capability(cap), context.requiredPermission(cap), context.permission());
			}
			if (!nonSpell && use.quota()) {
				int used = context.budget().legacyExperimentalQuota() > 0 ? nodes.experimentalNodes() : nodes.experimentalCount(cap);
				int grant = context.budget().legacyExperimentalQuota() > 0 ? context.budget().legacyExperimentalQuota() : context.budget().experimentalGrant(cap);
				if (used > grant) add(findings, true, use.path(), "grant", context.rank().tierNumber(), capability(cap), used, grant);
			}
		}
		if (context.permission() == 0) add(findings, false, "", "casting_forbidden");
		if (!nonSpell && nodes.ordinaryNodes() > context.budget().freeNodeCount()) {
			add(findings, false, "", "node_cost", nodes.ordinaryNodes(), context.budget().freeNodeCount());
		}
		if (analyses.size() == definitions.size() && !analyses.isEmpty()) {
			SpellAnalysis analysis = SpellAnalysis.combine(analyses);
			if (!nonSpell) {
				metric(findings, emitters, "spawn", analysis.maxSpawnPerTick(), Math.min(context.budget().maxSpawnPerTick(), context.limits().maxSpawnPerTick()), context);
				metric(findings, emitters, "peak", analysis.peakAliveUpperBound(), Math.min(context.budget().maxPeakAlive(), context.limits().maxPeakAlive()), context);
				metric(findings, emitters, "projectile_ticks", analysis.projectileTicks(), Math.min(context.budget().maxProjectileTicks(), context.limits().maxProjectileTicks()), context);
				long hookLimit = Math.min(context.budget().maxHookExecutions(), context.limits().maxHookExecutions());
				if (analysis.hookExecutionUpperBound() > hookLimit) {
					boolean attached = false;
					for (Use use : uses) if (use.active() && (SpellCapabilityPolicies.isHookCapability(use.capability()) || use.capability() == SpellCapability.BOSS_ON_DAMAGE)) {
						add(findings, true, use.path(), "metric", metricName("hooks"), analysis.hookExecutionUpperBound(), hookLimit, context.rank().tierNumber()); attached = true;
					}
					if (!attached) add(findings, true, "", "metric", metricName("hooks"), analysis.hookExecutionUpperBound(), hookLimit, context.rank().tierNumber());
				}
			}
		}
		return new Report(findings);
	}

	private static void metric(List<Finding> findings, List<Emitter> emitters, String metric, long used, long limit, SpellDraftContext context) {
		if (used <= limit) return;
		boolean attached = false;
		for (Emitter emitter : emitters) if (emitter.active()) {
			add(findings, true, emitter.path(), "metric", metricName(metric), used, limit, context.rank().tierNumber()); attached = true;
		}
		if (!attached) add(findings, true, "", "metric", metricName(metric), used, limit, context.rank().tierNumber());
	}

	private static Component metricName(String metric) { return Component.translatable(LANG + "metric." + metric); }
	public static Component capability(SpellCapability cap) { return Component.translatable(LANG + "cap." + cap.id()); }
	private static String detail(Exception error) { return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage(); }
	private static void add(List<Finding> findings, boolean blocking, String path, String key, Object... args) {
		findings.add(new Finding(blocking, path, Component.translatable(LANG + key, args)));
	}

	private static void walk(List<SpellAction> actions, String path, boolean active, boolean exempt, SpellDraftContext context,
			List<Use> uses, List<Emitter> emitters) {
		for (int i = 0; i < actions.size(); i++) {
			SpellAction action = actions.get(i); String at = path + "/" + i;
			boolean enabled = active;
			while (action instanceof SpellActions.DisabledAction disabled) { action = disabled.inner(); enabled = false; }
			SpellCapabilityPolicy primary = SpecialNodeCounter.policy(action, context::policy);
			SpellCapability quota = SpecialNodeCounter.primaryCapability(action, primary, context::policy);
			for (SpellCapability cap : SpecialNodeCounter.capabilities(action)) {
				uses.add(new Use(at, cap, primary == SpellCapabilityPolicy.EXPERIMENTAL && cap == quota, enabled));
			}
			if (!exempt && (action instanceof FireDanmakuAction || action instanceof FireLaserAction
					|| action instanceof TrackActions.Bullet || action instanceof TrackActions.Laser
					|| action instanceof FireTextDanmakuAction || action instanceof SpawnShooterAction)) emitters.add(new Emitter(at, enabled));
			if (action instanceof SpellActions.ConditionalAction c) {
				walk(c.ifTrue(), at + "/if_true", enabled, exempt, context, uses, emitters);
				walk(c.ifFalse(), at + "/if_false", enabled, exempt, context, uses, emitters);
			} else if (action instanceof SpellActions.SequenceAction c) walk(c.actions(), at + "/actions", enabled, exempt, context, uses, emitters);
			else if (action instanceof SpellActions.RepeatAction c) walk(c.body(), at + "/body", enabled, exempt, context, uses, emitters);
			else if (action instanceof PerformanceExemptAction c) walk(c.body(), at + "/body", enabled, true, context, uses, emitters);
			else if (action instanceof BodyAction c) walk(c.body(), at + "/body", enabled, exempt, context, uses, emitters);
			else if (action instanceof BurstAction c) walk(c.body(), at + "/body", enabled, exempt, context, uses, emitters);
			else if (action instanceof SpawnShooterAction c) walk(c.body(), at + "/body", enabled, exempt, context, uses, emitters);
			else if (action instanceof HoldSourceAction c) walk(c.onRelease(), at + "/on_release", enabled, exempt, context, uses, emitters);
			else if (action instanceof FireDanmakuAction c) {
				hook(c.onExpiry().orElse(List.of()), at, "on_expiry", SpellCapability.HOOK_ON_EXPIRY, enabled, exempt, context, uses, emitters);
				hook(c.onTrail().orElse(List.of()), at, "on_trail", SpellCapability.HOOK_ON_TRAIL, enabled, exempt, context, uses, emitters);
				hook(c.onHitEntity().orElse(List.of()), at, "on_hit_entity", SpellCapability.HOOK_ON_HIT, enabled, exempt, context, uses, emitters);
				hook(c.onHitBlock().orElse(List.of()), at, "on_hit_block", SpellCapability.HOOK_ON_HIT, enabled, exempt, context, uses, emitters);
			} else if (action instanceof FireLaserAction c) {
				hook(c.onExpiry().orElse(List.of()), at, "on_expiry", SpellCapability.HOOK_ON_EXPIRY, enabled, exempt, context, uses, emitters);
				hook(c.onTrail().orElse(List.of()), at, "on_trail", SpellCapability.HOOK_ON_TRAIL, enabled, exempt, context, uses, emitters);
				hook(c.onHitEntity().orElse(List.of()), at, "on_hit_entity", SpellCapability.HOOK_ON_HIT, enabled, exempt, context, uses, emitters);
				hook(c.onHitBlock().orElse(List.of()), at, "on_hit_block", SpellCapability.HOOK_ON_HIT, enabled, exempt, context, uses, emitters);
			}
		}
	}

	private static void hook(List<SpellAction> actions, String path, String name, SpellCapability cap, boolean active,
			boolean exempt, SpellDraftContext context, List<Use> uses, List<Emitter> emitters) {
		if (!actions.isEmpty()) uses.add(new Use(path + "/" + name, cap, false, active));
		walk(actions, path + "/" + name, active, exempt, context, uses, emitters);
	}
}
