package dev.xkmc.youkaishomecoming.content.spell.certification.network;

import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationState;
import net.minecraft.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Client-side cache of certification state projections (design doc D12). The
 * client renders the certification HUD / spell circle purely from this cache;
 * it never declares success or failure itself.
 */
public final class CertificationClientHandler {

	public record ClientState(CertificationState state, int elapsedTicks, int targetTicks,
							  int healthTotal, int healthLeft, int segmentMaxHealth,
							  int completedHealth, int[] healthSegments, int receivedTick,
							  @Nullable String failReason) {
		public ClientState {
			healthSegments = healthSegments == null ? new int[0] : healthSegments.clone();
		}

		@Override
		public int[] healthSegments() {
			return healthSegments.clone();
		}

		public boolean active() {
			return state == CertificationState.PREPARE || state == CertificationState.ACTIVE;
		}

		public double progress() {
			return targetTicks <= 0 ? 0 : Math.min(1.0, (double) elapsedTicks / targetTicks);
		}
	}

	private static final Map<Integer, ClientState> STATES = new HashMap<>();
	private static final long TERMINAL_DISPLAY_MILLIS = 5_000;
	@Nullable
	private static ClientState myState;
	private static long successDisplayUntil;
	private static long failureDisplayUntil;

	private CertificationClientHandler() {
	}

	public static void acceptState(int entityId, String state, int elapsedTicks, int targetTicks,
								   int healthTotal, int healthLeft, int segmentMaxHealth,
								   int completedHealth, int[] healthSegments,
								   @Nullable String failReason, boolean mine) {
		CertificationState parsed;
		try {
			parsed = CertificationState.valueOf(state);
		} catch (IllegalArgumentException e) {
			parsed = CertificationState.DRAFT;
		}
		ClientState clientState = new ClientState(parsed, elapsedTicks, targetTicks,
				healthTotal, healthLeft, segmentMaxHealth, completedHealth, healthSegments,
				clientTick(), failReason);
		STATES.put(entityId, clientState);
		if (mine) {
			boolean wasSuccess = myState != null && myState.state() == CertificationState.SUCCESS;
			boolean wasFailure = isFailure(myState == null ? null : myState.state());
			myState = clientState;
			if (parsed == CertificationState.SUCCESS && !wasSuccess) {
				successDisplayUntil = Util.getMillis() + TERMINAL_DISPLAY_MILLIS;
				failureDisplayUntil = 0;
			} else if (isFailure(parsed) && !wasFailure) {
				failureDisplayUntil = Util.getMillis() + TERMINAL_DISPLAY_MILLIS;
				successDisplayUntil = 0;
			} else if (parsed != CertificationState.SUCCESS) {
				successDisplayUntil = 0;
				if (!isFailure(parsed)) failureDisplayUntil = 0;
			}
		}
	}

	private static int clientTick() {
		var player = net.minecraft.client.Minecraft.getInstance().player;
		return player == null ? 0 : player.tickCount;
	}

	/** The author's own certification state (D4: alpha fade disabled while active). */
	@Nullable
	public static ClientState getMyState() {
		return myState;
	}

	/** True while the author's own trial is preparing or active (alpha pinned to 1, D4). */
	public static boolean inMyTrial() {
		return myState != null && myState.active();
	}

	public static boolean shouldShowSuccess() {
		return myState != null && myState.state() == CertificationState.SUCCESS
				&& Util.getMillis() < successDisplayUntil;
	}

	public static boolean shouldShowFailure() {
		return myState != null && isFailure(myState.state())
				&& Util.getMillis() < failureDisplayUntil;
	}

	private static boolean isFailure(@Nullable CertificationState state) {
		return state == CertificationState.FAILED || state == CertificationState.SYSTEM_ERROR;
	}

	@Nullable
	public static ClientState getState(int entityId) {
		return STATES.get(entityId);
	}

	@Nullable
	public static ClientState getStateFor(Level level, Entity entity) {
		return getState(entity.getId());
	}

	public static void clear(int entityId) {
		STATES.remove(entityId);
	}

	// ------------------------------------------------------------ quote cache

	@Nullable
	private static CertificationQuoteToClient pendingQuote;
	private static final java.util.concurrent.atomic.AtomicLong QUOTE_REQUEST_IDS = new java.util.concurrent.atomic.AtomicLong();
	private static String quoteSpellId = "";
	private static long quoteRequestId;
	private static boolean quoteWaiting;
	private static java.util.List<net.minecraft.network.chat.Component> quoteErrors = java.util.List.of();

	public static long beginQuoteRequest(String spellId) {
		clearPendingQuote();
		quoteSpellId = spellId;
		quoteRequestId = QUOTE_REQUEST_IDS.incrementAndGet();
		quoteWaiting = true;
		return quoteRequestId;
	}

	private static boolean matches(String spellId, long requestId) {
		return requestId == quoteRequestId && spellId.equals(quoteSpellId);
	}

	public static void acceptQuoteError(CertificationQuoteErrorToClient error) {
		if (!quoteWaiting || !matches(error.spellId, error.requestId)) return;
		pendingQuote = null;
		quoteWaiting = false;
		quoteErrors = CertificationQuoteErrorToClient.decode(error.details);
	}

	public static java.util.List<net.minecraft.network.chat.Component> quoteErrors() { return quoteErrors; }
	public static boolean quoteWaiting() { return quoteWaiting; }


	public static void acceptQuote(CertificationQuoteToClient quote) {
		if (!quoteWaiting || !matches(quote.spellId, quote.requestId)) return;
		pendingQuote = quote;
		quoteWaiting = false;
		quoteErrors = java.util.List.of();
	}

	@Nullable
	public static CertificationQuoteToClient getPendingQuote() {
		return pendingQuote;
	}

	public static void clearPendingQuote() {
		pendingQuote = null;
		quoteSpellId = "";
		quoteRequestId = QUOTE_REQUEST_IDS.incrementAndGet();
		quoteWaiting = false;
		quoteErrors = java.util.List.of();
	}

	// ------------------------------------------------------------ reward

	private static String lastRewardHash = "";
	private static String lastRewardName = "";

	public static void acceptReward(String definitionHash, String spellName) {
		lastRewardHash = definitionHash;
		lastRewardName = spellName;
	}

	public static String lastRewardHash() {
		return lastRewardHash;
	}

	public static String lastRewardName() {
		return lastRewardName;
	}
}
