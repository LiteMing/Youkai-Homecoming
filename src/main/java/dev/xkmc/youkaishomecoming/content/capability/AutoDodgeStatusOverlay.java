package dev.xkmc.youkaishomecoming.content.capability;

import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatMouseMovementClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay;
import dev.xkmc.youkaishomecoming.content.client.DiamondWheel;
import dev.xkmc.youkaishomecoming.events.AutoDodgeClientHandlers;
import dev.xkmc.youkaishomecoming.events.AutoDodgeClientHandlers.GuidanceDirection;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

public final class AutoDodgeStatusOverlay implements IGuiOverlay {

	private static final int WHEEL_RADIUS = 10;
	private static final int WHEEL_SIZE = WHEEL_RADIUS * 2 + 4;

	@Override
	public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
		if (!YHModConfig.CLIENT.combatStatusHudEnabled.get()) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.screen != null || minecraft.player == null) return;
		var state = AutoDodgeClientHandlers.hudState();
		Component dodgeText = switch (state.mode()) {
			case HIDDEN -> null;
			case IDLE -> YHLangData.AUTO_DODGE_STATUS_IDLE.get();
			case AUTO -> YHLangData.AUTO_DODGE_STATUS_AUTO.get();
			case MANUAL -> YHLangData.AUTO_DODGE_STATUS_MANUAL.get();
			case GUIDED -> YHLangData.AUTO_DODGE_STATUS_GUIDED.get(directionText(state.directions()));
		};
		Component controlText = null;
		boolean showWheel = false;
		if (!YHModConfig.CLIENT.combatStatusAutoDodge.get()) dodgeText = null;
		if (YHModConfig.CLIENT.combatStatusControlMode.get() && GrazeCapability.HOLDER.get(minecraft.player).isInDanmakuCombat()) {
			showWheel = CombatFlightClient.isFlyingInCombat(minecraft.player);
			if (!showWheel) {
				controlText = resolveControlStatusText(ClassicControlClient.isEnabled(), CombatMouseMovementClient.getEffectiveMode());
			}
		}
		Component routeText = null;
		if (YHModConfig.CLIENT.combatStatusRoute.get() && dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion.controls(minecraft.player)) {
			routeText = Component.translatable("youkaishomecoming.message.flight.status.route",
					dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion.reached(minecraft.player),
					dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion.count(minecraft.player));
		}
		if (!showWheel && dodgeText == null && controlText == null && routeText == null) return;

		var font = gui.getFont();
		float scale = YHModConfig.CLIENT.combatStatusHudScale.get().floatValue();
		int lineStep = font.lineHeight + 5;
		java.util.List<Component> lines = new java.util.ArrayList<>(3);
		if (controlText != null) lines.add(controlText);
		if (dodgeText != null) lines.add(dodgeText);
		if (routeText != null) lines.add(routeText);
		int panelWidth = lines.stream().mapToInt(font::width).max().orElse(0) + 6;
		int panelHeight = lines.size() * lineStep - 1;
		if (showWheel) {
			panelWidth = Math.max(WHEEL_SIZE, panelWidth);
			panelHeight = WHEEL_SIZE + lines.size() * lineStep;
		}
		int renderedWidth = Math.round(panelWidth * scale);
		int renderedHeight = Math.round(panelHeight * scale);
		int x = anchored(YHModConfig.CLIENT.combatStatusHudXAnchor.get(),
				YHModConfig.CLIENT.combatStatusHudXOffset.get(), width, renderedWidth);
		int y = anchored(YHModConfig.CLIENT.combatStatusHudYAnchor.get(),
				YHModConfig.CLIENT.combatStatusHudYOffset.get(), height, renderedHeight);
		graphics.pose().pushPose();
		graphics.pose().translate(x, y, 0);
		graphics.pose().scale(scale, scale, scale);
		if (showWheel) {
			gui.setupOverlayRenderState(true, false);
			DiamondWheel.draw(graphics, WHEEL_SIZE / 2f, WHEEL_SIZE / 2f, WHEEL_RADIUS, CombatControlWheelOverlay.activeSlot());
			graphics.pose().translate(0, WHEEL_SIZE, 0);
		}
		for (Component line : lines) {
			drawStatus(graphics, font, line, 3, 2);
			graphics.pose().translate(0, lineStep, 0);
		}
		graphics.pose().popPose();
	}

	private static Component resolveControlStatusText(boolean classic, MouseMovementMode mouseMode) {
		if (classic) {
			return switch (mouseMode) {
				case OFF -> YHLangData.COMBAT_STATUS_CLASSIC_KEY.get();
				case HORIZONTAL -> YHLangData.COMBAT_STATUS_CLASSIC_MOUSE_H.get();
				case VERTICAL -> YHLangData.COMBAT_STATUS_CLASSIC_MOUSE_V.get();
			};
		}
		return switch (mouseMode) {
			case OFF -> YHLangData.COMBAT_STATUS_MODERN_BOX.get();
			case HORIZONTAL -> YHLangData.COMBAT_STATUS_MODERN_MOUSE_H.get();
			case VERTICAL -> YHLangData.COMBAT_STATUS_MODERN_MOUSE_V.get();
		};
	}

	private static int anchored(int anchor, int offset, int viewport, int content) {
		return offset + (anchor + 1) * (viewport - content) / 2;
	}

	private static void drawStatus(GuiGraphics graphics, Font font,
			Component text, int x, int y) {
		int textWidth = font.width(text);
		graphics.fill(x - 3, y - 2, x + textWidth + 3, y + font.lineHeight + 2, 0x88000000);
		graphics.drawString(font, text, x, y, 0xFFFFFFFF, true);
	}

	private static Component directionText(java.util.List<GuidanceDirection> directions) {
		MutableComponent result = Component.empty();
		for (int i = 0; i < directions.size(); i++) {
			if (i > 0) result.append(Component.literal(" / "));
			result.append(directionText(directions.get(i)));
		}
		return result;
	}

	private static Component directionText(GuidanceDirection direction) {
		return switch (direction) {
			case UP -> YHLangData.AUTO_DODGE_DIRECTION_UP.get();
			case DOWN -> YHLangData.AUTO_DODGE_DIRECTION_DOWN.get();
			case LEFT -> YHLangData.AUTO_DODGE_DIRECTION_LEFT.get();
			case RIGHT -> YHLangData.AUTO_DODGE_DIRECTION_RIGHT.get();
			case FORWARD -> YHLangData.AUTO_DODGE_DIRECTION_FORWARD.get();
			case BACKWARD -> YHLangData.AUTO_DODGE_DIRECTION_BACKWARD.get();
		};
	}
}
