package dev.xkmc.youkaishomecoming.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import dev.xkmc.youkaishomecoming.client.render.PaintedCardTextures;
import dev.xkmc.youkaishomecoming.client.render.SpellCardTextureCache;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.spell.art.FinishCardPaintingToServer;
import dev.xkmc.youkaishomecoming.content.spell.art.SpellCardArt;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.UUID;

public final class SpellCardPaintingScreen extends Screen {

	private static final int WIDTH = SpellCardArt.WIDTH;
	private static final int HEIGHT = SpellCardArt.HEIGHT;
	private static final int PANEL = 106;
	private static final int PAPER = 0xF1ECD9;
	private static final int[] PALETTE = {
			0x211F24, 0x615F6C, 0xA5A0A2, 0xFFFFFF, 0xF1ECD9,
			0x992F43, 0xDF5555, 0xEB9061, 0xE4B544, 0xFFE396,
			0x464286, 0x7654A1, 0x648AC4, 0x297C81, 0x61AEA1,
			0x465844, 0x6F8D4D, 0xB2BE65, 0x845843, 0xBD8C73
	};
	private static final int[] BRUSH_SIZES = {1, 3, 5, 9};

	private final UUID token;
	private final byte[] base;
	private byte[] pixels;
	private final ArrayDeque<byte[]> undo = new ArrayDeque<>();
	private DynamicTexture texture;
	private ResourceLocation location;
	private Button brushButton, eraserButton, undoButton, saveButton;
	private int canvasX, canvasY, canvasW, canvasH, panelX;
	private int color = PALETTE[0], sizeIndex, lastX, lastY;
	private boolean eraser, drawing, dirtyTexture, submitted;

	private SpellCardPaintingScreen(UUID token, byte[] base) {
		super(label("title"));
		this.token = token;
		this.base = base;
		this.pixels = base.clone();
	}

	public static void open(UUID token, byte[] serverPhoto) {
		var minecraft = Minecraft.getInstance();
		if (minecraft.player == null || token == null) return;
		var card = minecraft.player.getOffhandItem();
		if (!(card.getItem() instanceof DynamicSpellItem)) {
			YoukaisHomecoming.HANDLER.toServer(new FinishCardPaintingToServer(token, new byte[0]));
			return;
		}
		byte[] pixels = SpellCardArt.pixels(card);
		if (pixels.length != SpellCardArt.PIXEL_BYTES) {
			byte[] photo = SpellCardArt.isCardPhoto(serverPhoto) ? serverPhoto
					: SpellCardTextureCache.readPaintingPhoto(DynamicSpellItem.getSpellId(card),
					DynamicSpellItem.getCardFaceHash(card).isBlank());
			pixels = photoPixels(photo);
		}
		minecraft.setScreen(new SpellCardPaintingScreen(token, pixels));
	}

	private static byte[] photoPixels(byte[] photo) {
		byte[] pixels = new byte[SpellCardArt.PIXEL_BYTES];
		for (int index = 0; index < pixels.length; index += 3) put(pixels, index, PAPER);
		if (!SpellCardArt.isCardPhoto(photo)) return pixels;
		try (NativeImage image = NativeImage.read(new ByteArrayInputStream(photo))) {
			for (int y = 0; y < HEIGHT; y++) {
				for (int x = 0; x < WIDTH; x++) {
					int abgr = image.getPixelRGBA(x, y);
					int alpha = abgr >>> 24;
					int red = composite(abgr & 255, PAPER >> 16, alpha);
					int green = composite(abgr >> 8 & 255, PAPER >> 8 & 255, alpha);
					int blue = composite(abgr >> 16 & 255, PAPER & 255, alpha);
					put(pixels, (y * WIDTH + x) * 3, red << 16 | green << 8 | blue);
				}
			}
		} catch (IOException ignored) {
			return pixels;
		}
		return pixels;
	}

	private static int composite(int channel, int paper, int alpha) {
		return (channel * alpha + paper * (255 - alpha) + 127) / 255;
	}

