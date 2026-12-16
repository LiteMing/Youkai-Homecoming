package dev.xkmc.youkaishomecoming.content.spell.certification;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellHealthPlan;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellHash;
import java.util.HashMap;
import java.util.Map;

/**
 * World-level certified spell storage (design doc §15, D1): immutable definitions
 * keyed by definition hash at {@code <world>/youkaishomecoming_certified_spells/}.
 * Files are written only by the server at certification success.
 */
public final class CertifiedSpellStorage {

	public static final String DIR_NAME = "youkaishomecoming_certified_spells";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private CertifiedSpellStorage() {
	}

	public static Path getDir(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(DIR_NAME);
	}

	/** Content-addressed snapshot storage so re-issuing the same definition never overwrites older card faces. */
	@Nullable
	public static String saveSnapshotBytes(MinecraftServer server, byte[] pngBytes) {
		if (pngBytes == null || pngBytes.length == 0) return null;
		String photoHash = snapshotHash(pngBytes);
		Path file = getDir(server).resolve(photoHash + ".png");
		if (Files.isRegularFile(file)) return photoHash;
		try {
			writeAtomicBytes(file, pngBytes);
			return photoHash;
		} catch (IOException e) {
			YoukaisHomecoming.LOGGER.error("Failed to save certified spell snapshot: {}", photoHash, e);
			return null;
		}
	}

