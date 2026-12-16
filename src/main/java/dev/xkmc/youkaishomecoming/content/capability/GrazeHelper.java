package dev.xkmc.youkaishomecoming.content.capability;

import dev.xkmc.fastprojectileapi.entity.GrazingEntity;
import dev.xkmc.l2library.util.raytrace.RayTraceUtil;
import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.compat.curios.CuriosManager;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlService;
import dev.xkmc.youkaishomecoming.compat.stg.event.StgCombatEvent;
import dev.xkmc.youkaishomecoming.content.effect.BeatenEffect;
import dev.xkmc.youkaishomecoming.content.entity.UntargetedPlayerSpellHostile;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuHostProxy;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.item.danmaku.ISpellItem;
import dev.xkmc.youkaishomecoming.content.item.danmaku.SpellItemCost;
import dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellValidator;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.events.DanmakuGrazeEvent;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHAttributes;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

public class GrazeHelper {

	public static final int SPELL_TARGET_RANGE = 64;

	public static void graze(Player entity, GrazingEntity e) {
		if (DanmakuProtection.isProtected(entity)) return;
		var graze = GrazeCapability.HOLDER.get(entity);
		if (graze.isInvul()) return;
		if (MinecraftForge.EVENT_BUS.post(new DanmakuGrazeEvent(entity, e)))
			return;
		if (graze.graze() && entity instanceof ServerPlayer sp) {
			YoukaisHomecoming.HANDLER.toClientPlayer(new GrazeToClient().set(0), sp);
		}
	}

	@Nullable
	public static LivingEntity getTarget(Player player) {
		return GrazeCapability.HOLDER.get(player).findAny(player).orElse(null);
	}

	@Nullable
	public static LivingEntity getAimedSpellTarget(Player player) {
		if (player.level().isClientSide()) {
			return dev.xkmc.youkaishomecoming.content.client.SpellTargetHighlightClient.findAimedTarget(player);
		}
		var hit = RayTraceUtil.rayTraceEntity(player, SPELL_TARGET_RANGE,
				e -> e != player && e instanceof LivingEntity living && e.isAlive() && e.isPickable()
						&& !e.isSpectator() && canAimSpellAt(player, living));
		return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
	}

	/** Right-click intent is distinct from automatic Bomb and script casts. */
	public static boolean handleSpellTargetUse(Player player, ItemStack stack, @Nullable LivingEntity clickedTarget) {
		if (!(player instanceof ServerPlayer sp) || !isSpellStack(stack)) return false;
		var cap = GrazeCapability.HOLDER.get(sp);
		if (cap.isNonSpellActive(spellCardKey(stack))) return false;
		LivingEntity aimed = ClassicControlService.getPlayerLockTarget(sp);
		if (aimed == null) aimed = clickedTarget != null ? clickedTarget : getAimedSpellTarget(sp);
		if (aimed instanceof ServerPlayer opponent) return PvpDuelService.handleCardUse(sp, opponent);
		if (aimed != null && dev.xkmc.youkaishomecoming.content.spell.analysis.SpellPermissionService.canCast(sp)
				&& !forbidDanmaku(sp)) cap.selectDanmakuTarget(aimed);
		return false;
	}

	@Nullable
	public static LivingEntity resolveSpellTarget(Player player) {
		return resolveSpellTarget(player, false);
	}

	@Nullable
	public static LivingEntity resolveSpellTarget(Player player, boolean nonSpell) {
		var aim = selectSpellTarget(player);
		aim.beginSession(player, nonSpell);
		return aim.target();
	}

