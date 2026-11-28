package dev.xkmc.youkaishomecoming.compat.stg.control;

import com.mojang.blaze3d.platform.InputConstants;
import com.electronwill.nightconfig.core.CommentedConfig;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay.Preset;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import static dev.xkmc.youkaishomecoming.compat.stg.control.ToggleKeyChord.Result.*;

/** Narrow input regressions; does not start Minecraft or connect to a server. */
public final class ToggleKeyChordTest {

	private static int checks;

	public static void main(String[] args) throws Exception {
		testKeyEdges();
		testRebindingAndFocus();
		testConflictingBindings();
		testSpellKeyConfig();
		testCombatFlightInput();
		testCombatFlightWheel();
		System.out.println("ToggleKeyChordTest: all " + checks + " checks passed");
	}

	private static void testCombatFlightInput() {
		check("arrows win while WASD and arrows are both held",
				CombatFlightMotion.usesClassicKeys(true, true, false, false));
		check("holding WASD takes over even with mouse movement enabled",
				!CombatFlightMotion.usesClassicKeys(false, true, false, true));
		check("releasing WASD returns to mouse movement with the focus key",
				CombatFlightMotion.usesClassicKeys(false, false, false, true));
		check("the separate classic lift bindings can move without arrows",
				CombatFlightMotion.usesClassicKeys(false, false, true, false));
		check("first-person mouse look keeps vanilla lift bindings with no arrows held",
				!CombatFlightMotion.usesClassicKeys(false, false, false, false));
		check("classic flight starts at cruise and Shift halves it",
				CombatFlightMotion.speedTier(true, false) == 1 && CombatFlightMotion.speedTier(true, true) == 0.5);
		check("WASD flight starts at half speed and sprint requests cruise",
				CombatFlightMotion.speedTier(false, false) == 0.5 && CombatFlightMotion.speedTier(false, true) == 1);
		Vec3 forward = new Vec3(0, 0, 1);
		check("horizontal classic arrows use the camera heading",
				CombatFlightMotion.keyboardInput(forward, 1, 0, 0, false).equals(forward));
		check("vertical classic arrows go up and down",
				CombatFlightMotion.keyboardInput(forward, 1, 0, 0, true).equals(new Vec3(0, 1, 0))
						&& CombatFlightMotion.keyboardInput(forward, -1, 0, 0, true).equals(new Vec3(0, -1, 0)));
		check("vertical classic independent height keys move along camera depth",
				CombatFlightMotion.keyboardInput(forward, 0, 0, 1, true).equals(forward));
		check("both planes keep the same camera-relative strafe",
				CombatFlightMotion.keyboardInput(forward, 0, 1, 0, true).equals(new Vec3(1, 0, 0)));
		Vec3 input = new Vec3(2, 1, 1);
		Vec3 cruise = CombatFlightMotion.displacement(input, 0.05, 1, 1);
		check("all axes share the half-speed tier",
				CombatFlightMotion.displacement(input, 0.05, 1, 0.5).equals(cruise.scale(0.5)));
		double cap = 0.1 * 0.98F / (1 - 0.91F);
		check("mouse plus keyboard is capped to one input vector",
				Math.abs(CombatFlightMotion.displacement(forward.scale(2), 0.05, 1, 1).z - cap) < 1.0E-9);
		for (Vec3 direction : new Vec3[]{new Vec3(1, 0, 0), new Vec3(-1, 0, 0),
				new Vec3(0, 1, 0), new Vec3(0, -1, 0), forward, forward.reverse()}) {
			check("equal cruise speed in direction " + direction,
					Math.abs(CombatFlightMotion.displacement(direction, 0.05, 1, 1).length() - cap) < 1.0E-9);
		}
		check("three-axis diagonal shares the cruise cap", Math.abs(cruise.length() - cap) < 1.0E-9);
		check("release and reversal have no accumulated input",
				CombatFlightMotion.displacement(Vec3.ZERO, 0.05, 1, 1).lengthSqr() == 0
						&& CombatFlightMotion.displacement(input.reverse(), 0.05, 1, 1).distanceTo(cruise.reverse()) < 1.0E-9);
	}

