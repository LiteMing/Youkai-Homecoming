package dev.xkmc.youkaishomecoming.content.item.danmaku;

import dev.xkmc.youkaishomecoming.compat.kubejs.spell.DynamicSpellCastEventJS;
import dev.xkmc.youkaishomecoming.compat.kubejs.spell.DynamicSpellSingleUseEventJS;
import dev.xkmc.youkaishomecoming.compat.kubejs.spell.YHSpellKubeJSEvents;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlService;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuProxyEntity;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationManager;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellValidator;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellCardType;
import dev.xkmc.youkaishomecoming.content.spell.analysis.NonSpellValidator;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellAnalysisException;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellHealthPlan;
import dev.xkmc.youkaishomecoming.content.spell.payment.PaymentReceipt;
import dev.xkmc.youkaishomecoming.content.spell.payment.PaymentResult;
import dev.xkmc.youkaishomecoming.content.spell.payment.SpellPaymentRouter;

import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftBudget;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellPermissionService;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import dev.xkmc.youkaishomecoming.content.spell.preview.OpenSpellPreviewToClient;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * A generic spell item that reads its SpellDefinition from NBT.
 * Used for datapack/KJS-defined spells that don't have dedicated Java item classes.
 */
public class DynamicSpellItem extends Item implements ISpellItem {

	private static final String TAG_SPELL_ID = "spell_id";
	private static final String TAG_DURATION = "duration";
	private static final String TAG_SINGLE_USE = "single_use";
	private static final String TAG_COLOR = "SpellColor";
	private static final String TAG_RANK = "yh_spell_rank";
	private static final String TAG_CARD_TYPE = "yh_spell_card_type";
	private static final String TAG_EX_SPELL = "yh_ex_spell";
	private static final String TAG_CARD_FACE_REFRESH_REQUIRED = "yh_card_face_refresh_required";
	private static final String TAG_CARD_FACE_HASH = "yh_card_face_hash";
	/** Mark on OP-given cards: a complete spell card that casts directly (no editor). */
	private static final String TAG_COMPLETE = "complete";
	/**
	 * Special-node quota: how many EXPERIMENTAL nodes (teleport, confine, erase,
	 * clear, flags, force/fire spell, on_damage / fire / laser hooks) the final
	 * certified card may carry. Derives from the boss's original definition;
	 * run_command stays operator-only and is never part of a quota.
	 */
	private static final String TAG_OP_QUOTA = "yh_op_quota";
	/** Sentinel: run until the spell naturally finishes (no fixed duration). */
	public static final int DURATION_NATURAL = -1;

