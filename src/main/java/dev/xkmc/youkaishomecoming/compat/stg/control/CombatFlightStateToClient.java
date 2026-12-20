package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraftforge.network.NetworkEvent;

/**
 * Server-authoritative state and full-precision velocity snapshot for Route 2 powered glide and barrel roll.
 * Bypasses vanilla ClientboundSetEntityMotionPacket's +-3.9 per-axis clamp.
 */
@SerialClass
public class CombatFlightStateToClient extends SerialPacketBase {

	@SerialClass.SerialField public int entityId;
	@SerialClass.SerialField public int regime;
	@SerialClass.SerialField public boolean hasVelocity;
	@SerialClass.SerialField public double vx;
	@SerialClass.SerialField public double vy;
	@SerialClass.SerialField public double vz;
	@SerialClass.SerialField public int cooldownTicks;
	@SerialClass.SerialField public int rollDurationTicks;
	@SerialClass.SerialField public int rollStrafe;
	@SerialClass.SerialField public int rollForward;
	@SerialClass.SerialField public boolean returnToBoost;

	@SerialClass.SerialField public double thrust;
	@SerialClass.SerialField public double speed;
	@SerialClass.SerialField public double response;
	@SerialClass.SerialField public double steering;

	public void setBoost(CombatFlightGlideMath.BoostSettings settings) {
		thrust = settings.thrust();
		speed = settings.speed();
		response = settings.response();
		steering = settings.steering();
	}

	public CombatFlightGlideMath.BoostSettings boost() {
		return new CombatFlightGlideMath.BoostSettings(thrust, speed, response, steering);
	}

	public CombatFlightStateToClient() {}

	public CombatFlightStateToClient(int entityId, CombatFlightRegime regime, boolean hasVelocity,
			double vx, double vy, double vz, int cooldownTicks, int rollDurationTicks,
			int rollStrafe, int rollForward, boolean returnToBoost) {
		this.entityId = entityId;
		this.regime = regime.ordinal();
		this.hasVelocity = hasVelocity;
		this.vx = vx;
		this.vy = vy;
		this.vz = vz;
		this.cooldownTicks = cooldownTicks;
		this.rollDurationTicks = rollDurationTicks;
		this.rollStrafe = rollStrafe;
		this.rollForward = rollForward;
		this.returnToBoost = returnToBoost;
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		context.enqueueWork(() -> CombatFlightGlideClient.receiveState(this));
		context.setPacketHandled(true);
	}
}
