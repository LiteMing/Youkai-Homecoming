package dev.xkmc.youkaishomecoming.content.spell.analysis;

import java.util.Locale;

/**
 * Stable, registry-independent capability IDs for spell analysis.
 * Policies (SpellCapabilityPolicy) and scripts must reference these IDs, never Java class names.
 */
public enum SpellCapability {

	BASE_FIRE("base_fire"),
	EXPERIMENTAL_FIRE("experimental_fire"),
	HOOK_ON_EXPIRY("hook_on_expiry"),
	HOOK_ON_TRAIL("hook_on_trail"),
	HOOK_ON_HIT("hook_on_hit"),
	BOSS_ON_DAMAGE("boss_on_damage"),
	ORIGIN_TARGET("origin_target"),
	ORIGIN_ABSOLUTE("origin_absolute"),
	/** Projectile/laser/text size differs from its renderer default. */
	SIZED_PROJECTILE("sized_projectile"),
	/** A projectile/shooter lifetime is above the ordinary 200-tick threshold. */
	LONG_LIFETIME("long_lifetime"),
	/** A numeric expression reads target X/Y/Z coordinates. */
	TARGET_COORDINATE("target_coordinate"),
	/** A mover can retarget/homing-track an entity after launch. */
	TRACKING_MOVER("tracking_mover"),
	CONFINED_TARGET("confine_target"),
	TELEPORT("teleport"),
	ERASE_ENEMY_DANMAKU("erase_enemy_danmaku"),
	CLEAR_SCREEN("clear_screen"),
	SET_ENTITY_NBT("set_entity_nbt"),
	SET_INVULNERABLE("set_invulnerable"),
	SET_DANMAKU_PROTECTION("set_danmaku_protection"),
	FREEZE_ON_TICK("freeze_on_tick"),
	FORCE_PHASE("force_phase"),
	FORCE_SPELL("force_spell"),
	FIRE_SPELL("fire_spell"),
	/** Explicit authoring scope exempting emissions from performance accounting. */
	PERFORMANCE_EXEMPT("performance_exempt"),
	LEGACY_TICKER("legacy_ticker"),
	RUN_COMMAND("run_command"),
	SET_SPELL_CIRCLE("set_spell_circle"),
	SHOW_SPELL_TITLE("show_spell_title"),
	SHOW_SPELL_CARD("show_spell_card"),
	YSM_RENDER("ysm_render"),
	/** Per-instance YSM projectile presentation; creator acknowledgement required. */
	YSM_PROJECTILE("ysm_projectile"),
	/** A JSON fragment the editor salvaged but could not decode. Always denied. */
	BROKEN_NODE("broken_node"),
	ENCOUNTER_CONTROL("encounter_control");

	private final String id;

	SpellCapability(String id) {
		this.id = id;
	}

	public String id() {
		return id;
	}

	@Override
	public String toString() {
		return id;
	}

	public static SpellCapability byId(String id) {
		for (var cap : values()) {
			if (cap.id.equals(id)) return cap;
		}
		throw new IllegalArgumentException("Unknown spell capability: " + id);
	}

	public static String normalize(String id) {
		return id.toLowerCase(Locale.ROOT).replace('-', '_');
	}
}
