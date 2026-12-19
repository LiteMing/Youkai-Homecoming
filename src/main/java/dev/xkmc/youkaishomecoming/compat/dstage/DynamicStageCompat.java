package dev.xkmc.youkaishomecoming.compat.dstage;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xkmc.youkaishomecoming.compat.stg.StageWaveRuntime;
import dev.xkmc.youkaishomecoming.compat.stg.event.StgCombatEvent;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.EntitySpellProxyEntity;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterFacing;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Optional, zero-compile-dependency server integration with Dynamic Stage ({@code dynamicstage}).
 *
 * <ul>
 *   <li>Handles {@code yh:wave_spell} / {@code youkaishomecoming:wave_spell} Stage Director cues by
 *       spawning fixed-position YH spell-wave proxies and registering every spawned ShooterEntity
 *       with {@code StageDirectorApi.registerTrackedEntity(...)}.</li>
 *   <li>Forwards {@link StgCombatEvent.Beaten} to {@code StageDirectorApi.markEntityDefeated(...)} so
 *       STG-defeated Youkai Bosses advance stage segments without vanilla death.</li>
 * </ul>
 */
public final class DynamicStageCompat {

	private static boolean initialized;
	@Nullable private static Method apiMarkDefeated;
	@Nullable private static Method apiRegisterTracked;
	@Nullable private static Method cueInstanceId;
	@Nullable private static Method cueEventId;
	@Nullable private static Method cueCueId;
	@Nullable private static Method cuePayloadJson;
	@Nullable private static Method cueRole;
	@Nullable private static Method cueWorldPos;
	@Nullable private static Method cueYaw;
	@Nullable private static Method cuePitch;
	@Nullable private static Method cuePlayers;

	private DynamicStageCompat() {
	}

	public static synchronized void initServer() {
		if (initialized) {
			return;
		}
		try {
			Class<?> eventsClass = Class.forName("vibe.liteming.dynamicstage.event.StageDirectorEvents");
			Class<?> cueEventClass = Class.forName("vibe.liteming.dynamicstage.event.StageDirectorEvents$CueEvent");
			Class<?> apiClass = Class.forName("vibe.liteming.dynamicstage.director.StageDirectorApi");

			Method registerCue = eventsClass.getMethod("registerCue", Consumer.class);
			apiMarkDefeated = apiClass.getMethod("markEntityDefeated", MinecraftServer.class, UUID.class);
			apiRegisterTracked = apiClass.getMethod("registerTrackedEntity",
					MinecraftServer.class, UUID.class, UUID.class, String.class, String.class);

			cueInstanceId = cueEventClass.getMethod("instanceId");
			cueEventId = cueEventClass.getMethod("eventId");
			cueCueId = cueEventClass.getMethod("cueId");
			cuePayloadJson = cueEventClass.getMethod("payloadJson");
			cueRole = cueEventClass.getMethod("role");
			cueWorldPos = cueEventClass.getMethod("worldPos");
			cueYaw = cueEventClass.getMethod("yaw");
			cuePitch = cueEventClass.getMethod("pitch");
			cuePlayers = cueEventClass.getMethod("players");

			Consumer<Object> listener = DynamicStageCompat::onDirectorCue;
			registerCue.invoke(null, listener);
			MinecraftForge.EVENT_BUS.register(BeatenBridge.class);
			initialized = true;
			YoukaisHomecoming.LOGGER.info("Linked Youkai Homecoming stage waves with Dynamic Stage Director");
		} catch (Throwable t) {
			YoukaisHomecoming.LOGGER.warn("Could not link Dynamic Stage server compat: {}", t.toString());
		}
	}

