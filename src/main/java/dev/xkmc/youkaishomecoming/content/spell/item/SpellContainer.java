package dev.xkmc.youkaishomecoming.content.spell.item;

import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.fastprojectileapi.render.virtual.DanmakuManager;
import dev.xkmc.l2library.capability.conditionals.*;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuProxyEntity;
import dev.xkmc.youkaishomecoming.content.spell.SpellProgressColor;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellPermissionService;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellCardType;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellProgressSnapshot;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

@SerialClass
public class SpellContainer extends ConditionalToken {

	private static final TokenKey<SpellContainer> SPELL = TokenKey.of(YoukaisHomecoming.loc("spellcards"));

	private static final Provider PVD = new Provider();

	private static SpellContainer get(Player player) {
		var conditionals = ConditionalData.HOLDER.get(player);
		// While ticking, L2Library holds live tokens in its iteration snapshot.
		// getOrCreateData alone would create a replacement in the pending map.
		SpellContainer current = conditionals.getData(SPELL);
		return current != null ? current : conditionals.getOrCreateData(PVD, PVD);
	}

	public static void clear(ServerPlayer sp) {
		var data = get(sp);
		data.clearSpellState(sp, DanmakuProxyEntity.EndReason.EXTERNAL_ABORT);
		erase(data.combatItemCache);
		erase(data.ambientItemCache);
		DanmakuManager.flushErases();
	}

	/** Revoke spell/non-spell casts without touching ordinary item projectiles or combat resources. */
	public static void clearSpellCasts(ServerPlayer sp) {
		var data = get(sp);
		data.clearSpellState(sp, DanmakuProxyEntity.EndReason.EXTERNAL_ABORT);
		GrazeCapability.HOLDER.get(sp).clearActiveNonSpellCard();
		DanmakuManager.flushErases();
	}

	/** Revoke active spell cards while preserving allowed non-spell attacks (e.g. certification start). */
	public static void clearActiveSpellCards(ServerPlayer sp) {
		var data = get(sp);
		if (data.spells.isEmpty() && data.proxies.stream().noneMatch(SpellContainer::isActiveSpellCardProxy)) return;
		data.clearActiveSpellCardState(sp, DanmakuProxyEntity.EndReason.EXTERNAL_ABORT);
		DanmakuManager.flushErases();
	}

	/** Clear spell output and item projectiles fired during the current STG combat only. */
	public static void clearCombat(ServerPlayer sp) {
		var data = get(sp);
		data.clearSpellState(sp, DanmakuProxyEntity.EndReason.EXTERNAL_ABORT);
		erase(data.combatItemCache);
		DanmakuManager.flushErases();
	}

	/** Clear combat output on a hit or miss while preserving enabled non-spells. */
	public static void clearCombatOnHit(ServerPlayer sp) {
		var data = get(sp);
		data.clearActiveSpellCardState(sp, DanmakuProxyEntity.EndReason.EXTERNAL_ABORT);
		for (var proxy : List.copyOf(data.proxies)) {
			if (!proxy.isRemoved() && proxy.cardType() == SpellCardType.NON_SPELL) {
				proxy.eraseAllDanmaku(null);
			}
		}
		erase(data.combatItemCache);
		DanmakuManager.flushErases();
	}

	/** Remove loose item projectiles from before STG combat without touching the new combat state. */
	public static void clearOutsideCombat(ServerPlayer sp) {
		var data = get(sp);
		erase(data.ambientItemCache);
		DanmakuManager.flushErases();
	}

	/** Track a loose item projectile in the combat domain it was fired from. */
	public static void track(ServerPlayer sp, SimplifiedProjectile e, boolean combatScoped) {
		var data = get(sp);
		(combatScoped ? data.combatItemCache : data.ambientItemCache).add(e);
	}

	public static void trackProxy(ServerPlayer sp, DanmakuProxyEntity proxy, @Nullable String cardKey) {
		var data = get(sp);
		proxy.bindCardKey(cardKey);
		data.proxies.add(proxy);
		if (proxy.cardType() != SpellCardType.NON_SPELL) data.setActiveSpellCardKey(sp, cardKey);
	}