	/** Selecting a target must not start combat until the proxy actually joins the world. */
	public record SpellAim(@Nullable LivingEntity target, boolean startSession) {
		/** Quote the first targeted cast without publishing a session before payment. */
		public SpellCostContext paymentContext(ServerPlayer player) {
			if (GrazeCapability.HOLDER.get(player).isInDanmakuCombat()) return SpellCostContext.SPELL_CAST_STG;
			if (!startSession || target == null || !canReceiveDanmaku(player)) return SpellCostContext.SPELL_CAST_NON_STG;
			boolean entering = target instanceof Player opponent
					? PvpDuelService.canFight(player, opponent)
					: target instanceof YoukaiEntity && canReceiveDanmaku(target) && !isManualCombatMode();
			return entering ? SpellCostContext.SPELL_CAST_STG : SpellCostContext.SPELL_CAST_NON_STG;
		}

		public void beginSession(Player player, boolean nonSpell) {
			if (startSession && target != null) addSession(player, target, nonSpell
					? StgCombatEvent.StartCause.NON_SPELL_TARGET : StgCombatEvent.StartCause.SPELL_TARGET);
		}
	}

	public static SpellAim selectSpellTarget(Player player) {
		LivingEntity locked = ClassicControlService.getSpellAimTarget(player);
		if (locked != null && isValidPlayerSpellTarget(player, locked)) {
			return new SpellAim(locked, true);
		}
		LivingEntity target = getAimedSpellTarget(player);
		if (isValidPlayerSpellTarget(player, target)) {
			if (target instanceof Player opponent && !PvpDuelService.canFight(player, opponent)) return new SpellAim(null, false);
			return new SpellAim(target, true);
		}
		target = getTarget(player);
		if (!isValidPlayerSpellTarget(player, target)) return new SpellAim(null, false);
		return new SpellAim(target instanceof Player opponent && !PvpDuelService.canFight(player, opponent) ? null : target, false);
	}

	public static boolean isValidPlayerSpellTarget(Player player, @Nullable LivingEntity target) {
		if (dev.xkmc.youkaishomecoming.content.spell.certification.CertificationContactGateway.blocksContact(player, target)) return false;
		if (target == null || target == player || !target.isAlive() || target.level() != player.level()
				|| player.isAlliedTo(target) || !canAimSpellAt(player, target)) {
			return false;
		}
		if (target instanceof ShooterEntity shooter) {
			var owner = shooter.getOwner();
			return owner == null || !player.isAlliedTo(owner);
		}
		if (target instanceof YoukaiEntity || target instanceof Player) {
			return true;
		}
		if (GrazeCapability.HOLDER.get(player).isSelectedDanmakuTarget(target)) return true;
		if (target instanceof Enemy) {
			return true;
		}
		return target instanceof Mob mob && mob.getTarget() == player;
	}

	public static boolean isForbiddenSpellAimTarget(Player player, @Nullable LivingEntity target) {
		if (target instanceof DanmakuHostProxy) return true;
		if (!(target instanceof ShooterEntity shooter)) return false;
		var owner = shooter.getOwner();
		if (owner instanceof DanmakuHostProxy proxy) return proxy.isOwnedBy(player);
		return owner == player;
	}

	public static boolean canAimSpellAt(Player player, LivingEntity target) {
		return !isForbiddenSpellAimTarget(player, target) && canReceiveDanmaku(target);
	}

	/**
	 * Static combat category used by untargeted player spells. Order matters:
	 * Marked small fairies are combat targets, other YH characters stay neutral, and the
	 * vanilla Enemy marker wins over NeutralMob (Endermen and zombified piglins).
	 */
	public static PlayerDanmakuPolicy.TargetDisposition classifyPlayerSpellTarget(Class<?> targetClass,
			boolean playerHasTeam) {
		return PlayerDanmakuPolicy.classifyTarget(
				Player.class.isAssignableFrom(targetClass), playerHasTeam,
				UntargetedPlayerSpellHostile.class.isAssignableFrom(targetClass),
				YoukaiEntity.class.isAssignableFrom(targetClass),
				Enemy.class.isAssignableFrom(targetClass),
				NeutralMob.class.isAssignableFrom(targetClass));
	}

	public static boolean canReceiveDanmaku(Player player) {
		return canReceiveDanmaku((LivingEntity) player);
	}