	@Override
	protected void init() {
		if (texture == null) {
			NativeImage image = new NativeImage(WIDTH, HEIGHT, false);
			PaintedCardTextures.write(image, pixels);
			texture = new DynamicTexture(image);
			location = minecraft.getTextureManager().register("spell_card_painting", texture);
		}
		double scale = Math.min((width - PANEL - 36.0) / WIDTH, (height - 44.0) / HEIGHT);
		canvasW = Math.max(1, (int) (WIDTH * scale));
		canvasH = Math.max(1, (int) (HEIGHT * scale));
		canvasX = (width - canvasW - PANEL - 16) / 2;
		canvasY = (height - canvasH) / 2 + 8;
		panelX = canvasX + canvasW + 16;
		brushButton = addRenderableWidget(Button.builder(Component.literal("✎"), b -> selectTool(false))
				.tooltip(Tooltip.create(label("brush"))).bounds(panelX, canvasY, 24, 20).build());
		eraserButton = addRenderableWidget(Button.builder(Component.literal("◇"), b -> selectTool(true))
				.tooltip(Tooltip.create(label("eraser"))).bounds(panelX + 27, canvasY, 24, 20).build());
		addRenderableWidget(Button.builder(sizeLabel(), b -> {
			sizeIndex = (sizeIndex + 1) % BRUSH_SIZES.length;
			b.setMessage(sizeLabel());
		}).tooltip(Tooltip.create(label("size"))).bounds(panelX + 54, canvasY, 52, 20).build());
		undoButton = addRenderableWidget(Button.builder(Component.literal("↶"), b -> undo())
				.tooltip(Tooltip.create(label("undo"))).bounds(panelX, canvasY + 110, 24, 20).build());
		saveButton = addRenderableWidget(Button.builder(label("save"), b -> save())
				.bounds(panelX + 27, canvasY + 110, 79, 20).build());
		selectTool(eraser);
		updateButtons();
	}

	private Component sizeLabel() {
		return Component.literal(BRUSH_SIZES[sizeIndex] + " px");
	}

	private void selectTool(boolean erase) {
		eraser = erase;
		brushButton.active = erase;
		eraserButton.active = !erase;
	}