	/** Item casts retain their source; normal consumption of single-use cards is exempt. */
	public static void bindSourceCard(ServerPlayer sp, ItemStack stack, boolean singleUse) {
		var data = get(sp);
		String requiredKey = singleUse ? null : GrazeHelper.spellCardKey(stack);
		if (stack.getItem() instanceof DynamicSpellItem && DynamicSpellItem.isNonSpell(stack)) {
			data.requiredNonSpellCardKey = requiredKey;
		} else {
			data.requiredSpellCardKey = requiredKey;
		}
	}

	/**
	 * Stops only the enabled non-spell, preserving an independently active spell
	 * card and the non-spell projectiles already in flight.
	 */
	public static void clearActiveNonSpell(ServerPlayer sp) {
		var data = get(sp);
		for (var proxy : List.copyOf(data.proxies)) {
			if (!proxy.isRemoved() && proxy.cardType() == SpellCardType.NON_SPELL) {
				proxy.stopGenerationPreserveDanmaku();
			}
		}
		data.proxies.removeIf(DanmakuProxyEntity::isRemoved);
		data.requiredNonSpellCardKey = null;
		GrazeCapability.HOLDER.get(sp).clearActiveNonSpellCard();
		DanmakuManager.flushErases();
	}

	public static boolean forceCloseActiveSpell(ServerPlayer sp, @Nullable String fallbackCardKey) {
		var data = get(sp);
		if (data.spells.isEmpty() && data.proxies.stream().noneMatch(SpellContainer::isActiveSpellCardProxy)) {
			return false;
		}
		String cardKey = data.activeSpellCardKey == null ? fallbackCardKey : data.activeSpellCardKey;
		boolean inCombat = GrazeCapability.HOLDER.get(sp).isInDanmakuCombat();
		boolean cancelSettledByType = data.proxies.stream().anyMatch(proxy -> isActiveSpellCardProxy(proxy)
				&& (proxy.cardType() == SpellCardType.LAST_SPELL
				|| proxy.cardType() == SpellCardType.TIMEOUT_SPELL && proxy.isCertifiedCard()));
		data.clearActiveSpellCardState(sp, DanmakuProxyEntity.EndReason.PLAYER_CANCEL);
		DanmakuManager.flushErases();
		if (inCombat && !cancelSettledByType) {
			GrazeCapability.HOLDER.get(sp).disableSpellCardForCombat(cardKey);
		}
		return true;
	}

	/** True while the player is releasing a spell card (an active proxy exists). */
	public static boolean hasActiveProxy(Player player) {
		var data = get(player);
		return data.proxies.stream().anyMatch(DanmakuProxyEntity::isGenerating);
	}

	/** True while either a legacy or data-driven player spell is being released. */
	public static boolean hasActiveSpell(Player player) {
		var data = get(player);
		return !data.spells.isEmpty() ||
				data.proxies.stream().anyMatch(DanmakuProxyEntity::isGenerating);
	}

	/** Exact ownership check for presentation attached to a legacy player spell. */
	public static boolean isActiveItemSpell(Player player, ItemSpell spell) {
		return get(player).spells.contains(spell);
	}

	/** True only for a real spell card; an enabled non-spell remains an ordinary attack. */
	public static boolean hasActiveSpellCard(Player player) {
		var data = get(player);
		return !data.spells.isEmpty() || data.proxies.stream().anyMatch(proxy ->
				!proxy.isRemoved() && proxy.cardType() != SpellCardType.NON_SPELL);
	}

	/** Small identity snapshot for the card currently released by a player. */
	public record ActiveSpellInfo(net.minecraft.resources.ResourceLocation id, String displayName,
			String titleId, net.minecraft.nbt.CompoundTag presentation) {
	}

	@Nullable
	public static ActiveSpellInfo activeSpellInfo(Player player) {
		var data = get(player);
		DanmakuProxyEntity proxy = data.proxies.stream()
				.filter(SpellContainer::isActiveSpellCardProxy).findFirst().orElse(null);
		if (proxy == null || proxy.getSpellRuntime() == null
				|| !proxy.getSpellRuntime().isSpellHudVisible()) return null;
		SpellDefinition definition = proxy.getSpellRuntime().getDefinition();
		return new ActiveSpellInfo(definition.id, definition.display.name(),
				proxy.getSpellRuntime().getSpellTitleId(), proxy.getSpellRuntime().getSpellTitlePresentation());
	}

