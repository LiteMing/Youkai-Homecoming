package dev.xkmc.youkaishomecoming.content.spell.certification;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import dev.xkmc.fastprojectileapi.collision.HitTestType;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftBudget;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellHash;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellHealthPlan;
import dev.xkmc.youkaishomecoming.content.entity.youkai.SpellCertificationEntity;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import sun.misc.Unsafe;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Exercises the actual world files and item codec, without starting a game server. */
public final class CertificationStorageTest {
	private static final class Server extends DedicatedServer {
		Path root;
		private Server() { super(null, null, null, null, null, null, null, null); }
		@Override public Path getWorldPath(LevelResource key) { return root; }
	}

	private static final class Player extends ServerPlayer {
		Inventory inventory;
		private Player() { super(null, null, null); }
		@Override public Inventory getInventory() { return inventory; }
		@Override public boolean canBeHitByProjectile() { return true; }
		@Override public boolean isAlliedTo(net.minecraft.world.entity.Entity entity) { return false; }
	}

	public static void run(Unsafe unsafe, SpellHealthPlan plan) throws Exception {
		var server = (Server) unsafe.allocateInstance(Server.class);
		server.root = Files.createTempDirectory("cert-regression-");
		try {
			var player = (Player) unsafe.allocateInstance(Player.class);
			set(ServerPlayer.class, player, "server", server);
			player.setUUID(UUID.randomUUID());
			player.inventory = new Inventory(player);
			storage(server, player, plan);
			draftFallback(unsafe, server, player, plan);
			isolation(unsafe, player);
		} finally {
			try (var paths = Files.walk(server.root)) {
				for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
			}
		}
	}

