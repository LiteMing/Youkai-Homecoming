package dev.xkmc.youkaishomecoming.compat.stg.event;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;

/**
 * Server-side hooks for Route 2 powered glide (BOOST).
 * External integrations (e.g. Booster Curios, spirit cost) can cancel activation or override thrust values.
 */
public abstract class CombatFlightBoostEvent extends Event {

	private final ServerPlayer player;
	private double constantVelocity;
	private double targetSpeed;
	private double frictionFactor;

	protected CombatFlightBoostEvent(ServerPlayer player, double constantVelocity, double targetSpeed, double frictionFactor) {
		this.player = player;
		this.constantVelocity = constantVelocity;
		this.targetSpeed = targetSpeed;
		this.frictionFactor = frictionFactor;
	}

	public ServerPlayer getPlayer() { return player; }
	public double getConstantVelocity() { return constantVelocity; }
	public void setConstantVelocity(double value) { this.constantVelocity = value; }
	public double getTargetSpeed() { return targetSpeed; }
	public void setTargetSpeed(double value) { this.targetSpeed = value; }
	public double getFrictionFactor() { return frictionFactor; }
	public void setFrictionFactor(double value) { this.frictionFactor = value; }

	@Cancelable
	public static final class Start extends CombatFlightBoostEvent {
		public Start(ServerPlayer player, double constantVelocity, double targetSpeed, double frictionFactor) {
			super(player, constantVelocity, targetSpeed, frictionFactor);
		}
	}

	@Cancelable
	public static final class Tick extends CombatFlightBoostEvent {
		public Tick(ServerPlayer player, double constantVelocity, double targetSpeed, double frictionFactor) {
			super(player, constantVelocity, targetSpeed, frictionFactor);
		}
	}
}