	/** Clear all player-owned spell output when a beaten state starts. */
	public static void clearForBeaten(ServerPlayer sp) {
		var data = get(sp);
		boolean active = !data.spells.isEmpty() || !data.cache.isEmpty() ||
				!data.combatItemCache.isEmpty() || !data.ambientItemCache.isEmpty() ||
				data.proxies.stream().anyMatch(proxy -> !proxy.isRemoved());
		if (active) {
			clear(sp);
		}
	}

	/** True when an active data-driven spell currently owns the player's movement. */
	public static boolean restrictsManualMovement(Player player) {
		var data = get(player);
		return data.proxies.stream().anyMatch(proxy -> !proxy.isRemoved() && proxy.restrictsManualMovement());
	}

	public record ActiveSpellStatus(int health, int maxHealth, int elapsedTicks, int durationTicks,
			int completedHealth, int[] healthSegments) {
		public static final ActiveSpellStatus NONE = new ActiveSpellStatus(0, 0, 0, 0, 0, new int[0]);

		public ActiveSpellStatus {
			healthSegments = healthSegments == null ? new int[0] : healthSegments.clone();
		}

		@Override
		public int[] healthSegments() {
			return healthSegments.clone();
		}

		public boolean active() {
			return maxHealth > 0 || durationTicks > 0;
		}
	}

	/** Server-authoritative snapshot used by the PVP spell-circle projection. */
	public static ActiveSpellStatus activeSpellStatus(Player player) {
		var data = get(player);
		DanmakuProxyEntity proxy = data.proxies.stream()
				.filter(SpellContainer::isActiveSpellCardProxy).findFirst().orElse(null);
		if (proxy == null) return ActiveSpellStatus.NONE;
		int displayedHealth = data.displayedSpellBarValue();
		SpellProgressSnapshot progress = SpellProgressSnapshot.fromTotalRemaining(
				proxy.getSpellRuntime(), displayedHealth);
		if (!progress.active()) {
			return new ActiveSpellStatus(displayedHealth, Math.max(0, data.spellBarMax),
					proxy.spellElapsedTicks(), proxy.spellDurationTicks(), 0,
					data.spellBarMax > 0 ? new int[]{data.spellBarMax} : new int[0]);
		}
		return new ActiveSpellStatus(progress.health(), progress.segmentMaxHealth(),
				progress.elapsedTicks(), progress.durationTicks(), progress.completedHealth(),
				progress.healthSegments());
	}

	/** True while a spellcard_init plan is protecting the active player spell. */
	public static boolean hasActiveSpellBar(Player player) {
		var data = get(player);
		return data.spellBarMax > 0 && data.proxies.stream().anyMatch(SpellContainer::isActiveSpellCardProxy);
	}

	@Nullable
	private net.minecraft.world.phys.Vec3 lockPos;

	// ------------------------------------------------------------ player-use spell bar

	/**
	 * Complete spell cards keep a server-side break HP value from their declared
	 * health plan. The precise value stays server-side and is projected onto the
	 * player's spell circle; incoming danmaku damage shrinks it, and reaching zero
	 * breaks the spell and applies its card-specific combat penalty.
	 */
	public static void startSpellBar(ServerPlayer sp, int maxHp, @Nullable String cardKey, Component spellName) {
		var data = get(sp);
		data.endSpellBar(sp);
		data.spellBarMax = Math.max(1, maxHp);
		data.spellBarValue = data.spellBarMax;
		data.spellBarCardKey = cardKey;
		data.spellBarName = spellName.copy();
		data.syncPlayerSpellStatus(sp);
	}

	/** Initializes dynamic health and reconciles the total shield after a runtime phase switch. */
	public static void syncRuntimeSpellBar(ServerPlayer sp, DanmakuProxyEntity proxy) {
		var data = get(sp);
		if (!data.proxies.contains(proxy)) return;
		var runtime = proxy.getSpellRuntime();
		if (runtime == null || runtime.getSpellHealthTotal() <= 0) {
			if (data.spellBarMax > 0) data.endSpellBar(sp);
			return;
		}
		if (data.spellBarMax <= 0) {
			data.spellBarMax = runtime.getSpellHealthTotal();
			data.spellBarValue = data.spellBarMax;
			data.spellBarCardKey = data.activeSpellCardKey;
			data.spellBarName = runtime.getDefinition().display.displayName().copy();
		} else {
			SpellProgressSnapshot phaseStart = SpellProgressSnapshot.fromRuntime(
					runtime, runtime.getSpellMaxHealth());
			data.spellBarValue = Math.min(data.spellBarValue, phaseStart.totalRemainingHealth());
		}
		data.syncPlayerSpellStatus(sp);
	}

