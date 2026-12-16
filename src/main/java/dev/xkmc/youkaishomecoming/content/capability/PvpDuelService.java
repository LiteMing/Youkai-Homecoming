package dev.xkmc.youkaishomecoming.content.capability;

import dev.xkmc.youkaishomecoming.content.item.danmaku.ISpellItem;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellPermissionService;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationManager;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;

/** Server-owned, memory-only confirmation. Each player can belong to one pending pair. */
@Mod.EventBusSubscriber(modid = YoukaisHomecoming.MODID)
public final class PvpDuelService {

	private static final Map<UUID, Invitation> PENDING = new HashMap<>();

	private record Invitation(ServerPlayer sender, ServerPlayer recipient, ServerLevel level, long expiresAt) {
	}

	private PvpDuelService() {
	}

	private static boolean validPair(Player a, Player b) {
		return a != b && a.level() == b.level() && a.isAlive() && b.isAlive()
				&& !a.isSpectator() && !b.isSpectator() && !a.isAlliedTo(b) && !b.isAlliedTo(a)
				&& a.canHarmPlayer(b) && b.canHarmPlayer(a)
				&& GrazeHelper.canReceiveDanmaku(a) && GrazeHelper.canReceiveDanmaku(b);
	}

	/** An existing mutual duel or two explicit combat toggles authorize fast PvP. */
	public static boolean canFight(Player a, Player b) {
		if (!validPair(a, b)) return false;
		if (CertificationManager.INSTANCE.isOccupyingCombat(a)
				|| CertificationManager.INSTANCE.isOccupyingCombat(b)) return false;
		var ac = GrazeCapability.HOLDER.get(a);
		var bc = GrazeCapability.HOLDER.get(b);
		if (ac.isCertificationCombat() || bc.isCertificationCombat()) return false;
		return ac.hasPlayerOpponent(b.getUUID()) && bc.hasPlayerOpponent(a.getUUID())
				|| ac.isForcedDanmakuCombat() && bc.isForcedDanmakuCombat();
	}

	private static boolean canConfirm(ServerPlayer player) {
		var trial = CertificationManager.INSTANCE.getActiveTrial(player);
		return player.isAlive() && !player.isSpectator() && GrazeHelper.canReceiveDanmaku(player)
				&& SpellPermissionService.canCast(player)
				&& GrazeHelper.hasCombatCard(player)
				&& !GrazeHelper.forbidDanmaku(player) && (trial == null || !trial.occupiesCombat());
	}

	/** Consumes the use when confirmation is needed, without casting, payment or cooldown. */
	static boolean handleCardUse(ServerPlayer player, ServerPlayer target) {
		if (canFight(player, target)) return false;
		if (!validPair(player, target) || !withinRange(player, target)
				|| !canConfirm(player) || !canConfirm(target)) {
			player.displayClientMessage(YHLangData.PVP_DUEL_UNAVAILABLE.get(), true);
			return true;
		}
		Invitation current = PENDING.get(player.getUUID());
		if (current != null) {
			if (!isValid(current)) {
				remove(current, true);
			} else if (current.sender() == target && current.recipient() == player) {
				accept(current);
				return true;
			} else {
				player.displayClientMessage(YHLangData.PVP_DUEL_BUSY.get(), true);
				return true;
			}
		}
		if (PENDING.containsKey(target.getUUID())) {
			player.displayClientMessage(YHLangData.PVP_DUEL_BUSY.get(), true);
			return true;
		}
		Invitation invitation = new Invitation(player, target, player.serverLevel(),
				player.level().getGameTime() + YHModConfig.COMMON.pvpDuelInviteTicks.get());
		PENDING.put(player.getUUID(), invitation);
		PENDING.put(target.getUUID(), invitation);
		sync(invitation, true);
		player.displayClientMessage(YHLangData.PVP_DUEL_SENT.get(target.getDisplayName()), false);
		target.displayClientMessage(YHLangData.PVP_DUEL_RECEIVED.get(player.getDisplayName()), false);
		target.playNotifySound(SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1, 1.2f);
		return true;
	}

