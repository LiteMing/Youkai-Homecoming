package dev.xkmc.youkaishomecoming.content.capability;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PvpDanmakuStatusOverlay implements IGuiOverlay {

	private static final int SHARD = 5;
	private static final int EXPIRE_MS = 1500;
	private static final Map<Integer, Status> STATUS = new LinkedHashMap<>();
	private static ClientLevel statusLevel;

	private static void ensureLevel() {
		var level = Minecraft.getInstance().level;
		if (statusLevel != level) {
			STATUS.clear();
			statusLevel = level;
		}
		long now = Util.getMillis();
		STATUS.values().removeIf(status -> now - status.time() > EXPIRE_MS);
	}

	public static void update(PvpDanmakuStatusToClient packet) {
		ensureLevel();
		if (!packet.active) {
			if (packet.entityId < 0) STATUS.clear();
			else STATUS.remove(packet.entityId);
			return;
		}
		var previous = STATUS.get(packet.entityId);
		long now = Util.getMillis();
		long flashUntil = previous == null ? 0 : packet.life < previous.life() ? now + 600 : previous.flashUntil();
		STATUS.put(packet.entityId, new Status(
				packet.name == null ? "" : packet.name, Math.max(0, packet.life), Math.max(0, packet.bomb),
				packet.allied, packet.teamId == null ? "" : packet.teamId,
				packet.teamName == null ? "" : packet.teamName, packet.teamColor,
				new SpellProgress(Math.max(0, packet.spellHealth), Math.max(0, packet.spellMaxHealth),
						Math.max(0, packet.spellElapsedTicks), Math.max(0, packet.spellDurationTicks),
						Math.max(0, packet.spellCompletedHealth), packet.spellHealthSegments, clientTick()),
				now, flashUntil));
	}

	public record SpellProgress(int health, int maxHealth, int elapsedTicks, int durationTicks,
			int completedHealth, int[] healthSegments, int receivedTick) {
		public SpellProgress {
			healthSegments = healthSegments == null ? new int[0] : healthSegments.clone();
		}

		@Override
		public int[] healthSegments() { return healthSegments.clone(); }

		public boolean active() {
			return healthSegments.length > 0 || maxHealth > 0 || durationTicks > 0;
		}
	}

	private static int clientTick() {
		var player = Minecraft.getInstance().player;
		return player == null ? 0 : player.tickCount;
	}

	@org.jetbrains.annotations.Nullable
	public static SpellProgress spellProgress(int entityId) {
		ensureLevel();
		Status status = STATUS.get(entityId);
		return status == null || !status.spell().active() ? null : status.spell();
	}

	public static boolean showsLocalResources() {
		ensureLevel();
		var player = Minecraft.getInstance().player;
		return player != null && STATUS.containsKey(player.getId());
	}

	private static List<Map.Entry<Integer, Status>> side(boolean allied) {
		int self = Minecraft.getInstance().player.getId();
		return STATUS.entrySet().stream().filter(e -> e.getValue().allied() == allied)
				.sorted(Comparator.<Map.Entry<Integer, Status>>comparingInt(e -> e.getKey() == self ? 0 : 1)
						.thenComparing(e -> e.getValue().teamId())
						.thenComparing(e -> e.getValue().name()).thenComparingInt(Map.Entry::getKey)).toList();
	}

	static Panel panelLayout(int width, int height, int rows) {
		int margin = Math.min(16, Math.max(4, width / 40));
		int panelWidth = Math.min(150, Math.max(48, (width - margin * 2 - 72) / 2));
		int top = Math.max(40, height / 5);
		int available = Math.max(12, height - 68 - top - 18);
		boolean compact = rows > 4 || rows * 26 > available;
		int rowHeight = compact ? 12 : 26;
		int capacity = Math.max(1, available / rowHeight);
		return new Panel(margin, top, panelWidth, rowHeight, capacity, compact);
	}

	/** Reserve the right panel without moving custom resource HUDs that do not overlap it. */
	public static int resourceHudY(int width, int height, int x, int y, int w, int h) {
		if (!showsLocalResources()) return y;
		var entries = side(true);
		Panel panel = panelLayout(width, height, Math.max(rowCount(entries), rowCount(side(false))));
		int panelX = width - panel.margin() - panel.width();
		int bottom = panel.bottom(rowCount(entries));
		if (x + w > panelX && x < width - panel.margin() && y + h > panel.top() && y < bottom) {
			return Math.min(height - h - 4, bottom + 4);
		}
		return y;
	}

	@Override
	public void render(ForgeGui gui, GuiGraphics g, float pTick, int width, int height) {
		ensureLevel();
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen != null || mc.player == null || mc.options.hideGui || STATUS.isEmpty()) return;
		var enemies = side(false);
		var allies = side(true);
		// Both sides share density and dimensions, even in an asymmetric team fight.
		Panel panel = panelLayout(width, height, Math.max(rowCount(enemies), rowCount(allies)));
		renderSide(g, gui.getFont(), enemies, panel, panel.margin(), false);
		renderSide(g, gui.getFont(), allies, panel, width - panel.margin() - panel.width(), true);
	}

	private static int rowCount(List<Map.Entry<Integer, Status>> entries) {
		String previous = "";
		int rows = entries.size();
		for (var entry : entries) {
			String team = entry.getValue().teamId();
			if (!team.isEmpty() && !team.equals(previous)) rows++;
			previous = team;
		}
		return rows;
	}

	private static void renderSide(GuiGraphics g, Font font, List<Map.Entry<Integer, Status>> entries,
			Panel panel, int x, boolean allied) {
		if (entries.isEmpty()) return;
		int accent = allied ? 0xFF9EDCFF : 0xFFFF8A8A;
		g.fill(x, panel.top(), x + panel.width(), panel.bottom(rowCount(entries)), 0x900E1420);
		g.fill(x, panel.top(), x + panel.width(), panel.top() + 1, accent);
		String title = Component.translatable("youkaishomecoming.pvp_hud." + (allied ? "allies" : "enemies"), entries.size()).getString();
		g.drawString(font, title, allied ? x + panel.width() - 6 - font.width(title) : x + 6, panel.top() + 5, accent, true);
		int y = panel.top() + 18;
		int used = 0;
		int remainingRows = rowCount(entries);
		String previousTeam = "";
		for (int i = 0; i < entries.size(); i++) {
			Status status = entries.get(i).getValue();
			boolean teamHeader = !status.teamId().isEmpty() && !status.teamId().equals(previousTeam);
			int needed = teamHeader ? 2 : 1;
			if (used + needed > panel.capacity() || remainingRows > panel.capacity() - used && used + needed >= panel.capacity()) {
				String more = Component.translatable("youkaishomecoming.pvp_hud.more", entries.size() - i).getString();
				g.drawString(font, fit(font, more, panel.width() - 12), x + 6, y, 0xFFBBBBBB, true);
				break;
			}
			if (teamHeader) {
				g.drawString(font, fit(font, status.teamName(), panel.width() - 12), x + 6, y,
						0xFF000000 | status.teamColor(), true);
				y += panel.rowHeight();
				used++;
			}
			remainingRows -= needed;
			previousTeam = status.teamId();
			renderPlayer(g, font, entries.get(i).getKey(), status, x, y, panel, allied);
			y += panel.rowHeight();
			used++;
		}
	}

	private static void renderPlayer(GuiGraphics g, Font font, int id, Status status, int x, int y, Panel panel, boolean allied) {
		boolean self = id == Minecraft.getInstance().player.getId();
		if (self) g.fill(x + 2, y - 1, x + panel.width() - 2, y + panel.rowHeight() - 1, 0x303C85B5);
		String life = "x" + status.life() / SHARD;
		int lifeWidth = PowerInfoOverlay.ICON_SIZE + 3 + font.width(life);
		int lifeX = allied ? x + 6 : x + panel.width() - 6 - lifeWidth;
		int lifeY = panel.compact() ? y : y + 12;
		PowerInfoOverlay.renderLifeIcon(g, lifeX, lifeY);
		int color = Util.getMillis() < status.flashUntil() ? 0xFFFF6666 : 0xFFFFFFFF;
		g.drawString(font, life, lifeX + PowerInfoOverlay.ICON_SIZE + 3, lifeY, color, true);
		String name = fit(font, status.name(), panel.width() - 12 - (panel.compact() ? lifeWidth + 7 : 0));
		int nameX = allied ? x + panel.width() - 6 - font.width(name) : x + 6;
		g.drawString(font, name, nameX, y, self ? 0xFF9EDCFF : 0xFFFFFFFF, true);
		if (!panel.compact()) {
			String bomb = "x" + status.bomb() / SHARD;
			int bombWidth = PowerInfoOverlay.ICON_SIZE + 3 + font.width(bomb);
			int bombX = allied ? x + panel.width() - 6 - bombWidth : x + 6;
			PowerInfoOverlay.renderBombIcon(g, bombX, lifeY);
			g.drawString(font, bomb, bombX + PowerInfoOverlay.ICON_SIZE + 3, lifeY, 0xFFBBBBBB, true);
		}
	}

	private static String fit(Font font, String text, int width) {
		return font.width(text) <= width ? text : font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
	}

	static record Panel(int margin, int top, int width, int rowHeight, int capacity, boolean compact) {
		int bottom(int rows) { return top + 18 + Math.min(rows, capacity) * rowHeight + 3; }
	}

	private record Status(String name, int life, int bomb, boolean allied, String teamId, String teamName,
			int teamColor, SpellProgress spell, long time, long flashUntil) {}
}
