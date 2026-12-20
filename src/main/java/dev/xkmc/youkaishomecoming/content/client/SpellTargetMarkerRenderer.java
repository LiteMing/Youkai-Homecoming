package dev.xkmc.youkaishomecoming.content.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightCameraClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatMouseMovementClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Minimalist flat sci-fi diamond HUD reticle, tactical missile lock box, and target markers.
 * Active exclusively during danmaku combat; leaves non-combat visuals untouched.
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "youkaishomecoming", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SpellTargetMarkerRenderer {

	private record DrawMarker(float x, float y, float dx, float dy,
							  boolean offscreen, boolean preLocked, boolean locked,
							  int color, float distanceMeters) {}

	private static final int DEFAULT_MARKER_COLOR = 0xB8DCE8F5;
	private static final int DEFAULT_LOCK_COLOR = 0xF2F4CA64;
	private static final int DEFAULT_CAST_ACCENT = 0xF5FF6B7A;
	private static final int RETICLE_IDLE_COLOR = 0x5ADCE8F5;
	private static final int RETICLE_ACTIVE_COLOR = 0xA8EAF4FF;
	private static final long LOCK_SNAP_NANOS = 140_000_000L;
	private static final long CAST_PULSE_NANOS = 200_000_000L;
	private static final double AIM_TRACE_DISTANCE = 128.0;

	private static List<DrawMarker> frame = List.of();
	@Nullable private static SpellTargetMarkerProjection.Marker reticleAim;
	private static float focusBrightness;
	private static long lastFrameNanos;

	private SpellTargetMarkerRenderer() {
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void hideVanillaCrosshairInCombat(RenderGuiOverlayEvent.Pre event) {
		if (event.getOverlay() != VanillaGuiOverlay.CROSSHAIR.type()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen == null && !mc.options.hideGui && YHModConfig.CLIENT.combatReticleEnabled.get()
				&& YHModConfig.CLIENT.combatReplaceVanillaCrosshair.get()
				&& SpellTargetLockClient.isCombatActive(mc.player, mc)) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void project(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		frame = List.of();
		reticleAim = null;
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen != null || !SpellTargetLockClient.isCombatActive(mc.player, mc)) {
			SpellTargetLockClient.updateLockBoxSelection(null, false);
			return;
		}

		int width = mc.getWindow().getGuiScaledWidth();
		int height = mc.getWindow().getGuiScaledHeight();
		Vec3 camera = event.getCamera().getPosition();
		Matrix4f view = event.getPoseStack().last().pose();
		Matrix4f projection = event.getProjectionMatrix();
		float partialTick = event.getPartialTick();
		boolean builtInCamera = CombatFlightCameraClient.isBuiltInCameraActive();
		boolean detached = !builtInCamera && (event.getCamera().isDetached() || event.getCamera().getEntity() != mc.player);
		reticleAim = detached
				? SpellTargetMarkerProjection.projectAim(visualAimPoint(mc, partialTick).subtract(camera),
						view, projection, width, height)
				: new SpellTargetMarkerProjection.Marker(width * 0.5f, height * 0.5f, 0, 0, false);
		if (!DanmakuClientState.canUseSpellAttacks(mc.player)) {
			SpellTargetLockClient.updateLockBoxSelection(null, false);
			return;
		}

		var aim = reticleAim;
		boolean canCapture = aim != null && !aim.offscreen();
		float boxHalf = computeLockBoxHalfSize(width, height);
		float padding = YHModConfig.CLIENT.combatMarkerEdgePadding.get();
		boolean showMarkers = !mc.options.hideGui && YHModConfig.CLIENT.combatReticleEnabled.get()
				&& SpellTargetLockClient.areCombatTargetMarkersEnabled();
		boolean showOffscreen = YHModConfig.CLIENT.combatShowOffscreenIndicators.get();

		var targets = SpellTargetLockClient.candidates();
		LivingEntity locked = SpellTargetLockClient.lockedTarget();
		LivingEntity previousPreLock = SpellTargetLockClient.preLockTarget();
		int baseMarkerColor = parseColor(YHModConfig.CLIENT.combatMarkerColor.get(), DEFAULT_MARKER_COLOR);
		int lockColor = parseColor(YHModConfig.CLIENT.combatLockColor.get(), DEFAULT_LOCK_COLOR);

		record ProjectedCandidate(LivingEntity entity, SpellTargetMarkerProjection.Marker marker) {}

		List<ProjectedCandidate> projected = new ArrayList<>(targets.size());
		LivingEntity bestInBox = null;
		float bestScore = Float.MAX_VALUE;
		boolean lockedInBox = false;

		for (LivingEntity target : targets) {
			if (!SpellTargetLockClient.isEligibleTarget(mc.player, target)) continue;
			boolean visible = mc.player.hasLineOfSight(target);
			if (target != locked && !visible) continue;
			Vec3 center = target.getPosition(partialTick).add(0, target.getBbHeight() * 0.5, 0);
			var marker = SpellTargetMarkerProjection.project(center.subtract(camera), view, projection,
					width, height, padding);
			if (marker == null) continue;

			if (canCapture && visible && !marker.offscreen()) {
				float dx = marker.x() - aim.x();
				float dy = marker.y() - aim.y();
				if (isInsideLockBox(dx, dy, boxHalf)) {
					lockedInBox |= target == locked;
					float centerDist = (float) Math.hypot(dx, dy);
					// Slight hysteresis keeps pre-lock steady when two targets are near each other.
					float score = target == previousPreLock ? centerDist * 0.72f : centerDist;
					if (score < bestScore) {
						bestScore = score;
						bestInBox = target;
					}
				}
			}
			if (showMarkers && (!marker.offscreen() || showOffscreen)) {
				projected.add(new ProjectedCandidate(target, marker));
			}
		}

		SpellTargetLockClient.updateLockBoxSelection(bestInBox, lockedInBox);
		if (!showMarkers) return;

		List<DrawMarker> next = new ArrayList<>(projected.size());
		DrawMarker lockedEntry = null;
		for (var item : projected) {
			boolean isLocked = item.entity == locked;
			boolean isPreLock = !isLocked && item.entity == bestInBox;
			int col = isLocked ? lockColor : teamColor(item.entity, baseMarkerColor);
			DrawMarker entry = new DrawMarker(item.marker.x(), item.marker.y(),
					item.marker.directionX(), item.marker.directionY(), item.marker.offscreen(),
					isPreLock, isLocked, col, mc.player.distanceTo(item.entity));
			if (isLocked) lockedEntry = entry;
			else next.add(entry);
		}
		// Draw locked target last so it always stays crisp on top.
		if (lockedEntry != null) next.add(lockedEntry);
		frame = List.copyOf(next);
	}

	private static Vec3 visualAimPoint(Minecraft mc, float partialTick) {
		var pinned = CombatFlightClient.mouseFlightAimTarget(mc);
		if (pinned != null) return pinned.getEyePosition(partialTick);

		// Trace free aim independently of the camera and the player's interaction reach.
		var player = mc.player;
		Vec3 start = player.getEyePosition(partialTick);
		Vec3 end = start.add(player.getViewVector(partialTick).scale(AIM_TRACE_DISTANCE));
		Vec3 blockHit = mc.level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
				ClipContext.Fluid.NONE, player)).getLocation();
		var entityHit = ProjectileUtil.getEntityHitResult(player, start, blockHit, new AABB(start, blockHit).inflate(1.0),
				entity -> !entity.isSpectator() && entity.isPickable(), start.distanceToSqr(blockHit));
		return entityHit == null ? blockHit : entityHit.getLocation();
	}

	public static void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui || mc.screen != null || !YHModConfig.CLIENT.combatReticleEnabled.get()
				|| !SpellTargetLockClient.isCombatActive(mc.player, mc)) return;
		var aim = reticleAim;
		boolean marksEnabled = SpellTargetLockClient.areCombatTargetMarkersEnabled();
		float boxHalf = computeLockBoxHalfSize(width, height);

		long now = Util.getNanos();
		float dt = lastFrameNanos == 0L ? 0.016f : Mth.clamp((now - lastFrameNanos) / 1_000_000_000f, 0.001f, 0.1f);
		lastFrameNanos = now;

		float focus = marksEnabled && SpellTargetLockClient.preLockTarget() != null ? 1.0f : 0.0f;
		focusBrightness += (focus - focusBrightness) * Math.min(1.0f, dt * 14.0f);

		float lockSnap = computeEaseOutRemaining(now, SpellTargetLockClient.lockAcquireNanos(), LOCK_SNAP_NANOS);
		float castPulse = computeEaseOutRemaining(now, SpellTargetLockClient.castPulseNanos(), CAST_PULSE_NANOS);

		float cx = width * 0.5f;
		float cy = height * 0.5f;
		int lockColor = parseColor(YHModConfig.CLIENT.combatLockColor.get(), DEFAULT_LOCK_COLOR);
		int effectiveLockColor = castPulse > 0.01f ? lerpColor(lockColor, DEFAULT_CAST_ACCENT, castPulse * 0.55f) : lockColor;

		graphics.flush();
		gui.setupOverlayRenderState(true, false);
		VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.guiOverlay());
		Matrix4f pose = graphics.pose().last().pose();

		if (aim != null && !aim.offscreen()) {
			drawTacticalLockBox(buffer, pose, aim.x(), aim.y(), boxHalf, focusBrightness, castPulse, effectiveLockColor);
		} else if (aim != null && YHModConfig.CLIENT.combatReplaceVanillaCrosshair.get()) {
			drawChevron(buffer, pose, aim.x(), aim.y(), aim.directionX(), aim.directionY(), 7.0f, 5.0f, 0x9910151E);
			drawChevron(buffer, pose, aim.x(), aim.y(), aim.directionX(), aim.directionY(), 5.0f, 3.0f, RETICLE_ACTIVE_COLOR);
		}

		// 2. Entity markers & offscreen directional chevrons
		DrawMarker lockedForLabel = null;
		if (marksEnabled) {
			for (DrawMarker item : frame) {
				int outline = outlineColor(item.color);
				if (item.offscreen) {
					int arrowColor = item.locked ? effectiveLockColor : item.color;
					drawChevron(buffer, pose, item.x, item.y, item.dx, item.dy, 7.5f, 4.5f, outline);
					drawChevron(buffer, pose, item.x, item.y, item.dx, item.dy, 6.0f, 3.0f, arrowColor);
					if (item.locked) {
						float bx = item.x - item.dx * 7.5f;
						float by = item.y - item.dy * 7.5f;
						drawChevron(buffer, pose, bx, by, item.dx, item.dy, 4.2f, 2.8f, outline);
						drawChevron(buffer, pose, bx, by, item.dx, item.dy, 3.2f, 1.8f, arrowColor);
					}
				} else if (item.locked) {
					// Locked target: solid filled, larger, accented diamond + damped outer broken diamond ring
					float radius = 6.8f + castPulse * 1.6f;
					drawSolidDiamond(buffer, pose, item.x, item.y, radius + 1.0f, outline);
					drawSolidDiamond(buffer, pose, item.x, item.y, radius, effectiveLockColor);
					// Subtle inner core highlight for crisp sci-fi precision
					drawSolidDiamond(buffer, pose, item.x, item.y, 2.0f, 0xE6FFFFFF);
					float outerRadius = radius + 4.2f + lockSnap * 7.5f + castPulse * 3.0f;
					int outerAlpha = (int) (Mth.clamp(0.75f + lockSnap * 0.25f, 0f, 1f) * 255);
					int outerColor = (outerAlpha << 24) | (effectiveLockColor & 0x00FFFFFF);
					drawBrokenOuterDiamond(buffer, pose, item.x, item.y, outerRadius, 0.36f, 1.1f, outerColor);
					lockedForLabel = item;
				} else if (item.preLocked) {
					// Pre-locked target inside missile lock box: slightly larger hollow diamond + 4 focus ticks
					drawHollowDiamond(buffer, pose, item.x, item.y, 6.2f, 2.2f, outline);
					drawHollowDiamond(buffer, pose, item.x, item.y, 5.5f, 1.1f, RETICLE_ACTIVE_COLOR);
					drawBrokenOuterDiamond(buffer, pose, item.x, item.y, 8.8f, 0.30f, 1.0f, withAlpha(lockColor, 0xA8));
				} else {
					// Ordinary eligible combat candidate: razor-thin hollow diamond
					drawHollowDiamond(buffer, pose, item.x, item.y, 5.0f, 2.0f, outline);
					drawHollowDiamond(buffer, pose, item.x, item.y, 4.3f, 0.95f, item.color);
				}
			}
		}

		// 3. Brief mode-switch micro-badge glyph below center
		float badgeAlpha = CombatMouseMovementClient.getModeBadgeAlpha();
		if (badgeAlpha > 0.02f) {
			drawModeGlyph(buffer, pose, cx, cy + boxHalf + 14.0f, CombatMouseMovementClient.getEffectiveMode(), badgeAlpha);
		}

		graphics.flush();

		// 4. Optional crisp compact distance readout beside locked target & mode badge text
		Font font = gui.getFont();
		if (lockedForLabel != null && YHModConfig.CLIENT.combatShowTargetDistance.get()) {
			String distText = Math.round(lockedForLabel.distanceMeters) + "m";
			var poseStack = graphics.pose();
			poseStack.pushPose();
			poseStack.translate(lockedForLabel.x + 11.5f, lockedForLabel.y + 4.5f, 0);
			poseStack.scale(0.58f, 0.58f, 1.0f);
			graphics.drawString(font, distText, 0, 0, withAlpha(effectiveLockColor, 0xD0), true);
			poseStack.popPose();
		}

		if (badgeAlpha > 0.05f) {
			Component label = modeBadgeText(CombatMouseMovementClient.getEffectiveMode());
			int a = Mth.clamp((int) (badgeAlpha * 220), 8, 255);
			int textCol = (a << 24) | 0xDCE8F5;
			var poseStack = graphics.pose();
			poseStack.pushPose();
			float yPos = cy + boxHalf + 24.0f;
			poseStack.translate(cx, yPos, 0);
			poseStack.scale(0.72f, 0.72f, 1.0f);
			int tw = font.width(label);
			graphics.drawString(font, label, -tw / 2, 0, textCol, true);
			poseStack.popPose();
		}
	}

	/**
	 * Minimalist flat sci-fi tactical lock box:
	 * - Center 2px micro-diamond
	 * - 45-degree chamfered octagonal corner brackets (airy open center so danmaku stay clear)
	 * - 4 subtle N/S/E/W optical tick marks
	 */
	private static void drawTacticalLockBox(VertexConsumer buffer, Matrix4f pose, float cx, float cy,
											float half, float focus, float castPulse, int accentColor) {
		float chamfer = lockBoxChamfer(half);
		float arm = Math.max(6.0f, half * 0.24f);
		float thickness = 1.05f;

		int frameColor = castPulse > 0.01f
				? lerpColor(RETICLE_ACTIVE_COLOR, accentColor, castPulse * 0.85f)
				: lerpColor(RETICLE_IDLE_COLOR, RETICLE_ACTIVE_COLOR, focus);

		// Center micro-diamond crosshair
		int centerColor = focus > 0.5f ? withAlpha(accentColor, 0xCC) : RETICLE_ACTIVE_COLOR;
		drawSolidDiamond(buffer, pose, cx, cy, 1.9f, 0x9910151E);
		drawSolidDiamond(buffer, pose, cx, cy, 1.35f, centerColor);

		// Thin side lines connect the corner brackets at the exact capture boundary.
		int edgeColor = withAlpha(frameColor, (frameColor >>> 24) / 2);
		float straight = half - chamfer;
		drawSegment(buffer, pose, cx - straight, cy - half, cx + straight, cy - half, 0.8f, edgeColor);
		drawSegment(buffer, pose, cx - straight, cy + half, cx + straight, cy + half, 0.8f, edgeColor);
		drawSegment(buffer, pose, cx - half, cy - straight, cx - half, cy + straight, 0.8f, edgeColor);
		drawSegment(buffer, pose, cx + half, cy - straight, cx + half, cy + straight, 0.8f, edgeColor);

		int[][] signs = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
		for (int[] s : signs) {
			float sx = s[0], sy = s[1];
			// Corner bevel endpoints
			float bx1 = cx + sx * (half - chamfer);
			float by1 = cy + sy * half;
			float bx2 = cx + sx * half;
			float by2 = cy + sy * (half - chamfer);

			// 45-degree chamfer bevel segment
			drawSegment(buffer, pose, bx1, by1, bx2, by2, thickness, frameColor);
			// Horizontal arm extending inward from bevel
			drawSegment(buffer, pose, bx1, by1, bx1 - sx * arm, by1, thickness, frameColor);
			// Vertical arm extending inward from bevel
			drawSegment(buffer, pose, bx2, by2, bx2, by2 - sy * arm, thickness, frameColor);
		}

		// Subtle 4-way optical ticks on cardinal axes
		int tickColor = withAlpha(frameColor, (int) (Mth.lerp(focus, 0.35f, 0.72f) * 255));
		float tickLen = 3.2f;
		drawSegment(buffer, pose, cx, cy - half - 2.0f, cx, cy - half - 2.0f - tickLen, 0.9f, tickColor);
		drawSegment(buffer, pose, cx, cy + half + 2.0f, cx, cy + half + 2.0f + tickLen, 0.9f, tickColor);
		drawSegment(buffer, pose, cx - half - 2.0f, cy, cx - half - 2.0f - tickLen, cy, 0.9f, tickColor);
		drawSegment(buffer, pose, cx + half + 2.0f, cy, cx + half + 2.0f + tickLen, cy, 0.9f, tickColor);
	}

	private static void drawModeGlyph(VertexConsumer buffer, Matrix4f pose, float cx, float cy,
									  MouseMovementMode mode, float alpha) {
		int a = Mth.clamp((int) (alpha * 220), 0, 255);
		int col = switch (mode) {
			case OFF -> (a << 24) | 0xB8C4D4;
			case HORIZONTAL -> (a << 24) | 0x7CE8FF;
			case VERTICAL -> (a << 24) | 0xF4CA64;
		};
		switch (mode) {
			case OFF -> {
				drawHollowDiamond(buffer, pose, cx, cy, 4.5f, 1.0f, col);
			}
			case HORIZONTAL -> {
				// Flattened perspective diamond representing XZ horizontal plane
				drawSegment(buffer, pose, cx, cy - 3.0f, cx + 7.0f, cy, 1.0f, col);
				drawSegment(buffer, pose, cx + 7.0f, cy, cx, cy + 3.0f, 1.0f, col);
				drawSegment(buffer, pose, cx, cy + 3.0f, cx - 7.0f, cy, 1.0f, col);
				drawSegment(buffer, pose, cx - 7.0f, cy, cx, cy - 3.0f, 1.0f, col);
				drawSolidDiamond(buffer, pose, cx, cy, 1.5f, col);
			}
			case VERTICAL -> {
				// Vertical axis + horizontal axis crosshair inside diamond
				drawHollowDiamond(buffer, pose, cx, cy, 5.2f, 0.9f, col);
				drawSegment(buffer, pose, cx, cy - 6.5f, cx, cy + 6.5f, 1.0f, col);
				drawSegment(buffer, pose, cx - 6.5f, cy, cx + 6.5f, cy, 1.0f, col);
			}
		}
	}

	private static Component modeBadgeText(MouseMovementMode mode) {
		return switch (mode) {
			case OFF -> YHLangData.COMBAT_MOUSE_MODE_OFF.get();
			case HORIZONTAL -> YHLangData.COMBAT_MOUSE_MODE_HORIZONTAL.get();
			case VERTICAL -> YHLangData.COMBAT_MOUSE_MODE_VERTICAL.get();
		};
	}

	/** Tests whether (dx, dy) from screen center lies inside the 45-degree chamfered missile lock box. */
	public static boolean isInsideLockBox(float dx, float dy, float halfSize) {
		float ax = Math.abs(dx);
		float ay = Math.abs(dy);
		if (ax > halfSize || ay > halfSize) return false;
		return ax + ay <= halfSize * 2.0f - lockBoxChamfer(halfSize);
	}

	private static float lockBoxChamfer(float halfSize) {
		return Math.max(7.0f, halfSize * 0.28f);
	}

	public static float computeLockBoxHalfSize(int width, int height) {
		float scale = YHModConfig.CLIENT.combatLockBoxScale.get().floatValue();
		float shortSide = Math.min(width, height);
		return Math.min(shortSide * 0.45f, Math.max(24.0f, shortSide * scale));
	}

	private static float computeEaseOutRemaining(long now, long startNanos, long durationNanos) {
		if (startNanos <= 0L) return 0f;
		long elapsed = now - startNanos;
		if (elapsed < 0L || elapsed >= durationNanos) return 0f;
		float t = (float) elapsed / (float) durationNanos;
		float inv = 1.0f - t;
		return inv * inv * inv;
	}

	// ---- Pure 2D flat vector primitives ----

	public static void drawSolidDiamond(VertexConsumer buffer, Matrix4f pose, float x, float y,
										float radius, int color) {
		vertex(buffer, pose, x, y - radius, color);
		vertex(buffer, pose, x - radius, y, color);
		vertex(buffer, pose, x, y + radius, color);
		vertex(buffer, pose, x + radius, y, color);
	}

	public static void drawHollowDiamond(VertexConsumer buffer, Matrix4f pose, float x, float y,
										 float radius, float thickness, int color) {
		float inner = Math.max(0f, radius - thickness);
		float[][] v = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
		for (int i = 0; i < 4; i++) {
			float[] a = v[i], b = v[(i + 1) % 4];
			vertex(buffer, pose, x + a[0] * radius, y + a[1] * radius, color);
			vertex(buffer, pose, x + a[0] * inner, y + a[1] * inner, color);
			vertex(buffer, pose, x + b[0] * inner, y + b[1] * inner, color);
			vertex(buffer, pose, x + b[0] * radius, y + b[1] * radius, color);
		}
	}

	private static void drawBrokenOuterDiamond(VertexConsumer buffer, Matrix4f pose, float x, float y,
											   float radius, float armFraction, float thickness, int color) {
		float[][] corners = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
		for (int i = 0; i < 4; i++) {
			float[] c = corners[i];
			float[] prev = corners[(i + 3) % 4];
			float[] next = corners[(i + 1) % 4];
			float cx = x + c[0] * radius;
			float cy = y + c[1] * radius;
			float px = Mth.lerp(armFraction, cx, x + prev[0] * radius);
			float py = Mth.lerp(armFraction, cy, y + prev[1] * radius);
			float nx = Mth.lerp(armFraction, cx, x + next[0] * radius);
			float ny = Mth.lerp(armFraction, cy, y + next[1] * radius);
			drawSegment(buffer, pose, cx, cy, px, py, thickness, color);
			drawSegment(buffer, pose, cx, cy, nx, ny, thickness, color);
		}
	}

	private static void drawChevron(VertexConsumer buffer, Matrix4f pose, float x, float y,
									float dx, float dy, float length, float halfWidth, int color) {
		float ax = x + dx * length;
		float ay = y + dy * length;
		float bx = x - dx * halfWidth - dy * halfWidth;
		float by = y - dy * halfWidth + dx * halfWidth;
		float cx = x - dx * halfWidth + dy * halfWidth;
		float cy = y - dy * halfWidth - dx * halfWidth;
		vertex(buffer, pose, ax, ay, color);
		vertex(buffer, pose, cx, cy, color);
		vertex(buffer, pose, bx, by, color);
		vertex(buffer, pose, bx, by, color);
	}

	public static void drawSegment(VertexConsumer buffer, Matrix4f pose, float x1, float y1,
								   float x2, float y2, float thickness, int color) {
		float dx = x2 - x1;
		float dy = y2 - y1;
		float len = (float) Math.hypot(dx, dy);
		if (len < 1.0e-4f) return;
		float nx = (-dy / len) * (thickness * 0.5f);
		float ny = (dx / len) * (thickness * 0.5f);
		vertex(buffer, pose, x1 + nx, y1 + ny, color);
		vertex(buffer, pose, x2 + nx, y2 + ny, color);
		vertex(buffer, pose, x2 - nx, y2 - ny, color);
		vertex(buffer, pose, x1 - nx, y1 - ny, color);
	}

	private static void vertex(VertexConsumer buffer, Matrix4f pose, float x, float y, int color) {
		buffer.vertex(pose, x, y, 0).color(
				(color >> 16) & 255,
				(color >> 8) & 255,
				color & 255,
				(color >>> 24) & 255
		).endVertex();
	}

	private static int parseColor(String value, int fallback) {
		try {
			return (int) (long) Long.decode(value);
		} catch (Exception ignored) {
			return fallback;
		}
	}

	private static int teamColor(LivingEntity target, int fallback) {
		var team = target.getTeam();
		Integer rgb = team == null ? null : team.getColor().getColor();
		return rgb == null ? fallback : (fallback & 0xFF000000) | (rgb & 0x00FFFFFF);
	}

	private static int outlineColor(int color) {
		int luma = ((color >> 16) & 255) * 299 + ((color >> 8) & 255) * 587 + (color & 255) * 114;
		return luma < 96000 ? 0xCCE5E9EF : 0xCC12161E;
	}

	private static int withAlpha(int color, int alpha) {
		return ((alpha & 0xFF) << 24) | (color & 0x00FFFFFF);
	}

	private static int lerpColor(int a, int b, float t) {
		t = Mth.clamp(t, 0f, 1f);
		int aa = (a >>> 24) & 255, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
		int ba = (b >>> 24) & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
		int ra = (int) Mth.lerp(t, aa, ba);
		int rr = (int) Mth.lerp(t, ar, br);
		int rg = (int) Mth.lerp(t, ag, bg);
		int rb = (int) Mth.lerp(t, ab, bb);
		return (ra << 24) | (rr << 16) | (rg << 8) | rb;
	}
}
