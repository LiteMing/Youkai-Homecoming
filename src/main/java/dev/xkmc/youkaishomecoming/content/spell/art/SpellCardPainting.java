package dev.xkmc.youkaishomecoming.content.spell.art;

import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellStorage;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = YoukaisHomecoming.MODID)
public final class SpellCardPainting {

	private static final int SESSION_TICKS = 20 * 60 * 30;
	private static final Map<UUID, Session> SESSIONS = new HashMap<>();

	private SpellCardPainting() {
	}

	public static void open(ServerPlayer player, ItemStack brush) {
		ItemStack card = player.getOffhandItem();
		if (!(card.getItem() instanceof DynamicSpellItem)) {
			message(player, "hold_card");
			return;
		}
		UUID token = UUID.randomUUID();
		SESSIONS.put(player.getUUID(), new Session(token, brush, card, player.level(),
				player.server.overworld().getGameTime() + SESSION_TICKS));
		byte[] pixels = SpellCardArt.pixels(card);
		String hash = DynamicSpellItem.getCardFaceHash(card);
		byte[] photo = pixels.length != SpellCardArt.PIXEL_BYTES && hash.matches("[0-9a-f]{64}")
				? CertifiedSpellStorage.loadSnapshot(player.server, hash, SpellCardArt.MAX_PHOTO_BYTES) : null;
		YoukaisHomecoming.HANDLER.toClientPlayer(new OpenCardPaintingToClient(token,
				SpellCardArt.isCardPhoto(photo) ? photo : new byte[0]), player);
	}

	public static void finish(ServerPlayer player, UUID token, byte[] pixels) {
		Session session = SESSIONS.get(player.getUUID());
		boolean cancel = pixels != null && pixels.length == 0;
		if (session == null || !session.token.equals(token)) {
			if (!cancel) message(player, "expired");
			return;
		}
		SESSIONS.remove(player.getUUID());
		if (cancel) return;
		if (session.expires <= player.server.overworld().getGameTime() || session.level != player.level()
				|| player.getMainHandItem() != session.brush || player.getOffhandItem() != session.card
				|| !player.isAlive() || player.isSpectator()) {
			message(player, "expired");
			return;
		}
		if (!SpellCardArt.bind(session.card, pixels)) {
			message(player, "invalid");
			return;
		}
		player.getInventory().setChanged();
		player.containerMenu.broadcastChanges();
		message(player, "saved");
	}

	private static void message(ServerPlayer player, String key) {
		player.displayClientMessage(Component.translatable("youkaishomecoming.card_paint." + key), true);
	}

	@SubscribeEvent
	public static void tick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || SESSIONS.isEmpty()) return;
		long tick = event.getServer().overworld().getGameTime();
		if (tick % 20 == 0) SESSIONS.values().removeIf(session -> session.expires <= tick);
	}

	@SubscribeEvent
	public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
		SESSIONS.remove(event.getEntity().getUUID());
	}

	@SubscribeEvent
	public static void stop(ServerStoppedEvent event) {
		SESSIONS.clear();
	}

	private record Session(UUID token, ItemStack brush, ItemStack card,
						   Level level, long expires) {
	}
}
