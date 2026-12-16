package dev.xkmc.youkaishomecoming.compat.exposure;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The two Exposure callbacks must refer to the same player's same exposure. Server thread only. */
final class PendingPhotoCaptures {
	private record Shot(String id, EraseResult result) {}
	private final Map<UUID, Shot> pending = new HashMap<>();

	void remember(UUID player, String id, EraseResult result) {
		if (id == null || id.isBlank() || result.isEmpty()) clear(player);
		else pending.put(player, new Shot(id, result));
	}

	@Nullable
	EraseResult take(UUID player, String id) {
		Shot shot = pending.get(player);
		if (shot == null || !shot.id().equals(id)) return null;
		pending.remove(player);
		return shot.result();
	}

	void clear(UUID player) {
		pending.remove(player);
	}
}
