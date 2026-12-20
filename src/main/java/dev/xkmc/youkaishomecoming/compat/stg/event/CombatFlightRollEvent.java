package dev.xkmc.youkaishomecoming.compat.stg.event;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;

/**
 * Server-side hook fired before a Route 2 barrel roll maneuver executes.
 * External integrations can cancel (e.g. insufficient spirit), tune impulse/protection/duration,
 * or opt into a blink distance / vertical erase radius.
 */
@Cancelable
public final class CombatFlightRollEvent extends Event {

	private final ServerPlayer player;
	private final int strafe;
	private final int forward;
	private final boolean fromBoost;
	private double impulse;
	private double blinkDistance;
	private double eraseRadius;
	private int protectionTicks;
	private int cooldownTicks;
	private int durationTicks;

	public CombatFlightRollEvent(ServerPlayer player, int strafe, int forward, boolean fromBoost,
			double impulse, int protectionTicks, int cooldownTicks, int durationTicks) {
		this.player = player;
		this.strafe = strafe;
		this.forward = forward;
		this.fromBoost = fromBoost;
		this.impulse = impulse;
		this.protectionTicks = protectionTicks;
		this.cooldownTicks = cooldownTicks;
		this.durationTicks = durationTicks;
	}

	public ServerPlayer getPlayer() { return player; }
	public int getStrafe() { return strafe; }
	public int getForward() { return forward; }
	public boolean isFromBoost() { return fromBoost; }

	public double getImpulse() { return impulse; }
	public void setImpulse(double value) { this.impulse = Math.max(0.0, value); }

	public double getBlinkDistance() { return blinkDistance; }
	public void setBlinkDistance(double value) { this.blinkDistance = Math.max(0.0, value); }

	public double getEraseRadius() { return eraseRadius; }
	public void setEraseRadius(double value) { this.eraseRadius = Math.max(0.0, value); }

	public int getProtectionTicks() { return protectionTicks; }
	public void setProtectionTicks(int value) { this.protectionTicks = Math.max(0, value); }

	public int getCooldownTicks() { return cooldownTicks; }
	public void setCooldownTicks(int value) { this.cooldownTicks = Math.max(1, value); }

	public int getDurationTicks() { return durationTicks; }
	public void setDurationTicks(int value) { this.durationTicks = Math.max(2, value); }
}
