package dev.xkmc.youkaishomecoming.client.render;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.RemovalNotification;
import com.mojang.blaze3d.platform.NativeImage;
import dev.xkmc.youkaishomecoming.content.spell.art.SpellCardArt;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = YoukaisHomecoming.MODID)
public final class PaintedCardTextures {

	private static final Cache<UUID, ResourceLocation> TEXTURES = CacheBuilder.newBuilder()
			.expireAfterAccess(5, TimeUnit.MINUTES)
			.removalListener((RemovalNotification<UUID, ResourceLocation> entry) -> {
				if (entry.getValue() != null) Minecraft.getInstance().getTextureManager().release(entry.getValue());
			}).build();

	private PaintedCardTextures() {
	}

	@Nullable
	public static ResourceLocation get(ItemStack stack) {
		UUID id = SpellCardArt.id(stack);
		if (id == null) return null;
		byte[] pixels = SpellCardArt.pixels(stack);
		if (pixels.length != SpellCardArt.PIXEL_BYTES) return null;
		ResourceLocation existing = TEXTURES.getIfPresent(id);
		if (existing != null) return existing;
		var image = new NativeImage(SpellCardArt.WIDTH, SpellCardArt.HEIGHT, false);
		write(image, pixels);
		ResourceLocation texture = Minecraft.getInstance().getTextureManager().register("painted_spell_card",
				new DynamicTexture(image));
		TEXTURES.put(id, texture);
		return texture;
	}

	public static void write(NativeImage image, byte[] pixels) {
		int index = 0;
		for (int y = 0; y < SpellCardArt.HEIGHT; y++) {
			for (int x = 0; x < SpellCardArt.WIDTH; x++) {
				int red = pixels[index++] & 255;
				int green = pixels[index++] & 255;
				int blue = pixels[index++] & 255;
				image.setPixelRGBA(x, y, 0xFF000000 | blue << 16 | green << 8 | red);
			}
		}
	}

	@SubscribeEvent
	public static void tick(TickEvent.ClientTickEvent event) {
		var player = Minecraft.getInstance().player;
		if (event.phase == TickEvent.Phase.END && player != null && player.tickCount % 20 == 0) TEXTURES.cleanUp();
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		TEXTURES.invalidateAll();
		TEXTURES.cleanUp();
	}
}