	/** Refreshes the player and opponent Bossbars from the proxy's current tick. */
	public static void refreshSpellBossBar(ServerPlayer sp, DanmakuProxyEntity proxy) {
		var data = get(sp);
		if (data.spellBarMax > 0 && data.proxies.contains(proxy) && !proxy.isRemoved()) {
			data.syncPlayerSpellStatus(sp);
		}
	}

	/** Removes a proxy-owned Bossbar even when the capability token is discarded first. */
	public static void onProxyRemoved(ServerPlayer sp, DanmakuProxyEntity proxy) {
		var data = get(sp);
		if (!data.proxies.remove(proxy)) return;
		if (data.spells.isEmpty() && data.proxies.stream().noneMatch(SpellContainer::isActiveSpellCardProxy)) {
			data.setActiveSpellCardKey(sp, null);
			data.requiredSpellCardKey = null;
			data.endSpellBar(sp);
			data.lockPos = null;
		} else if (data.spellBarMax > 0) {
			data.syncPlayerSpellStatus(sp);
		}
		if (data.proxies.stream().noneMatch(other -> other.isGenerating()
				&& other.cardType() == SpellCardType.NON_SPELL)) {
			data.requiredNonSpellCardKey = null;
			GrazeCapability.HOLDER.get(sp).clearActiveNonSpellCard();
		}
	}

	/** Settles type-specific consequences after the proxy has already been removed. */
	public static void onProxyEnded(ServerPlayer sp, DanmakuProxyEntity proxy,
			DanmakuProxyEntity.EndReason reason) {
		if (!GrazeCapability.HOLDER.get(sp).isInDanmakuCombat()) return;
		SpellCardType type = proxy.cardType();
		if (type == SpellCardType.LAST_SPELL) {
			if (reason == DanmakuProxyEntity.EndReason.TIMEOUT) {
				GrazeCapability.HOLDER.get(sp).defeat(null);
			}
			return;
		}
		if (type == SpellCardType.TIMEOUT_SPELL && proxy.isCertifiedCard()
				&& (reason == DanmakuProxyEntity.EndReason.TIMEOUT
				|| reason == DanmakuProxyEntity.EndReason.PLAYER_CANCEL
				|| reason == DanmakuProxyEntity.EndReason.SPELL_BREAK)) {
			var capability = GrazeCapability.HOLDER.get(sp);
			String cardKey = proxy.cardKey();
			if (cardKey == null || cardKey.isBlank() || capability.isSpellCardUnavailable(cardKey)) return;
			// Lock first: resource-change listeners may re-enter settlement.
			capability.disableSpellCardForCombat(cardKey);
			if (capability.getBomb() > 0) dev.xkmc.youkaishomecoming.compat.stg.YHStgApi.addBomb(sp, -1);
		}
	}

	public static void removeSpellBar(ServerPlayer sp) {
		get(sp).endSpellBar(sp);
	}

	/**
	 * A miss while the spell bar is up: apply its actual danmaku damage and break
	 * (interrupt) the spell when the current health chain reaches zero. Damage is
	 * capped at the current segment so it cannot spill into a newly entered phase.
	 * Returns the authoritative STG hit result, or null when no spell bar was active.
	 */
	@Nullable
	public static GrazeCapability.HitType consumeSpellBarHit(ServerPlayer sp, @Nullable LivingEntity source,
			float damage) {
		return consumeSpellBarHit(sp, source, damage, false);
	}

