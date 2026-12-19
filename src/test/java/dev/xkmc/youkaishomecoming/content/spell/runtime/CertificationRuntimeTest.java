package dev.xkmc.youkaishomecoming.content.spell.runtime;

import com.electronwill.nightconfig.core.CommentedConfig;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.action.*;
import dev.xkmc.youkaishomecoming.content.spell.analysis.*;
import dev.xkmc.youkaishomecoming.content.spell.definition.*;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.*;
import dev.xkmc.youkaishomecoming.content.spell.pilot.DodgePilot;
import dev.xkmc.youkaishomecoming.content.spell.pilot.PilotProfile;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.ObservedMotionProvider;
import dev.xkmc.youkaishomecoming.content.spell.preview.PreviewCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.preview.VirtualSpellScene;
import net.minecraft.world.phys.Vec3;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.Level;
import sun.misc.Unsafe;

import java.util.*;

/** World-free regression of actual Codec freezing, player gates and segment clocks. */
public final class CertificationRuntimeTest {
	private static final ResourceLocation START = new ResourceLocation("p0", "start");
	private static final ResourceLocation NEXT = new ResourceLocation("p0", "next");
	private static final ResourceLocation OTHER = new ResourceLocation("p0", "other");
	private static int checks;
	private static Caster caster;

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(CertificationRuntimeTest.class, args)) return;
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		var config = CommentedConfig.inMemory();
		YHModConfig.COMMON_SPEC.correct(config);
		YHModConfig.COMMON_SPEC.setConfig(config);
		var field = Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		var unsafe = (Unsafe) field.get(null);
		caster = (Caster) unsafe.allocateInstance(Caster.class);
		caster.world = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
		var ordinary = SpellCardType.NORMAL;
		var timed = SpellCardType.TIMEOUT_SPELL;
		var phase = new SpellActions.ForcePhase(NEXT, false);
		var spell = new SpellActions.ForceSpell(OTHER, false);
		check(plan(card(ordinary, 0, null, null)).totalDurationTicks() == 0, "untimed break card");
		try {
			plan(card(timed, 0, null, null));
			throw new AssertionError("zero-duration survival accepted");
		} catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("positive duration"), "survival requires time");
		}
		var old = card(timed, 20, null, phase);
		var live = definition(OTHER, NEXT, SpellItemForm.NONE, Map.of(NEXT, phase(NEXT, 7, 80, null, null)));
		SpellRegistry.register(live);
		try {
			var standalone = SpellRuntime.forPlayerCast(old, null, true);
			check(standalone.resolveDefinition(OTHER) == null && standalone.resolveDefinition(START) == old, "v0 root only");
			check(SpellRuntime.forPlayerCast(old, null, false).resolveDefinition(OTHER) == live, "unissued registry lookup");
			var frozen = plan(card(timed, 20, spell, null));
			var runtime = SpellRuntime.forPlayerCast(frozen.rootDefinition(), frozen, true);
			check(runtime.resolveDefinition(OTHER) == frozen.resolve(OTHER) && runtime.resolveDefinition(OTHER) != live, "frozen completion");
		} finally {
			SpellRegistry.clear();
		}
		check(plan(old).totalDurationTicks() == 20, "ignore unused break path");
		check(SpellHealthPlan.analyzeLegacyBundle(old, id -> null).totalDurationTicks() == 200, "old certificate");
		for (var edge : List.<SpellAction>of(phase, spell)) {
			var normal = plan(card(ordinary, 20, null, edge));
			var survival = plan(card(timed, 20, edge, null));
			check(normal.totalDurationTicks() == 200 && survival.totalDurationTicks() == 200, "quoted route");
			for (int level : new int[]{1, 4}) {
				Host host = new Host(normal, level);
				check(host.runtime.triggerSpellHealthBreak(host), "actual change at level " + level);
				check(host.runtime.getSpellMaxHealth() == 13 && host.runtime.getSpellHealthCompleted() == 10, "new bar");
				check(host.runtime.permissionLevel() == level, "inherited permission");
				Host clock = new Host(survival, level);
				clock.advance(19);
				check(clock.runtime.getSpellMaxHealth() == 10 && clock.timeout == -1, "before boundary");
				clock.advance(1);
				check(clock.runtime.getSpellMaxHealth() == 13 && clock.timeout == -1, "20 ticks");
				var secondSegment = SpellProgressSnapshot.fromRuntime(clock.runtime, clock.runtime.getSpellMaxHealth());
				check(secondSegment.health() == 13 && secondSegment.segmentMaxHealth() == 13
						&& secondSegment.completedHealth() == 10 && secondSegment.totalRemainingHealth() == 13,
						"timeout transition resets projected bar to the new segment");
				clock.advance(179);
				check(clock.timeout == -1, "199 ticks");
				clock.advance(1);
				check(clock.timeout == 200, "final timeout");
			}
			Host revoked = new Host(normal, 1);
			revoked.runtime.setPermissionLevel(0);
			check(!revoked.runtime.triggerSpellHealthBreak(revoked) && revoked.runtime.getSpellMaxHealth() == 10, "revoked");
			Host denied = new Host(survival, 4);
			try {
				SpellCapabilityPolicies.setPolicy(edge == phase ? SpellCapability.FORCE_PHASE : SpellCapability.FORCE_SPELL,
						SpellCapabilityPolicy.DENY);
				denied.advance(20);
				check(denied.timeout == -1 && denied.failed && denied.runtime.getSpellMaxHealth() == 10, "denied transition");
			} finally {
				SpellCapabilityPolicies.clearOverrides();
			}
		}
		preview(unsafe, card(timed, 2, phase, null));
		var host = new Host(plan(card(ordinary, 20, null, phase)), 1);
		host.context().executeList(List.of(phase));
		check(host.runtime.getCurrentPhaseId().equals(START), "free force_phase remains restricted");
		host.runtime.setSpellHealth(10, 20, null, new SpellActions.ForcePhase(NEXT, true));
		check(!host.runtime.triggerSpellHealthBreak(host), "mismatched clear flag");
		dev.xkmc.youkaishomecoming.compat.exposure.PendingPhotoCapturesTest.main(args);
		dev.xkmc.youkaishomecoming.content.item.danmaku.ProxyStartTest.run();
		dev.xkmc.youkaishomecoming.content.spell.certification.CertificationStorageTest.run(unsafe, plan(old));
		System.out.println("CertificationRuntimeTest passed " + checks + " + proxy and storage tests");
	}

	private static SpellHealthPlan plan(SpellDefinition root) {
		return SpellHealthPlan.analyze(root, id -> id.equals(OTHER) ? definition(OTHER, NEXT,
				SpellItemForm.NONE, Map.of(NEXT, phase(NEXT, 13, 180, null, null))) : null);
	}

	private static SpellDefinition card(SpellCardType type, int ticks, SpellAction timeout, SpellAction broken) {
		var form = new SpellItemForm(false, 0, false, Optional.empty(), false, 0, 0, type, false);
		return definition(START, START, form, Map.of(START, phase(START, 10, ticks, timeout, broken),
				NEXT, phase(NEXT, 13, 180, null, null)));
	}

	private static SpellDefinition definition(ResourceLocation id, ResourceLocation entry, SpellItemForm form,
			Map<ResourceLocation, PhaseDefinition> phases) {
		return new SpellDefinition(id, new SpellDisplay("Clock", "", Optional.empty(), Optional.empty()),
				form, entry, phases, DifficultyProfile.DEFAULT);
	}

	private static PhaseDefinition phase(ResourceLocation id, int hp, int ticks, SpellAction timeout, SpellAction broken) {
		var init = new SetSpellHealthAction(SetSpellHealthAction.Mode.SET, NumberProvider.constant(hp),
				NumberProvider.constant(ticks), Optional.ofNullable(timeout), Optional.ofNullable(broken));
		return new PhaseDefinition(id, List.of(init), List.of(), List.of(), List.of(), List.of());
	}

	private static void check(boolean value, String name) {
		if (!value) throw new AssertionError(name);
		checks++;
	}

	/** Skip the client world and rendering only. The scene drives its own timer and real runtime. */
	private static void preview(Unsafe unsafe, SpellDefinition definition) throws Exception {
		var scene = (Scene) unsafe.allocateInstance(Scene.class);
		var holder = (Holder) unsafe.allocateInstance(Holder.class);
		scene.set("holder", holder);
		scene.set("definition", definition);
		scene.set("runtime", new SpellRuntime(definition));
		scene.set("pilot", new DodgePilot(PilotProfile.ENHANCED));
		scene.set("observedProvider", new ObservedMotionProvider());
		scene.set("liveShooterTrails", new java.util.IdentityHashMap<>());
		holder.setOnPhaseSwitch(scene::switchPreviewPhase);
		scene.setTargetPos(new Vec3(1, 2, 3));
		scene.moveTarget(new Vec3(0, 1, -1));
		check(scene.getTargetPos().equals(new Vec3(1, 3, 2)), "local target movement");
		for (int i = 0; i < 2; i++) {
			int frames = i == 0 ? 4 : 2;
			scene.setSpeedIndex(i);
			scene.reset();
			scene.play();
			for (int j = 0; j < frames - 1; j++) scene.tick();
			check(scene.getTotalTick() == 0, "fractional first tick");
			scene.pause();
			scene.tick();
			check(scene.getTotalTick() == 0, "pause stops clock");
			scene.togglePlayPause();
			scene.tick();
			check(scene.getTotalTick() == 1 && scene.getRuntime().getSpellMaxHealth() == 10, "resume fraction");
			scene.tick();
			scene.reset();
			scene.play();
			for (int j = 0; j < frames - 1; j++) scene.tick();
			check(scene.getTotalTick() == 0, "reset clears fraction");
			scene.resetToPhase(START);
			scene.play();
			for (int j = 0; j < frames - 1; j++) scene.tick();
			check(scene.getTotalTick() == 0, "phase reset clears fraction");
			scene.tick();
			scene.step();
			check(!scene.isPlaying() && scene.getTotalTick() == 2 && scene.getCurrentPhaseId().equals(NEXT)
					&& scene.getRuntime().getSpellMaxHealth() == 13, "step through preview timeout");
		}
		scene.setSpeedIndex(4);
		holder.trip = true;
		scene.play();
		scene.tick();
		check(!scene.isPlaying() && scene.getTotalTick() == 3, "4x safety stop has no extra ticks");
	}

	private static final class Scene extends VirtualSpellScene {
		Scene() { super(null); }
		@Override public void releaseYsmPreview() {}
		void set(String name, Object value) throws Exception {
			var field = VirtualSpellScene.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(this, value);
		}
	}

	private static final class Holder extends PreviewCardHolder {
		boolean trip;
		Vec3 target;
		Holder() { super(null); }
		@Override public LivingEntity self() { return caster; }
		@Override public int beginPreviewAction(SpellAction action) { return -1; }
		@Override public void setCasterHealth(float ratio) {}
		long age;
		@Override public boolean canMutateYsmPresentation() { return false; }
		@Override public long getYsmPresentationTime() { return age; }
		@Override public void tick() { age++; }
		@Override public void clear() {}
		@Override public void clearYsmRenderOverride(String target) {}
		@Override public void setTargetCenter(Vec3 value) { target = value; }
		@Override public Vec3 getTargetCenter() { return target; }
		@Override public Vec3 getTargetFeetPos() { return target; }
		@Override public boolean isSafetyTripped() { return trip; }
	}

	private static final class Caster extends Cow {
		ServerLevel world;
		Caster() { super(null, null); }
		@Override public Level level() { return world; }
		@Override public float getHealth() { return 20; }
		@Override public double getAttributeValue(net.minecraft.world.entity.ai.attributes.Attribute attribute) { return 20; }
	}

	private static final class Host implements SpellRuntimeHost {
		SpellRuntime runtime;
		int timeout = -1;
		boolean failed;
		Host(SpellHealthPlan plan, int level) {
			runtime = new SpellRuntime(plan.rootDefinition(), id -> null, plan);
			runtime.setPermissionLevel(level);
			runtime.enterCurrentPhase(this);
		}
		SpellContext context() { return new SpellContext(this, runtime.getDefinition(), runtime, DifficultyModifiers.DEFAULT); }
		void advance(int ticks) {
			for (int n = 0; n < ticks; n++) runtime.tickCurrentPhase(context(), runtime.getTotalTick());
		}
		@Override public void settleSpellHealthTimeout() { timeout = runtime.getTotalTick(); }
		@Override public void spellHealthTransitionFailed() { failed = true; }
		@Override public LivingEntity self() { return caster; }
		@Override public LivingEntity shooter() { return caster; }
		@Override public LivingEntity owner() { return null; }
		@Override public LivingEntity targetEntity() { return null; }
		@Override public boolean isBossHost() { return false; }
		@Override public SpellRuntime getSpellRuntime() { return runtime; }
		@Override public void setSpellRuntime(SpellRuntime value) { runtime = value; }
		@Override public void clearTemporarySpellCircle() {}
		@Override public void eraseDanmaku(net.minecraft.world.entity.player.Player player) {}
		@Override public void syncSpellState() {}
		@Override public float getDamage(dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku.IDanmakuType type) { return 1; }
	}
}