	@Override
	public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer) {
		consumer.accept(new net.minecraftforge.client.extensions.common.IClientItemExtensions() {
			@Override
			public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
				return dev.xkmc.youkaishomecoming.client.render.SpellCardItemRenderer.INSTANCE;
			}
		});
	}

	public DynamicSpellItem(Properties properties) {
		super(properties);
	}

	@Override
	@net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
	public boolean isFoil(ItemStack stack) {
		return super.isFoil(stack)
				|| dev.xkmc.youkaishomecoming.content.client.DanmakuClientState.isActiveCard(stack);
	}

	/** Spell color stored like dynamic-color danmaku (DanmakuColor.argb in NBT). */
	public static ItemStack withColor(ItemStack stack, dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor color) {
		stack.getOrCreateTag().putInt(TAG_COLOR, color.argb());
		return stack;
	}

	/** Random #RRGGBB spell color (used by certified rewards). */
	public static ItemStack withRandomColor(ItemStack stack, net.minecraft.util.RandomSource random) {
		int rgb = 0xFF000000 | (random.nextInt(256) << 16) | (random.nextInt(256) << 8) | random.nextInt(256);
		stack.getOrCreateTag().putInt(TAG_COLOR, rgb);
		return stack;
	}

	public static dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor getColor(ItemStack stack) {
		if (stack.hasTag() && stack.getTag().contains(TAG_COLOR)) {
			return new dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor(stack.getTag().getInt(TAG_COLOR));
		}
		return dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor.WHITE;
	}

	@Nullable
	public static SpellDefinition getSpellDefinition(ItemStack stack) {
		ResourceLocation id = getSpellId(stack);
		return id == null ? null : SpellRegistry.get(id);
	}

	@Nullable
	public static ResourceLocation getSpellId(ItemStack stack) {
		if (!stack.hasTag()) return null;
		String id = stack.getTag().getString(TAG_SPELL_ID);
		if (id.isEmpty()) return null;
		return ResourceLocation.tryParse(id);
	}

	public static String playerSpellNamespace(Player player) {
		String name = player.getGameProfile().getName().toLowerCase(Locale.ROOT)
				.replaceAll("[^a-z0-9_.-]", "_");
		return name.isBlank() ? player.getStringUUID().toLowerCase(Locale.ROOT) : name;
	}

	public static dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCardRank getRank(ItemStack stack) {
		if (stack.hasTag() && stack.getTag().contains(TAG_RANK)) {
			return dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCardRank.byName(stack.getTag().getString(TAG_RANK));
		}
		return dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCardRank.LESSER_WISDOM;
	}

	public static void setRank(ItemStack stack, dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCardRank rank) {
		if (rank != null) {
			stack.getOrCreateTag().putString(TAG_RANK, rank.getSerializedName());
		} else if (stack.hasTag()) {
			stack.getTag().remove(TAG_RANK);
		}
	}

	public static boolean isSingleUse(ItemStack stack) {
		// Historical login rewards accidentally carried single_use. Casting still validates the certificate.
		if (CertifiedSpellValidator.isCertified(stack)) return false;
		return stack.hasTag() && stack.getTag().getBoolean(TAG_SINGLE_USE);
	}

	/** Complete (OP-given) cards cast directly; only unfinished self-made cards open the editor. */
	public static boolean isComplete(ItemStack stack) {
		return stack.hasTag() && stack.getTag().getBoolean(TAG_COMPLETE);
	}

	@Override
	public boolean isCastReady(ItemStack stack) {
		SpellDefinition definition = getSpellDefinition(stack);
		return definition != null && isNonSpell(stack)
				|| CertifiedSpellValidator.isCertified(stack) || isComplete(stack);
	}

	public static SpellCardType getCardType(ItemStack stack) {
		if (stack.hasTag() && stack.getTag().contains(TAG_CARD_TYPE)) {
			return SpellCardType.byName(stack.getTag().getString(TAG_CARD_TYPE));
		}
		SpellDefinition definition = getSpellDefinition(stack);
		return definition == null || definition.itemForm.cardType() == null
				? SpellCardType.NORMAL : definition.itemForm.cardType();
	}

	public static boolean isNonSpell(ItemStack stack) {
		return getCardType(stack).isNonSpell();
	}

	public static boolean isExSpell(ItemStack stack) {
		if (stack.hasTag() && stack.getTag().contains(TAG_EX_SPELL)) return stack.getTag().getBoolean(TAG_EX_SPELL);
		SpellDefinition definition = getSpellDefinition(stack);
		return definition != null && definition.itemForm.exSpell();
	}

	public static void setExSpell(ItemStack stack, boolean enabled) {
		if (enabled) stack.getOrCreateTag().putBoolean(TAG_EX_SPELL, true);
		else if (stack.hasTag()) stack.getTag().remove(TAG_EX_SPELL);
	}

	/** Sets a pre-certification type projection supplied by an aura conversion. */
	public static void setCardType(ItemStack stack, SpellCardType type) {
		if (type == null || type == SpellCardType.NORMAL) {
			if (stack.hasTag()) stack.getTag().remove(TAG_CARD_TYPE);
		} else {
			stack.getOrCreateTag().putString(TAG_CARD_TYPE, type.getSerializedName());
		}
	}

	/** Explicitly records card type and EX flag on certified outputs so live draft edits cannot drift them. */
	public static void freezeCertifiedTraits(ItemStack stack, @Nullable SpellCardType type, boolean ex) {
		var tag = stack.getOrCreateTag();
		tag.putString(TAG_CARD_TYPE, (type == null ? SpellCardType.NORMAL : type).getSerializedName());
		tag.putBoolean(TAG_EX_SPELL, ex);
	}

	/** Applies one-use aura traits from an unfinished card to its authoritative definition. */
	public static SpellDefinition applyDraftTraits(ItemStack stack, SpellDefinition definition) {
		if (stack == null || definition == null || CertifiedSpellValidator.isCertified(stack)) return definition;
		SpellCardType type = getCardType(stack);
		boolean ex = isExSpell(stack);
		if (type == SpellCardType.NON_SPELL && ex) {
			throw new IllegalArgumentException("Non-spells cannot carry the EX spell-health trait");
		}
		return new SpellDefinition(definition.id, definition.display,
				definition.itemForm.withCardType(type).withExSpell(ex), definition.entryPhase,
				definition.phases, definition.difficulty, definition.customNames);
	}

	public static void setComplete(ItemStack stack, boolean complete) {
		if (complete) {
			stack.getOrCreateTag().putBoolean(TAG_COMPLETE, true);
		} else if (stack.hasTag()) {
			stack.getTag().remove(TAG_COMPLETE);
		}
	}

	public static boolean requiresCardFaceRefresh(ItemStack stack) {
		return stack.hasTag() && stack.getTag().getBoolean(TAG_CARD_FACE_REFRESH_REQUIRED);
	}

	/** Presentation identity only: never grants certification or casting rights. */
	public static void setCardFaceHash(ItemStack stack, String hash) {
		stack.getOrCreateTag().putString(TAG_CARD_FACE_HASH, hash);
	}

	public static String getCardFaceHash(ItemStack stack) {
		String explicit = stack.hasTag() ? stack.getTag().getString(TAG_CARD_FACE_HASH) : "";
		if (!explicit.isBlank()) return explicit;
		String certified = CertifiedSpellValidator.getCertifiedHash(stack);
		return certified != null ? certified : "";
	}

	public static void setCardFaceRefreshRequired(ItemStack stack, boolean required) {
		if (required) {
			stack.getOrCreateTag().putBoolean(TAG_CARD_FACE_REFRESH_REQUIRED, true);
		} else if (stack.hasTag()) {
			stack.getTag().remove(TAG_CARD_FACE_REFRESH_REQUIRED);
		}
	}

	/**
	 * Special-node quota of a (blank) spell card: how many policy-classified
	 * EXPERIMENTAL nodes the card may carry. Written onto the blank card by the
	 * boss-base crafting recipes; survives naming/saving. run_command is never
	 * part of a quota.
	 */
	public static int getOpQuota(ItemStack stack) {
		if (stack.hasTag() && stack.getTag().contains(TAG_OP_QUOTA)) {
			return Math.max(0, stack.getTag().getInt(TAG_OP_QUOTA));
		}
		return 0;
	}

	public static void setOpQuota(ItemStack stack, int quota) {
		if (quota > 0) {
			stack.getOrCreateTag().putInt(TAG_OP_QUOTA, quota);
		} else if (stack.hasTag()) {
			stack.getTag().remove(TAG_OP_QUOTA);
		}
	}

	public static void setSingleUse(ItemStack stack, boolean singleUse) {
		if (singleUse) {
			stack.getOrCreateTag().putBoolean(TAG_SINGLE_USE, true);
		} else if (stack.hasTag()) {
			stack.getTag().remove(TAG_SINGLE_USE);
		}
	}

	public static ItemStack createStack(Item item, ResourceLocation spellId) {
		return createStack(item, spellId, false);
	}

	/**
	 * Bind a spell id onto a BLANK card in place (the card the player was holding
	 * when they opened the editor). Idempotent: cards already bound to an id are
	 * never rebound — one spell card binds exactly one spell id.
	 */
	public static void bindSpellId(ItemStack stack, ResourceLocation spellId) {
		if (getSpellId(stack) == null) setSpellId(stack, spellId);
	}

	/** Recover an orphaned draft without changing its base, traits or certificate-backed cards. */
	public static boolean clearMissingDraftBinding(ItemStack stack) {
		if (!(stack.getItem() instanceof DynamicSpellItem) || !stack.hasTag()
				|| !stack.getTag().contains(TAG_SPELL_ID) || isComplete(stack)
				|| CertifiedSpellValidator.isCertified(stack)) return false;
		ResourceLocation id = getSpellId(stack);
		if (id != null && SpellRegistry.contains(id)) return false;
		stack.getTag().remove(TAG_SPELL_ID);
		return true;
	}

	/** Budget frozen on this draft base. Missing data uses config defaults; the
	 * old aggregate quota remains readable for pre-0.22.9 cards. */
	public static SpellDraftBudget getDraftBudget(ItemStack stack) {
		return SpellDraftBudget.read(stack.getTag(), getOpQuota(stack));
	}

	public static void setDraftBudget(ItemStack stack, SpellDraftBudget budget) {
		budget.write(stack.getOrCreateTag());
		// New budgets use capability-specific grants. Retain no ambiguous aggregate
		// quota on freshly produced cards.
		setOpQuota(stack, budget.legacyExperimentalQuota());
	}

	/**
	 * Binds a newly created definition and upgrades the legacy unqualified-id
	 * format. A bare path was parsed as {@code minecraft:path}; it may be replaced
	 * only when that old id has no definition and the requested player id has the
	 * same path.
	 */
	public static boolean bindCreatedSpellId(ItemStack stack, ResourceLocation spellId) {
		if (canBindCreatedSpellId(stack, spellId)) {
			setSpellId(stack, spellId);
			return true;
		}
		return false;
	}

	/** Pure counterpart used by the editor to derive the new definition's card type. */
	public static boolean canBindCreatedSpellId(ItemStack stack, ResourceLocation spellId) {
		if (!(stack.getItem() instanceof DynamicSpellItem) || spellId == null) return false;
		ResourceLocation existing = getSpellId(stack);
		return existing == null || isMissingLegacyBinding(existing, spellId);
	}

	@Nullable
	private static SpellDefinition resolveEditableDefinition(ItemStack stack, Player player) {
		ResourceLocation existing = getSpellId(stack);
		if (existing == null) return null;
		SpellDefinition exact = SpellRegistry.get(existing);
		if (exact != null) return exact;
		ResourceLocation playerId = new ResourceLocation(playerSpellNamespace(player), existing.getPath());
		if (!isMissingLegacyBinding(existing, playerId)) return null;
		SpellDefinition repaired = SpellRegistry.get(playerId);
		if (repaired == null || SpellRegistry.getOrigin(playerId) != SpellRegistry.Origin.CUSTOM) return null;
		setSpellId(stack, playerId);
		return repaired;
	}

	private static boolean isMissingLegacyBinding(ResourceLocation existing, ResourceLocation replacement) {
		return "minecraft".equals(existing.getNamespace())
				&& !"minecraft".equals(replacement.getNamespace())
				&& existing.getPath().equals(replacement.getPath())
				&& SpellRegistry.get(existing) == null;
	}

	private static void setSpellId(ItemStack stack, ResourceLocation spellId) {
		stack.getOrCreateTag().putString(TAG_SPELL_ID, spellId.toString());
	}

	public static ItemStack createStack(Item item, ResourceLocation spellId, boolean singleUse) {
		ItemStack stack = new ItemStack(item);
		stack.getOrCreateTag().putString(TAG_SPELL_ID, spellId.toString());
		setSingleUse(stack, singleUse);
		return stack;
	}

	/** Create a stack with an explicit fixed duration (for /yhspell give). */
	public static ItemStack createStackWithDuration(Item item, ResourceLocation spellId, int duration) {
		return createStackWithDuration(item, spellId, duration, false);
	}

	public static ItemStack createStackWithDuration(Item item, ResourceLocation spellId, int duration, boolean singleUse) {
		ItemStack stack = createStack(item, spellId, singleUse);
		stack.getOrCreateTag().putInt(TAG_DURATION, duration);
		return stack;
	}

	/** Read duration from NBT: -1 if not set (natural end mode). */
	public static int getStackDuration(ItemStack stack) {
		if (stack.hasTag() && stack.getTag().contains(TAG_DURATION)) {
			return stack.getTag().getInt(TAG_DURATION);
		}
		return DURATION_NATURAL;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		return use(level, player, hand, null);
	}

	@Override
	public InteractionResultHolder<ItemStack> useOnEntity(Player player, InteractionHand hand, LivingEntity target) {
		return use(player.level(), player, hand, target);
	}

	private InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand,
			@Nullable LivingEntity clickedTarget) {
		ItemStack stack = player.getItemInHand(hand);
		// Shift+right-click is the universal close action while a spell runtime is
		// active.  Keep this ahead of the draft editor branch so a non-spell can
		// always be used to leave combat without accidentally reopening its editor.
		if (player.isShiftKeyDown() && GrazeHelper.isPlayerSpellBeingCast(player)) {
			if (!level.isClientSide && player instanceof ServerPlayer sp) {
				GrazeHelper.tryForceCloseSpell(sp, stack);
			}
			return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
		}
		if (!level.isClientSide && player instanceof ServerPlayer sp
				&& !isComplete(stack) && !CertifiedSpellValidator.isCertified(stack)) {
			// Try the existing legacy namespace repair before releasing a missing id.
			resolveEditableDefinition(stack, sp);
			if (clearMissingDraftBinding(stack)) {
				sp.getInventory().setChanged();
				sp.containerMenu.broadcastChanges();
			}
		}
		boolean editableDraft = getSpellId(stack) == null
				|| (!isNonSpell(stack) && !CertifiedSpellValidator.isCertified(stack) && !isComplete(stack));
		// Drafts cannot enter combat, but a draft held during an already active
		// duel must still be able to leave it. This is distinct from closing an
		// active spell runtime above.
		if (player.isShiftKeyDown() && editableDraft && !level.isClientSide()
				&& player instanceof ServerPlayer sp
				&& GrazeCapability.HOLDER.get(sp).isInDanmakuCombat()
				&& !CertificationManager.INSTANCE.isOccupyingCombat(sp)) {
			GrazeCapability.HOLDER.get(sp).clearCombatState(true);
			sp.displayClientMessage(YHLangData.STG_EXIT.get(), true);
			return InteractionResultHolder.sidedSuccess(stack, false);
		}
		if (player.isShiftKeyDown() && isNonSpell(stack)) {
			if (!level.isClientSide && player instanceof ServerPlayer sp) {
				GrazeHelper.closeActiveNonSpellForEditor(sp);
				if (getSpellId(stack) == null) {
					YoukaisHomecoming.HANDLER.toClientPlayer(OpenSpellPreviewToClient.draftEditor(), sp);
				} else {
					SpellDefinition def = resolveEditableDefinition(stack, sp);
					if (def == null) {
						sp.displayClientMessage(Component.literal("Unknown spell: " + getSpellId(stack)), false);
					} else {
						OpenSpellPreviewToClient.sendPreview(sp, applyDraftTraits(stack, def));
					}
				}
			}
			return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
		}
		// An unfinished draft is an editor artifact, never a combat toggle.  Keep
		// Shift+right-click available for editing while allowing the branch above
		// to close an active spell first.
		if (player.isShiftKeyDown() && editableDraft) {
			if (!level.isClientSide && player instanceof ServerPlayer sp) {
				if (isNonSpell(stack)) GrazeHelper.closeActiveNonSpellForEditor(sp);
				if (getSpellId(stack) == null) {
					YoukaisHomecoming.HANDLER.toClientPlayer(OpenSpellPreviewToClient.draftEditor(), sp);
				} else {
					SpellDefinition def = resolveEditableDefinition(stack, sp);
					if (def == null) {
						sp.displayClientMessage(Component.literal("Unknown spell: " + getSpellId(stack)), false);
					} else {
						OpenSpellPreviewToClient.sendPreview(sp, applyDraftTraits(stack, def));
					}
				}
			}
			return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
		}
		if (!isNonSpell(stack) && GrazeHelper.forbidSpellCardWithMessage(player))
			return InteractionResultHolder.fail(stack);
		if (player.isShiftKeyDown() && GrazeHelper.isManualCombatMode()) {
			if (!level.isClientSide) {
				GrazeHelper.tryToggleManualCombat(player);
			}
			return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
		}
		// State machine: blank card -> create a self-made spell in the editor;
		// unfinished card (bound, not certified, not complete) -> re-enter the
		// editor. Certified (complete) and OP-given (complete) cards cast.
		if (getSpellId(stack) == null) {
			if (!level.isClientSide && player instanceof ServerPlayer sp) {
				if (isNonSpell(stack)) GrazeHelper.closeActiveNonSpellForEditor(sp);
				YoukaisHomecoming.HANDLER.toClientPlayer(OpenSpellPreviewToClient.draftEditor(), sp);
			}
			return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
		}
		if (!isNonSpell(stack) && !CertifiedSpellValidator.isCertified(stack) && !isComplete(stack)) {
			if (!level.isClientSide && player instanceof ServerPlayer sp) {
				if (isNonSpell(stack)) GrazeHelper.closeActiveNonSpellForEditor(sp);
				SpellDefinition def = resolveEditableDefinition(stack, sp);
				if (def == null) {
					sp.displayClientMessage(Component.literal("Unknown spell: " + getSpellId(stack)), false);
					return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
				}
				OpenSpellPreviewToClient.sendPreview(sp, def);
			}
			return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
		}
		if (GrazeHelper.handleSpellTargetUse(player, stack, clickedTarget)) {
			return InteractionResultHolder.consume(stack);
		}
		if (!castSpell(stack, player, !player.getAbilities().instabuild, true)) {
			return InteractionResultHolder.fail(stack);
		}
		return InteractionResultHolder.consume(stack);
	}

	@Override
	public boolean castSpell(ItemStack stack, Player player, boolean consume, boolean cooldown) {
		// Bomb and integration APIs call this method directly, bypassing use().
		// Keep draft validation at the authoritative cast boundary.
		if (!isCastReady(stack)) return false;
		if (!SpellPermissionService.canCastWithMessage(player)) return false;
		SpellDefinition def = getSpellDefinition(stack);
		boolean certifiedStack = CertifiedSpellValidator.isCertified(stack);
		SpellHealthPlan certifiedPlan = null;
		if (player instanceof ServerPlayer sp0 && certifiedStack) {
			certifiedPlan = CertifiedSpellValidator.resolveCertifiedPlan(sp0, stack);
			SpellDefinition certified = certifiedPlan == null
					? CertifiedSpellValidator.resolveCertifiedDefinition(sp0, stack)
					: certifiedPlan.rootDefinition();
			if (certified == null) {
				sp0.displayClientMessage(YHLangData.CERT_CAST_REJECTED.get(), false);
				return false;
			}
			def = certified;
		} else if (def != null && !certifiedStack) {
			def = applyDraftTraits(stack, def);
		}
		SpellCardType cardType = def == null ? getCardType(stack) : def.itemForm.cardType();
		boolean nonSpell = cardType != null && cardType.isNonSpell();
		boolean lastSpell = cardType == SpellCardType.LAST_SPELL;
		if (player instanceof ServerPlayer sp0 && lastSpell) {
			var cap = GrazeCapability.HOLDER.get(sp0);
			if (!cap.canActivateLastSpell() || SpellContainer.hasActiveSpellCard(sp0)) {
				sp0.displayClientMessage(Component.translatable(cap.isInDanmakuCombat()
						? "youkaishomecoming.last_spell.unavailable"
						: "youkaishomecoming.last_spell.combat_only"), true);
				return false;
			}
		}
		if (player instanceof ServerPlayer sp0 && nonSpell) {
			// Non-spells are ordinary attacks, but they still respect the player's
			// beaten lockout. This keeps a defeated player from re-enabling a draft
			// non-spell while the beaten state is active.
			if (sp0.hasEffect(YHEffects.BEATEN.get())) {
				return false;
			}
			var cap = GrazeCapability.HOLDER.get(sp0);
			String key = GrazeHelper.spellCardKey(stack);
			// A non-spell is a toggle. Replacing it only after successful spawn keeps the
			// single-active-runtime invariant without marking either card broken.
			if (cap.isNonSpellActive(key)) {
				SpellContainer.clearActiveNonSpell(sp0);
				cap.clearActiveNonSpellCard();
				return true;
			}
		} else if (GrazeHelper.forbidSpellCardWithMessage(player)) {
			return false;
		}
		if (nonSpell && def != null && player instanceof ServerPlayer sp) {
			try {
				// spellcard_init is incompatible with the sustained non-spell proxy and
				// remains forbidden when the developer performance bypass is enabled.
				if (SpellPermissionService.bypassesNonSpellLimiter(sp)) {
					NonSpellValidator.validateStructure(def);
				} else {
					NonSpellValidator.validateForPlayer(def, getRank(stack), GrazeHelper.getEffectivePowerLevel(sp),
							SpellPermissionService.effectiveLevel(sp));
				}
			} catch (SpellAnalysisException rejected) {
				sp.displayClientMessage(nonSpellRejectedMessage(rejected), false);
				return false;
			} catch (RuntimeException unexpected) {
				YoukaisHomecoming.LOGGER.warn("Unexpected non-spell validation failure for {}", def.id, unexpected);
				sp.displayClientMessage(YHLangData.NON_SPELL_REJECTED_UNKNOWN.get(), false);
				return false;
			}
		}
		String cardKey = GrazeHelper.spellCardKey(stack);
		if (def == null && !(certifiedStack && player instanceof ServerPlayer)) return false;
		ResourceLocation spellId = getSpellId(stack);
		if (spellId == null) return false;

		boolean singleUse = isSingleUse(stack);
		if (player instanceof ServerPlayer sp0
				&& GrazeCapability.HOLDER.get(sp0).isSpellCardUnavailable(cardKey)) {
			sp0.displayClientMessage(YHLangData.SPELL_BROKEN_UNAVAILABLE.get(), true);
			return false;
		}

		if (player instanceof ServerPlayer sp && ModList.get().isLoaded("kubejs")
				&& YHSpellKubeJSEvents.DYNAMIC_SPELL_CAST.hasListeners()) {
			var castEvent = new DynamicSpellCastEventJS(sp, stack, spellId, singleUse, consume, cooldown);
			if (YHSpellKubeJSEvents.DYNAMIC_SPELL_CAST.post(castEvent).interruptFalse()) {
				return false;
			}
		}

		var aim = GrazeHelper.selectSpellTarget(player);
		LivingEntity target = aim.target();

		if (player instanceof ServerPlayer sp) {
			boolean hasDurationOverride = stack.hasTag() && stack.getTag().contains(TAG_DURATION);
			SpellHealthPlan playerHealthPlan = certifiedPlan;
			boolean hasHealthDeclaration = SpellHealthPlan.hasHealthDeclaration(def);
			if (playerHealthPlan == null) {
				try {
					// A v0 certificate covered only the root, without registry dependencies.
					playerHealthPlan = certifiedStack ? SpellHealthPlan.analyzeLegacyBundle(def, id -> null)
							: SpellHealthPlan.analyzeIfPresent(def, SpellRegistry::get).orElse(null);
				} catch (IllegalArgumentException ignored) {
					// Invalid plans are rejected at certification/export boundaries; a
					// legacy OP card may still cast without a player spell bar.
				}
			}
			int duration = getStackDuration(stack);
			if (duration == DURATION_NATURAL && playerHealthPlan != null) {
				// Complete cards created before 0.22.6 did not carry a duration tag.
				duration = playerHealthPlan.totalDurationTicks();
			}
			if (duration == DURATION_NATURAL && !hasHealthDeclaration && def.itemForm.cooldown() > 0) {
				// item_form.cooldown acts as fixed duration when set, unless overridden by NBT
				duration = def.itemForm.cooldown();
			}
			if (CertifiedSpellValidator.isCertified(stack)) {
				// Certified cards always use the immutable reward duration.
				duration = CertifiedSpellValidator.getCertifiedCastDuration(stack);
			}
			// A zero-tick health plan is the explicit no-timeout variant, not an
			// immediately expiring proxy.
			if (duration == 0 && hasHealthDeclaration) duration = DURATION_NATURAL;
			DanmakuProxyEntity proxy = new DanmakuProxyEntity(
					YHEntities.DANMAKU_PROXY.get(), sp.serverLevel());
			Integer durationOverride = !certifiedStack && hasDurationOverride && duration >= 0
					? duration : null;
			proxy.init(sp, def, duration, target, certifiedStack ? playerHealthPlan : null, durationOverride, certifiedStack,
					SpellPermissionService.effectiveLevel(sp));
			if (nonSpell) proxy.bindNonSpellBudget(getRank(stack));
			int castDuration = duration;
			if (!tryStartProxy(() -> sp.serverLevel().addFreshEntity(proxy), proxy::isRemoved, () -> {
				if (!consume || nonSpell || lastSpell) return PaymentResult.takenOver();
				var paymentContext = aim.paymentContext(sp);
				return certifiedStack
						? SpellItemCost.payCertifiedUnits(sp, CertifiedSpellValidator.getCertifiedCost(stack), cardType, paymentContext)
						: SpellItemCost.pay(sp, castDuration, cardType, paymentContext);
			}, proxy::discard, receipt -> SpellPaymentRouter.refund(sp, receipt),
					() -> aim.beginSession(sp, nonSpell))) return false;
			if (nonSpell && GrazeCapability.HOLDER.get(sp).getActiveNonSpellCardKey() != null) {
				SpellContainer.clearActiveNonSpell(sp);
			}
			SpellContainer.trackProxy(sp, proxy, cardKey);
			SpellContainer.bindSourceCard(sp, stack, singleUse);
			if (lastSpell) {
				GrazeCapability.HOLDER.get(sp).activateLastSpell();
			}
			if (nonSpell) {
				GrazeCapability.HOLDER.get(sp).setActiveNonSpellCard(cardKey);
			} else {
				GrazeHelper.onPlayerSpellCast(sp);
				GrazeHelper.notifySpellDeclared(sp, target, stack);
			}
			// certified cards show the player-use spell bar: a fraction of the
			// certification HP (boss bar); misses shrink it instead of costing life
			if (playerHealthPlan != null && playerHealthPlan.totalHealth() > 0) {
				SpellContainer.startSpellBar(sp, playerHealthPlan.totalHealth(), cardKey,
						def.display.displayName());
			}
			// Non-spells are toggle/held-fire attacks. Their runtime state is the
			// limiter, so an item cooldown would only delay a legitimate key-up or
			// manual disable action.
			if (cooldown && !nonSpell) {
				int cd = def.itemForm.cooldown() > 0 ? def.itemForm.cooldown() : YHModConfig.COMMON.playerSpellCooldown.get();
				sp.getCooldowns().addCooldown(this, cd);
			}
			if (singleUse) {
				ItemStack consumed = stack.copy();
				consumed.setCount(1);
				stack.shrink(1);
				if (ModList.get().isLoaded("kubejs") && YHSpellKubeJSEvents.DYNAMIC_SPELL_SINGLE_USE.hasListeners()) {
					YHSpellKubeJSEvents.DYNAMIC_SPELL_SINGLE_USE.post(
							new DynamicSpellSingleUseEventJS(sp, consumed, spellId));
				}
			}
		}
		return true;
	}

	/** Shared with live Power revalidation so cast and runtime failures use the same feedback. */
	public static Component nonSpellRejectedMessage(SpellAnalysisException rejected) {
		String message = rejected.getMessage() == null ? "" : rejected.getMessage().toLowerCase(Locale.ROOT);
		YHLangData reason = message.contains("definition is missing")
				? YHLangData.NON_SPELL_REASON_DEFINITION
				: message.contains("spellcard_init")
				? YHLangData.NON_SPELL_REASON_INITIALIZATION
				: message.contains("lifetime")
				? YHLangData.NON_SPELL_REASON_LIFETIME
				: message.contains("shooter")
				? YHLangData.NON_SPELL_REASON_SHOOTER
				: message.contains("maxspawnpertick") || message.contains("peakalive")
						|| message.contains("projectileticks") || message.contains("hookexecutions")
						|| message.contains("projectile budget") || message.contains("too many actions")
				? YHLangData.NON_SPELL_REASON_BUDGET
				: message.contains("phase") || message.contains("nesting")
						|| message.contains("repeat") || message.contains("expression") || message.contains("unbounded")
				? YHLangData.NON_SPELL_REASON_STRUCTURE
				: YHLangData.NON_SPELL_REASON_GENERIC;
		return YHLangData.NON_SPELL_REJECTED.get(reason.get());
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> list, TooltipFlag flag) {
		if (GrazeHelper.isManualCombatMode()) {
			list.add(YHLangData.STG_TOGGLE_TIP.get());
		}
		boolean blankDraft = getSpellId(stack) == null;
		if (blankDraft) {
			list.add(YHLangData.SPELL_CREATE.get());
		}
		SpellDefinition def = getSpellDefinition(stack);
		SpellHealthPlan healthPlan = null;
		boolean hasHealthDeclaration = SpellHealthPlan.hasHealthDeclaration(def);
		if (def != null) {
			try {
				healthPlan = SpellHealthPlan.analyzeIfPresent(def, SpellRegistry::get).orElse(null);
			} catch (IllegalArgumentException ignored) {
			}
		}
		int castDuration = CertifiedSpellValidator.isCertified(stack)
				? CertifiedSpellValidator.getCertifiedCastDuration(stack) : getStackDuration(stack);
		if (castDuration == DURATION_NATURAL && healthPlan != null) {
			castDuration = healthPlan.totalDurationTicks();
		} else if (castDuration == DURATION_NATURAL && def != null && !hasHealthDeclaration) {
			castDuration = def.itemForm.duration();
		}
		if (!blankDraft) {
			SpellItemCost.appendCostTooltip(list, stack, castDuration);
		}
		SpellDraftBudget budget = getDraftBudget(stack);
		dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCardRank rank = getRank(stack);
		if (!isComplete(stack) && !CertifiedSpellValidator.isCertified(stack)) {
			list.add(Component.literal("§6" + rank.displayName() + " (Tier " + rank.tierNumber() + ")"));
			list.add(Component.translatable("youkaishomecoming.tooltip.spell_budget.nodes",
					budget.freeNodeCount()).withStyle(ChatFormatting.GRAY));
			list.add(Component.translatable("youkaishomecoming.tooltip.spell_budget.performance",
					budget.maxSpawnPerTick(), budget.maxPeakAlive(),
					budget.maxProjectileTicks(), budget.maxHookExecutions()).withStyle(ChatFormatting.DARK_GRAY));
			int grants = budget.teleportGrants() + budget.eraseEnemyDanmakuGrants()
					+ budget.clearScreenGrants() + budget.bossOnDamageGrants()
					+ budget.confinedTargetGrants() + budget.experimentalFireGrants();
			if (grants > 0 || budget.legacyExperimentalQuota() > 0) {
				list.add(Component.translatable("youkaishomecoming.tooltip.spell_budget.experimental",
						budget.teleportGrants(), budget.eraseEnemyDanmakuGrants(),
						budget.clearScreenGrants(), budget.bossOnDamageGrants(),
						budget.confinedTargetGrants(),
						budget.experimentalFireGrants(),
						budget.legacyExperimentalQuota()).withStyle(ChatFormatting.LIGHT_PURPLE));
			}
		}
		if (isSingleUse(stack)) {
			list.add(YHLangData.SPELL_SINGLE_USE.get());
		}
		if (def != null) {
			list.add(def.display.displayName().copy().withStyle(ChatFormatting.GOLD));
			if (!def.display.description().isEmpty()) {
				list.add(def.display.displayDesc().copy().withStyle(ChatFormatting.GRAY));
			}
			if (!CertifiedSpellValidator.isCertified(stack) && !isComplete(stack)) {
				list.add(YHLangData.SPELL_UNFINISHED.get());
			}
			if (healthPlan != null) {
				list.add(YHLangData.SPELL_HP.get(healthPlan.totalHealth()));
			} else if (hasHealthDeclaration) {
				list.add(YHLangData.SPELL_HEALTH_DYNAMIC.get());
			}
			if (castDuration > 0) {
				list.add(YHLangData.SPELL_DURATION.get(castDuration).withStyle(ChatFormatting.DARK_GRAY));
			} else if (castDuration == 0 && hasHealthDeclaration) {
				list.add(YHLangData.SPELL_DURATION_INFINITE.get());
			} else if (castDuration == DURATION_NATURAL && hasHealthDeclaration) {
				list.add(YHLangData.SPELL_DURATION_RUNTIME.get());
			}
		} else {
			String id = stack.hasTag() ? stack.getTag().getString(TAG_SPELL_ID) : "";
			if (!id.isEmpty()) {
				list.add(Component.literal("Unknown spell: " + id).withStyle(ChatFormatting.RED));
			}
		}
	}

	@Override
	public Component getName(ItemStack stack) {
		SpellDefinition def = getSpellDefinition(stack);
		if (def != null) {
			return def.display.displayName();
		}
		return super.getName(stack);
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity user, int slot, boolean sel) {
		// Only cast-ready cards maintain the server lock-on target. This keeps
		// ordinary unfinished drafts inert while allowing draft-form non-spells,
		// which intentionally cast without certification, to acquire a target.
		if (user instanceof ServerPlayer player && sel && isCastReady(stack)) {
			ClassicControlService.updateHeldCardAim(player);
		}
	}

	/** Untracked proxies cannot affect the active spell bar or consume an item on failure. */
	static boolean tryStartProxy(java.util.function.BooleanSupplier spawn, java.util.function.BooleanSupplier removed,
			java.util.function.Supplier<PaymentResult> pay, Runnable discard,
			java.util.function.Consumer<PaymentReceipt> refund, Runnable beginSession) {
		boolean ready = false;
		PaymentReceipt receipt = null;
		try {
			if (!spawn.getAsBoolean() || removed.getAsBoolean()) return false;
			var payment = pay.get();
			if (!payment.success()) return false;
			receipt = payment.receipt();
			if (removed.getAsBoolean()) return false;
			beginSession.run();
			if (removed.getAsBoolean()) return false;
			ready = true;
			return true;
		} catch (RuntimeException ex) {
			YoukaisHomecoming.LOGGER.error("Failed to start player danmaku proxy", ex);
			return false;
		} finally {
			if (!ready) {
				try {
					if (!removed.getAsBoolean()) discard.run();
				} finally {
					if (receipt != null) refund.accept(receipt);
				}
			}
		}
	}

}