	public static String snapshotHash(byte[] bytes) {
		try {
			byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
			return java.util.HexFormat.of().formatHex(digest);
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}

	@Nullable
	public static byte[] loadSnapshot(MinecraftServer server, String hash) {
		return loadSnapshot(server, hash, Integer.MAX_VALUE - 1);
	}

	@Nullable
	public static byte[] loadSnapshot(MinecraftServer server, String hash, int maxBytes) {
		if (!validHash(hash)) return null;
		Path file = getDir(server).resolve(hash + ".png");
		if (!Files.isRegularFile(file)) return null;
		try (var in = Files.newInputStream(file)) {
			byte[] bytes = in.readNBytes(maxBytes + 1);
			return bytes.length > maxBytes ? null : bytes;
		} catch (IOException e) {
			return null;
		}
	}

	static boolean validHash(String hash) {
		return hash != null && hash.matches("[0-9a-f]{64}");
	}

	/** Never replace another issue, or repair a corrupt world file by overwriting it. */
	static void saveBundle(MinecraftServer server, SpellCertificate certificate, SpellHealthPlan plan) throws IOException {
		String hash = certificate.definitionHash();
		if (!validHash(hash) || !hash.equals(SpellHash.canonicalBundleHash(plan.definitions()))) {
			throw new IOException("Invalid certified bundle hash");
		}
		Path file = getDir(server).resolve(hash + ".json");
		if (Files.exists(file)) {
			var stored = loadDefinitions(server, hash);
			var root = loadDefinition(server, hash);
			if (stored == null || root == null || !root.id.equals(plan.rootDefinition().id)
					|| !hash.equals(SpellHash.canonicalBundleHash(stored))) {
				throw new IOException("Conflicting certified spell bundle " + hash);
			}
			return;
		}
		JsonObject root = new JsonObject();
		SpellDefinition definition = plan.rootDefinition();
		JsonElement defJson = SpellDefinition.CODEC.encodeStart(JsonOps.INSTANCE, definition)
				.result().orElseThrow(() -> new IllegalStateException("cannot encode certified definition"));
		root.add("definition", defJson);
		JsonObject dependencies = new JsonObject();
		for (var entry : plan.definitions().entrySet()) {
			if (entry.getKey().equals(definition.id)) continue;
			JsonElement dependency = SpellDefinition.CODEC.encodeStart(JsonOps.INSTANCE, entry.getValue())
					.result().orElseThrow(() -> new IllegalStateException(
							"cannot encode certified dependency " + entry.getKey()));
			dependencies.add(entry.getKey().toString(), dependency);
		}
		root.add("definitions", dependencies);
		writeAtomic(file, GSON.toJson(root));
	}

	static void writeAtomic(Path file, String json) throws IOException {
		writeAtomicBytes(file, json.getBytes(StandardCharsets.UTF_8));
	}

	private static void writeAtomicBytes(Path file, byte[] bytes) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = Files.createTempFile(file.getParent(), ".cert-", ".tmp");
		try {
			Files.write(tmp, bytes);
			try {
				Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	static Path issueFile(MinecraftServer server, UUID id) {
		return getDir(server).resolve("issues").resolve(id + ".json");
	}

	/** Loads the immutable definition for a hash, or null when missing/corrupt. */
	@Nullable
	public static SpellDefinition loadDefinition(MinecraftServer server, String definitionHash) {
		if (!validHash(definitionHash)) return null;
		Path file = getDir(server).resolve(definitionHash + ".json");
		if (!Files.exists(file)) return null;
		try {
			JsonObject root = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
			if (root == null || !root.has("definition")) return null;
			return SpellDefinition.CODEC.parse(JsonOps.INSTANCE, root.get("definition"))
					.result().orElse(null);
		} catch (Exception e) {
			YoukaisHomecoming.LOGGER.error("Failed to load certified spell " + definitionHash, e);
			return null;
		}
	}

	@Nullable
	public static SpellHealthPlan loadHealthPlan(MinecraftServer server, SpellCertificate certificate) {
		String definitionHash = certificate.definitionHash();
		Map<net.minecraft.resources.ResourceLocation, SpellDefinition> definitions =
				loadDefinitions(server, definitionHash);
		if (definitions == null || definitions.isEmpty()) return null;
		SpellDefinition root = loadDefinition(server, definitionHash);
		if (root == null) return null;
		try {
			return switch (certificate.healthPlanVersion()) {
				case 0 -> SpellHealthPlan.analyzeLegacyBundle(root, id -> null);
				case SpellCertificate.BUNDLE_VERSION -> SpellHealthPlan.analyzeLegacyBundle(root, definitions::get);
				case SpellCertificate.CURRENT_HEALTH_PLAN_VERSION -> SpellHealthPlan.analyze(root, definitions::get);
				default -> null;
			};
		} catch (IllegalArgumentException e) {
			YoukaisHomecoming.LOGGER.error("Invalid certified spell-health plan " + definitionHash, e);
			return null;
		}
	}

	@Nullable
	public static Map<net.minecraft.resources.ResourceLocation, SpellDefinition> loadDefinitions(
			MinecraftServer server, String definitionHash) {
		if (!validHash(definitionHash)) return null;
		Path file = getDir(server).resolve(definitionHash + ".json");
		if (!Files.exists(file)) return null;
		try {
			JsonObject root = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
			if (root == null || !root.has("definition")) return null;
			SpellDefinition rootDefinition = SpellDefinition.CODEC.parse(JsonOps.INSTANCE, root.get("definition"))
					.result().orElse(null);
			if (rootDefinition == null) return null;
			Map<net.minecraft.resources.ResourceLocation, SpellDefinition> definitions = new HashMap<>();
			definitions.put(rootDefinition.id, rootDefinition);
			if (root.has("definitions") && root.get("definitions").isJsonObject()) {
				for (var entry : root.getAsJsonObject("definitions").entrySet()) {
					net.minecraft.resources.ResourceLocation id =
							net.minecraft.resources.ResourceLocation.tryParse(entry.getKey());
					SpellDefinition dependency = SpellDefinition.CODEC.parse(JsonOps.INSTANCE, entry.getValue())
							.result().orElse(null);
					if (id == null || dependency == null || !id.equals(dependency.id)) return null;
					definitions.put(id, dependency);
				}
			}
			return Map.copyOf(definitions);
		} catch (Exception e) {
			YoukaisHomecoming.LOGGER.error("Failed to load certified spell bundle " + definitionHash, e);
			return null;
		}
	}

	@Nullable
	public static SpellCertificate loadCertificate(MinecraftServer server, String definitionHash, @Nullable String id) {
		if (!validHash(definitionHash) || id == null) return null;
		try {
			Path issue = issueFile(server, UUID.fromString(id));
			SpellCertificate certificate = Files.exists(issue)
					? readCertificate(issue) : loadLegacyCertificate(server, definitionHash);
			return certificate != null && definitionHash.equals(certificate.definitionHash())
					&& certificate.certificateId() != null && id.equals(certificate.certificateId().toString())
					? certificate : null;
		} catch (IllegalArgumentException ignored) {
			return null;
		}
	}

	@Nullable
	static SpellCertificate loadLegacyCertificate(MinecraftServer server, String definitionHash) {
		if (!validHash(definitionHash)) return null;
		return readCertificate(getDir(server).resolve(definitionHash + ".json"));
	}

	@Nullable
	private static SpellCertificate readCertificate(Path file) {
		if (!Files.exists(file)) return null;
		try {
			JsonObject root = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
			if (root == null || !root.has("certificate")) return null;
			return GSON.fromJson(root.get("certificate"), SpellCertificate.class);
		} catch (Exception e) {
			YoukaisHomecoming.LOGGER.error("Failed to load certificate " + file, e);
			return null;
		}
	}
}
