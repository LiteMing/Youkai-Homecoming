package dev.xkmc.fastprojectileapi.render.virtual;

import dev.xkmc.fastprojectileapi.entity.AsyncProjectile;
import dev.xkmc.l2serial.network.SerialPacketBase;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import java.util.List;

/** End-of-tick authoritative motion for cache-owned projectiles, batched by tracking host. */
@SerialClass
public class DanmakuMotionToClient extends SerialPacketBase {
    @SerialClass.SerialField private int[] ids;
    @SerialClass.SerialField private double[] samples;
    private static final int LIMIT = 512;

    public DanmakuMotionToClient() {}

    public static void send(LivingEntity host, List<AsyncProjectile> projectiles) {
        for (int start = 0; start < projectiles.size(); start += LIMIT) {
            int count = Math.min(LIMIT, projectiles.size() - start);
            var packet = new DanmakuMotionToClient();
            packet.ids = new int[count];
            packet.samples = new double[count * 6];
            for (int i = 0; i < count; i++) {
                var entity = projectiles.get(start + i);
                var velocity = entity.getDeltaMovement();
                packet.ids[i] = entity.getId();
                int k = i * 6;
                packet.samples[k] = entity.getX();
                packet.samples[k+1] = entity.getY();
                packet.samples[k+2] = entity.getZ();
                packet.samples[k+3] = velocity.x;
                packet.samples[k+4] = velocity.y;
                packet.samples[k+5] = velocity.z;
            }
            YoukaisHomecoming.HANDLER.toTrackingPlayers(packet, host);
        }
    }

    @Override public void handle(NetworkEvent.Context ctx) {
        ctx.enqueueWork(() -> {
            if (ids.length > LIMIT || samples.length != ids.length * 6) return;
            for (int i = 0; i < ids.length; i++) {
                int k = i * 6;
                DanmakuClientHandler.applySteering(ids[i], new Vec3(samples[k], samples[k+1], samples[k+2]),
                        new Vec3(samples[k+3], samples[k+4], samples[k+5]));
            }
        });
        ctx.setPacketHandled(true);
    }
}
