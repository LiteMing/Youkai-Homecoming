package dev.xkmc.youkaishomecoming.content.spell.art;

import dev.xkmc.l2serial.network.SimplePacketBase;
import dev.xkmc.youkaishomecoming.client.screen.SpellCardPaintingScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public class OpenCardPaintingToClient extends SimplePacketBase {

	private final UUID token;
	private final byte[] photo;

	public OpenCardPaintingToClient(FriendlyByteBuf buffer) {
		this(buffer.readUUID(), buffer.readByteArray(SpellCardArt.MAX_PHOTO_BYTES));
	}

	public OpenCardPaintingToClient(UUID token, byte[] photo) {
		this.token = token;
		this.photo = photo;
	}

	@Override
	public void write(FriendlyByteBuf buffer) {
		buffer.writeUUID(token);
		buffer.writeByteArray(photo);
	}

	@Override
	public void handle(Supplier<NetworkEvent.Context> supplier) {
		var context = supplier.get();
		context.enqueueWork(() -> SpellCardPaintingScreen.open(token, photo));
		context.setPacketHandled(true);
	}
}