	public static boolean canReceiveDanmaku(LivingEntity entity) {
		return PlayerDanmakuPolicy.canReceiveDanmaku(entity.hasEffect(YHEffects.BEATEN.get()));
	}

	/** True when an untargeted spell may hit this candidate right now. */
	public static boolean isUntargetedPlayerSpellTarget(Player player, @Nullable LivingEntity target) {
		if (target == null || target == player || !target.isAlive() || target.level() != player.level()
				|| player.isAlliedTo(target) || !canReceiveDanmaku(target)) {
			return false;
		}
		if (target instanceof Player opponent) return PvpDuelService.canFight(player, opponent);
		if (GrazeCapability.HOLDER.get(player).isSelectedDanmakuTarget(target)) return true;
		if (target instanceof ShooterEntity shooter) {
			var owner = shooter.getOwner();
			return owner != player && (owner == null || !player.isAlliedTo(owner));
		}
		PlayerDanmakuPolicy.TargetDisposition disposition = classifyPlayerSpellTarget(
				target.getClass(), target instanceof Player candidate && candidate.getTeam() != null);
		boolean engaged = target instanceof YoukaiEntity youkai
				&& (GrazeCapability.HOLDER.get(player).isInSession(youkai.getUUID())
				|| youkai.targets.contains(player));
		if (!engaged && target instanceof Mob mob) {
			engaged = mob.getTarget() == player;
		}
		return PlayerDanmakuPolicy.isUntargetedTarget(disposition, engaged);
	}

	public static Vec3 getAimDirection(Player player) {
		return RayTraceUtil.getRayTerm(Vec3.ZERO, player.getXRot(), player.getYRot(), 1);
	}

	public static Vec3 getAimTarget(Player player, Vec3 origin) {
		LivingEntity locked = ClassicControlService.getSpellAimTarget(player);
		if (locked != null) return locked.getEyePosition();
		return origin.add(getAimDirection(player).scale(SPELL_TARGET_RANGE));
	}

	public static boolean isManualCombatMode() {
		return YHModConfig.COMMON.manualDanmakuCombat.get();
	}

	public static boolean hasSpellCard(Player player) {
		return !findSpellItem(player, stack -> isAvailableSpellStack(player, stack, true)).isEmpty();
	}

	/** One entry/retention rule for ordinary combat and PvP confirmation. */
	public static boolean hasCombatCard(Player player) {
		return hasSpellCard(player) || !findNonSpell(player).isEmpty();
	}

	public static boolean isSpellStack(ItemStack stack) {
		return !stack.isEmpty() && stack.getItem() instanceof ISpellItem spell && spell.isCastReady(stack);
	}

	/**
	 * Manual combat toggle shared by spell-card interaction and the client shortcut.
	 * Requires a usable spell card or non-spell when entering in manual mode.
	 * Entry does not pre-charge or require the out-of-combat XP cast cost.
	 * Exit clears combat state without wiping life/bomb/power.
	 */
	public static boolean tryToggleManualCombat(Player player) {
		if (player.level().isClientSide()) return false;
		if (!(player instanceof ServerPlayer sp)) return false;
		if (PvpDuelService.handleCombatToggle(sp)) return true;
		if (!isManualCombatMode() && !GrazeCapability.HOLDER.get(sp).isForcedDanmakuCombat()) return false;
		if (forbidDanmaku(sp)) {
			return false;
		}
		var trial = dev.xkmc.youkaishomecoming.content.spell.certification.CertificationManager.INSTANCE
				.getActiveTrial(sp);
		if (trial != null && trial.occupiesCombat()) {
			return false;
		}
		var cap = GrazeCapability.HOLDER.get(sp);
		if (cap.isInDanmakuCombat()) {
			cap.clearCombatState(true);
			sp.displayClientMessage(YHLangData.STG_EXIT.get(), true);
			return true;
		}
		if (!hasCombatCard(sp)) {
			sp.displayClientMessage(YHLangData.STG_NEED_SPELL.get(), true);
			return false;
		}
		cap.setForcedDanmakuCombat(true, false);
		cap.sync();
		sp.displayClientMessage(YHLangData.STG_ENTER.get(), true);
		return true;
	}

