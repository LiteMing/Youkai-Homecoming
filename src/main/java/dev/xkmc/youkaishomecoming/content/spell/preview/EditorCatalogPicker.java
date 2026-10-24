package dev.xkmc.youkaishomecoming.content.spell.preview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** One searchable popup for resource directories and option menus, independent of its owner. */
public final class EditorCatalogPicker {

	private static final int ROW_HEIGHT = 18;
	private static final int HEADER_HEIGHT = 24;
	private static final int EXPAND_WIDTH = 14;
	private final EditorCatalogTree tree;
	private final EditBox search;
	private final Consumer<String> onSelect;
	private final int preferredRows;
	private boolean closeOnSelect = true;
	private java.util.function.Function<String, String> labelSuffix = id -> "";
	private boolean open = true;
	private boolean keyboard;
	private boolean draggingScroll;
	private int lastMouseX = -1, lastMouseY = -1;
	private int x, y, width, height, visible;

	public EditorCatalogPicker(List<EditorCatalogTree.Entry> entries, String current, Consumer<String> onSelect) {
		this(entries, current, Map.of(), onSelect);
	}

	public EditorCatalogPicker(List<EditorCatalogTree.Entry> entries, String current,
			Map<String, String> folderDefaults, Consumer<String> onSelect) {
		this(new EditorCatalogTree(entries, current, folderDefaults), onSelect);
	}

	public static EditorCatalogPicker choices(List<EditorCatalogTree.Entry> entries, String current, Consumer<String> onSelect) {
		return new EditorCatalogPicker(EditorCatalogTree.choices(entries, current), onSelect);
	}

	private EditorCatalogPicker(EditorCatalogTree tree, Consumer<String> onSelect) {
		this.tree = tree;
		this.onSelect = onSelect;
		preferredRows = Math.max(1, Math.min(10, Math.max(tree.entryCount(), tree.rows().size())));
		search = EditorTextBoxes.create(Minecraft.getInstance().font, 0, 0, 100, 18,
				Component.literal(SpellEditorLocalization.text("youkaishomecoming.spell_editor.catalog.filter")));
		search.setMaxLength(256);
		search.setHint(Component.literal(SpellEditorLocalization.text("youkaishomecoming.spell_editor.catalog.filter")));
		search.setResponder(tree::filter);
		search.setFocused(true);
	}

	public boolean isOpen() { return open; }
	public void keepOpenOnSelection() { closeOnSelect = false; }
	public void labelSuffix(java.util.function.Function<String, String> suffix) { labelSuffix = suffix; }
	public void close() { open = false; search.setFocused(false); }
	public void tick() { if (open) search.tick(); }

	/** The popup keeps a stable height while filtering or folding its tree. */
	public void anchor(int anchorX, int anchorY, int anchorWidth, int anchorHeight) {
		var window = Minecraft.getInstance().getWindow();
		int screenWidth = window.getGuiScaledWidth(), screenHeight = window.getGuiScaledHeight();
		width = Math.min(Math.max(180, anchorWidth), Math.max(1, screenWidth - 8));
		x = Math.max(4, Math.min(screenWidth - width - 4, anchorX));
		int below = screenHeight - anchorY - anchorHeight - 4;
		int above = anchorY - 4;
		int available = Math.max(below, above);
		visible = Math.max(1, Math.min(preferredRows, (available - HEADER_HEIGHT - 4) / ROW_HEIGHT));
		height = HEADER_HEIGHT + visible * ROW_HEIGHT + 4;
		y = below >= height ? anchorY + anchorHeight : Math.max(4, anchorY - height);
		search.setX(x + 4);
		search.setY(y + 4);
		search.setWidth(Math.max(1, width - 8));
		tree.viewport(visible);
	}

