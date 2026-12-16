package dev.xkmc.youkaishomecoming.compat.exposure;

import java.util.UUID;

/** Run without loading either Exposure API or a world. */
public final class PendingPhotoCapturesTest {
	public static void main(String[] args) {
		var pending = new PendingPhotoCaptures();
		var player = UUID.randomUUID();
		var other = UUID.randomUUID();
		var first = new EraseResult();
		first.record("BALL", "red");
		var second = new EraseResult();
		second.record("BALL", "blue");
		pending.remember(player, "first", first);
		pending.remember(other, "first", first);
		pending.remember(player, "second", second);
		if (pending.take(player, "first") != null || pending.take(player, null) != null
				|| pending.take(player, "second") != second || pending.take(player, "second") != null
				|| pending.take(other, "first") != first) throw new AssertionError("wrong or duplicate shot");
		pending.remember(player, "third", second);
		pending.clear(player);
		if (pending.take(player, "third") != null) throw new AssertionError("logout");
		pending.remember(player, "fourth", second);
		pending.remember(player, "empty", new EraseResult());
		if (pending.take(player, "fourth") != null) throw new AssertionError("empty shot retained prior candidates");
		System.out.println("PendingPhotoCapturesTest passed");
	}
}
