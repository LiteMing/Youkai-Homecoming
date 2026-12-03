package dev.xkmc.youkaishomecoming.content.spell.art;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.UUID;

public final class SpellCardArt {

	public static final int WIDTH = 84;
	public static final int HEIGHT = 128;
	// Opaque RGB fits in a single 32 KiB serverbound custom payload.
	public static final int PIXEL_BYTES = WIDTH * HEIGHT * 3;
	public static final int MAX_PHOTO_BYTES = 128 * 1024;
	private static final String TAG = "yh_painted_card_face";

	private SpellCardArt() {
	}

	@Nullable
	public static UUID id(ItemStack stack) {
		var tag = stack.getTagElement(TAG);
		return tag != null && tag.hasUUID("Id") ? tag.getUUID("Id") : null;
	}

	public static byte[] pixels(ItemStack stack) {
		var tag = stack.getTagElement(TAG);
		return tag == null ? new byte[0] : tag.getByteArray("Pixels");
	}

	public static boolean bind(ItemStack stack, byte[] pixels) {
		if (pixels == null || pixels.length != PIXEL_BYTES) return false;
		var tag = new CompoundTag();
		tag.putUUID("Id", UUID.randomUUID());
		tag.putByteArray("Pixels", pixels.clone());
		stack.addTagElement(TAG, tag);
		return true;
	}

	public static void copy(ItemStack from, ItemStack to) {
		var tag = from.getTagElement(TAG);
		if (tag != null) to.addTagElement(TAG, tag.copy());
	}

	public static boolean isCardPhoto(@Nullable byte[] png) {
		if (png == null || png.length < 33 || png.length > MAX_PHOTO_BYTES) return false;
		var header = ByteBuffer.wrap(png);
		return header.getLong() == 0x89504E470D0A1A0AL && header.getInt() == 13
				&& header.getInt() == 0x49484452 && header.getInt() == WIDTH && header.getInt() == HEIGHT;
	}
}
