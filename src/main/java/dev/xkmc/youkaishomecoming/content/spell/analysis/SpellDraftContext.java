package dev.xkmc.youkaishomecoming.content.spell.analysis;

import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellValidator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.Map;

/** Read-only server snapshot used by the editor and certification preflight. */
public record SpellDraftContext(boolean hasDraft, SpellDraftBudget budget, SpellCardRank rank,
		int permission, double power, SpellAnalysisLimits limits,
		Map<SpellCapability, SpellCapabilityPolicy> policies) {
	public SpellDraftContext { policies = Map.copyOf(policies); }

	public SpellCapabilityPolicy policy(SpellCapability capability) {
		return policies.getOrDefault(capability, SpellCapabilityPolicy.DENY);
	}

	public int requiredPermission(SpellCapability capability) {
		return switch (policy(capability)) {
			case DENY -> 0;
			case ALLOW -> SpellCapabilityPolicies.isHookCapability(capability) ? 2 : 1;
			case EXPERIMENTAL -> 3;
			case OP_ONLY -> 4;
		};
	}

	public static SpellDraftContext capture(Player player, ResourceLocation spellId) {
		ItemStack draft = findAuthoringDraft(player, spellId);
		EnumMap<SpellCapability, SpellCapabilityPolicy> policies = new EnumMap<>(SpellCapability.class);
		for (SpellCapability cap : SpellCapability.values()) policies.put(cap, SpellCapabilityPolicies.currentPolicy(cap));
		return new SpellDraftContext(!draft.isEmpty(), draft.isEmpty() ? SpellDraftBudget.defaults() : DynamicSpellItem.getDraftBudget(draft),
				draft.isEmpty() ? SpellCardRank.LESSER_WISDOM : DynamicSpellItem.getRank(draft),
				SpellPermissionService.effectiveLevel(player), player == null ? 0 : GrazeHelper.getEffectivePowerLevel(player),
				SpellAnalysisLimits.certification(), policies);
	}

	/** The held matching draft wins when several bases are bound to the same definition. */
	public static ItemStack findDraft(Player player, ResourceLocation spellId) {
		if (player == null || spellId == null) return ItemStack.EMPTY;
		for (ItemStack stack : player.getHandSlots()) if (matches(stack, spellId)) return stack;
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			if (matches(stack, spellId)) return stack;
		}
		return ItemStack.EMPTY;
	}

	/** An unbound base is usable for editing a new spell, but cannot be consumed until bound. */
	public static ItemStack findAuthoringDraft(Player player, ResourceLocation spellId) {
		if (player == null) return ItemStack.EMPTY;
		for (ItemStack stack : player.getHandSlots()) if (matches(stack, spellId)) return stack;
		ItemStack matching = findDraft(player, spellId);
		if (!matching.isEmpty()) return matching;
		for (ItemStack stack : player.getHandSlots()) if (blank(stack)) return stack;
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			if (blank(stack)) return stack;
		}
		return ItemStack.EMPTY;
	}

	private static boolean blank(ItemStack stack) {
		return stack.getItem() instanceof DynamicSpellItem && !DynamicSpellItem.isComplete(stack)
				&& !CertifiedSpellValidator.isCertified(stack) && DynamicSpellItem.getSpellId(stack) == null;
	}

	private static boolean matches(ItemStack stack, ResourceLocation spellId) {
		return stack.getItem() instanceof DynamicSpellItem && !DynamicSpellItem.isComplete(stack)
				&& !CertifiedSpellValidator.isCertified(stack) && spellId.equals(DynamicSpellItem.getSpellId(stack));
	}

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putBoolean("has_draft", hasDraft); budget.write(tag);
		tag.putInt("legacy_quota", budget.legacyExperimentalQuota());
		tag.putString("rank", rank.getSerializedName()); tag.putInt("permission", permission); tag.putDouble("power", power);
		tag.putLongArray("limits", new long[]{limits.maxPhases(), limits.maxActions(), limits.maxDepth(), limits.maxRepeat(),
				limits.maxTotalProjectiles(), limits.maxShooters(), limits.maxLifetime(), limits.maxExpressionLength(),
				limits.maxSpawnPerTick(), limits.maxPeakAlive(), limits.maxProjectileTicks(), limits.maxHookExecutions(),
				limits.maxHitsPerProjectile(), limits.certificationWindowTicks()});
		CompoundTag rules = new CompoundTag();
		policies.forEach((cap, policy) -> rules.putString(cap.id(), policy.name())); tag.put("policies", rules);
		return tag;
	}

	public static SpellDraftContext load(CompoundTag tag) {
		long[] l = tag.getLongArray("limits");
		if (l.length != 14) throw new IllegalArgumentException("Invalid draft context limits");
		EnumMap<SpellCapability, SpellCapabilityPolicy> policies = new EnumMap<>(SpellCapability.class);
		CompoundTag rules = tag.getCompound("policies");
		for (SpellCapability cap : SpellCapability.values()) {
			policies.put(cap, rules.contains(cap.id()) ? SpellCapabilityPolicy.valueOf(rules.getString(cap.id()))
					: SpellCapabilityPolicies.defaultPolicy(cap));
		}
		return new SpellDraftContext(tag.getBoolean("has_draft"), SpellDraftBudget.read(tag, tag.getInt("legacy_quota")),
				SpellCardRank.byName(tag.getString("rank")), tag.getInt("permission"), tag.getDouble("power"),
				new SpellAnalysisLimits((int) l[0], (int) l[1], (int) l[2], (int) l[3], l[4], (int) l[5], (int) l[6],
						(int) l[7], (int) l[8], (int) l[9], l[10], l[11], (int) l[12], l[13]), policies);
	}
}