	private static void testCombatFlightWheel() {
		check("wheel opens on the default first-person option", CombatControlWheelOverlay.presetAt(0, 0) == Preset.CENTER);
		check("small mouse movements stay in the center", CombatControlWheelOverlay.presetAt(4, -3) == Preset.CENTER);
		check("wheel selects left", CombatControlWheelOverlay.presetAt(-30, 3) == Preset.LEFT);
		check("wheel selects right", CombatControlWheelOverlay.presetAt(30, -3) == Preset.RIGHT);
		check("wheel selects up", CombatControlWheelOverlay.presetAt(3, -30) == Preset.UP);
		check("wheel selects down", CombatControlWheelOverlay.presetAt(-3, 30) == Preset.DOWN);
	}

	private static void testKeyEdges() {
		ToggleKeyChord chord = new ToggleKeyChord();
		int key = GLFW.GLFW_KEY_F;
		check("plain F is left to vanilla", chord.handle(key, GLFW.GLFW_PRESS, key, false) == IGNORED);
		check("a different key is not a toggle", chord.handle(GLFW.GLFW_KEY_G, GLFW.GLFW_PRESS, key, true) == IGNORED);
		check("unknown key is ignored", chord.handle(GLFW.GLFW_KEY_UNKNOWN, GLFW.GLFW_PRESS, key, true) == IGNORED);
		check("release alone does not toggle", chord.handle(key, GLFW.GLFW_RELEASE, key, true) == IGNORED);
		check("Shift+F press toggles", chord.handle(key, GLFW.GLFW_PRESS, key, true) == TRIGGERED);
		check("holding F does not toggle again", chord.handle(key, GLFW.GLFW_REPEAT, key, true) == CONSUMED);
		check("a duplicate press does not toggle again", chord.handle(key, GLFW.GLFW_PRESS, key, true) == CONSUMED);
		check("modifier release is independent", chord.handle(GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_RELEASE, key, false) == IGNORED);
		check("repeat after releasing Shift stays consumed", chord.handle(key, GLFW.GLFW_REPEAT, key, false) == CONSUMED);
		check("unrelated keys still work while held", chord.handle(GLFW.GLFW_KEY_G, GLFW.GLFW_PRESS, key, false) == IGNORED);
		check("release ends consumption", chord.handle(key, GLFW.GLFW_RELEASE, key, false) == CONSUMED);
		check("plain F works after the chord", chord.handle(key, GLFW.GLFW_PRESS, key, false) == IGNORED);
		check("next chord press can exit combat", chord.handle(key, GLFW.GLFW_PRESS, key, true) == TRIGGERED);
	}

	private static void testSpellKeyConfig() throws Exception {
		CommentedConfig config = CommentedConfig.inMemory();
		YHModConfig.CLIENT_SPEC.correct(config);
		YHModConfig.CLIENT_SPEC.setConfig(config);
		check("control notices are quiet by default", !YHModConfig.CLIENT.combatControlNoticesEnabled.get());
		check("status categories keep existing HUD defaults", YHModConfig.CLIENT.combatStatusControlMode.get()
				&& YHModConfig.CLIENT.combatStatusAutoDodge.get() && YHModConfig.CLIENT.combatStatusRoute.get());
		check("STG entry is a routine notice", ClassicControlClient.isControlModeNotice(
				dev.xkmc.youkaishomecoming.init.data.YHLangData.STG_ENTER.get()));
		check("STG exit is a routine notice", ClassicControlClient.isControlModeNotice(
				dev.xkmc.youkaishomecoming.init.data.YHLangData.STG_EXIT.get()));
		check("missing card errors are never filtered as mode notices", !ClassicControlClient.isControlModeNotice(
				dev.xkmc.youkaishomecoming.init.data.YHLangData.STG_NEED_SPELL.get()));
		check("ordinary chat is never filtered as a mode notice", !ClassicControlClient.isControlModeNotice(
				net.minecraft.network.chat.Component.literal("ordinary chat")));
		var mode = ClassicControlClient.class.getDeclaredField("enabled");
		mode.setAccessible(true);
		boolean previous = mode.getBoolean(null);
		try {
			check("spell keys are unrestricted by default",
					!YHModConfig.CLIENT.classicControlSpellKeysOnlyInClassic.get());
			for (boolean restricted : new boolean[]{false, true}) {
				YHModConfig.CLIENT.classicControlSpellKeysOnlyInClassic.set(restricted);
				for (boolean classic : new boolean[]{false, true}) {
					mode.setBoolean(null, classic);
					check("configured spell keys: restricted=" + restricted + ", classic=" + classic,
							ClassicControlClient.configuredSpellKeysEnabled() == (!restricted || classic));
				}
			}
		} finally {
			mode.setBoolean(null, previous);
			YHModConfig.CLIENT.classicControlSpellKeysOnlyInClassic.set(false);
		}
	}