	public void render(GuiGraphics graphics, int mouseX, int mouseY) {
		if (!open) return;
		var font = Minecraft.getInstance().font;
		if (mouseX != lastMouseX || mouseY != lastMouseY) keyboard = false;
		lastMouseX = mouseX;
		lastMouseY = mouseY;
		int hovered = indexAt(mouseX, mouseY);
		graphics.pose().pushPose();
		graphics.pose().translate(0, 0, 400);
		graphics.fill(x + 3, y + 3, x + width + 3, y + height + 3, 0x88000000);
		graphics.fill(x, y, x + width, y + height, 0xFF1A1A30);
		graphics.renderOutline(x, y, width, height, 0xFF666688);
		search.render(graphics, mouseX, mouseY, 0);
		int top = y + HEADER_HEIGHT;
		if (tree.rows().isEmpty()) graphics.drawString(font,
				SpellEditorLocalization.text("youkaishomecoming.spell_editor.catalog.empty"), x + 6, top + 4, 0xFFAAAAAA, false);
		for (int i = 0; i < visible && i + tree.scroll() < tree.rows().size(); i++) {
			int index = i + tree.scroll();
			var row = tree.rows().get(index);
			int rowY = top + i * ROW_HEIGHT;
			boolean active = row.enabled() && index == (keyboard ? tree.cursor() : hovered);
			if (active) graphics.fill(x + 1, rowY, x + width - 7, rowY + ROW_HEIGHT, 0x44FFFFFF);
			boolean selected = tree.selected(row);
			String text = (selected && !row.folder() ? "\u25B6 " : "") + row.label()
					+ (row.folder() ? "" : labelSuffix.apply(row.id()))
					+ (row.folder() ? " (" + row.count() + ")" : "");
			int textX = rowTextX(row);
			int color = row.folder() ? 0xFFB0C4DE : selected ? 0xFFFFCC88 : 0xFFDDDDDD;
			if (!row.enabled()) color = 0xFF777777;
			if (row.folder()) {
				graphics.drawString(font, row.expanded() ? "\u25BC" : "\u25B6", textX, rowY + 4, color, false);
				textX += EXPAND_WIDTH;
				if (selected) color = 0xFFFFCC88;
			}
			graphics.drawString(font, font.plainSubstrByWidth(text, Math.max(1, x + width - 9 - textX)),
					textX, rowY + 4, active ? 0xFFFFDD66 : color, false);
		}
		if (tree.rows().size() > visible) {
			int track = visible * ROW_HEIGHT;
			int thumb = Math.max(10, track * visible / tree.rows().size());
			int thumbY = top + (track - thumb) * tree.scroll() / (tree.rows().size() - visible);
			graphics.fill(x + width - 6, top, x + width - 2, top + track, 0x33FFFFFF);
			graphics.fill(x + width - 5, thumbY, x + width - 2, thumbY + thumb, 0x88AAAACC);
		}
		graphics.pose().popPose();
		if (hovered >= 0) {
			var row = tree.rows().get(hovered);
			String id = row.folder() ? tree.defaultSelection(row) : row.id();
			if (id != null && !id.isEmpty()) graphics.renderTooltip(font, Component.literal(id), mouseX, mouseY);
		}
	}

	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (!open) return false;
		if (mouseX < x || mouseX >= x + width || mouseY < y || mouseY >= y + height) {
			close();
			return true;
		}
		if (mouseY < y + HEADER_HEIGHT) {
			search.mouseClicked(mouseX, mouseY, button);
		} else if (button != 0) {
			return true;
		} else if (mouseX >= x + width - 7 && tree.rows().size() > visible) {
			draggingScroll = true;
			scrollToMouse(mouseY);
		} else {
			int index = indexAt(mouseX, mouseY);
			if (index >= 0) {
				var row = tree.rows().get(index);
				boolean expandOnly = row.folder() && mouseX < rowTextX(row) + EXPAND_WIDTH;
				select(index, expandOnly);
			}
		}
		return true;
	}

	public boolean mouseScrolled(double delta) {
		if (!open) return false;
		keyboard = false;
		tree.scrollBy(-(int) (delta * 3));
		return true;
	}

	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (!open) return false;
		if (draggingScroll) scrollToMouse(mouseY);
		else search.mouseDragged(mouseX, mouseY, button, dragX, dragY);
		return true;
	}

	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (!open) return false;
		draggingScroll = false;
		search.mouseReleased(mouseX, mouseY, button);
		return true;
	}

	public boolean keyPressed(int key, int scanCode, int modifiers) {
		if (!open) return false;
		if (key == GLFW.GLFW_KEY_ESCAPE) close();
		else if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
			keyboard = true;
			tree.move(key == GLFW.GLFW_KEY_UP ? -1 : 1);
		} else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
			select(tree.cursor(), false);
		} else search.keyPressed(key, scanCode, modifiers);
		return true;
	}

	public boolean charTyped(char character, int modifiers) {
		if (!open) return false;
		search.charTyped(character, modifiers);
		keyboard = true;
		return true;
	}

	private int indexAt(double mouseX, double mouseY) {
		int top = y + HEADER_HEIGHT;
		if (mouseX < x + 1 || mouseX >= x + width - 7 || mouseY < top || mouseY >= top + visible * ROW_HEIGHT) return -1;
		int index = tree.scroll() + (int) ((mouseY - top) / ROW_HEIGHT);
		return index < tree.rows().size() ? index : -1;
	}

	private int rowTextX(EditorCatalogTree.Row row) {
		return x + 6 + Math.min(row.depth() * 8, Math.max(0, width - 80));
	}

	private void select(int index, boolean expandOnly) {
		String id = tree.activate(index, expandOnly);
		if (id != null) {
			if (closeOnSelect) close();
			onSelect.accept(id);
		}
	}

	private void scrollToMouse(double mouseY) {
		int track = visible * ROW_HEIGHT;
		int thumb = Math.max(10, track * visible / tree.rows().size());
		double ratio = (mouseY - y - HEADER_HEIGHT - thumb / 2.0) / Math.max(1, track - thumb);
		tree.scrollTo((int) Math.round(ratio * (tree.rows().size() - visible)));
	}
}