	private static void storage(Server server, Player player, SpellHealthPlan plan) throws Exception {
		String hash = SpellHash.canonicalBundleHash(plan.definitions());
		UUID owner = player.getUUID();
		var first = certificate(hash, owner, 1);
		var second = certificate(hash, owner, 2);
		CertifiedSpellStorage.saveBundle(server, first, plan);
		Path file = CertifiedSpellStorage.getDir(server).resolve(hash + ".json");
		var embedded = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		embedded.add("certificate", new Gson().toJsonTree(first));
		Files.writeString(file, embedded.toString());
		CertifiedSpellStorage.saveBundle(server, second, plan);
		check(first.equals(CertifiedSpellStorage.loadCertificate(server, hash, first.certificateId().toString())), "legacy issue preserved");
		check(CertifiedSpellStorage.loadHealthPlan(server, first).totalDurationTicks() == 200, "v1 break quote");
		check(CertifiedSpellStorage.loadHealthPlan(server, second).totalDurationTicks() == 20, "v2 survival quote");
		check(CertifiedSpellStorage.loadHealthPlan(server, certificate(hash, owner, 3)) == null, "unknown version");
		var legacy = DynamicSpellItem.createStack(Items.PAPER, plan.rootDefinition().id, true);
		check(DynamicSpellItem.isSingleUse(legacy), "single-use unissued item");
		CertifiedSpellValidator.tagCertified(legacy, first);
		check(hash.equals(DynamicSpellItem.getCardFaceHash(legacy)), "old face fallback");
		check(!DynamicSpellItem.isSingleUse(legacy), "repaired old login reward");
		checkResolved(player, legacy, 200);
		var invalid = legacy.copy();
		CertifiedSpellValidator.tagCertified(invalid, certificate(hash, owner, 3));
		check(CertifiedSpellValidator.resolveCertifiedDefinition(player, invalid) == null, "unknown UUID");
		var oldFile = embedded.deepCopy();
		oldFile.remove("definitions");
		String single = SpellHash.canonicalHash(plan.rootDefinition());
		var v0 = certificate(single, owner, 0);
		var oldCertificate = new Gson().toJsonTree(v0).getAsJsonObject();
		oldCertificate.remove("healthPlanVersion");
		oldFile.add("certificate", oldCertificate);
		Files.writeString(file.resolveSibling(single + ".json"), oldFile.toString());
		var singleCard = legacy.copy();
		CertifiedSpellValidator.tagCertified(singleCard, v0);
		check(CertifiedSpellValidator.resolveCertifiedPlan(player, singleCard) == null, "v0 is not a bundle");
		var resolved = CertifiedSpellValidator.resolveCertifiedDefinition(player, singleCard);
		check(resolved != null && single.equals(SpellHash.canonicalHash(resolved)), "v0 accepts missing version field");
		var photos = new HashSet<String>();
		for (var cert : List.of(second, certificate(hash, owner, 2), certificate(hash, UUID.randomUUID(), 2))) {
			var png = new java.io.ByteArrayOutputStream();
			var image = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB);
			image.setRGB(0, 0, photos.size());
			javax.imageio.ImageIO.write(image, "PNG", png);
			String face = CertifiedSpellStorage.saveSnapshotBytes(server, png.toByteArray());
			check(face != null && photos.add(face), "distinct PNG");
			check(Arrays.equals(png.toByteArray(), CertifiedSpellStorage.loadSnapshot(server, face)), "PNG round trip");
			var card = CertifiedSpellRewardService.buildCertifiedStack(Items.PAPER, cert, plan.rootDefinition());
			DynamicSpellItem.setCardFaceHash(card, face);
			PendingRewardStorage.save(server, cert.authorId(), cert.certificateId(), card, cert);
			check(cert.equals(CertifiedSpellStorage.loadCertificate(server, hash, cert.certificateId().toString())), "issue lookup");
		}
		var inventory = player.getInventory();
		for (int n = 0; n < inventory.items.size(); n++) inventory.items.set(n, new ItemStack(Items.STONE));
		check(PendingRewardStorage.claimNext(player, false) == PendingRewardStorage.Result.FULL, "full inventory");
		for (int n = 0; n < 2; n++) {
			inventory.items.set(n, ItemStack.EMPTY);
			check(PendingRewardStorage.claimNext(player, false) == PendingRewardStorage.Result.DELIVERED, "claim");
			var delivered = inventory.items.get(n);
			checkResolved(player, delivered, 20);
			check(DynamicSpellItem.getCardType(delivered) == plan.rootDefinition().itemForm.cardType()
					&& DynamicSpellItem.getRank(delivered) != null && second.draftBudget().equals(DynamicSpellItem.getDraftBudget(delivered)),
					"preserve type, rank and budget");
			check(photos.remove(DynamicSpellItem.getCardFaceHash(delivered)) && !DynamicSpellItem.isSingleUse(delivered), "unique reusable face");
		}
		check(PendingRewardStorage.claimNext(player, false) == PendingRewardStorage.Result.MISSING, "no other author's items");
		check(PendingRewardStorage.claim(player, owner, second.certificateId()) == PendingRewardStorage.Result.MISSING, "no double claim");
		check(second.equals(CertifiedSpellStorage.loadCertificate(server, hash, second.certificateId().toString())), "spent certificate remains valid");
		check(first.equals(CertifiedSpellStorage.loadCertificate(server, hash, first.certificateId().toString())), "embedded still valid");
		checkResolved(player, legacy, 200);
		Path pending = PendingRewardStorage.getDir(server).resolve(owner + ".json");
		String missing = "f".repeat(64);
		Files.writeString(pending, new Gson().toJson(List.of(hash, hash, missing)));
		PendingRewardStorage.importLegacy(player, Items.PAPER);
		check(JsonParser.parseString(Files.readString(pending)).equals(new Gson().toJsonTree(List.of(missing))),
				"unresolved hashes retained");
		inventory.items.set(2, ItemStack.EMPTY);
		check(PendingRewardStorage.claimNext(player, false) == PendingRewardStorage.Result.DELIVERED, "old array imported");
		var imported = inventory.items.get(2);
		checkResolved(player, imported, 200);
		check(!DynamicSpellItem.isSingleUse(imported) && hash.equals(DynamicSpellItem.getCardFaceHash(imported)), "legacy reusable face");
		Files.writeString(pending, new Gson().toJson(List.of(hash)));
		PendingRewardStorage.importLegacy(player, Items.PAPER);
		check(!Files.exists(pending) && PendingRewardStorage.claimNext(player, false) == PendingRewardStorage.Result.MISSING,
				"replayed legacy file cannot reissue");
		UUID draftId = UUID.randomUUID();
		var draft = DynamicSpellItem.createStack(Items.PAPER, plan.rootDefinition().id, false);
		DynamicSpellItem.setCardFaceHash(draft, single);
		PendingRewardStorage.save(server, owner, draftId, draft, null);
		try {
			PendingRewardStorage.save(server, owner, draftId, draft, null);
			throw new AssertionError("duplicate draft record");
		} catch (java.io.IOException expected) {
			check(PendingRewardStorage.isPending(server, owner, draftId), "duplicate preserves pending record");
		}
		check(PendingRewardStorage.claimNext(player, false) == PendingRewardStorage.Result.FULL, "draft retained when full");
		inventory.items.set(3, ItemStack.EMPTY);
		check(PendingRewardStorage.claimNext(player, false) == PendingRewardStorage.Result.DELIVERED, "draft returned");
		check(single.equals(DynamicSpellItem.getCardFaceHash(inventory.items.get(3)))
				&& !CertifiedSpellValidator.isCertified(inventory.items.get(3))
				&& !Files.exists(CertifiedSpellStorage.issueFile(server, draftId)), "draft stays editable and unissued");
	}

	private static void draftFallback(Unsafe unsafe, Server server, Player player, SpellHealthPlan plan) throws Exception {
		// The headless bootstrap skips mod registration, including its static logger.
		var logger = dev.xkmc.youkaishomecoming.init.YoukaisHomecoming.class.getDeclaredField("LOGGER");
		unsafe.putObject(unsafe.staticFieldBase(logger), unsafe.staticFieldOffset(logger),
				org.slf4j.LoggerFactory.getLogger(CertificationStorageTest.class));
		var trial = (SpellCertificationEntity) unsafe.allocateInstance(SpellCertificationEntity.class);
		var root = server.root;
		var draft = DynamicSpellItem.createStack(Items.PAPER, plan.rootDefinition().id, false);
		String face = SpellHash.canonicalBundleHash(plan.definitions());
		DynamicSpellItem.setCardFaceHash(draft, face);
		String persisted = ServerPlayer.PERSISTED_NBT_TAG;
		var unrelated = new net.minecraft.nbt.CompoundTag();
		unrelated.putString("other_mod", "unchanged");
		player.getPersistentData().put(persisted, unrelated);
		try {
			server.root = Files.createFile(root.resolve("blocked-world"));
			player.inventory.items.set(4, ItemStack.EMPTY);
			check(CertifiedSpellRewardService.returnDraft(trial, player, UUID.randomUUID(), draft)
					&& face.equals(DynamicSpellItem.getCardFaceHash(player.inventory.items.get(4))), "direct refund on disk failure");
			check(CertifiedSpellRewardService.returnDraft(trial, player, UUID.randomUUID(), draft), "full inventory fallback");
			check(PendingRewardStorage.claimNext(player, false) == PendingRewardStorage.Result.FULL, "fallback waits for space");
		} finally {
			server.root = root;
		}
		var reconnected = (Player) unsafe.allocateInstance(Player.class);
		set(ServerPlayer.class, reconnected, "server", server);
		reconnected.setUUID(player.getUUID());
		reconnected.inventory = new Inventory(reconnected);
		reconnected.getPersistentData().put(persisted, player.getPersistentData().getCompound(persisted).copy());
		check(PendingRewardStorage.claimNext(reconnected, false) == PendingRewardStorage.Result.DELIVERED,
				"player save can restore the emergency draft");
		check(face.equals(DynamicSpellItem.getCardFaceHash(reconnected.inventory.items.get(0)))
				&& !CertifiedSpellValidator.isCertified(reconnected.inventory.items.get(0)), "emergency draft preserves artwork");
		check(PendingRewardStorage.claimNext(reconnected, false) == PendingRewardStorage.Result.MISSING,
				"emergency draft delivered once");
		check("unchanged".equals(reconnected.getPersistentData().getCompound(persisted).getString("other_mod")),
				"other persisted player data remains intact");
	}

	private static void checkResolved(Player player, ItemStack card, int ticks) {
		var plan = CertifiedSpellValidator.resolveCertifiedPlan(player, card);
		check(plan != null && plan.totalDurationTicks() == ticks, "cast validates frozen route " + ticks);
	}

	private static SpellCertificate certificate(String hash, UUID owner, int version) {
		return new SpellCertificate(UUID.randomUUID(), hash, owner, "author", version < 2 ? 200 : 20,
				16, "square", 100, Set.of(), 0, version == 0 ? null : SpellDraftBudget.defaultFallback(),
				false, version, 1, version == 0 ? 1 : SpellCertificate.CURRENT_RULES_VERSION, 0);
	}

	private static void isolation(Unsafe unsafe, Player author) throws Exception {
		var outsider = (Player) unsafe.allocateInstance(Player.class);
		outsider.setUUID(UUID.randomUUID());
		var oldPlayer = (Player) unsafe.allocateInstance(Player.class);
		oldPlayer.setUUID(author.getUUID());
		var trial = (SpellCertificationEntity) unsafe.allocateInstance(SpellCertificationEntity.class);
		var controller = (CertificationController) unsafe.allocateInstance(CertificationController.class);
		set(SpellCertificationEntity.class, trial, "controller", controller);
		set(CertificationController.class, controller, "author", author);
		var manager = CertificationManager.INSTANCE;
		var field = CertificationManager.class.getDeclaredField("activeTrials");
		field.setAccessible(true);
		@SuppressWarnings("unchecked") var trials = (Map<UUID, CertificationController>) field.get(manager);
		trials.put(author.getUUID(), controller);
		try {
			for (var state : List.of(CertificationState.PREPARE, CertificationState.ACTIVE)) {
				set(CertificationController.class, controller, "state", state);
				check(manager.getActiveTrial(oldPlayer) == null && manager.getActiveTrial(author) == controller,
						"stale player cannot remove a new trial");
				check(CertificationContactGateway.blocksCapture(trial), "trial bullets protected from cameras");
				check(CertificationContactGateway.blocksCapture(author), "trial author cannot erase bullets");
				check(!CertificationContactGateway.blocksCapture(outsider), "outside cameras remain enabled");
				check(CertificationContactGateway.blocksContact(outsider, author), "outside HIT/BOMB");
				check(CertificationContactGateway.blocksContact(author, outsider), "outgoing PvP");
				check(!HitTestType.ENEMY.canHitEntity(outsider, author), "outsider cannot graze or intercept at trial");
				check(!HitTestType.ENEMY.canHitEntity(author, outsider), "bystander cannot block author fire");
				check(CertificationContactGateway.blocksContact(outsider, trial), "outside assistance");
				check(CertificationContactGateway.blocksContact(trial, outsider), "trial splash");
				check(CertificationContactGateway.blocksContact(author, trial) == !controller.isActive(), "author fire");
				check(CertificationContactGateway.blocksContact(trial, author) == !controller.isActive(), "trial fire");
			}
		} finally {
			manager.remove(author.getUUID(), controller);
		}
		check(!CertificationContactGateway.blocksContact(outsider, author), "released combat");
		check(HitTestType.ENEMY.canHitEntity(outsider, author), "released collision filter");
	}

	private static void set(Class<?> type, Object target, String name, Object value) throws Exception {
		var field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static void check(boolean value, String label) {
		if (!value) throw new AssertionError(label);
	}
}
