package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.latvian.mods.kubejs.script.ScriptType;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.fastprojectileapi.render.virtual.ClientDanmakuCache;
import dev.xkmc.fastprojectileapi.render.virtual.ClientDanmakuLifecycleListener;
import dev.xkmc.youkaishomecoming.content.spell.client.SpellCardPresentationClient;
import dev.xkmc.youkaishomecoming.content.spell.client.SpellCardPresentationSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;

public final class YHDanmakuKubeJSClientBridge
		implements ClientDanmakuLifecycleListener, SpellCardPresentationClient.LifecycleListener {

	private static final YHDanmakuKubeJSClientBridge INSTANCE = new YHDanmakuKubeJSClientBridge();
	private static boolean registered;

	private YHDanmakuKubeJSClientBridge() {
	}

	public static void register() {
		ClientDanmakuCache.setLifecycleListener(INSTANCE);
		SpellCardPresentationClient.setLifecycleListener(INSTANCE);
		if (registered) return;
		registered = true;
		MinecraftForge.EVENT_BUS.addListener(INSTANCE::onEntityJoinLevel);
		MinecraftForge.EVENT_BUS.addListener(INSTANCE::onEntityLeaveLevel);
	}

	private void onEntityJoinLevel(EntityJoinLevelEvent event) {
		if (!event.getLevel().isClientSide() || event.getLevel() != Minecraft.getInstance().level
				|| !YHDanmakuClient.isWorldProjectile(event.getEntity())) return;
		if (!YHDanmakuKubeJSEvents.WORLD_PROJECTILE_ADDED.hasListeners()) return;
		var client = Minecraft.getInstance();
		var entity = event.getEntity();
		var level = client.level;
		// Forge reads the extra spawn data after adding the entity to the level.
		client.tell(() -> {
			if (level == null || client.level != level || entity.isRemoved() || level.getEntity(entity.getId()) != entity) return;
			YHDanmakuKubeJSEvents.WORLD_PROJECTILE_ADDED.post(ScriptType.CLIENT,
					new YHDanmakuWorldProjectileEventJS(entity, true));
		});
	}

	private void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
		if (!event.getLevel().isClientSide() || event.getLevel() != Minecraft.getInstance().level
				|| !YHDanmakuClient.isWorldProjectile(event.getEntity())) return;
		if (YHDanmakuKubeJSEvents.WORLD_PROJECTILE_REMOVED.hasListeners()) {
			YHDanmakuKubeJSEvents.WORLD_PROJECTILE_REMOVED.post(ScriptType.CLIENT,
					new YHDanmakuWorldProjectileEventJS(event.getEntity(), false));
		}
	}

	@Override
	public void onSpawn(ClientDanmakuCache cache, SimplifiedProjectile projectile) {
		if (YHDanmakuKubeJSEvents.PROJECTILE_SPAWNED.hasListeners()) {
			YHDanmakuKubeJSEvents.PROJECTILE_SPAWNED.post(ScriptType.CLIENT,
					new YHDanmakuProjectileSpawnEventJS(cache, projectile));
		}
	}

	@Override
	public void onUpdate(SimplifiedProjectile projectile) {
		if (YHDanmakuKubeJSEvents.PROJECTILE_UPDATED.hasListeners()) {
			YHDanmakuKubeJSEvents.PROJECTILE_UPDATED.post(ScriptType.CLIENT,
					new YHDanmakuProjectileEventJS(new YHDanmakuProjectileSnapshot(projectile, false)));
		}
	}

	@Override
	public void onRemoved(SimplifiedProjectile projectile, boolean kill) {
		if (YHDanmakuKubeJSEvents.PROJECTILE_REMOVED.hasListeners()) {
			YHDanmakuKubeJSEvents.PROJECTILE_REMOVED.post(ScriptType.CLIENT,
					new YHDanmakuProjectileRemovedEventJS(new YHDanmakuProjectileSnapshot(projectile, false), kill));
		}
	}

	@Override
	public void onReset(String reason) {
		if (YHDanmakuKubeJSEvents.PROJECTILES_RESET.hasListeners()) {
			YHDanmakuKubeJSEvents.PROJECTILES_RESET.post(ScriptType.CLIENT,
					new YHDanmakuProjectilesResetEventJS(reason));
		}
	}

	@Override
	public void onStarted(SpellCardPresentationSnapshot snapshot) {
		if (!YHDanmakuKubeJSEvents.SPELL_CARD_PRESENTATION_STARTED.hasListeners()) return;
		var level = Minecraft.getInstance().level;
		var entity = level == null ? null : level.getEntity(snapshot.getEntityId());
		YHDanmakuKubeJSEvents.SPELL_CARD_PRESENTATION_STARTED.post(ScriptType.CLIENT,
				new YHDanmakuSpellCardPresentationEventJS(snapshot, entity));
	}

	@Override
	public void onEnded(int entityId, String spellId, long sequence, String reason) {
		if (!YHDanmakuKubeJSEvents.SPELL_CARD_PRESENTATION_ENDED.hasListeners()) return;
		YHDanmakuKubeJSEvents.SPELL_CARD_PRESENTATION_ENDED.post(ScriptType.CLIENT,
				new YHDanmakuSpellCardPresentationEndedEventJS(entityId, spellId, sequence, reason));
	}
}