	@Nullable
	public static GrazeCapability.HitType consumeSpellBarHit(ServerPlayer sp, @Nullable LivingEntity source,
			float damage, boolean playerSpellProjectile) {
		var data = get(sp);
		if (data.spellBarMax <= 0) {
			return null;
		}
		DanmakuProxyEntity proxy = data.proxies.stream()
				.filter(SpellContainer::isActiveSpellCardProxy).findFirst().orElse(null);
		if (proxy != null && proxy.isExSpell() && playerSpellProjectile
				&& source instanceof ServerPlayer) {
			// EX protects only this spell-health bar. Returning null lets the same
			// contact continue into the target player's ordinary LIFE handling.
			return null;
		}
		SpellProgressSnapshot before = proxy == null ? SpellProgressSnapshot.NONE
				: SpellProgressSnapshot.fromTotalRemaining(
						proxy.getSpellRuntime(), data.displayedSpellBarValue());
		float appliedDamage = Float.isFinite(damage) ? Math.max(0, damage) : 0;
		float segmentHealth = data.spellBarValue;
		if (before.active()) {
			int futureHealth = before.totalRemainingHealth() - before.health();
			segmentHealth = Math.max(0, Math.min(before.health(), data.spellBarValue - futureHealth));
			appliedDamage = Math.min(appliedDamage, segmentHealth);
		}
		data.spellBarValue = Math.max(0, data.spellBarValue - appliedDamage);
		boolean survival = proxy != null && proxy.isCertifiedCard() && proxy.cardType() == SpellCardType.TIMEOUT_SPELL;
		if (before.active() && segmentHealth > 0 && appliedDamage >= segmentHealth && proxy != null
				&& proxy.getSpellRuntime() != null) {
			// A failed transition cannot leave the unused HP of later segments protecting the player.
			if (survival || !proxy.getSpellRuntime().triggerSpellHealthBreak(proxy)) data.spellBarValue = 0;
		}
		if (data.spellBarValue <= 0) {
			String cardKey = data.spellBarCardKey;
			data.endSpellBar(sp);
			SpellCardType type = proxy == null ? SpellCardType.NORMAL : proxy.cardType();
			breakActiveSpell(sp);
			if (survival) return GrazeCapability.HitType.BOMB;
			if (type == SpellCardType.LAST_SPELL) {
				GrazeCapability.HOLDER.get(sp).defeat(source);
				return GrazeCapability.HitType.LAST;
			}
			return GrazeCapability.HOLDER.get(sp).breakSpellCardForCombat(cardKey, source);
		}
		data.syncPlayerSpellStatus(sp);
		return GrazeCapability.HitType.LIFE;
	}

	/** Interrupt the currently released spell card (erases its danmaku). */
	public static void breakActiveSpell(ServerPlayer sp) {
		var data = get(sp);
		for (var proxy : List.copyOf(data.proxies)) {
			if (isActiveSpellCardProxy(proxy)) {
				proxy.eraseAllDanmaku(null);
				proxy.cleanup(DanmakuProxyEntity.EndReason.SPELL_BREAK);
			}
		}
		data.proxies.removeIf(DanmakuProxyEntity::isRemoved);
		data.syncPlayerSpellStatus(sp);
		DanmakuManager.flushErases();
	}

	private float spellBarValue;
	private int spellBarMax;
	@Nullable
	private String spellBarCardKey;
	@Nullable
	private Component spellBarName;
	@Nullable
	private String activeSpellCardKey;

	private void setActiveSpellCardKey(Player player, @Nullable String cardKey) {
		activeSpellCardKey = cardKey;
		GrazeCapability.HOLDER.get(player).setActiveSpellCardKey(cardKey);
	}
	@SerialClass.SerialField
	@Nullable
	private String requiredSpellCardKey;
	@Nullable
	private String requiredNonSpellCardKey;
	@Nullable
	private ServerBossEvent ownSpellBossEvent;
	@Nullable
	private ServerBossEvent opponentSpellBossEvent;

	private void endSpellBar(Player player) {
		spellBarValue = 0;
		spellBarMax = 0;
		spellBarCardKey = null;
		spellBarName = null;
		if (player instanceof ServerPlayer sp) {
			syncPlayerSpellStatus(sp);
		} else {
			clearSpellBossBars();
		}
	}

	private int displayedSpellBarValue() {
		if (!Float.isFinite(spellBarValue) || spellBarValue <= 0) return 0;
		return (int) Math.min(Integer.MAX_VALUE, Math.ceil(spellBarValue));
	}

	private void syncPlayerSpellStatus(ServerPlayer sp) {
		var proxy = proxies.stream().filter(SpellContainer::isActiveSpellCardProxy).findFirst().orElse(null);
		var cap = GrazeCapability.HOLDER.get(sp);
		ActiveSpellStatus status = activeSpellStatus(sp);
		cap.setPlayerSpellStatus(new GrazeCapability.SpellProgressStatus(
				status.health(), status.maxHealth(), status.elapsedTicks(), status.durationTicks(),
				status.completedHealth(), status.healthSegments()));
		syncSpellBossBars(sp, proxy);
		cap.sync();
	}

