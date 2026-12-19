package dev.xkmc.youkaishomecoming.content.spell.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.xkmc.youkaishomecoming.client.render.SpellCardItemRenderer;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.spell.certification.SpellColorExtractor;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Client-only world renderer and presentation state source for server-authored spell-card cues. */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = YoukaisHomecoming.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SpellCardPresentationClient {

	public interface LifecycleListener {
		void onStarted(SpellCardPresentationSnapshot snapshot);

		void onEnded(int entityId, String spellId, long sequence, String reason);
	}

	private static final Map<Integer, Entry> ACTIVE = new HashMap<>();
	private static final Map<Integer, Long> LAST_SEQUENCE = new HashMap<>();
	@Nullable
	private static LifecycleListener LIFECYCLE_LISTENER = null;

	private SpellCardPresentationClient() {
	}

	public static void setLifecycleListener(@Nullable LifecycleListener listener) {
		LIFECYCLE_LISTENER = listener;
	}

	public static void accept(int entityId, String spellIdText, long startedAt,
			int holdTicks, int throwTicks, int floatTicks, boolean rightHand,
			double offsetRight, double offsetUp, double offsetForward,
			double heldScale, double displayScale, long sequence) {
		Long last = LAST_SEQUENCE.get(entityId);
		if (last != null && sequence <= last) return;
		LAST_SEQUENCE.put(entityId, sequence);
		int duration = holdTicks + throwTicks + floatTicks;
		if (spellIdText == null || spellIdText.isBlank() || duration <= 0) {
			Entry removed = ACTIVE.remove(entityId);
			if (removed != null) notifyEnded(entityId, removed, "cleared");
			return;
		}
		ResourceLocation spellId = ResourceLocation.tryParse(spellIdText);
		if (spellId == null) return;
		if (ACTIVE.size() >= 256) clearAll("overflow");
		Entry replaced = ACTIVE.remove(entityId);
		if (replaced != null) notifyEnded(entityId, replaced, "replaced");
		ItemStack stack = createStack(spellId);
		int color = resolveColor(spellId, stack);
		Entry entry = new Entry(spellId.toString(), stack, color, startedAt,
				Math.max(0, holdTicks), Math.max(0, throwTicks), Math.max(0, floatTicks),
				rightHand, offsetRight, offsetUp, offsetForward,
				sanitizeScale(heldScale, 0.55f), sanitizeScale(displayScale, 0.92f), sequence);
		ACTIVE.put(entityId, entry);
		if (LIFECYCLE_LISTENER != null) {
			SpellCardPresentationSnapshot snapshot = buildCurrentSnapshot(entityId, entry, 0.0f);
			LIFECYCLE_LISTENER.onStarted(snapshot);
		}
	}

	/** Current active presentations evaluated at {@code partialTick}, for VFX and camera controllers. */
	public static List<SpellCardPresentationSnapshot> activeSnapshots(float partialTick) {
		if (ACTIVE.isEmpty()) return List.of();
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.level == null) return List.of();
		long gameTime = mc.level.getGameTime();
		var result = new ArrayList<SpellCardPresentationSnapshot>(ACTIVE.size());
		for (var mapEntry : ACTIVE.entrySet()) {
			Entry entry = mapEntry.getValue();
			float age = gameTime - entry.startedAt() + partialTick;
			if (age < 0 || age >= entry.duration()) continue;
			result.add(buildCurrentSnapshot(mapEntry.getKey(), entry, partialTick));
		}
		return List.copyOf(result);
	}

	/** Evaluates a single entity's active spell-card presentation at {@code partialTick}, or null if none. */
	@Nullable
	public static SpellCardPresentationSnapshot snapshot(int entityId, float partialTick) {
		Entry entry = ACTIVE.get(entityId);
		if (entry == null) return null;
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.level == null) return null;
		float age = mc.level.getGameTime() - entry.startedAt() + partialTick;
		if (age < 0 || age >= entry.duration()) return null;
		return buildCurrentSnapshot(entityId, entry, partialTick);
	}

	static PoseSample samplePose(int entityId, Entry entry, float age,
			double casterX, double casterY, double casterZ, float casterHeight,
			float bodyYaw, String casterType, boolean firstPersonHidden) {
		float clampedAge = Mth.clamp(age, 0.0f, Math.max(0.0f, entry.duration()));
		float heldEnd = entry.holdTicks();
		float throwEnd = heldEnd + entry.throwTicks();
		float side;
		float forward;
		float height;
		float rotation;
		float scale;
		String phase;
		float phaseProgress;
		float handSide = entry.rightHand() ? 1.0f : -1.0f;

		if (heldEnd > 0 && clampedAge < heldEnd) {
			phase = "hold";
			phaseProgress = Mth.clamp(clampedAge / heldEnd, 0.0f, 1.0f);
			float p = smooth(phaseProgress);
			side = 0.32f * handSide;
			forward = 0.10f;
			height = 0.66f + Mth.sin(clampedAge * 0.35f) * 0.01f;
			rotation = Mth.lerp(p, -28.0f, -16.0f);
			scale = entry.heldScale();
		} else if (entry.throwTicks() > 0 && clampedAge < throwEnd) {
			phase = "throw";
			phaseProgress = Mth.clamp((clampedAge - heldEnd) / entry.throwTicks(), 0.0f, 1.0f);
			float p = smooth(phaseProgress);
			side = Mth.lerp(p, 0.32f * handSide, 0.0f);
			forward = Mth.lerp(p, 0.10f, 0.72f);
			height = Mth.lerp(p, 0.66f, 0.82f) + Mth.sin(p * Mth.PI) * 0.08f;
			rotation = Mth.lerp(p, -16.0f, 344.0f);
			scale = Mth.lerp(p, entry.heldScale(), entry.displayScale());
		} else {
			phase = "float";
			phaseProgress = entry.floatTicks() <= 0 ? 1.0f
					: Mth.clamp((clampedAge - throwEnd) / entry.floatTicks(), 0.0f, 1.0f);
			float p = phaseProgress;
			side = 0.0f;
			forward = 0.72f + Mth.sin(p * Mth.TWO_PI) * 0.025f;
			height = 0.82f + Mth.sin(p * Mth.TWO_PI * 2.0f) * 0.035f;
			rotation = Mth.sin(p * Mth.TWO_PI) * 4.0f;
			scale = entry.displayScale();
		}

		float reveal = smooth(Mth.clamp(clampedAge / Math.min(4.0f, entry.duration()), 0.0f, 1.0f));
		float fadeTicks = Math.min(10.0f, entry.floatTicks());
		float fadeStart = entry.duration() - fadeTicks;
		float fade = fadeTicks <= 0 ? 1.0f : 1.0f - smooth(Mth.clamp((clampedAge - fadeStart) / fadeTicks, 0.0f, 1.0f));
		float alpha = reveal * fade;
		float progress = entry.duration() <= 0 ? 1.0f : Mth.clamp(clampedAge / entry.duration(), 0.0f, 1.0f);

		float yawRadians = bodyYaw * Mth.DEG_TO_RAD;
		double facingX = -Mth.sin(yawRadians);
		double facingZ = Mth.cos(yawRadians);
		double rightX = -Mth.cos(yawRadians);
		double rightZ = -Mth.sin(yawRadians);

		double totalForward = forward + entry.offsetForward();
		double totalRight = side + entry.offsetRight();
		double cardX = casterX + facingX * totalForward + rightX * totalRight;
		double cardY = casterY + casterHeight * height + entry.offsetUp();
		double cardZ = casterZ + facingZ * totalForward + rightZ * totalRight;

		var snapshot = new SpellCardPresentationSnapshot(
				entityId, entry.spellId(), casterType,
				entry.startedAt(), entry.sequence(),
				entry.holdTicks(), entry.throwTicks(), entry.floatTicks(),
				clampedAge, phase, phaseProgress, progress,
				cardX, cardY, cardZ,
				casterX, casterY, casterZ, casterHeight,
				facingX, facingZ,
				rotation, scale, alpha, entry.color(),
				entry.rightHand(), firstPersonHidden);
		return new PoseSample(snapshot, new Vec3(cardX, cardY, cardZ), rotation, scale, alpha);
	}

	private static SpellCardPresentationSnapshot buildCurrentSnapshot(int entityId, Entry entry, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		long gameTime = mc != null && mc.level != null ? mc.level.getGameTime() : entry.startedAt();
		float age = Math.max(0.0f, gameTime - entry.startedAt() + partialTick);
		Entity entity = mc != null && mc.level != null ? mc.level.getEntity(entityId) : null;
		if (entity instanceof LivingEntity living && !entity.isRemoved()) {
			double cx = Mth.lerp(partialTick, living.xOld, living.getX());
			double cy = Mth.lerp(partialTick, living.yOld, living.getY());
			double cz = Mth.lerp(partialTick, living.zOld, living.getZ());
			float yaw = Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot);
			String casterType = BuiltInRegistries.ENTITY_TYPE.getKey(living.getType()).toString();
			boolean fpHidden = mc != null && mc.gameRenderer != null
					&& isFirstPersonCameraEntity(mc.gameRenderer.getMainCamera(), living);
			return samplePose(entityId, entry, age, cx, cy, cz, living.getBbHeight(), yaw, casterType, fpHidden).snapshot();
		}
		return samplePose(entityId, entry, age, 0, 0, 0, 1.8f, 0, "", false).snapshot();
	}

	private static ItemStack createStack(ResourceLocation spellId) {
		try {
			if (YHDanmaku.DYNAMIC_SPELL == null || !YHDanmaku.DYNAMIC_SPELL.isPresent()) return ItemStack.EMPTY;
			ItemStack stack = DynamicSpellItem.createStack(YHDanmaku.DYNAMIC_SPELL.get(), spellId);
			var definition = SpellRegistry.get(spellId);
			if (definition == null) return stack;
			DynamicSpellItem.setCardType(stack, definition.itemForm.cardType());
			DynamicSpellItem.setExSpell(stack, definition.itemForm.exSpell());
			var color = SpellColorExtractor.extract(definition);
			return color == null ? stack : DynamicSpellItem.withColor(stack, color);
		} catch (LinkageError | RuntimeException e) {
			return ItemStack.EMPTY;
		}
	}

	private static int resolveColor(ResourceLocation spellId, ItemStack stack) {
		var definition = SpellRegistry.get(spellId);
		if (definition != null) {
			var color = SpellColorExtractor.extract(definition);
			if (color != null) return color.argb();
		}
		return stack.isEmpty() ? 0xffffffff : DynamicSpellItem.getColor(stack).argb();
	}

	private static void notifyEnded(int entityId, Entry entry, String reason) {
		if (LIFECYCLE_LISTENER != null) {
			LIFECYCLE_LISTENER.onEnded(entityId, entry.spellId(), entry.sequence(), reason);
		}
	}

	private static void clearAll(String reason) {
		if (ACTIVE.isEmpty()) return;
		var copy = new ArrayList<>(ACTIVE.entrySet());
		ACTIVE.clear();
		for (var e : copy) notifyEnded(e.getKey(), e.getValue(), reason);
	}

	static void resetForTests() {
		ACTIVE.clear();
		LAST_SEQUENCE.clear();
		LIFECYCLE_LISTENER = null;
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		clearAll("logout");
		LAST_SEQUENCE.clear();
	}

	@SubscribeEvent
	public static void clientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.level == null || mc.isPaused()) return;
		long gameTime = mc.level.getGameTime();
		Iterator<Map.Entry<Integer, Entry>> iterator = ACTIVE.entrySet().iterator();
		while (iterator.hasNext()) {
			var mapEntry = iterator.next();
			Entry entry = mapEntry.getValue();
			if (gameTime - entry.startedAt() >= entry.duration()) {
				iterator.remove();
				notifyEnded(mapEntry.getKey(), entry, "expired");
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void render(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ACTIVE.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		float partialTick = event.getPartialTick();
		long gameTime = mc.level.getGameTime();
		Vec3 camera = event.getCamera().getPosition();
		PoseStack pose = event.getPoseStack();
		var buffers = mc.renderBuffers().bufferSource();

		Iterator<Map.Entry<Integer, Entry>> iterator = ACTIVE.entrySet().iterator();
		while (iterator.hasNext()) {
			var mapEntry = iterator.next();
			Entry entry = mapEntry.getValue();
			float age = gameTime - entry.startedAt() + partialTick;
			if (age >= entry.duration()) {
				iterator.remove();
				notifyEnded(mapEntry.getKey(), entry, "expired");
				continue;
			}
			if (age < 0) continue;
			Entity entity = mc.level.getEntity(mapEntry.getKey());
			if (!(entity instanceof LivingEntity living) || entity.isRemoved()) continue;
			if (isFirstPersonCameraEntity(event.getCamera(), entity)) continue;
			renderCard(mc, pose, buffers, camera, living, entry, age, partialTick);
		}
	}

	private static void renderCard(Minecraft mc, PoseStack pose,
			net.minecraft.client.renderer.MultiBufferSource buffers, Vec3 camera,
			LivingEntity entity, Entry entry, float age, float partialTick) {
		double cx = Mth.lerp(partialTick, entity.xOld, entity.getX());
		double cy = Mth.lerp(partialTick, entity.yOld, entity.getY());
		double cz = Mth.lerp(partialTick, entity.zOld, entity.getZ());
		float yaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
		PoseSample sample = samplePose(entity.getId(), entry, age, cx, cy, cz,
				entity.getBbHeight(), yaw, "", false);

		pose.pushPose();
		pose.translate(sample.position().x - camera.x, sample.position().y - camera.y, sample.position().z - camera.z);
		pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
		pose.mulPose(Axis.YP.rotationDegrees(sample.rotation()));
		pose.scale(sample.scale(), sample.scale(), sample.scale());
		SpellCardItemRenderer.INSTANCE.renderWorldPresentation(entity, entry.stack(), pose, buffers, sample.alpha());
		pose.popPose();
	}

	private static float smooth(float value) {
		return value * value * (3.0f - 2.0f * value);
	}

	private static float sanitizeScale(double value, float fallback) {
		if (!Double.isFinite(value)) return fallback;
		return Mth.clamp((float) value, 0.05f, 4.0f);
	}

	private static boolean isFirstPersonCameraEntity(Camera camera, Entity entity) {
		return camera != null && !camera.isDetached() && entity == camera.getEntity();
	}

	record PoseSample(SpellCardPresentationSnapshot snapshot, Vec3 position, float rotation, float scale, float alpha) {
	}

	record Entry(String spellId, ItemStack stack, int color, long startedAt,
			int holdTicks, int throwTicks, int floatTicks, boolean rightHand,
			double offsetRight, double offsetUp, double offsetForward,
			float heldScale, float displayScale, long sequence) {
		int duration() {
			return holdTicks + throwTicks + floatTicks;
		}
	}
}
