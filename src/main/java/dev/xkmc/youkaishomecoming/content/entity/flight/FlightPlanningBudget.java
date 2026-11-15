package dev.xkmc.youkaishomecoming.content.entity.flight;

import dev.xkmc.youkaishomecoming.init.data.YHModConfig;

import java.util.Map;
import java.util.WeakHashMap;

/** Server-thread work accounting. Worlds do not retain departed actors or stopped servers. */
final class FlightPlanningBudget {

	private static final Map<Object, Counter> WORLDS = new WeakHashMap<>();
	private static class Counter { long tick; int used; }
	private long tick = Long.MIN_VALUE;
	private int used;

	boolean spend(Object world, long now, int amount, boolean nativeSearch) {
		if (tick != now) { tick = now; used = 0; }
		int local = YHModConfig.COMMON.flightAvoidanceQueriesPerTick.get();
		if (!nativeSearch && used + amount > local) return false;
		Counter counter = WORLDS.computeIfAbsent(world, ignored -> new Counter());
		if (counter.tick != now) { counter.tick = now; counter.used = 0; }
		if (counter.used + amount > YHModConfig.COMMON.flightAvoidanceWorldBudget.get()) return false;
		used += amount;
		counter.used += amount;
		return true;
	}
}