	private static void testRebindingAndFocus() {
		ToggleKeyChord chord = new ToggleKeyChord();
		int oldKey = GLFW.GLFW_KEY_F;
		int newKey = GLFW.GLFW_KEY_G;
		check("original binding starts the chord", chord.handle(oldKey, GLFW.GLFW_PRESS, oldKey, true) == TRIGGERED);
		check("a held key is consumed after rebinding", chord.handle(oldKey, GLFW.GLFW_REPEAT, newKey, false) == CONSUMED);
		check("the old key can still be released", chord.handle(oldKey, GLFW.GLFW_RELEASE, newKey, false) == CONSUMED);
		check("old binding no longer toggles", chord.handle(oldKey, GLFW.GLFW_PRESS, newKey, true) == IGNORED);
		check("configured binding toggles", chord.handle(newKey, GLFW.GLFW_PRESS, newKey, true) == TRIGGERED);
		chord.releaseIfUp(key -> true);
		check("physical hold preserves the latch", chord.handle(newKey, GLFW.GLFW_REPEAT, newKey, true) == CONSUMED);
		chord.releaseIfUp(key -> false);
		check("a missed key-up does not stick", chord.handle(newKey, GLFW.GLFW_PRESS, newKey, true) == TRIGGERED);
		chord.reset();
		check("focus reset allows a fresh press", chord.handle(newKey, GLFW.GLFW_PRESS, newKey, true) == TRIGGERED);
		chord.reset();
		check("returning with a held key does not toggle", chord.handle(newKey, GLFW.GLFW_REPEAT, newKey, true) == CONSUMED);
		check("repeat keeps the key consumed", chord.handle(newKey, GLFW.GLFW_REPEAT, newKey, false) == CONSUMED);
		chord.handle(newKey, GLFW.GLFW_RELEASE, newKey, false);
		check("press after returning and releasing toggles", chord.handle(newKey, GLFW.GLFW_PRESS, newKey, true) == TRIGGERED);
	}

	private static void testConflictingBindings() {
		KeyMapping swap = new KeyMapping("yh.test.swap", GLFW.GLFW_KEY_F, KeyMapping.CATEGORY_INVENTORY);
		KeyMapping shared = new KeyMapping("yh.test.shared", GLFW.GLFW_KEY_F, KeyMapping.CATEGORY_MISC);
		KeyMapping other = new KeyMapping("yh.test.other", GLFW.GLFW_KEY_G, KeyMapping.CATEGORY_MISC);
		InputConstants.Key f = swap.getKey();
		InputConstants.Key g = other.getKey();
		try {
			KeyMapping.set(f, true);
			KeyMapping.click(f);
			KeyMapping.click(f);
			KeyMapping.set(g, true);
			KeyMapping.click(g);
			ToggleKeyChord.consumeMappings(f, new KeyMapping[]{swap, shared, other});
			check("offhand swap clicks are drained", !swap.consumeClick());
			check("all bindings sharing the shortcut are drained", !shared.consumeClick());
			check("consumed binding is no longer held", !swap.isDown() && !shared.isDown());
			check("other key's click survives", other.consumeClick());
			check("other key's held state survives", other.isDown());
			KeyMapping.click(f);
			check("plain F can swap hands afterward", swap.consumeClick());
			check("other F bindings resume afterward", shared.consumeClick());
		} finally {
			KeyMapping.releaseAll();
		}
	}

	private static void check(String label, boolean condition) {
		if (!condition) throw new AssertionError(label);
		checks++;
	}
}
