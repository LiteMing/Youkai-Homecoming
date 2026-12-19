package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.fastprojectileapi.render.virtual.ClientDanmakuCache;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemLaserEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.TextDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.spell.client.SpellCardPresentationClient;
import dev.xkmc.youkaishomecoming.content.spell.client.SpellCardPresentationSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;

/** Client-only KubeJS access to virtual/world danmaku and spell-card presentation state. */
@OnlyIn(Dist.CLIENT)
public final class YHDanmakuClient {

	private YHDanmakuClient() {
	}

	public static int getApiVersion() { return 3; }

	public static int getResourceGeneration() {
		return dev.xkmc.youkaishomecoming.init.YHClient.clientResourceGeneration();
	}

	/** Same immutable presentation snapshot for a world entity; null for unrelated entities. */
	@org.jetbrains.annotations.Nullable
	public static YHDanmakuProjectileSnapshot snapshotWorldProjectile(Entity entity) {
		return isWorldProjectile(entity) && entity.level() == Minecraft.getInstance().level
				? new YHDanmakuProjectileSnapshot((SimplifiedProjectile) entity, false) : null;
	}

	public static List<YHDanmakuProjectileSnapshot> getProjectiles() {
		var level = Minecraft.getInstance().level;
		if (level == null) return List.of();
		return ClientDanmakuCache.get(level).snapshot().stream()
				.map(YHDanmakuProjectileSnapshot::new).toList();
	}

	/** Current YH world projectile entities, for one-time script bootstrap after reload. */
	public static List<Entity> getWorldProjectiles() {
		var level = Minecraft.getInstance().level;
		if (level == null) return List.of();
		var result = new ArrayList<Entity>();
		for (var entity : level.entitiesForRendering()) {
			if (isWorldProjectile(entity) && !entity.isRemoved()) result.add(entity);
		}
		return List.copyOf(result);
	}

	/** Active 3D spell-card declaration cues evaluated at current frame partialTick. */
	public static List<SpellCardPresentationSnapshot> getSpellCardPresentations() {
		Minecraft mc = Minecraft.getInstance();
		return SpellCardPresentationClient.activeSnapshots(mc == null ? 0.0f : mc.getFrameTime());
	}

	/** Active 3D spell-card declaration cues evaluated at an explicit partialTick (e.g. 0 on tick). */
	public static List<SpellCardPresentationSnapshot> getSpellCardPresentations(float partialTick) {
		return SpellCardPresentationClient.activeSnapshots(partialTick);
	}

	/** Live 3D spell-card declaration snapshot for one caster entity, or null if inactive. */
	@org.jetbrains.annotations.Nullable
	public static SpellCardPresentationSnapshot getSpellCardPresentation(int entityId) {
		Minecraft mc = Minecraft.getInstance();
		return SpellCardPresentationClient.snapshot(entityId, mc == null ? 0.0f : mc.getFrameTime());
	}

	/** Live 3D spell-card declaration snapshot for one caster entity at an explicit partialTick. */
	@org.jetbrains.annotations.Nullable
	public static SpellCardPresentationSnapshot getSpellCardPresentation(int entityId, float partialTick) {
		return SpellCardPresentationClient.snapshot(entityId, partialTick);
	}

	/**
	 * Primes the local client player's {@code fallFlyTicks} to at least {@code minTicks}
	 * so immediate hover-flight rolls render at full pitch blend in vanilla, OpenYSM and MmdSkin.
	 */
	public static boolean primeLocalFallFlyingTicks(int minTicks) {
		Minecraft mc = Minecraft.getInstance();
		var player = mc == null ? null : mc.player;
		if (player == null || !player.isFallFlying()) return false;
		int target = Math.max(0, Math.min(200, minTicks));
		if (player.getFallFlyingTicks() < target) {
			((dev.xkmc.youkaishomecoming.mixin.client.LivingEntityFallFlyAccessor) player).yh$setFallFlyTicks(target);
		}
		return true;
	}

	static boolean isWorldProjectile(Entity entity) {
		return entity instanceof ItemDanmakuEntity
				|| entity instanceof ItemLaserEntity
				|| entity instanceof TextDanmakuEntity;
	}

	public static boolean track(int id) {
		var level = Minecraft.getInstance().level;
		return level != null && ClientDanmakuCache.get(level).track(id);
	}

	public static void untrack(int id) {
		var level = Minecraft.getInstance().level;
		if (level != null) ClientDanmakuCache.get(level).untrack(id);
	}

	/** Stops tracked updates and emits a reset event for script-owned visual state. */
	public static void clearTracking() {
		ClientDanmakuCache.clearCurrentTracking();
	}
}
