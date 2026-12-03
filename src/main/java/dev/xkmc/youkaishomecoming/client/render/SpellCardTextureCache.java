package dev.xkmc.youkaishomecoming.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.xkmc.youkaishomecoming.content.spell.art.SpellCardArt;
import dev.xkmc.youkaishomecoming.content.spell.certification.network.CertifiedSpellSnapshotRequestToServer;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端 84x128 符卡卡面材质管理器。
 * 当遇到带认证 hash 的符卡物品时，优先检查本地内存与本地文件缓存，
 * 若未找到则向服务端发起拉取并在收到后动态注册为 DynamicTexture。
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = YoukaisHomecoming.MODID)
public final class SpellCardTextureCache {

	private static final Map<String, DynamicTexture> DYNAMIC_TEXTURES = new ConcurrentHashMap<>();
	private static final Map<String, ResourceLocation> TEXTURES = new ConcurrentHashMap<>();
	private static final Map<String, Long> REQUEST_TIMES = new ConcurrentHashMap<>();
	// Absent = not confirmed this connection; false = server explicitly has no photo.
	private static final Map<String, Boolean> AVAILABILITY = new ConcurrentHashMap<>();
	private static final long RETRY_MILLIS = 5_000;

	private SpellCardTextureCache() {
	}

	public static String toStorageKey(String rawKey) {
		if (rawKey == null) return "";
		// 使用 SHA-256 哈希确保绝对无碰撞与合法跨平台文件名
		return org.apache.commons.codec.digest.DigestUtils.sha256Hex(rawKey);
	}

	/**
	 * 按本地未认证的 spell_id (例如 "namespace:path") 查找本地快照
	 */
	@Nullable
	public static ResourceLocation getLocalBySpellId(ResourceLocation spellId) {
		if (spellId == null) return null;
		var snapshot = loadLocalSnapshot(spellId.toString());
		if (snapshot != null) return snapshot;
		var builtIn = builtInFace(spellId);
		return Minecraft.getInstance().getResourceManager().getResource(builtIn).isPresent() ? builtIn : null;
	}

	private static ResourceLocation builtInFace(ResourceLocation spellId) {
		return new ResourceLocation(spellId.getNamespace(), "textures/spell_cards/" + spellId.getPath() + ".png");
	}

	@Nullable
	public static byte[] readPaintingPhoto(@Nullable ResourceLocation spellId, boolean localPhoto) {
		if (spellId == null) return null;
		var minecraft = Minecraft.getInstance();
		if (localPhoto) {
			Path path = minecraft.gameDirectory.toPath().resolve("spell_snapshots")
					.resolve(toStorageKey(spellId.toString()) + ".png");
			if (Files.isRegularFile(path)) {
				try (var in = Files.newInputStream(path)) {
					byte[] photo = in.readNBytes(SpellCardArt.MAX_PHOTO_BYTES + 1);
					if (SpellCardArt.isCardPhoto(photo)) return photo;
				} catch (java.io.IOException ignored) {
					// Fall back to the bundled face.
				}
			}
		}
		try (var in = minecraft.getResourceManager().open(builtInFace(spellId))) {
			byte[] photo = in.readNBytes(SpellCardArt.MAX_PHOTO_BYTES + 1);
			return SpellCardArt.isCardPhoto(photo) ? photo : null;
		} catch (java.io.IOException ignored) {
			return null;
		}
	}

	/**
	 * 按已认证的 definitionHash 查找或向服务端请求快照
	 */
	@Nullable
	public static ResourceLocation getOrRequestCertified(String definitionHash) {
		if (definitionHash == null || definitionHash.isBlank()) return null;
		ResourceLocation loc = TEXTURES.get(toStorageKey(definitionHash));
		Boolean available = AVAILABILITY.get(definitionHash);
		if (available != null) return available ? loc : null;

		// 向服务端发送原始 definitionHash 请求
		long now = net.minecraft.Util.getMillis();
		Long previous = REQUEST_TIMES.get(definitionHash);
		if (previous == null || now - previous >= RETRY_MILLIS) {
			if (loc == null) loc = loadLocalSnapshot(definitionHash);
			REQUEST_TIMES.put(definitionHash, now);
			// Photos can be retaken without changing the spell. Confirm once per
			// connection even when an older local face is immediately available.
			YoukaisHomecoming.HANDLER.toServer(new CertifiedSpellSnapshotRequestToServer(definitionHash));
		}
		return loc;
	}

