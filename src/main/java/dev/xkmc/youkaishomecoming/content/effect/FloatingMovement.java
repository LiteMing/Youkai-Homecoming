package dev.xkmc.youkaishomecoming.content.effect;

import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Shared floating formula; it neither grants flight abilities nor integrates player position. */
public final class FloatingMovement {

	public record Settings(double height, int maxAmplifier, double damping, double airControl, double jumpDrag) {
		public static Settings configured() {
			var c = YHModConfig.COMMON;
			return new Settings(c.floatingBaseHeight.get(), c.floatingMaxAmplifier.get(),
					c.floatingVerticalDamping.get(), c.floatingAirControl.get(), c.floatingJumpDrag.get());
		}
	}

	private record Input(boolean jump, boolean descend, boolean pilot, long at) { }
	private static final Map<LivingEntity, Input> INPUTS = Collections.synchronizedMap(new WeakHashMap<>());
	private static volatile Settings clientSettings;

	private FloatingMovement() { }

	public static void receiveSettings(Settings settings) { clientSettings = settings; }
	public static void clearClientSettings() { clientSettings = null; }

	public static void input(LivingEntity entity, boolean jump, boolean descend, boolean pilot) {
		INPUTS.put(entity, new Input(jump, descend, pilot, entity.level().getGameTime()));
	}

	private static Input input(LivingEntity entity) {
		Input input = INPUTS.get(entity);
		long age = input == null ? 40 : entity.level().getGameTime() - input.at();
		if (age >= 0 && age < 40) return input;
		return new Input(false, entity.isShiftKeyDown(), false, entity.level().getGameTime());
	}

	private static Settings settings(LivingEntity entity) {
		return entity.level().isClientSide() && clientSettings != null ? clientSettings : Settings.configured();
	}

	public static boolean eligible(LivingEntity entity) {
		if (entity instanceof Player player && dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion.controls(player)) return false;
		if (!entity.hasEffect(YHEffects.FLOATING.get()) || !entity.isAlive() || entity.isRemoved()
				|| entity.isPassenger() || entity.isSleeping() || entity.isFallFlying() || entity.isNoGravity()
				|| entity.isInWaterOrBubble() || entity.isInLava() || entity.onClimbable()
				|| entity.hasEffect(MobEffects.LEVITATION) || entity.hasEffect(YHEffects.BEATEN.get())
				|| entity instanceof YoukaiEntity) return false;
		if (entity instanceof Player player) {
			if (player.isSpectator() || player.getAbilities().flying) return false;
			if (player instanceof ServerPlayer server ? SpellContainer.restrictsManualMovement(server)
					: GrazeCapability.HOLDER.get(player).isSpellMovementRestricted()) return false;
			if (input(player).pilot() && player.hasEffect(YHEffects.AUTO_DODGE.get())) return false;
		}
		return true;
	}

	private static double height(LivingEntity entity, Settings settings) {
		int amplifier = entity.getEffect(YHEffects.FLOATING.get()).getAmplifier();
		return settings.height() * (1 << Mth.clamp(amplifier, 0, settings.maxAmplifier()));
	}

	/** NaN means the sample would enter an unloaded chunk. */
	private static double distance(LivingEntity entity, double height, boolean requireSurface) {
		Vec3 feet = entity.position();
		Vec3 down = feet.add(0, -2 * height, 0);
		Vec3 eye = entity.getEyePosition();
		Vec3 ahead = eye.add(entity.getLookAngle().scale(2 * height));
		var level = entity.level();
		BlockPos min = BlockPos.containing(Math.min(feet.x, ahead.x), Math.min(down.y, ahead.y), Math.min(feet.z, ahead.z));
		BlockPos max = BlockPos.containing(Math.max(feet.x, ahead.x), Math.max(eye.y, ahead.y), Math.max(feet.z, ahead.z));
		if (!level.hasChunksAt(min, max)) return Double.NaN;
		var vertical = level.clip(new ClipContext(feet, down, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, entity));
		var forward = level.clip(new ClipContext(eye, ahead, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, entity));
		if (requireSurface && vertical.getType() == HitResult.Type.MISS && forward.getType() == HitResult.Type.MISS)
			return Double.NaN;
		return Math.min(vertical.getLocation().distanceTo(feet), forward.getLocation().distanceTo(feet));
	}

	public static double gravity(LivingEntity entity, double original) {
		if (!eligible(entity) || entity.onGround() || input(entity).descend()) return original;
		Settings settings = settings(entity);
		double height = height(entity, settings);
		double distance = distance(entity, height, false);
		if (!Double.isFinite(distance)) return original;
		return adjustedGravity(original, distance, height, entity.getDeltaMovement().y, settings.damping());
	}

	public static double adjustedGravity(double original, double distance, double height, double velocity, double damping) {
		return original * Mth.clamp((distance - height) / height, -1, 1) + velocity * damping;
	}

	public static float airControl(LivingEntity entity, float original) {
		return !eligible(entity) || entity.onGround() ? original
				: Math.max(original, (float) (entity.getSpeed() * settings(entity).airControl()));
	}

	public static void brakeDescent(LivingEntity entity) {
		if (!entity.isControlledByLocalInstance() || !eligible(entity) || !input(entity).jump()
				|| entity instanceof ServerPlayer) return;
		Vec3 velocity = entity.getDeltaMovement();
		if (velocity.y < 0) entity.setDeltaMovement(velocity.multiply(1, settings(entity).jumpDrag(), 1));
	}

	/** Narrow exemption for an authorized surface-relative hover, never for arbitrary flight. */
	public static boolean allowsHover(ServerPlayer player) {
		if (!eligible(player) || player.onGround() || input(player).descend()) return false;
		double height = height(player, settings(player));
		double distance = distance(player, height, true);
		return Double.isFinite(distance) && distance <= 2 * height;
	}
}