	public static void addSession(Player player, LivingEntity target) {
		addSession(player, target, StgCombatEvent.StartCause.UNSPECIFIED);
	}

	private static void addSession(Player player, LivingEntity target, StgCombatEvent.StartCause cause) {
		if (player.level().isClientSide()) return;
		if (!canReceiveDanmaku(player)) return;
		var cap = GrazeCapability.HOLDER.get(player);
		if (target instanceof YoukaiEntity e) {
			if (isManualCombatMode() && !cap.isInDanmakuCombat()) return;
			if (cap.isInSession(e.getUUID())) return;
			cap.initSession(e, cause);
			return;
		}
		if (target instanceof Player opponent) {
			enterPvpSpellDuel(player, opponent);
		}
	}

	/**
	 * PvP sessions require mutual combat readiness or an accepted invitation.
	 */
	public static void enterPvpSpellDuel(Player attacker, Player opponent) {
		if (attacker.level().isClientSide()) return;
		if (!PvpDuelService.canFight(attacker, opponent)) return;
		var atkCap = GrazeCapability.HOLDER.get(attacker);
		var defCap = GrazeCapability.HOLDER.get(opponent);
		if (atkCap.hasPlayerOpponent(opponent.getUUID()) && defCap.hasPlayerOpponent(attacker.getUUID())) return;
		PvpDuelService.clear(attacker);
		PvpDuelService.clear(opponent);
		atkCap.addPlayerOpponent(opponent);
		defCap.addPlayerOpponent(attacker);
		atkCap.sync();
		defCap.sync();
	}

	public static boolean forbidDanmaku(Player player) {
		var cap = GrazeCapability.HOLDER.get(player);
		if (player.hasEffect(YHEffects.BEATEN.get()) || cap.isInvul() || cap.isWeak()) {
			return true;
		}
		// while releasing a spell card, other danmaku (and other spell cards)
		// cannot be used
		return cap.isPlayerSpellActive() ||
				dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer.hasActiveSpellCard(player);
	}

	/**
	 * Casts the spell card selected with normal item interaction ordering: main
	 * hand, offhand, then inventory slots. No card means no bomb activation.
	 */
	public static boolean tryCastBombSpell(ServerPlayer player) {
		if (forbidDanmaku(player)) return false;
		ItemStack stack = findSpellCardForAutoBomb(player);
		if (!(stack.getItem() instanceof ISpellItem spell)) return false;
		if (player.getCooldowns().isOnCooldown(stack.getItem())) return false;
		// The spell payment router owns Bomb deduction. This keeps duration-based
		// and script-replaced payment providers authoritative and avoids double cost.
		boolean success = spell.castSpell(stack, player, !player.getAbilities().instabuild, true);
		if (success) {
			dev.xkmc.youkaishomecoming.init.YoukaisHomecoming.HANDLER.toClientPlayer(
					new dev.xkmc.youkaishomecoming.content.spell.client.SpellCardActivationToClient(stack), player);
		}
		return success;
	}

	/**
	 * Select a spell card using normal item interaction order, with Curios as an
	 * explicit fallback for script-driven and accessory-held cards.
	 */
	public static ItemStack findSpellCard(Player player) {
		return findSpellItem(player, stack -> isAvailableSpellStack(player, stack, false));
	}

	/** Shared hand/inventory/Curios order for entry, Bomb and non-spell selection. */
	private static ItemStack findSpellItem(Player player, Predicate<ItemStack> predicate) {
		ItemStack mainhand = player.getItemInHand(InteractionHand.MAIN_HAND);
		if (predicate.test(mainhand)) return mainhand;
		ItemStack offhand = player.getItemInHand(InteractionHand.OFF_HAND);
		if (predicate.test(offhand)) return offhand;
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.items.size(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (predicate.test(stack)) return stack;
		}
		return CuriosManager.findFirstSpellItem(player, predicate);
	}

