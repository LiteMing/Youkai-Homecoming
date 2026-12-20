package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Client action request for Route 2 powered glide boost and barrel-roll maneuvers. */
@SerialClass
public class CombatFlightActionToServer extends SerialPacketBase {

	public static final int BOOST_START = 1;
	public static final int BOOST_STOP = 2;
	public static final int ROLL_REQUEST = 3;
	public static final int BOOST_INPUT = 4;

	@SerialClass.SerialField public int action;
	@SerialClass.SerialField public int strafe;
	@SerialClass.SerialField public int forward;
	@SerialClass.SerialField public float yaw;
	@SerialClass.SerialField public float pitch;
	@SerialClass.SerialField public float roll;
	@SerialClass.SerialField public boolean returnToBoost;
	@SerialClass.SerialField public float dirX;
	@SerialClass.SerialField public float dirY;
	@SerialClass.SerialField public float dirZ;

	public CombatFlightActionToServer() {}

	public CombatFlightActionToServer(int action, int strafe, int forward, float yaw, float pitch, float roll, boolean returnToBoost) {
		this(action, strafe, forward, yaw, pitch, roll, returnToBoost, 0.0f, 0.0f, 0.0f);
	}

	public CombatFlightActionToServer(int action, int strafe, int forward, float yaw, float pitch, float roll,
			boolean returnToBoost, float dirX, float dirY, float dirZ) {
		this.action = action;
		this.strafe = strafe;
		this.forward = forward;
		this.yaw = yaw;
		this.pitch = pitch;
		this.roll = roll;
		this.returnToBoost = returnToBoost;
		this.dirX = dirX;
		this.dirY = dirY;
		this.dirZ = dirZ;
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player != null) {
			context.enqueueWork(() -> CombatFlightService.handleAction(player, this));
		}
		context.setPacketHandled(true);
	}
}
