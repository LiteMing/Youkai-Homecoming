package dev.xkmc.youkaishomecoming.compat.ysm;

import net.minecraft.world.entity.LivingEntity;
import rip.ysm.api.entity.EntityPresentationAPI;

/** Loaded only behind the optional OYSM contract gate. No independent request store or sync. */
final class YsmPresentationRequests {
    static boolean play(LivingEntity entity, String clip, int ticks, String owner) {
        try { EntityPresentationAPI.playTransientOwned(entity, clip, ticks, owner); return true; }
        catch (IllegalArgumentException unavailableModel) { return false; }
    }
    static void release(LivingEntity entity, String owner) {
        var server = entity.getServer();
        if (entity.level().isClientSide || server == null) return;
        if (server.isSameThread()) EntityPresentationAPI.releaseOwned(entity, owner);
        else server.execute(() -> EntityPresentationAPI.releaseOwned(entity, owner));
    }
}