	private void syncSpellBossBars(ServerPlayer sp, @Nullable DanmakuProxyEntity proxy) {
		if (spellBarMax <= 0 || proxy == null) {
			clearSpellBossBars();
			return;
		}
		if (ownSpellBossEvent == null) {
			ownSpellBossEvent = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.BLUE,
					BossEvent.BossBarOverlay.PROGRESS);
		}
		if (opponentSpellBossEvent == null) {
			opponentSpellBossEvent = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.RED,
					BossEvent.BossBarOverlay.PROGRESS);
		}

		float progress = Math.max(0, Math.min(1, spellBarValue / (float) spellBarMax));
		Component name = spellBossBarName(sp, proxy);
		ownSpellBossEvent.setProgress(progress);
		opponentSpellBossEvent.setProgress(progress);
		ownSpellBossEvent.setName(name);
		opponentSpellBossEvent.setName(name);
		ownSpellBossEvent.setColor(SpellProgressColor.bossBarColor(sp, BossEvent.BossBarColor.BLUE));
		opponentSpellBossEvent.setColor(SpellProgressColor.bossBarColor(sp, BossEvent.BossBarColor.RED));
		ownSpellBossEvent.setVisible(true);
		opponentSpellBossEvent.setVisible(true);
		ownSpellBossEvent.addPlayer(sp);

		Set<ServerPlayer> opponents = new HashSet<>();
		for (LivingEntity entity : GrazeCapability.HOLDER.get(sp).snapshotOpponents().entities()) {
			if (entity instanceof ServerPlayer opponent && opponent != sp) {
				opponents.add(opponent);
			}
		}
		for (ServerPlayer viewer : List.copyOf(opponentSpellBossEvent.getPlayers())) {
			if (!opponents.contains(viewer)) opponentSpellBossEvent.removePlayer(viewer);
		}
		for (ServerPlayer opponent : opponents) {
			opponentSpellBossEvent.addPlayer(opponent);
		}
	}

	private Component spellBossBarName(ServerPlayer sp, DanmakuProxyEntity proxy) {
		Component name = Component.empty().append(sp.getDisplayName());
		var runtime = proxy.getSpellRuntime();
		Component currentSpellName = runtime == null ? spellBarName : runtime.getDefinition().display.displayName();
		if (currentSpellName != null) {
			name = Component.empty().append(name).append(Component.literal(" - ")).append(currentSpellName);
		}
		int duration = proxy.spellDurationTicks();
		if (duration <= 0) return name;
		int remainingTicks = Math.max(0, duration - proxy.spellElapsedTicks());
		int remainingSeconds = (remainingTicks + 19) / 20;
		return Component.empty().append(name).append(Component.literal(
				"  " + remainingSeconds + "s").withStyle(ChatFormatting.AQUA));
	}

	private void clearSpellBossBars() {
		if (ownSpellBossEvent != null) ownSpellBossEvent.setVisible(false);
		if (opponentSpellBossEvent != null) opponentSpellBossEvent.setVisible(false);
		if (ownSpellBossEvent != null) ownSpellBossEvent.removeAllPlayers();
		if (opponentSpellBossEvent != null) opponentSpellBossEvent.removeAllPlayers();
	}

	public static void castSpell(ServerPlayer sp, Supplier<? extends ItemSpell> sup,
			@Nullable LivingEntity target, @Nullable String cardKey) {
		tryCastSpell(sp, sup, target, cardKey);
	}

	public static boolean tryCastSpell(ServerPlayer sp, Supplier<? extends ItemSpell> sup,
			@Nullable LivingEntity target, @Nullable String cardKey) {
		if (!SpellPermissionService.canCast(sp)) return false;
		ItemSpell spell = sup.get();
		spell.start(sp, target);
		SpellContainer data = get(sp);
		data.spells.add(spell);
		data.setActiveSpellCardKey(sp, cardKey);
		return true;
	}

	@SerialClass.SerialField
	private final List<ItemSpell> spells = new LinkedList<>();

	private final List<SimplifiedProjectile> cache = new LinkedList<>();
	private final List<SimplifiedProjectile> combatItemCache = new LinkedList<>();
	private final List<SimplifiedProjectile> ambientItemCache = new LinkedList<>();

	private final List<DanmakuProxyEntity> proxies = new ArrayList<>();

	private void clearSpellState(ServerPlayer sp, DanmakuProxyEntity.EndReason reason) {
		for (var spell : spells) {
			erase(spell.cache);
		}
		erase(cache);
		for (var proxy : List.copyOf(proxies)) {
			if (!proxy.isRemoved()) proxy.cleanup(reason);
		}
		spells.clear();
		proxies.clear();
		setActiveSpellCardKey(sp, null);
		requiredSpellCardKey = null;
		requiredNonSpellCardKey = null;
		endSpellBar(sp);
	}

	private void clearActiveSpellCardState(ServerPlayer sp, DanmakuProxyEntity.EndReason reason) {
		for (var spell : spells) erase(spell.cache);
		erase(cache);
		for (var proxy : List.copyOf(proxies)) {
			if (isActiveSpellCardProxy(proxy)) proxy.cleanup(reason);
		}
		spells.clear();
		proxies.removeIf(DanmakuProxyEntity::isRemoved);
		setActiveSpellCardKey(sp, null);
		requiredSpellCardKey = null;
		endSpellBar(sp);
	}

	private static boolean isActiveSpellCardProxy(DanmakuProxyEntity proxy) {
		return proxy != null && !proxy.isRemoved() && proxy.cardType() != SpellCardType.NON_SPELL;
	}

	private static void erase(List<SimplifiedProjectile> projectiles) {
		for (var projectile : projectiles) {
			projectile.markErased(true);
		}
		projectiles.clear();
	}

	@Override
	public boolean tick(Player player) {
		if (player instanceof ServerPlayer sp) {
			if (requiredSpellCardKey != null && !GrazeHelper.hasSpellSourceCard(sp, requiredSpellCardKey)) {
				forceCloseActiveSpell(sp, requiredSpellCardKey);
				requiredSpellCardKey = null;
			}
			if (requiredNonSpellCardKey != null && !GrazeHelper.hasSpellSourceCard(sp, requiredNonSpellCardKey)) {
				clearActiveNonSpell(sp);
			}
		}
		if (player instanceof ServerPlayer sp && !SpellPermissionService.canCast(sp)
				&& (!spells.isEmpty() || !proxies.isEmpty())) {
			clearSpellState(sp, DanmakuProxyEntity.EndReason.EXTERNAL_ABORT);
		}
		var itr = spells.iterator();
		while (itr.hasNext()) {
			var spell = itr.next();
			boolean remove = spell.tick(player);
			if (remove) {
				itr.remove();
				cache.addAll(spell.cache);
			}
		}
		cache.removeIf(e -> !e.isValid());
		combatItemCache.removeIf(e -> !e.isValid());
		ambientItemCache.removeIf(e -> !e.isValid());
		proxies.removeIf(DanmakuProxyEntity::isRemoved);
		if (spells.isEmpty() && proxies.stream().noneMatch(SpellContainer::isActiveSpellCardProxy)) {
			setActiveSpellCardKey(player, null);
			requiredSpellCardKey = null;
		}
		if (proxies.stream().noneMatch(proxy -> proxy.isGenerating()
				&& proxy.cardType() == SpellCardType.NON_SPELL) && player instanceof ServerPlayer sp) {
			GrazeCapability.HOLDER.get(sp).clearActiveNonSpellCard();
			requiredNonSpellCardKey = null;
		}
		if (proxies.stream().noneMatch(SpellContainer::isActiveSpellCardProxy) && spellBarMax > 0) {
			// spell ended naturally: drop the bar
			endSpellBar(player);
			lockPos = null;
		}
		return spells.isEmpty() && cache.isEmpty() && combatItemCache.isEmpty() &&
				ambientItemCache.isEmpty() && proxies.isEmpty();
	}

	private record Provider() implements TokenProvider<SpellContainer, Provider>, Context {

		@Override
		public SpellContainer getData(Provider provider) {
			return new SpellContainer();
		}

		@Override
		public TokenKey<SpellContainer> getKey() {
			return SPELL;
		}
	}

}
