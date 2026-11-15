package dev.xkmc.youkaishomecoming.content.entity.flight;

import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

@SerialClass
public class FlightTraceToClient extends SerialPacketBase {

	// Reserve separate space for the trail, waypoints, rejected routes and threat trajectories.
	private static final int MAX_STROKES = FlightCombatTrace.MAX_CANDIDATES + 40, MAX_POINTS = 96;
	public record Stroke(int color, List<Vec3> points, boolean markers) { }
	@SerialClass.SerialField public int entityId;
	@SerialClass.SerialField public byte[] payload = new byte[0];

	public FlightTraceToClient() { }

	public FlightTraceToClient(int entityId, List<Stroke> strokes) {
		this.entityId = entityId;
		int count = Math.min(MAX_STROKES, strokes.size());
		int size = 0;
		for (int i = 0; i < count; i++) size += 6 + 24 * Math.min(MAX_POINTS, strokes.get(i).points().size());
		var buf = ByteBuffer.allocate(size);
		for (int i = 0; i < count; i++) {
			Stroke stroke = strokes.get(i);
			int points = Math.min(MAX_POINTS, stroke.points().size());
			buf.putInt(stroke.color()).put((byte) (stroke.markers() ? 1 : 0)).put((byte) points);
			for (int j = 0; j < points; j++) {
				Vec3 point = stroke.points().get(j);
				buf.putDouble(point.x).putDouble(point.y).putDouble(point.z);
			}
		}
		payload = buf.array();
	}

	static FlightTraceToClient clear(int entityId) { return new FlightTraceToClient(entityId, List.of()); }

	private List<Stroke> decode() {
		var buf = ByteBuffer.wrap(payload);
		var strokes = new ArrayList<Stroke>();
		while (buf.hasRemaining()) {
			if (buf.remaining() < 6 || strokes.size() >= MAX_STROKES) return List.of();
			int color = buf.getInt();
			boolean markers = buf.get() != 0;
			int count = Byte.toUnsignedInt(buf.get());
			if (count > MAX_POINTS || buf.remaining() < count * 24) return List.of();
			var points = new ArrayList<Vec3>(count);
			for (int i = 0; i < count; i++) points.add(new Vec3(buf.getDouble(), buf.getDouble(), buf.getDouble()));
			strokes.add(new Stroke(color, points, markers));
		}
		return strokes;
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		context.enqueueWork(() -> FlightTraceClient.accept(entityId, decode()));
		context.setPacketHandled(true);
	}
}
