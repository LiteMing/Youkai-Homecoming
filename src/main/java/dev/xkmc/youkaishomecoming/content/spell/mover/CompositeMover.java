package dev.xkmc.youkaishomecoming.content.spell.mover;

import dev.xkmc.fastprojectileapi.entity.ProjectileMovement;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;

/**
 * Composite (segmented) mover: chains multiple movers sequentially in time.
 * Each segment has a duration; when the current segment's time expires, the next one starts.
 *
 * Now extends TargetPosMover so it works correctly when nested inside LayeredMover.
 * For sub-movers that are TargetPosMover, delegates to their pos() directly.
 * For non-TargetPosMover sub-movers (rare), falls back to velocity-based delta computation.
 */
@SerialClass
public class CompositeMover extends TargetPosMover {

	@SerialClass.SerialField
	private final ArrayList<Entry> list = new ArrayList<>();

	@SerialClass.SerialField
	private int total = 0;

	@SerialClass.SerialField
	private Vec3 origin;

	public CompositeMover() {}

	public CompositeMover(Vec3 origin) {
		this.origin = origin;
	}

	public CompositeMover add(int duration, DanmakuMover mover) {
		list.add(new Entry(total, duration, mover));
		total += duration;
		return this;
	}

	@Override
	public void prepare(MoverOwner owner) {
		for (Entry entry : list) {
			entry.mover.prepare(owner);
		}
	}

	@Override
	public void prepare(MoverOwner owner, int tick) {
		for (int i = 0; i < list.size(); i++) {
			if (i + 1 == list.size() || tick <= list.get(i + 1).startTick) {
				Entry entry = list.get(i);
				entry.mover.prepare(owner, tick - entry.startTick);
				return;
			}
		}
	}

	@Override
	public Vec3 pos(MoverInfo info) {
		// Tick d completes the d-th step. The following segment takes its first step at d + 1.
		Vec3 base = null;
		for (int i = 0; i < list.size(); i++) {
			Entry entry = list.get(i);
			var path = FixedDirMover.pathOf(entry.mover);
			int age = info.tick() - entry.startTick;
			boolean active = i + 1 == list.size() || age <= entry.duration;
			int local = active ? age : entry.duration;
			if (path instanceof TargetPosMover absolute) {
				Vec3 point = absolute.pos(new MoverInfo(local, info.prevPos(), info.prevVel(), info.self(), info.ownerInfo()));
				if (base == null) base = point;
				else {
					Vec3 start = absolute.pos(new MoverInfo(0, info.prevPos(), info.prevVel(), info.self(), info.ownerInfo()));
					base = base.add(point.subtract(start));
				}
			} else if (path instanceof ZeroMover) {
				// A stop holds this path's endpoint, never the sum of its sibling layers.
				if (base == null) base = origin == null ? info.prevPos() : origin;
			} else {
				// Live steering cannot be reconstructed by sampling a past tick. Persist its
				// last actual position and make repeat samples in the same tick idempotent.
				if (base == null) base = origin == null ? info.prevPos() : origin;
				if (local > 0) {
					if (active && local > entry.sampleTick) {
						var step = path.move(new MoverInfo(local, info.prevPos(), info.prevVel(), info.self(), info.ownerInfo()));
						// Steering sees world coordinates. Accumulate its displacement in this
						// segment's frame so an outer segment's offset is applied exactly once.
						Vec3 previous = entry.sampleTick == 0 ? base : entry.endpoint;
						entry.endpoint = previous.add(step.vec());
						entry.sampleTick = local;
					}
					if (entry.sampleTick > 0) base = entry.endpoint;
				}
			}
			if (active) return base;
		}
		return info.prevPos();
	}

	Vec3 overrideAt(int tick) {
		for (int i = list.size() - 1; i >= 0; i--) {
			var entry = list.get(i);
			if (i == 0 || tick > entry.startTick) return FixedDirMover.overrideAt(entry.mover, tick - entry.startTick);
		}
		return null;
	}

	@Override
	public ProjectileMovement move(MoverInfo info) {
		var facing = overrideAt(info.tick());
		if (facing == null) return super.move(info);
		return new ProjectileMovement(pos(info).subtract(info.prevPos()), ProjectileMovement.of(facing).rot());
	}

	public void addEnd() {
		if (!list.isEmpty()) {
			var lastEntry = list.get(list.size() - 1);
			if (lastEntry.mover instanceof RectMover rect) {
				int lastDuration = lastEntry.duration;
				add(20, rect.toStatic(lastDuration));
			}
		}
	}

	@SerialClass
	public static class Entry {
		@SerialClass.SerialField
		public int startTick;
		@SerialClass.SerialField
		public int duration;
		@SerialClass.SerialField
		public DanmakuMover mover;
		@SerialClass.SerialField
		public Vec3 endpoint = Vec3.ZERO;
		@SerialClass.SerialField
		public int sampleTick;

		@Deprecated
		public Entry() {
		}

		public Entry(int startTick, int duration, DanmakuMover mover) {
			this.startTick = startTick;
			this.duration = duration;
			this.mover = mover;
		}
	}
}
