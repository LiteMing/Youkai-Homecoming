package dev.xkmc.youkaishomecoming.content.spell.certification;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/** One server-thread transaction per issue. The owner directory is only a lookup index.
 * A missing stack in the UUID file means it was claimed, even if an index entry survives. */
public final class PendingRewardStorage {
	public static final String DIR_NAME = "youkaishomecoming_pending_rewards";
	private static final String RETURNED_DRAFTS = "youkaishomecoming:returned_drafts";
	private static final Gson GSON = new Gson();

	private PendingRewardStorage() {}

	public static Path getDir(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(DIR_NAME);
	}

	static void save(MinecraftServer server, UUID owner, UUID id, ItemStack stack,
			@Nullable SpellCertificate certificate) throws IOException {
		if (stack.isEmpty() || stack.getCount() != 1 || certificate != null
				&& (!owner.equals(certificate.authorId()) || !id.equals(certificate.certificateId())
				|| !matches(stack, certificate))) throw new IOException("Invalid reward " + id);
		Path issue = CertifiedSpellStorage.issueFile(server, id);
		if (Files.exists(issue)) throw new IOException("Duplicate reward " + id);
		var bytes = new ByteArrayOutputStream();
		NbtIo.writeCompressed(stack.save(new CompoundTag()), bytes);
		JsonObject record = new JsonObject();
		record.addProperty("owner", owner.toString());
		if (certificate != null) record.add("certificate", GSON.toJsonTree(certificate));
		record.addProperty("stack", Base64.getEncoder().encodeToString(bytes.toByteArray()));
		Path marker = getDir(server).resolve(owner.toString()).resolve(id.toString());
		Files.createDirectories(marker.getParent());
		if (!Files.exists(marker)) Files.createFile(marker);
		try {
			// Commit the certificate and complete item together, after indexing it.
			CertifiedSpellStorage.writeAtomic(issue, GSON.toJson(record));
		} catch (IOException | RuntimeException e) {
			Files.deleteIfExists(marker);
			throw e;
		}
	}

	private static boolean matches(ItemStack stack, SpellCertificate certificate) {
		return certificate.certificateId().toString().equals(CertifiedSpellValidator.getCertificateId(stack))
				&& certificate.definitionHash().equals(CertifiedSpellValidator.getCertifiedHash(stack))
				&& certificate.costUnits() == CertifiedSpellValidator.getCertifiedCost(stack)
				&& certificate.certifiedDuration() == CertifiedSpellValidator.getCertifiedDuration(stack)
				&& !DynamicSpellItem.isSingleUse(stack);
	}

	/** Legacy arrays contain hashes, so only the original embedded certificate can identify an issue. */
	static void importLegacy(ServerPlayer player, Item cardItem) throws IOException {
		UUID owner = player.getUUID();
		MinecraftServer server = player.server;
		Path file = getDir(server).resolve(owner + ".json");
		if (!Files.isRegularFile(file)) return;
		String[] hashes = GSON.fromJson(Files.readString(file), String[].class);
		if (hashes == null) return;
		List<String> unresolved = new ArrayList<>();
		for (String hash : hashes) {
			SpellCertificate certificate = CertifiedSpellStorage.loadLegacyCertificate(server, hash);
			if (certificate == null || !owner.equals(certificate.authorId()) || certificate.certificateId() == null
					|| !hash.equals(certificate.definitionHash())) {
				unresolved.add(hash);
				continue;
			}
			UUID id = certificate.certificateId();
			if (Files.exists(CertifiedSpellStorage.issueFile(server, id))) {
				var existing = CertifiedSpellStorage.loadCertificate(server, hash, id.toString());
				if (!certificate.equals(existing)) unresolved.add(hash);
				continue;
			}
			var definition = CertifiedSpellStorage.loadDefinition(server, hash);
			if (definition == null) {
				unresolved.add(hash);
				continue;
			}
			ItemStack stack = CertifiedSpellRewardService.buildCertifiedStack(cardItem, certificate, definition);
			save(server, owner, id, stack, certificate);
		}
		if (unresolved.isEmpty()) Files.deleteIfExists(file);
		else if (unresolved.size() != hashes.length) CertifiedSpellStorage.writeAtomic(file, GSON.toJson(unresolved));
	}

	public enum Result { DELIVERED, FULL, MISSING, ERROR }

	/** A failed world write must not leave a terminal trial waiting for a physical drop. */
	static void returnToPlayer(ServerPlayer player, UUID id, ItemStack draft) {
		var data = player.getPersistentData();
		var persisted = data.getCompound(ServerPlayer.PERSISTED_NBT_TAG);
		var drafts = persisted.getCompound(RETURNED_DRAFTS);
		if (drafts.contains(id.toString())) return;
		int slot = player.getInventory().getFreeSlot();
		if (slot >= 0) {
			player.getInventory().setItem(slot, draft.copy());
			player.getInventory().setChanged();
			return;
		}
		drafts.put(id.toString(), draft.save(new CompoundTag()));
		persisted.put(RETURNED_DRAFTS, drafts);
		data.put(ServerPlayer.PERSISTED_NBT_TAG, persisted);
	}

