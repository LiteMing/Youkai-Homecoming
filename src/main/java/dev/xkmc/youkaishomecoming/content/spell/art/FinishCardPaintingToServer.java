package dev.xkmc.youkaishomecoming.content.spell.art;

import dev.xkmc.l2serial.network.SimplePacketBase;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public class FinishCardPaintingToServer extends SimplePacketBase {

	private final UUID token;
	private final byte[] pixels;

	public FinishCardPaintingToServer(FriendlyByteBuf buffer) {
		this(buffer.readUUID(), buffer.readByteArray(SpellCardArt.PIXEL_BYTES));
	}

	public FinishCardPaintingToServer(UUID token, byte[] pixels) {
		this.token = token;
		this.pixels = pixels;
	}

	@Override
	public void write(FriendlyByteBuf buffer) {
		buffer.writeUUID(token);
		buffer.writeByteArray(pixels);
	}

	@Override
	public void handle(Supplier<NetworkEvent.Context> supplier) {
		var context = supplier.get();
		var player = context.getSender();
		if (player != null) context.enqueueWork(() -> SpellCardPainting.finish(player, token, pixels));
		context.setPacketHandled(true);
	}
}
