package dev.xkmc.youkaishomecoming.content.entity.flight;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.events.PlayerFlightClient;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** Only the authoritative server can issue route motion leases. No client route-activation packet exists. */
@SerialClass
public final class PlayerFlightMotionToClient extends SerialPacketBase {
	@SerialClass.SerialField public int entityId;
	@SerialClass.SerialField public String dimension = "";
	@SerialClass.SerialField public boolean active;
	@SerialClass.SerialField public double x, y, z;
	@SerialClass.SerialField public int ticks, reached, count;
	@SerialClass.SerialField public boolean face;
	@SerialClass.SerialField public float yaw, pitch;

	public PlayerFlightMotionToClient() { }
	public PlayerFlightMotionToClient(ServerPlayer player, boolean active, Vec3 velocity, int ticks, int reached, int count, Vec3 facing) {
		entityId = player.getId();
		dimension = player.level().dimension().location().toString();
		this.active = active;
		x = velocity.x; y = velocity.y; z = velocity.z;
		this.ticks = ticks; this.reached = reached; this.count = count;
		face = facing.lengthSqr() > 1.0e-8;
		yaw = (float) Math.toDegrees(-Math.atan2(facing.x, facing.z));
		pitch = (float) Math.toDegrees(-Math.atan2(facing.y, facing.horizontalDistance()));
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		context.enqueueWork(() -> PlayerFlightClient.receive(this));
		context.setPacketHandled(true);
	}

	public boolean valid() {
		double speedSquared = x * x + y * y + z * z;
		return Double.isFinite(speedSquared) && speedSquared <= 16.000001 && ticks >= 1 && ticks <= 200
				&& count >= 0 && count <= 1024 && reached >= 0 && reached <= count
				&& Float.isFinite(yaw) && Float.isFinite(pitch) && Math.abs(pitch) <= 90;
	}
}