	/** A pending invitation takes priority over toggling combat, even for an already-ready recipient. */
	public static boolean handleCombatToggle(ServerPlayer player) {
		Invitation invitation = PENDING.get(player.getUUID());
		if (invitation == null) return false;
		if (!isValid(invitation)) {
			remove(invitation, true);
			return true;
		}
		if (invitation.recipient() == player) {
			accept(invitation);
			return true;
		}
		// The sender may still explicitly toggle readiness; doing so is not acceptance by the recipient.
		return false;
	}

	private static void accept(Invitation invitation) {
		if (!isValid(invitation)) {
			remove(invitation, true);
			return;
		}
		remove(invitation, false);
		var a = GrazeCapability.HOLDER.get(invitation.sender());
		var b = GrazeCapability.HOLDER.get(invitation.recipient());
		a.setForcedDanmakuCombat(true, false);
		b.setForcedDanmakuCombat(true, false);
		GrazeHelper.enterPvpSpellDuel(invitation.sender(), invitation.recipient());
		for (ServerPlayer player : new ServerPlayer[]{invitation.sender(), invitation.recipient()}) {
			Player opponent = player == invitation.sender() ? invitation.recipient() : invitation.sender();
			player.displayClientMessage(YHLangData.PVP_DUEL_STARTED.get(opponent.getDisplayName()), false);
			player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
		}
	}

	private static boolean withinRange(Player a, Player b) {
		double range = YHModConfig.COMMON.pvpDuelInviteRange.get();
		return a.distanceToSqr(b) <= range * range;
	}

	private static boolean isValid(Invitation invitation) {
		return invitation.sender().level() == invitation.level()
				&& invitation.recipient().level() == invitation.level()
				&& invitation.level().getGameTime() < invitation.expiresAt()
				&& validPair(invitation.sender(), invitation.recipient())
				&& withinRange(invitation.sender(), invitation.recipient())
				&& canConfirm(invitation.sender()) && canConfirm(invitation.recipient());
	}

	public static void clear(Player player) {
		Invitation invitation = PENDING.get(player.getUUID());
		if (invitation != null) remove(invitation, true);
	}

	private static void remove(Invitation invitation, boolean cancelled) {
		PENDING.remove(invitation.sender().getUUID(), invitation);
		PENDING.remove(invitation.recipient().getUUID(), invitation);
		sync(invitation, false);
		if (cancelled) {
			invitation.sender().displayClientMessage(YHLangData.PVP_DUEL_CANCELLED.get(), true);
			invitation.recipient().displayClientMessage(YHLangData.PVP_DUEL_CANCELLED.get(), true);
		}
	}

	private static void sync(Invitation invitation, boolean active) {
		YoukaisHomecoming.HANDLER.toClientPlayer(new PvpDuelInviteToClient(
				invitation.recipient().getUUID(), invitation.recipient().getDisplayName().getString(), false, active),
				invitation.sender());
		YoukaisHomecoming.HANDLER.toClientPlayer(new PvpDuelInviteToClient(
				invitation.sender().getUUID(), invitation.sender().getDisplayName().getString(), true, active),
				invitation.recipient());
	}

	@SubscribeEvent
	public static void tick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
		for (Invitation invitation : new HashSet<>(PENDING.values())) {
			if (!isValid(invitation)) remove(invitation, true);
		}
	}

	/** Entity clicks use the same card entry as distant aim; consume once on both sides. */
	@SubscribeEvent
	public static void interact(PlayerInteractEvent.EntityInteract event) {
		if (event.getTarget() instanceof LivingEntity target && !event.getEntity().isShiftKeyDown()
				&& event.getItemStack().getItem() instanceof ISpellItem spell
				&& GrazeHelper.isSpellStack(event.getItemStack())) {
			// This path precedes vanilla useItem(), so retain its cooldown gate.
			if (!event.getEntity().getCooldowns().isOnCooldown(event.getItemStack().getItem())) {
				spell.useOnEntity(event.getEntity(), event.getHand(), target);
			}
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
		}
	}

	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { clear(event.getEntity()); }

	@SubscribeEvent
	public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) { clear(event.getEntity()); }

	@SubscribeEvent
	public static void death(LivingDeathEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) clear(player);
	}

	@SubscribeEvent
	public static void stopping(ServerStoppingEvent event) { PENDING.clear(); }
}