	@Override
	public void renderBackground(GuiGraphics gui) {
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		gui.fill(0, 0, width, height, 0xE91B1A1D);
		gui.drawString(font, title, canvasX, canvasY - 16, 0xF1ECD9, false);
		gui.fill(canvasX - 2, canvasY - 2, canvasX + canvasW + 2, canvasY + canvasH + 2, 0xFF726B62);
		if (dirtyTexture) {
			PaintedCardTextures.write(texture.getPixels(), pixels);
			texture.upload();
			dirtyTexture = false;
		}
		gui.blit(location, canvasX, canvasY, canvasW, canvasH, 0, 0, WIDTH, HEIGHT, WIDTH, HEIGHT);
		if (inCanvas(mouseX, mouseY)) {
			int radius = Math.max(1, (int) (BRUSH_SIZES[sizeIndex] * canvasW / (2.0 * WIDTH)));
			gui.enableScissor(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH);
			gui.renderOutline(mouseX - radius, mouseY - radius, radius * 2 + 1, radius * 2 + 1, 0xFFE9E3D0);
			gui.disableScissor();
		}
		for (int i = 0; i < PALETTE.length; i++) {
			int x = panelX + 22 * (i % 5);
			int y = canvasY + 27 + 17 * (i / 5);
			if (color == PALETTE[i] && !eraser) gui.renderOutline(x - 1, y - 1, 20, 15, 0xFFF1ECD9);
			gui.fill(x, y, x + 18, y + 13, 0xFF000000 | PALETTE[i]);
		}
		gui.fill(panelX, canvasY + 96, panelX + PANEL, canvasY + 103, 0xFF000000 | color);
		super.render(gui, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		if (inCanvas(x, y)) {
			lastX = pixelX(x);
			lastY = pixelY(y);
			if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
				int index = (lastY * WIDTH + lastX) * 3;
				color = (pixels[index] & 255) << 16 | (pixels[index + 1] & 255) << 8 | pixels[index + 2] & 255;
				selectTool(false);
				return true;
			}
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
				if (undo.size() == 24) undo.removeFirst();
				undo.addLast(pixels.clone());
				drawing = true;
				stamp(lastX, lastY);
				updateButtons();
				return true;
			}
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			for (int i = 0; i < PALETTE.length; i++) {
				int left = panelX + 22 * (i % 5);
				int top = canvasY + 27 + 17 * (i / 5);
				if (x >= left && x < left + 18 && y >= top && y < top + 13) {
					color = PALETTE[i];
					selectTool(false);
					return true;
				}
			}
		}
		return super.mouseClicked(x, y, button);
	}

	@Override
	public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
		if (!drawing || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return super.mouseDragged(x, y, button, dx, dy);
		int toX = pixelX(x), toY = pixelY(y);
		int steps = Math.max(Math.abs(toX - lastX), Math.abs(toY - lastY));
		for (int step = 1; step <= steps; step++) {
			float fraction = (float) step / steps;
			stamp(Math.round(Mth.lerp(fraction, lastX, toX)), Math.round(Mth.lerp(fraction, lastY, toY)));
		}
		lastX = toX;
		lastY = toY;
		updateButtons();
		return true;
	}

	@Override
	public boolean mouseReleased(double x, double y, int button) {
		if (drawing && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			drawing = false;
			return true;
		}
		return super.mouseReleased(x, y, button);
	}

	@Override
	public boolean keyPressed(int key, int scanCode, int modifiers) {
		if (key == GLFW.GLFW_KEY_Z && hasControlDown()) {
			undo();
			return true;
		}
		return super.keyPressed(key, scanCode, modifiers);
	}

	private boolean inCanvas(double x, double y) {
		return x >= canvasX && x < canvasX + canvasW && y >= canvasY && y < canvasY + canvasH;
	}

	private int pixelX(double x) {
		return Mth.clamp((int) ((x - canvasX) * WIDTH / canvasW), 0, WIDTH - 1);
	}

	private int pixelY(double y) {
		return Mth.clamp((int) ((y - canvasY) * HEIGHT / canvasH), 0, HEIGHT - 1);
	}

	private void stamp(int x, int y) {
		int radius = BRUSH_SIZES[sizeIndex] / 2;
		for (int row = Math.max(0, y - radius); row <= Math.min(HEIGHT - 1, y + radius); row++) {
			for (int col = Math.max(0, x - radius); col <= Math.min(WIDTH - 1, x + radius); col++) {
				int dx = col - x, dy = row - y;
				if (dx * dx + dy * dy > radius * (radius + 1)) continue;
				int index = (row * WIDTH + col) * 3;
				if (eraser) System.arraycopy(base, index, pixels, index, 3);
				else put(pixels, index, color);
			}
		}
		dirtyTexture = true;
	}

	private static void put(byte[] pixels, int index, int rgb) {
		pixels[index] = (byte) (rgb >> 16);
		pixels[index + 1] = (byte) (rgb >> 8);
		pixels[index + 2] = (byte) rgb;
	}

	private void undo() {
		if (undo.isEmpty()) return;
		pixels = undo.removeLast();
		drawing = false;
		dirtyTexture = true;
		updateButtons();
	}

	private void updateButtons() {
		undoButton.active = !undo.isEmpty();
		saveButton.active = !Arrays.equals(pixels, base);
	}

	private void save() {
		submitted = true;
		YoukaisHomecoming.HANDLER.toServer(new FinishCardPaintingToServer(token, pixels));
		onClose();
	}

	@Override
	public void removed() {
		if (location != null) minecraft.getTextureManager().release(location);
		if (!submitted && minecraft.getConnection() != null && minecraft.getConnection().getConnection().isConnected()) {
			YoukaisHomecoming.HANDLER.toServer(new FinishCardPaintingToServer(token, new byte[0]));
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static Component label(String key) {
		return Component.translatable("youkaishomecoming.card_paint." + key);
	}
}
