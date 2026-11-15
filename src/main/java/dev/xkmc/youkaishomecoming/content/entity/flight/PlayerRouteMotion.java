package dev.xkmc.youkaishomecoming.content.entity.flight;

import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

/** A short, server-issued motion lease. Never grants mayfly or moves a server player twice. */
public final class PlayerRouteMotion {

	private record Lease(Vec3 velocity, long until, int reached, int count, boolean face, float yaw, float pitch,
			net.minecraft.resources.ResourceLocation dimension) { }
	private static final Map<Player, Lease> CLIENT = new WeakHashMap<>();
	private PlayerRouteMotion() { }

	public static boolean eligible(Player player) {
		return player.isAlive() && !player.isRemoved() && !player.isSpectator() && !player.isSleeping()
				&& !player.isPassenger() && !player.isFallFlying() && !player.isInWaterOrBubble() && !player.isInLava()
				&& !player.hasEffect(YHEffects.BEATEN.get()) && !player.hasEffect(MobEffects.LEVITATION);
	}

	public static boolean spellOwnsMovement(Player player) {
		return player instanceof ServerPlayer server ? SpellContainer.restrictsManualMovement(server)
				: GrazeCapability.HOLDER.get(player).isSpellMovementRestricted();
	}

	public static boolean controls(Player player) {
		if (player instanceof ServerPlayer server) return PlayerFlightRoutes.controls(server);
		Lease lease = CLIENT.get(player);
		return lease != null && player.tickCount <= lease.until() && player.level().dimension().location().equals(lease.dimension())
				&& eligible(player) && !spellOwnsMovement(player);
	}

	public static int reached(Player player) { var lease = CLIENT.get(player); return lease == null ? 0 : lease.reached(); }
	public static int count(Player player) { var lease = CLIENT.get(player); return lease == null ? 0 : lease.count(); }

	/** Called on the client main thread, only after packet dimension/entity checks. */
	public static void receive(Player player, boolean active, Vec3 velocity, int ticks, int reached, int count,
			boolean face, float yaw, float pitch) {
		if (!active) {
			if (CLIENT.remove(player) != null && eligible(player) && !spellOwnsMovement(player)) player.setDeltaMovement(Vec3.ZERO);
			return;
		}
		CLIENT.put(player, new Lease(velocity, player.tickCount + ticks, reached, count, face, yaw, pitch,
				player.level().dimension().location()));
	}

	public static void clearClient() { CLIENT.clear(); }

	/** Player.travel is the one integrator; normal position packets still pass vanilla server collision checks. */
	public static boolean travel(Player player) {
		if (!controls(player)) {
			if (player.level().isClientSide() && CLIENT.remove(player) != null && eligible(player) && !spellOwnsMovement(player))
				player.setDeltaMovement(Vec3.ZERO);
			return false;
		}
		player.resetFallDistance();
		if (player.level().isClientSide() && player.isControlledByLocalInstance()) {
			Lease lease = CLIENT.get(player);
			Vec3 velocity = lease.velocity();
			if (blockedReason(player, player.getBoundingBox().expandTowards(velocity)) != null) velocity = Vec3.ZERO;
			player.setDeltaMovement(velocity);
			player.move(MoverType.SELF, velocity);
			if (lease.face()) { player.setYRot(lease.yaw()); player.setXRot(lease.pitch()); }
			player.calculateEntityAnimation(false);
		}
		return true;
	}

	/** Full swept body, world border and loaded chunks; never asks the level to load a chunk. */
	public static String blockedReason(Player player, AABB box) {
		var level = player.level();
		if (box.minY < level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight()
				|| !level.getWorldBorder().isWithinBounds(box)) return "OUT_OF_BOUNDS";
		for (int x = ((int) Math.floor(box.minX)) >> 4; x <= ((int) Math.floor(box.maxX)) >> 4; x++) {
			for (int z = ((int) Math.floor(box.minZ)) >> 4; z <= ((int) Math.floor(box.maxZ)) >> 4; z++) {
				if (!level.hasChunk(x, z) || level instanceof ServerLevel server
						&& !server.isPositionEntityTicking(new BlockPos(x << 4, (int) box.minY, z << 4))) return "UNLOADED";
			}
		}
		return level.noCollision(player, box.deflate(1.0e-7)) ? null : "BLOCKED_TERRAIN";
	}
}
