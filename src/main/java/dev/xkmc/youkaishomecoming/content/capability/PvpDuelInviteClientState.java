package dev.xkmc.youkaishomecoming.content.capability;

import net.minecraft.client.Minecraft;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlClient;

import java.util.UUID;

public final class PvpDuelInviteClientState {
	private static UUID opponent;

	private PvpDuelInviteClientState() {
	}

	public static void set(UUID id, String displayName, boolean recipient, boolean active) {
		if (!active) {
			if (id.equals(opponent)) clear();
			return;
		}
		opponent = id;
		if (recipient && Minecraft.getInstance().player != null) {
			var hint = ClassicControlClient.duelConfirmHint(displayName);
			Minecraft.getInstance().player.displayClientMessage(hint, false);
			Minecraft.getInstance().player.displayClientMessage(hint, true);
		}
	}

	public static boolean isOpponent(UUID id) {
		return opponent != null && opponent.equals(id);
	}

	public static void clear() {
		opponent = null;
	}
}