	private static Result claimReturnedDraft(ServerPlayer player) {
		var persisted = player.getPersistentData().getCompound(ServerPlayer.PERSISTED_NBT_TAG);
		var drafts = persisted.getCompound(RETURNED_DRAFTS);
		if (drafts.isEmpty()) return Result.MISSING;
		var inventory = player.getInventory();
		int slot = inventory.getFreeSlot();
		if (slot < 0) return Result.FULL;
		for (String id : drafts.getAllKeys()) {
			try {
				var stack = ItemStack.of(drafts.getCompound(id));
				if (stack.isEmpty() || stack.getCount() != 1 || CertifiedSpellValidator.isCertified(stack)) continue;
				inventory.setItem(slot, stack);
				drafts.remove(id);
				if (drafts.isEmpty()) persisted.remove(RETURNED_DRAFTS);
				inventory.setChanged();
				return Result.DELIVERED;
			} catch (RuntimeException e) {
				YoukaisHomecoming.LOGGER.error("Cannot restore draft {} for {}", id, player.getUUID(), e);
			}
		}
		return Result.ERROR;
	}

	/** Login and commands use the same claim as the floating projection. */
	public static Result claimNext(ServerPlayer player, boolean includeLegacy) {
		if (includeLegacy) {
			try {
				importLegacy(player, YHDanmaku.DYNAMIC_SPELL.get());
			} catch (IOException | RuntimeException e) {
				YoukaisHomecoming.LOGGER.error("Cannot import pending rewards for {}", player.getUUID(), e);
			}
		}
		Result result = claimReturnedDraft(player);
		if (result == Result.DELIVERED || result == Result.FULL) return result;
		UUID owner = player.getUUID();
		Path dir = getDir(player.server).resolve(owner.toString());
		if (!Files.isDirectory(dir)) return result;
		try (var entries = Files.newDirectoryStream(dir)) {
			for (Path marker : entries) {
				UUID id;
				try {
					id = UUID.fromString(marker.getFileName().toString());
				} catch (IllegalArgumentException ignored) {
					continue;
				}
				Result next = claim(player, owner, id);
				if (next == Result.DELIVERED || next == Result.FULL) return next;
				if (next == Result.ERROR) result = next;
			}
		} catch (IOException e) {
			YoukaisHomecoming.LOGGER.error("Cannot list pending rewards for {}", owner, e);
			return Result.ERROR;
		}
		return result;
	}

	static boolean isPending(MinecraftServer server, UUID owner, UUID id) {
		return Files.isRegularFile(getDir(server).resolve(owner.toString()).resolve(id.toString()));
	}

	static Result claim(ServerPlayer player, UUID owner, UUID id) {
		MinecraftServer server = player.server;
		Path marker = getDir(server).resolve(owner.toString()).resolve(id.toString());
		Path issue = CertifiedSpellStorage.issueFile(server, id);
		if (!Files.isRegularFile(marker) || !Files.isRegularFile(issue)) return Result.MISSING;
		try {
			JsonObject record = GSON.fromJson(Files.readString(issue), JsonObject.class);
			if (!owner.toString().equals(record.get("owner").getAsString())) return Result.ERROR;
			if (!record.has("stack")) {
				Files.deleteIfExists(marker);
				return Result.MISSING;
			}
			var inventory = player.getInventory();
			int slot = inventory.getFreeSlot();
			if (slot < 0) return Result.FULL;
			var bytes = new ByteArrayInputStream(Base64.getDecoder().decode(record.remove("stack").getAsString()));
			CompoundTag tag = NbtIo.readCompressed(bytes);
			ItemStack stack = ItemStack.of(tag);
			if (stack.isEmpty() || stack.getCount() != 1) return Result.ERROR;
			if (record.has("certificate")) {
				SpellCertificate cert = GSON.fromJson(record.get("certificate"), SpellCertificate.class);
				if (!id.equals(cert.certificateId()) || !owner.equals(cert.authorId()) || !matches(stack, cert)
						|| CertifiedSpellStorage.loadDefinition(server, cert.definitionHash()) == null) return Result.ERROR;
			}
			// A single empty main-inventory slot avoids partial insertions and creative-mode voiding.
			inventory.setItem(slot, stack);
			try {
				if (record.has("certificate")) CertifiedSpellStorage.writeAtomic(issue, GSON.toJson(record));
				else Files.delete(issue);
			} catch (IOException | RuntimeException e) {
				inventory.setItem(slot, ItemStack.EMPTY);
				throw e;
			}
			inventory.setChanged();
			if (player.containerMenu != null) player.containerMenu.broadcastChanges();
		} catch (IOException | RuntimeException e) {
			YoukaisHomecoming.LOGGER.error("Cannot deliver reward {}", id, e);
			return Result.ERROR;
		}
		try {
			Files.deleteIfExists(marker);
		} catch (IOException e) {
			YoukaisHomecoming.LOGGER.warn("Cannot remove spent reward index {}", id, e);
		}
		return Result.DELIVERED;
	}
}
