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
		testCombatFlight3DPitchAndCameraMath();
		testCombatFlightGlideAndProfiles();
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

	private static void testCombatFlight3DPitchAndCameraMath() {
		// 1. Camera basis vectors & singularity-free horizontal right at extreme pitch
		Vec3 fwdLevel = CombatFlightCameraMath.forward3D(0f, 0f);
		Vec3 rightZero = CombatFlightCameraMath.rightHorizontal(0f);
		Vec3 upLevel = CombatFlightCameraMath.cameraUp(0f, 0f);
		check("yaw 0 faces +Z", fwdLevel.distanceTo(new Vec3(0, 0, 1)) < 1.0E-6);
		check("yaw 0 right is -X", rightZero.distanceTo(new Vec3(-1, 0, 0)) < 1.0E-6);
		check("level camera up is +Y", upLevel.distanceTo(new Vec3(0, 1, 0)) < 1.0E-6);
		Vec3 upSteep = CombatFlightCameraMath.cameraUp(0f, -88f);
		check("steep pitch keeps unit orthogonal camera up", Math.abs(upSteep.length() - 1.0) < 1.0E-6
				&& Math.abs(upSteep.dot(CombatFlightCameraMath.forward3D(0f, -88f))) < 1.0E-5);

		// 2. 3D pitch-coupled WASD + Space/Shift flight
		Vec3 fwdUp = CombatFlightCameraMath.forward3D(0f, -45f);
		Vec3 climb = CombatFlightMotion.keyboardInput3D(fwdUp, rightZero, 1, 0, 0);
		check("W while pitched upward climbs in +Y", climb.y > 0.7 && climb.z > 0.7);
		Vec3 dive = CombatFlightMotion.keyboardInput3D(CombatFlightCameraMath.forward3D(0f, 45f), rightZero, 1, 0, 0);
		check("W while pitched downward dives in -Y", dive.y < -0.7 && dive.z > 0.7);
		Vec3 strafeLeft = CombatFlightMotion.keyboardInput3D(fwdUp, rightZero, 0, 1, 0);
		check("A strafes strictly horizontally (+X at yaw 0)", Math.abs(strafeLeft.y) < 1.0E-9 && strafeLeft.x > 0.99);
		Vec3 worldLift = CombatFlightMotion.keyboardInput3D(fwdUp, rightZero, 0, 0, 1);
		check("Space always ascends on pure world +Y", worldLift.equals(new Vec3(0, 1, 0)));
		double cap = 0.1 * 0.98F / (1 - 0.91F);
		Vec3 combined3D = CombatFlightMotion.keyboardInput3D(fwdUp, rightZero, 1, 1, 1);
		check("3D pitch diagonal shares the same cruise speed cap",
				Math.abs(CombatFlightMotion.displacement(combined3D, 0.05, 1, 1).length() - cap) < 1.0E-9);

		// 3. Dragon Ball dynamic rear camera lag (moving left -> positive focusRight -> character shifts left on screen)
		var params = CombatFlightCameraMath.DynamicCameraParams.DEFAULT;
		var highLag = new CombatFlightCameraMath.DynamicOffsetState();
		var lowLag = new CombatFlightCameraMath.DynamicOffsetState();
		for (int i = 0; i < 30; i++) {
			highLag.update(new Vec3(1.0, 0, 0), 0f, 0f, 0.016, params, 1.0);
			lowLag.update(new Vec3(0.5, 0, 0), 0f, 0f, 0.016, params, 1.0);
		}
		check("moving left shifts camera focus right so character appears left in viewport",
				highLag.focusRight() > 0.5 && highLag.focusRight() <= params.lateralMax() + 1.0E-9);
		check("high-speed maneuver shifts more than low-speed half-tier",
				highLag.focusRight() > lowLag.focusRight() * 1.4);
		double peakLeft = highLag.focusRight();
		for (int i = 0; i < 60; i++) {
			highLag.update(Vec3.ZERO, 0f, 0f, 0.016, params, 1.0);
		}
		check("stopping smoothly returns camera to lower-center", Math.abs(highLag.focusRight()) < peakLeft * 0.05);

		var forwardLag = new CombatFlightCameraMath.DynamicOffsetState();
		for (int i = 0; i < 30; i++) {
			forwardLag.update(new Vec3(0, 0, 1.0), 0f, 0f, 0.016, params, 1.0);
		}
		check("surging forward widens rear camera distance", forwardLag.extraDistance() > 0.5
				&& forwardLag.extraDistance() <= params.depthMax() + 1.0E-9);

		// 4. Decoupled entity facing math across ±180° seam
		check("yawFromHorizontal +Z is 0 deg", Math.abs(CombatFlightCameraMath.yawFromHorizontal(0, 1)) < 1.0E-5);
		check("yawFromHorizontal -X (West) is 90 deg", Math.abs(CombatFlightCameraMath.yawFromHorizontal(-1, 0) - 90f) < 1.0E-5);
		float crossed = CombatFlightCameraMath.stepAngleDeg(170f, -170f, 15f);
		check("stepAngleDeg crosses ±180° via shortest arc", Math.abs(crossed - 185f) < 1.0E-5);
		float clampedPitch = CombatFlightCameraMath.pitchFromVector(0.1, 10.0, 0.0, 30f);
		check("pitchFromVector clamps steep climb to maxPitchDeg", Math.abs(clampedPitch + 30f) < 1.0E-5);
	}

	private static void testCombatFlightGlideAndProfiles() {
		// Route 2 powered glide boost thrust & drift
		Vec3 fwd = new Vec3(0, 0, 1);
		Vec3 right = CombatFlightCameraMath.rightHorizontal(0f);
		Vec3 v1 = CombatFlightGlideMath.boostVelocity(Vec3.ZERO, fwd, right, 0.0, 0, 0.1, 1.5, 0.5, 0.5);
		check("boost adds constant + interpolated forward thrust", Math.abs(v1.z - 0.85) < 1.0E-9 && Math.abs(v1.y) < 1.0E-9);
		Vec3 strafe = CombatFlightGlideMath.boostVelocity(Vec3.ZERO, fwd, right, 1.0, 0, 0.1, 1.5, 0.5, 0.5);
		check("boost allows horizontal strafe trim (+X left at yaw 0)", strafe.x > 0.2 && strafe.z > 0.8);
		Vec3 lift = CombatFlightGlideMath.boostVelocity(Vec3.ZERO, fwd, right, 0.0, 1, 0.1, 1.5, 0.5, 0.5);
		check("boost allows pure world-Y trim", lift.y > 0.2);

		var settings = new CombatFlightGlideMath.BoostSettings(0.2, 2.0, 0.25, 0.5);
		var packet = new CombatFlightStateToClient();
		packet.setBoost(settings);
		check("boost settings survive the state packet", packet.boost().equals(settings));
		Vec3 diagonal = packet.boost().direction(fwd, right, 1, 1, 1);
		check("server steering weight applies to diagonal trim", diagonal.distanceToSqr(new Vec3(0.5, 0.5, 1).normalize()) < 1e-10);
		check("pure strafe remains horizontal", settings.direction(fwd, right, 0, 1, 0).x > 0.999);
		check("server thrust and response drive actual boost movement", Math.abs(packet.boost().step(Vec3.ZERO, fwd).z - 0.7) < 1e-9);

		// Barrel roll axis & angle curve
		Vec3 leftAxis = CombatFlightGlideMath.rollAxis(0f, 0f, 0f, 1, 0);
		check("left roll axis at yaw 0 is +X", leftAxis.distanceTo(new Vec3(1, 0, 0)) < 1.0E-6);
		Vec3 upAxis = CombatFlightGlideMath.rollAxis(0f, 0f, 0f, 0, 1);
		check("up roll axis at level pitch is +Y", upAxis.distanceTo(new Vec3(0, 1, 0)) < 1.0E-6);
		check("roll smoothstep starts at 0, hits 180 midpoint, ends at 360",
				Math.abs(CombatFlightGlideMath.rollProgressAngle(0, 400)) < 1.0E-5
						&& Math.abs(CombatFlightGlideMath.rollProgressAngle(200, 400) - 180f) < 1.0E-4
						&& Math.abs(CombatFlightGlideMath.rollProgressAngle(400, 400) - 360f) < 1.0E-4);
		check("camera roll banking peaks mid-roll and returns to 0",
				Math.abs(CombatFlightGlideMath.cameraRollOffset(0f, 1, 14f)) < 1.0E-5
						&& Math.abs(CombatFlightGlideMath.cameraRollOffset(90f, 1, 14f) + 14f) < 1.0E-4
						&& Math.abs(CombatFlightGlideMath.cameraRollOffset(360f, 1, 14f)) < 1.0E-4);

		// Bare tap roll axis bursts forward along 3D look vector, directional keeps lateral/vertical axes
		Vec3 bareAxis = CombatFlightGlideMath.rollAxisForRequest(0f, -30f, 0f, 0, 0);
		check("bare tap roll axis follows 3D camera forward", bareAxis.distanceTo(CombatFlightCameraMath.forward3D(0f, -30f)) < 1.0E-6);
		check("directional roll axis preserves left strafe", CombatFlightGlideMath.rollAxisForRequest(0f, 0f, 0f, 1, 0).distanceTo(leftAxis) < 1.0E-6);
		check("directional roll axis preserves upward flip", CombatFlightGlideMath.rollAxisForRequest(0f, 0f, 0f, 0, 1).distanceTo(upAxis) < 1.0E-6);

		// Boost key short-tap roll vs long-hold boost (holding boost + WASD must NEVER roll)
		long threshold = CombatFlightGlideMath.BoostKeyDetector.DEFAULT_HOLD_THRESHOLD_NANOS;
		var detector = new CombatFlightGlideMath.BoostKeyDetector(threshold);
		var A = CombatFlightGlideMath.BoostKeyDetector.Action.NONE;
		detector.update(true, true, false, 0, 0, CombatFlightRegime.ROLL);
		check("hold waits for roll end", detector.update(true, true, false, 0, threshold, CombatFlightRegime.ROLL).action() == A);
		check("post-roll boost asks the server once", detector.update(true, true, false, 0, threshold + 1, CombatFlightRegime.HOVER).action() == CombatFlightGlideMath.BoostKeyDetector.Action.START_BOOST);
		check("a rejected boost waits for release", detector.update(true, true, false, 0, threshold + 2, CombatFlightRegime.INACTIVE).action() == A);
		detector.reset();
		// 1. Short tap with A held -> rolls left without ever starting boost
		check("short tap press starts pending", detector.update(true, true, false, 4, 0L, CombatFlightRegime.INACTIVE).action() == A);
		var tapLeft = detector.update(true, false, false, 4, 100_000_000L, CombatFlightRegime.INACTIVE);
		check("short tap release with A triggers left roll", tapLeft.action() == CombatFlightGlideMath.BoostKeyDetector.Action.TRIGGER_ROLL
				&& tapLeft.rollStrafe() == 1 && tapLeft.rollForward() == 0);
		// 2. Short tap with no WASD -> bare forward roll
		check("bare tap press starts pending", detector.update(true, true, false, 0, 1_000_000_000L, CombatFlightRegime.INACTIVE).action() == A);
		var tapBare = detector.update(true, false, false, 0, 1_090_000_000L, CombatFlightRegime.INACTIVE);
		check("bare short tap triggers forward roll", tapBare.action() == CombatFlightGlideMath.BoostKeyDetector.Action.TRIGGER_ROLL
				&& tapBare.rollStrafe() == 0 && tapBare.rollForward() == 0);
		// 3. Sub-tick tap (clicked while already released) -> triggers roll
		var subTick = detector.update(true, false, true, 8, 2_000_000_000L, CombatFlightRegime.INACTIVE);
		check("sub-tick click with D triggers right roll", subTick.action() == CombatFlightGlideMath.BoostKeyDetector.Action.TRIGGER_ROLL
				&& subTick.rollStrafe() == -1 && subTick.rollForward() == 0);
		// 4. Long hold enters boost; pressing WASD while holding NEVER rolls; releasing stops boost without rolling
		check("hold press waits for threshold", detector.update(true, true, false, 0, 3_000_000_000L, CombatFlightRegime.INACTIVE).action() == A);
		check("still below threshold does not boost yet", detector.update(true, true, false, 1, 3_150_000_000L, CombatFlightRegime.INACTIVE).action() == A);
		check("crossing threshold enters continuous boost", detector.update(true, true, false, 1, 3_200_000_000L, CombatFlightRegime.INACTIVE).action()
				== CombatFlightGlideMath.BoostKeyDetector.Action.START_BOOST);
		for (int dirMask : new int[]{1, 4, 8, 2, 5, 10, 0, 4}) {
			check("pressing WASD mask " + dirMask + " during held boost never rolls",
					detector.update(true, true, false, dirMask, 3_400_000_000L, CombatFlightRegime.BOOST).action() == A);
		}
		var releaseBoost = detector.update(true, false, false, 4, 3_600_000_000L, CombatFlightRegime.BOOST);
		check("releasing held boost stops boost and does not roll", releaseBoost.action() == CombatFlightGlideMath.BoostKeyDetector.Action.STOP_BOOST);
		// 5. Losing focus during pending tap cancels cleanly without rolling
		detector.update(true, true, false, 4, 4_000_000_000L, CombatFlightRegime.INACTIVE);
		check("closing input cancels pending tap without rolling", detector.update(false, false, false, 0, 4_050_000_000L, CombatFlightRegime.INACTIVE).action() == A);

		// Keep axial velocity removes lateral drift
		Vec3 trimmed = CombatFlightGlideMath.keepAxialVelocity(new Vec3(3.0, 2.0, 5.0), fwd);
		check("keepAxialVelocity strips perpendicular components", trimmed.distanceTo(new Vec3(0, 0, 5)) < 1.0E-9);

		// Built-in OVERHEAD & CHASE camera profiles matching modpack defaults
		var overhead = CombatFlightCameraMath.PresetProfile.createOverhead();
		Vec3 ohPos = overhead.desiredPosition(Vec3.ZERO, 0f);
		check("overhead preset rests above and behind target",
				Math.abs(ohPos.y - 9.0) < 1.0E-6 && Math.abs(ohPos.z + 5.5) < 1.0E-6);
		overhead.offsetX = 4.0;
		overhead.height = 12.0;
		overhead.reset();
		check("profile reset restores default height and pan", overhead.height == 9.0 && overhead.offsetX == 0.0);
		var chase = CombatFlightCameraMath.PresetProfile.createChase();
		Vec3 chasePos = chase.desiredPosition(Vec3.ZERO, 0f);
		check("chase preset sits slightly above and behind target",
				Math.abs(chasePos.y - 0.9) < 1.0E-6 && Math.abs(chasePos.z + 4.0) < 1.0E-6 && chase.effectivePitch() == 6.0f);
	}

	private static void testCombatFlightWheel() {
		check("wheel opens on the built-in dynamic third-person option", CombatControlWheelOverlay.presetAt(0, 0) == Preset.CENTER);
		check("CENTER slot maps to dynamic camera + free look",
				Preset.CENTER.cameraPreset().equals(CombatFlightCameraClient.BUILTIN_DYNAMIC_PRESET)
						&& Preset.CENTER.mouseMode() == MouseMovementMode.OFF);
		check("DOWN slot maps to first person + free look",
				Preset.DOWN.cameraPreset().equals(CombatFlightClient.FIRST_PERSON_PRESET)
						&& Preset.DOWN.mouseMode() == MouseMovementMode.OFF);
		check("short F5 tap toggles dynamic <-> first person",
				CombatControlWheelOverlay.nextQuickToggleSlot(dev.xkmc.youkaishomecoming.content.client.DiamondWheel.Slot.CENTER)
						== dev.xkmc.youkaishomecoming.content.client.DiamondWheel.Slot.DOWN
						&& CombatControlWheelOverlay.nextQuickToggleSlot(dev.xkmc.youkaishomecoming.content.client.DiamondWheel.Slot.DOWN)
						== dev.xkmc.youkaishomecoming.content.client.DiamondWheel.Slot.CENTER
						&& CombatControlWheelOverlay.nextQuickToggleSlot(dev.xkmc.youkaishomecoming.content.client.DiamondWheel.Slot.UP)
						== dev.xkmc.youkaishomecoming.content.client.DiamondWheel.Slot.CENTER);
		check("small mouse movements stay in the center", CombatControlWheelOverlay.presetAt(4, -3) == Preset.CENTER);
		check("wheel selects left", CombatControlWheelOverlay.presetAt(-30, 3) == Preset.LEFT);
		check("wheel selects right", CombatControlWheelOverlay.presetAt(30, -3) == Preset.RIGHT);
		check("wheel selects up", CombatControlWheelOverlay.presetAt(3, -30) == Preset.UP);
		check("wheel selects down", CombatControlWheelOverlay.presetAt(-3, 30) == Preset.DOWN);
		check("built-in dynamic combat camera config defaults enabled",
				YHModConfig.CLIENT.combatFlightDynamicCameraEnabled.get()
						&& YHModConfig.CLIENT.combatFlightPitchMovementEnabled.get()
						&& YHModConfig.CLIENT.combatFlightDecoupleFacing.get());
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