	@SuppressWarnings("unchecked")
	private static void onDirectorCue(Object event) {
		try {
			String cueId = String.valueOf(cueCueId.invoke(event));
			if (!"yh:wave_spell".equals(cueId) && !"youkaishomecoming:wave_spell".equals(cueId)) {
				return;
			}
			List<ServerPlayer> players = (List<ServerPlayer>) cuePlayers.invoke(event);
			if (players == null || players.isEmpty()) {
				return;
			}
			ServerPlayer first = players.get(0);
			ServerLevel level = first.serverLevel();
			MinecraftServer server = level.getServer();

			UUID instanceId = (UUID) cueInstanceId.invoke(event);
			String eventId = String.valueOf(cueEventId.invoke(event));
			String payloadRaw = String.valueOf(cuePayloadJson.invoke(event));
			String defaultRole = String.valueOf(cueRole.invoke(event)).toLowerCase(java.util.Locale.ROOT);
			Vec3 worldPos = (Vec3) cueWorldPos.invoke(event);
			float yaw = (float) cueYaw.invoke(event);
			float pitch = (float) cuePitch.invoke(event);

			JsonObject payload = payloadRaw == null || payloadRaw.isBlank()
					? new JsonObject() : JsonParser.parseString(payloadRaw).getAsJsonObject();
			if (!payload.has("spell") || payload.get("spell").getAsString().isBlank()) {
				YoukaisHomecoming.LOGGER.warn("Dynamic Stage yh:wave_spell cue '{}' missing 'spell' field", eventId);
				return;
			}
			ResourceLocation spellId = ResourceLocation.tryParse(payload.get("spell").getAsString().trim());
			if (spellId == null) {
				YoukaisHomecoming.LOGGER.warn("Invalid spell id in yh:wave_spell cue '{}'", eventId);
				return;
			}
			String role = payload.has("role") && !payload.get("role").getAsString().isBlank()
					? payload.get("role").getAsString().trim() : defaultRole;
			String mode = payload.has("mode") ? payload.get("mode").getAsString().trim().toLowerCase(java.util.Locale.ROOT) : "";
			boolean shooterMode = "shooter".equals(mode)
					|| (payload.has("ysm_model") && !payload.get("ysm_model").getAsString().isBlank());

			LivingEntity target = nearestAlivePlayer(players, worldPos);
			if (shooterMode) {
				int health = payload.has("health") ? payload.get("health").getAsInt() : 200;
				float damage = payload.has("damage") ? payload.get("damage").getAsFloat() : 4.0f;
				int lifetime = payload.has("lifetime") ? payload.get("lifetime").getAsInt()
						: (payload.has("duration") ? payload.get("duration").getAsInt() : 12000);
				ResourceLocation circle = payload.has("circle") && !payload.get("circle").getAsString().isBlank()
						? ResourceLocation.tryParse(payload.get("circle").getAsString().trim()) : null;
				String ysmModel = payload.has("ysm_model") ? payload.get("ysm_model").getAsString() : "";
				String ysmTexture = payload.has("ysm_texture") ? payload.get("ysm_texture").getAsString() : "";
				String ysmClip = payload.has("ysm_clip") ? payload.get("ysm_clip").getAsString() : "";
				String displayName = payload.has("name") ? payload.get("name").getAsString() : "";
				boolean bossBar = payload.has("boss_bar") && payload.get("boss_bar").getAsBoolean();
				boolean bossDefense = payload.has("boss_defense") && payload.get("boss_defense").getAsBoolean();
				float boxW = payload.has("hitbox_width") ? payload.get("hitbox_width").getAsFloat() : 0f;
				float boxH = payload.has("hitbox_height") ? payload.get("hitbox_height").getAsFloat() : 0f;
				ShooterFacing.Mode facingMode = parseFacingMode(
						payload.has("facing") ? payload.get("facing").getAsString() : "target");
				ShooterEntity shooter = StageWaveRuntime.spawnShooterSpell(
						level, worldPos, yaw, pitch, spellId,
						health, damage, lifetime, circle,
						ysmModel, ysmTexture, ysmClip,
						displayName, bossBar, bossDefense, boxW, boxH, facingMode, target);
				if (shooter != null) {
					registerTracked(server, instanceId, shooter.getUUID(), eventId, role);
				}
				return;
			}
			// Proxy duration covers ONLY the wave's spawning window so CLEARED/OBJECTIVE_DEFEATED
			// advances immediately when the last spawned Shooter dies (zero empty-arena stall).
			int spawnerDuration = payload.has("duration") ? payload.get("duration").getAsInt() : 60;
			EntitySpellProxyEntity proxy = StageWaveRuntime.spawnWave(
					level, worldPos, yaw, pitch, spellId, spawnerDuration, target,
					shooter -> registerTracked(server, instanceId, shooter.getUUID(), eventId, role));
			if (proxy != null) {
				registerTracked(server, instanceId, proxy.getUUID(), eventId, role);
			}
		} catch (Throwable t) {
			YoukaisHomecoming.LOGGER.warn("Failed handling Dynamic Stage yh:wave_spell cue: {}", t.toString());
		}
	}

	private static ShooterFacing.Mode parseFacingMode(@Nullable String raw) {
		if (raw == null || raw.isBlank()) return ShooterFacing.Mode.TARGET;
		try {
			return ShooterFacing.Mode.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
		} catch (IllegalArgumentException ignored) {
			return ShooterFacing.Mode.TARGET;
		}
	}

	@Nullable
	private static LivingEntity nearestAlivePlayer(List<ServerPlayer> players, Vec3 pos) {
		ServerPlayer best = null;
		double bestDistSq = Double.MAX_VALUE;
		for (ServerPlayer player : players) {
			if (!player.isAlive() || player.isSpectator()) continue;
			double d = player.position().distanceToSqr(pos);
			if (d < bestDistSq) {
				bestDistSq = d;
				best = player;
			}
		}
		return best;
	}

	private static void registerTracked(MinecraftServer server, UUID instanceId, UUID entityUuid,
										String eventId, String role) {
		if (apiRegisterTracked == null) return;
		try {
			apiRegisterTracked.invoke(null, server, instanceId, entityUuid, eventId, role);
		} catch (Throwable ignored) {
		}
	}

	public static final class BeatenBridge {
		@SubscribeEvent
		public static void onBeaten(StgCombatEvent.Beaten event) {
			if (apiMarkDefeated == null) return;
			LivingEntity defeated = event.getDefeated();
			if (defeated == null || defeated.level().isClientSide()) return;
			MinecraftServer server = defeated.getServer();
			if (server == null) return;
			try {
				apiMarkDefeated.invoke(null, server, defeated.getUUID());
			} catch (Throwable ignored) {
			}
		}
	}
}
