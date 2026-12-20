package dev.xkmc.youkaishomecoming.content.spell.action;

/** Action lifetime counts damaging ticks. Warning, expansion and fade are additional flight ticks. */
public final class LaserTiming {
	private LaserTiming() {}

	public static long total(long active, int prepare, int expand, int fade) {
		if (active < 0 || prepare < 0 || expand < 0 || fade < 0) return -1;
		long extra = (long) prepare + expand + fade;
		return active > Integer.MAX_VALUE - extra ? -1 : active + extra;
	}

	public static boolean canHit(int age, int start, int end) {
		return age > start && age <= end;
	}
}