	/**
	 * Selects the card used by an automatic bomb. Last Spells are a terminal
	 * fallback, and must not pre-empt an ordinary card or activate while bombs
	 * remain. The order is otherwise identical to {@link #findSpellCard(Player)}.
	 */
	public static ItemStack findSpellCardForAutoBomb(Player player) {
		ItemStack ordinary = findSpellCard(player, true, false, true);
		if (!ordinary.isEmpty()) return ordinary;
		if (GrazeCapability.HOLDER.get(player).getBomb() > 0) return ItemStack.EMPTY;
		return findSpellCard(player, false, true, true);
	}

	/** Selects the first usable non-spell in the same hand/inventory/Curios order as spell cards. */
	public static ItemStack findNonSpell(Player player) {
		return findSpellItem(player, GrazeHelper::isAvailableNonSpell);
	}

	private static boolean isAvailableNonSpell(ItemStack stack) {
		return isSpellStack(stack) && stack.getItem() instanceof DynamicSpellItem
				&& DynamicSpellItem.isNonSpell(stack);
	}

	private static ItemStack findSpellCard(Player player, boolean excludeLast, boolean onlyLast, boolean skipCooldown) {
		return findSpellItem(player, stack -> {
			boolean last = stack.getItem() instanceof DynamicSpellItem
					&& DynamicSpellItem.getCardType(stack) == dev.xkmc.youkaishomecoming.content.spell.definition.SpellCardType.LAST_SPELL;
			if (excludeLast && last || onlyLast && !last) return false;
			if (skipCooldown && player.getCooldowns().isOnCooldown(stack.getItem())) return false;
			return isAvailableSpellStack(player, stack, false);
		});
	}

	private static boolean isAvailableSpellStack(Player player, ItemStack stack,
			boolean forCombatEntry) {
		if (!isSpellStack(stack)) return false;
		if (stack.getItem() instanceof DynamicSpellItem && DynamicSpellItem.isNonSpell(stack)) return false;
		String cardKey = spellCardKey(stack);
		if (GrazeCapability.HOLDER.get(player).isSpellCardUnavailable(cardKey)) return false;
		// Automatic/passive casts must skip cards that cannot pay their current
		// resource cost, otherwise an earlier red card blocks a later usable card.
		// Client-side rendering performs the same preflight from the synced state;
		// the server remains authoritative for the actual payment and KJS overrides.
		return !(player instanceof ServerPlayer sp) || (forCombatEntry
				? SpellItemCost.canAffordCombatEntry(sp, stack) : SpellItemCost.canAfford(sp, stack));
	}

	public static String spellCardKey(ItemStack stack) {
		String certificateId = CertifiedSpellValidator.getCertificateId(stack);
		if (certificateId != null) return "certificate:" + certificateId;
		if (stack.getItem() instanceof DynamicSpellItem) {
			var spellId = DynamicSpellItem.getSpellId(stack);
			if (spellId != null) return "spell:" + spellId;
		}
		return "item:" + BuiltInRegistries.ITEM.getKey(stack.getItem());
	}

