package dev.xkmc.youkaishomecoming.content.spell.certification;

import dev.xkmc.youkaishomecoming.content.entity.youkai.SpellCertificationEntity;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.payment.PaymentResult;
import dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext;
import dev.xkmc.youkaishomecoming.content.spell.payment.SpellPaymentRouter;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import java.io.IOException;
import dev.xkmc.youkaishomecoming.content.spell.payment.PaymentReceipt;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Set;
import java.util.UUID;

/** Commits the reward before projecting a temporary pickup at the trial location. */
public final class CertifiedSpellRewardService {

	private CertifiedSpellRewardService() {
	}

	/**
	 * Builds the reusable certified spell item: not single-use, with a cast
	 * duration from the certified-duration curve (design §16; Phase 7 balance).
	 */
	public static ItemStack buildCertifiedStack(net.minecraft.server.MinecraftServer server,
												SpellCertificate certificate, SpellDefinition definition) {
		return buildCertifiedStack(YHDanmaku.DYNAMIC_SPELL.get(), certificate, definition);
	}

	static ItemStack buildCertifiedStack(Item item, SpellCertificate certificate, SpellDefinition definition) {
		// The quote owns the final cast duration; do not trust the mutable source
		// definition or an item-stack duration tag here.
		int castDuration = CertificationService.rewardDurationTicks(certificate.certifiedDuration());
		ItemStack stack = DynamicSpellItem.createStackWithDuration(
				item, definition.id, castDuration, false);
		CertifiedSpellValidator.tagCertified(stack, certificate);
		// The immutable definition remains authoritative at cast time, while explicit
		// frozen projection tags keep inventory selection, borders and tooltips
		// immune to later edits of the live draft definition.
		DynamicSpellItem.freezeCertifiedTraits(stack, definition.itemForm.cardType(), definition.itemForm.exSpell());
		if (certificate.draftBudget() != null) {
			DynamicSpellItem.setDraftBudget(stack, certificate.draftBudget());
			dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCardRank rank =
					dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCardRank.fromBudget(certificate.draftBudget());
			DynamicSpellItem.setRank(stack, rank);
		} else {
			DynamicSpellItem.setOpQuota(stack, certificate.specialNodeQuota());
			DynamicSpellItem.setRank(stack, dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCardRank.GREATER_VIRTUE);
		}
		// spell color = blended average of the danmaku colors inside the definition,
		// with a small jitter; falls back to fully random when nothing is readable
		RandomSource random = RandomSource.create();
		return SpellColorExtractor.applyToStack(stack, definition, random);
	}

	/** Success means the issue and its retrievable reward have committed to disk. */
	record Issue(UUID id, ItemStack stack) {}

	@org.jetbrains.annotations.Nullable
	static Issue issue(SpellCertificationEntity entity) {
		ServerLevel level = (ServerLevel) entity.level();
		var controller = entity.controller();
		ServerPlayer author = controller.author();
		if (author == null || !author.isAlive() || author.level() != level || !level.players().contains(author)) return null;
		SpellCertificate certificate = buildCertificate(entity);
		ItemStack stack = buildCertifiedStack(author.server, certificate, controller.definition());
		controller.copyDraftArtworkTo(stack);
		PaymentReceipt receipt = null;
		try {
			CertifiedSpellStorage.saveBundle(author.server, certificate, controller.healthPlan());
			long issueCost = controller.quote().issueCostUnits();
			if (issueCost > 0) {
				PaymentResult payment = SpellPaymentRouter.pay(author, issueCost, SpellCostContext.CERTIFICATION_ISSUE);
				if (!payment.success()) {
					author.displayClientMessage(YHLangData.CERT_ISSUE_PAYMENT_FAIL.get(), false);
					return null;
				}
				receipt = payment.receipt();
			}
			if (entity.isRemoved() || !controller.isActive() || !level.players().contains(author)) {
				throw new IOException("Trial ended during payment");
			}
			PendingRewardStorage.save(author.server, author.getUUID(), certificate.certificateId(), stack, certificate);
		} catch (IOException | RuntimeException e) {
			YoukaisHomecoming.LOGGER.error("Failed to commit certified reward {}", certificate.certificateId(), e);
			// Fix the failure reason before a payment listener can re-enter abort().
			try {
				controller.onIssueFailed();
			} finally {
				if (receipt != null) SpellPaymentRouter.refund(author, receipt);
			}
			return null;
		}
		return new Issue(certificate.certificateId(), stack);
	}

