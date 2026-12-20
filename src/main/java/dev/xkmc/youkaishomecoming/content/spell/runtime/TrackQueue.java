package dev.xkmc.youkaishomecoming.content.spell.runtime;

import dev.xkmc.youkaishomecoming.content.spell.action.SpellAction;
import dev.xkmc.youkaishomecoming.content.spell.action.TrackActions;
import dev.xkmc.youkaishomecoming.content.spell.preview.PreviewCardHolder;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathMode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Ordered, independently clocked instances. Only state is persisted, never executable actions. */
public final class TrackQueue {
	private static final int MAX_ACTIVE = 64;
	private final List<TrackFrame> active = new ArrayList<>();

	static boolean trusted(SpellContext ctx) {
		return !ctx.runtime().hasPlayerPermissions() && (ctx.holder() instanceof PreviewCardHolder
				|| ctx.host() != null && ctx.host().isBossHost());
	}

	private static TrackActions.Track resolve(List<SpellAction> actions, String name) {
		for (var action : actions) {
			if (action instanceof TrackActions.Track t && t.name().equals(name)) return t;
		}
		return null;
	}

	public void start(SpellContext ctx, TrackActions.Start start) {
		if (active.size() >= MAX_ACTIVE || ctx instanceof TrackContext) return;
		var phase = ctx.definition().getPhase(ctx.currentPhaseId());
		if (phase == null) return;
		var t = resolve(phase.onTick, start.name());
		if (t == null || !ctx.canExecute(t) || t.requiresTarget() && ctx.holder().target() == null) return;
		// The analyzer charges the entire body on every tick, once per declaration.
		// Only trusted encounter casts may overlap instances of the same track.
		if (!trusted(ctx) && start.overlap()) return;
		if (!start.overlap() && active.stream().anyMatch(f -> f.name.equals(t.name()))) return;
		int min = Math.max(1, Math.min(1024, (int) start.minCycles().get(ctx)));
		int max = Math.max(min, Math.min(1024, (int) start.maxCycles().get(ctx)));
		// Independent cycle selection must not consume the caster's projectile RNG stream.
		int cycles = min == max ? min : min + (int) (Math.random() * (max - min + 1));
		var target = ctx.holder().target();
		Vec3 aim = target == null ? ctx.holder().forward() : target.subtract(ctx.holder().center()).normalize();
		active.add(new TrackFrame(t.name(), cycles, aim));
	}

	void tick(SpellContext ctx, List<SpellAction> actions) {
		if (active.isEmpty()) return;
		boolean trusted = trusted(ctx);
		var preview = ctx.holder() instanceof PreviewCardHolder p ? p : null;
		if (preview != null) preview.self().setDeltaMovement(Vec3.ZERO);
		for (int i = 0; i < active.size();) {
			var frame = active.get(i);
			if (!trusted) frame.emitterId = null;
			var track = resolve(actions, frame.name);
			boolean done = track == null || !ctx.canExecute(track) || track.requiresTarget() && ctx.holder().target() == null;
			if (!done) {
				frame.orbitActive = false;
				if (ctx.self().level() instanceof net.minecraft.server.level.ServerLevel level) frame.level = level;
				var local = new TrackContext(ctx, frame);
				local.executeList(track.body());
				if (i >= active.size() || active.get(i) != frame) return; // Phase changed inside the body.
				if (!frame.orbitActive) frame.stop(DanmakuDeathMode.DRAIN);
				int duration = Math.max(1, Math.min(36000, (int) track.duration().get(local)));
				if (++frame.tick >= duration) {
					frame.tick = 0;
					frame.cycles--;
				}
				done = frame.finished || frame.cycles <= 0;
			}
			if (done) {
				frame.stop(DanmakuDeathMode.DRAIN);
				active.remove(i);
			} else i++;
		}
		if (preview != null) {
			var delta = preview.self().getDeltaMovement();
			if (delta.lengthSqr() > 0) preview.setCasterCenter(preview.center().add(delta));
		}
	}

	public void clear() {
		for (var frame : active) {
			frame.finished = true;
			frame.stop(DanmakuDeathMode.CLEAR);
		}
		active.clear();
	}

	void save(CompoundTag tag) {
		if (active.isEmpty()) return;
		var list = new ListTag();
		for (var frame : active) list.add(frame.save());
		tag.put("ActionTracks", list);
	}

	void load(CompoundTag tag, List<SpellAction> actions, boolean player) {
		clear();
		var list = tag.getList("ActionTracks", Tag.TAG_COMPOUND);
		for (int i = 0; i < Math.min(MAX_ACTIVE, list.size()); i++) {
			var data = list.getCompound(i);
			String name = data.getString("Name");
			if (resolve(actions, name) == null || player && active.stream().anyMatch(f -> f.name.equals(name))) continue;
			var frame = TrackFrame.load(data);
			if (player) frame.emitterId = null;
			active.add(frame);
		}
	}
}