	/** Possession, independent of cooldown, payment or combat availability. */
	public static boolean hasSpellSourceCard(Player player, String cardKey) {
		Predicate<ItemStack> matches = stack -> !stack.isEmpty()
				&& stack.getItem() instanceof ISpellItem && cardKey.equals(spellCardKey(stack));
		var inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (matches.test(inventory.getItem(slot))) return true;
		}
		// Dragging a card between slots still counts as carrying it. Container
		// slots themselves do not: a card deposited in a chest has left the player.
		if (player.containerMenu != null && matches.test(player.containerMenu.getCarried())) return true;
		return !CuriosManager.findFirstSpellItem(player, matches).isEmpty();
	}

	public static boolean tryForceCloseSpell(ServerPlayer player, ItemStack stack) {
		if (!SpellContainer.hasActiveSpell(player)) return false;
		var cap = GrazeCapability.HOLDER.get(player);
		if (cap.isNonSpellActive(spellCardKey(stack))) {
			SpellContainer.clearActiveNonSpell(player);
			cap.clearActiveNonSpellCard();
			return true;
		}
		return SpellContainer.forceCloseActiveSpell(player, spellCardKey(stack));
	}

	/**
	 * Closes the currently enabled non-spell before entering its editor. Editing
	 * is a state boundary: the runtime must not keep executing while its source
	 * definition is being changed, and the single-active-non-spell invariant must
	 * be restored even when a different non-spell is held in hand.
	 */
	public static void closeActiveNonSpellForEditor(ServerPlayer player) {
		var cap = GrazeCapability.HOLDER.get(player);
		if (cap.getActiveNonSpellCardKey() != null || SpellContainer.hasActiveSpell(player)) {
			SpellContainer.clearActiveNonSpell(player);
		}
	}

	public static boolean isPlayerSpellBeingCast(Player player) {
		return GrazeCapability.HOLDER.get(player).isPlayerSpellActive()
				|| SpellContainer.hasActiveSpellCard(player);
	}

	/** Cast a specific card supplied by an integration or script. */
	public static boolean castSpell(ServerPlayer player, ItemStack stack) {
		boolean nonSpell = stack.getItem() instanceof DynamicSpellItem
				&& DynamicSpellItem.isNonSpell(stack);
		if (!nonSpell && forbidSpellCardWithMessage(player)) return false;
		if (!(stack.getItem() instanceof ISpellItem spell)) return false;
		if (player.getCooldowns().isOnCooldown(stack.getItem())) return false;
		boolean success = spell.castSpell(stack, player, !player.getAbilities().instabuild, true);
		if (success) {
			dev.xkmc.youkaishomecoming.init.YoukaisHomecoming.HANDLER.toClientPlayer(
					new dev.xkmc.youkaishomecoming.content.spell.client.SpellCardActivationToClient(stack), player);
		}
		return success;
	}

	/** Cast the first available card using the same selection order as Bomb. */
	public static boolean castSpell(ServerPlayer player) {
		return castSpell(player, findSpellCard(player));
	}

	/** Syncs the active cast immediately and grants duration-bound protection in STG. */
	public static void onPlayerSpellCast(ServerPlayer player) {
		GrazeCapability.HOLDER.get(player).startPlayerSpell();
	}

	/** Called after a card has been activated, before its first projectile tick. */
	public static void notifySpellDeclared(ServerPlayer player, @Nullable LivingEntity target, ItemStack stack) {
		if (!(target instanceof YoukaiEntity youkai)) return;
		var cap = GrazeCapability.HOLDER.get(player);
		if (youkai.level() != player.level() || !cap.isInSession(youkai.getUUID())) return;
		var snap = cap.snapshotOpponents();
		MinecraftForge.EVENT_BUS.post(new StgCombatEvent.SpellDeclared(player, youkai, stack.getHoverName(),
				snap.ids(), snap.entities()));
	}

	/**
	 * Spell-card-only gate used by ISpellItem implementations. Normal danmaku
	 * and laser shots remain available during certification so the player can
	 * break the certification target; bombs and other spell cards do not.
	 */
	public static boolean forbidSpellCardWithMessage(Player player) {
		if (!dev.xkmc.youkaishomecoming.content.spell.analysis.SpellPermissionService.canCastWithMessage(player)) {
			return true;
		}
		if (forbidDanmaku(player)) {
			return true;
		}
		if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
			var trial = dev.xkmc.youkaishomecoming.content.spell.certification.CertificationManager.INSTANCE
					.getActiveTrial(sp);
			if (trial != null && trial.occupiesCombat()) {
				if (trial.isActive()) trial.onPlayerCastsOtherSpell();
				return true;
			}
		}
		return false;
	}

	/** Compatibility wrapper retained for item entry points; intentionally silent. */
	public static boolean forbidDanmakuWithMessage(Player player) {
		return forbidDanmaku(player);
	}

	public static void onDanmakuKill(Player player, YoukaiEntity e) {
		onDanmakuKill(player, e, player.damageSources().playerAttack(player));
	}

	public static void onDanmakuKill(Player player, YoukaiEntity e, DamageSource source) {
		tryDanmakuDefeat(player, e, source);
	}

	public static boolean tryDanmakuDefeat(Player player, YoukaiEntity e, DamageSource source) {
		var cap = GrazeCapability.HOLDER.get(player);
		boolean danmakuVictory = cap.isInSession(e.getUUID());
		var snap = cap.snapshotOpponents();
		if (player instanceof ServerPlayer sp) {
			MinecraftForge.EVENT_BUS.post(new StgCombatEvent.Victory(sp, e, snap.ids(), snap.entities()));
			// Victory before session removal so listeners still see this Youkai in the snapshot.
		}
		boolean wasBeaten = e.isBeaten();
		boolean defeated = danmakuVictory && BeatenEffect.tryApplyDanmakuDefeat(e);
		if (defeated) {
			e.dropDanmakuDefeatLoot(player, source);
		}
		cap.stopSession(e.getUUID(), StgCombatEvent.SessionEndReason.VICTORY);
		if (defeated && !wasBeaten && player instanceof ServerPlayer sp) {
			MinecraftForge.EVENT_BUS.post(new StgCombatEvent.Beaten(sp, e, sp, snap.ids(), snap.entities()));
		}
		return defeated;
	}

	public static int getInitialResource(Player player) {
		return YHModConfig.COMMON.initialResource.get() +
				(int) player.getAttributeValue(YHAttributes.INITIAL_RESOURCE.get());
	}

	public static int getInitialPower(Player player) {
		return YHModConfig.COMMON.initialPower.get() +
				(int) player.getAttributeValue(YHAttributes.INITIAL_POWER.get());
	}

	public static int getMaxPower(Player player) {
		return YHModConfig.COMMON.danmakuMaxPower.get() +
				(int) player.getAttributeValue(YHAttributes.MAX_POWER.get());
	}

	/** Power visible to spell expressions, clamped to this player's effective cap. */
	public static double getEffectivePowerLevel(Player player) {
		return Mth.clamp(GrazeCapability.HOLDER.get(player).getPowerLevel(), 0, Math.max(0, getMaxPower(player)));
	}

	/** Conservative upper bound used when statically analyzing caster_power expressions. */
	public static double getMaximumPowerLevel() {
		return Math.max(0, YHModConfig.COMMON.danmakuMaxPower.get() + YHAttributes.MAX_POWER_BONUS_LIMIT);
	}

	public static double getGrazeEffectiveness(Player player) {
		return YHModConfig.COMMON.grazeEffectiveness.get() +
				player.getAttributeValue(YHAttributes.GRAZE_EFFECTIVENESS.get());
	}

	public static int getMaxResource(Player player) {
		return YHModConfig.COMMON.danmakuMaxResource.get() +
				(int) player.getAttributeValue(YHAttributes.MAX_RESOURCE.get());
	}

	public static float getHitBoxScale(Player player) {
		return (float) Math.max(0, player.getAttributeValue(YHAttributes.HITBOX.get()));
	}

	@SerialClass
	public static class GrazeToClient extends SerialPacketBase {

		@SerialClass.SerialField
		public int type;
		@SerialClass.SerialField
		public int entityId;

		@Override
		public void handle(NetworkEvent.Context context) {
			if (type == 0)
				ClientCapHandler.playGraze();
			else if (type == 1) ClientCapHandler.playMiss();
			else if (type == 2) ClientCapHandler.playLifeLost(entityId);
		}

		public static GrazeToClient lifeLost(Player victim) {
			var packet = new GrazeToClient().set(2);
			packet.entityId = victim.getId();
			return packet;
		}

		public GrazeToClient set(int i) {
			type = i;
			return this;
		}
	}

}
