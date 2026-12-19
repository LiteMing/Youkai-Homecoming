package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventHandler;

public final class YHDanmakuKubeJSEvents {

	public static final EventGroup GROUP = EventGroup.of("YHDanmakuEvents");
	public static final EventHandler PROJECTILE_SPAWNED = GROUP.client(
			"projectileSpawned", () -> YHDanmakuProjectileSpawnEventJS.class);
	public static final EventHandler PROJECTILE_UPDATED = GROUP.client(
			"projectileUpdated", () -> YHDanmakuProjectileEventJS.class);
	public static final EventHandler PROJECTILE_REMOVED = GROUP.client(
			"projectileRemoved", () -> YHDanmakuProjectileRemovedEventJS.class);
	public static final EventHandler PROJECTILES_RESET = GROUP.client(
			"projectilesReset", () -> YHDanmakuProjectilesResetEventJS.class);
	public static final EventHandler WORLD_PROJECTILE_ADDED = GROUP.client(
			"worldProjectileAdded", () -> YHDanmakuWorldProjectileEventJS.class);
	public static final EventHandler WORLD_PROJECTILE_REMOVED = GROUP.client(
			"worldProjectileRemoved", () -> YHDanmakuWorldProjectileEventJS.class);
	public static final EventHandler SPELL_CARD_PRESENTATION_STARTED = GROUP.client(
			"spellCardPresentationStarted", () -> YHDanmakuSpellCardPresentationEventJS.class);
	public static final EventHandler SPELL_CARD_PRESENTATION_ENDED = GROUP.client(
			"spellCardPresentationEnded", () -> YHDanmakuSpellCardPresentationEndedEventJS.class);

	private YHDanmakuKubeJSEvents() {
	}
}