	@Nullable
	private static ResourceLocation loadLocalSnapshot(String rawKey) {
		String storageKey = toStorageKey(rawKey);
		ResourceLocation loc = TEXTURES.get(storageKey);
		if (loc != null) return loc;
		Path snapshotDir = Minecraft.getInstance().gameDirectory.toPath().resolve("spell_snapshots");
		Path localFile = snapshotDir.resolve(storageKey + ".png");
		if (!Files.isRegularFile(localFile)) return null;
		try {
			return registerTextureByStorageKey(storageKey, Files.readAllBytes(localFile));
		} catch (Exception ignored) {
			return null;
		}
	}

	public static void onSnapshotReceived(String definitionHash, byte[] pngBytes) {
		if (definitionHash == null || definitionHash.isBlank()) return;
		REQUEST_TIMES.put(definitionHash, net.minecraft.Util.getMillis());
		if (pngBytes != null && pngBytes.length == 0) AVAILABILITY.put(definitionHash, false);
		else if (saveLocalSnapshot(definitionHash, pngBytes) != null) AVAILABILITY.put(definitionHash, true);
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		REQUEST_TIMES.clear();
		AVAILABILITY.clear();
	}

	/** Writes a snapshot under the same derived key used by all cache lookups. */
	@Nullable
	public static ResourceLocation saveLocalSnapshot(String rawKey, byte[] pngBytes) {
		if (rawKey == null || rawKey.isBlank() || pngBytes == null || pngBytes.length == 0) return null;
		String storageKey = toStorageKey(rawKey);
		Path outDir = Minecraft.getInstance().gameDirectory.toPath().resolve("spell_snapshots");
		try {
			Files.createDirectories(outDir);
			Files.write(outDir.resolve(storageKey + ".png"), pngBytes);
		} catch (Exception e) {
			YoukaisHomecoming.LOGGER.error("Failed to persist spell card snapshot: {}", storageKey, e);
			return null;
		}
		return registerTextureByStorageKey(storageKey, pngBytes);
	}

	@Nullable
	public static ResourceLocation registerTexture(String rawKey, byte[] pngBytes) {
		if (rawKey == null || rawKey.isBlank()) return null;
		String storageKey = toStorageKey(rawKey);
		return registerTextureByStorageKey(storageKey, pngBytes);
	}

	@Nullable
	private static ResourceLocation registerTextureByStorageKey(String storageKey, byte[] pngBytes) {
		if (pngBytes == null || pngBytes.length == 0 || storageKey == null || storageKey.isBlank()) return null;
		try {
			NativeImage img = NativeImage.read(new ByteArrayInputStream(pngBytes));
			DynamicTexture oldDyn = DYNAMIC_TEXTURES.get(storageKey);
			if (oldDyn != null) {
				// 复用/更新已有动态纹理，避免显存泄漏
				oldDyn.setPixels(img);
				oldDyn.upload();
				return TEXTURES.get(storageKey);
			} else {
				DynamicTexture dyn = new DynamicTexture(img);
				ResourceLocation loc = Minecraft.getInstance().getTextureManager().register("spell_card_" + storageKey, dyn);
				DYNAMIC_TEXTURES.put(storageKey, dyn);
				TEXTURES.put(storageKey, loc);
				return loc;
			}
		} catch (Exception e) {
			YoukaisHomecoming.LOGGER.error("Failed to load spell card dynamic texture: {}", storageKey, e);
			return null;
		}
	}

	public static void invalidate(String rawKey) {
		if (rawKey == null || rawKey.isBlank()) return;
		AVAILABILITY.remove(rawKey);
		REQUEST_TIMES.remove(rawKey);
		String storageKey = toStorageKey(rawKey);
		DYNAMIC_TEXTURES.remove(storageKey);
		ResourceLocation loc = TEXTURES.remove(storageKey);
		if (loc != null) {
			Minecraft.getInstance().getTextureManager().release(loc);
		}
	}
}