	static boolean returnDraft(SpellCertificationEntity entity, ServerPlayer author, UUID id, ItemStack draft) {
		try {
			PendingRewardStorage.save(author.server, author.getUUID(), id, draft, null);
		} catch (IOException | RuntimeException e) {
			YoukaisHomecoming.LOGGER.error("Cannot persist returned draft {}, returning via player data for {}", id, author.getUUID(), e);
			try {
				PendingRewardStorage.returnToPlayer(author, id, draft);
				return true;
			} catch (RuntimeException failure) {
				YoukaisHomecoming.LOGGER.error("Cannot return draft {} to player {}", id, author.getUUID(), failure);
				return false;
			}
		}
		showReward(entity, author, id, draft);
		return true;
	}

	static void showReward(SpellCertificationEntity entity, ServerPlayer author, UUID id, ItemStack stack) {
		// Presentation is optional. A canceled spawn cannot undo a durable issue.
		try {
			if (entity.isRemoved() || !entity.level().players().contains(author)) return;
			var projection = new RewardDisplay(entity, stack, author.getUUID(), id);
			if (entity.level().addFreshEntity(projection) && !projection.isRemoved()) return;
		} catch (RuntimeException e) {
			YoukaisHomecoming.LOGGER.warn("Could not display pending reward {}", id, e);
		}
		PendingRewardStorage.claim(author, author.getUUID(), id);
	}

	/** No item entity is saved, merged with other rewards or collected by a hopper. */
	static class SpellDisplayItem extends Display.ItemDisplay {
		SpellDisplayItem(Level level, double x, double y, double z, ItemStack stack) {
			super(EntityType.ITEM_DISPLAY, level);
			setPos(x, y, z);
			setNoGravity(true);
			setInvulnerable(true);
			getSlot(0).set(stack.copy());
		}

		@Override
		public boolean shouldBeSaved() {
			return false;
		}
	}

	private static final class RewardDisplay extends SpellDisplayItem {
		private final UUID owner;
		private final UUID id;
		private final int lockTicks;
		private final int lifetime;

		RewardDisplay(SpellCertificationEntity entity, ItemStack stack, UUID owner, UUID id) {
			super(entity.level(), entity.getX(), entity.getY() + 0.5, entity.getZ(), stack);
			this.owner = owner;
			this.id = id;
			lockTicks = YHModConfig.COMMON.certificationRewardOwnerLockTicks.get();
			lifetime = YHModConfig.COMMON.certificationRewardNeverDespawn.get() ? -1 : stack.getEntityLifespan(level());
			setGlowingTag(true);
		}

		@Override
		public void tick() {
			super.tick();
			if (!(level() instanceof ServerLevel level)) return;
			if (lifetime >= 0 && tickCount >= lifetime) {
				discard();
				return;
			}
			setYRot(tickCount * 3.0F);
			if (tickCount % 5 != 0) return;
			if (tickCount % 20 == 0 && !PendingRewardStorage.isPending(level.getServer(), owner, id)) {
				discard();
				return;
			}
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator() || !player.isAlive() || tickCount < lockTicks && !owner.equals(player.getUUID())
						|| !player.getBoundingBox().inflate(1, 0.5, 1).contains(position())) continue;
				var result = PendingRewardStorage.claim(player, owner, id);
				if (result == PendingRewardStorage.Result.FULL) continue;
				discard();
				return;
			}
		}
	}

	private static SpellCertificate buildCertificate(SpellCertificationEntity entity) {
		var controller = entity.controller();
		String hash = controller.definitionHash();
		UUID authorId = controller.authorId();
		String authorName = controller.author().getGameProfile().getName();
		long cost = controller.quote().castCostUnits();
		Set<dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCapability> capabilities =
				controller.quote().analysis().requiredCapabilities();
		return new SpellCertificate(
				UUID.randomUUID(),
				hash,
				authorId,
				authorName,
				controller.targetTicks(),
				controller.quote().arenaHalfSize(),
				"AABB",
				cost,
				capabilities,
				controller.quote().specialNodeQuota(),
				controller.quote().draftBudget(),
				controller.quote().operatorTest(),
				SpellCertificate.CURRENT_HEALTH_PLAN_VERSION,
				SpellCertificate.CURRENT_ANALYSIS_VERSION,
				SpellCertificate.CURRENT_RULES_VERSION,
				entity.level().getGameTime()
		);
	}
}
