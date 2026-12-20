package dev.xkmc.youkaishomecoming.mixin.client;

import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightCameraClient;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CombatFlightCameraMixin {

	@Shadow
	private boolean detached;

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Shadow
	protected abstract void setPosition(Vec3 pos);

	@Inject(method = "setup", at = @At("TAIL"))
	private void youkaishomecoming$applyCombatFlightCamera(BlockGetter level, Entity entity,
			boolean detached, boolean thirdPersonReverse, float partialTick, CallbackInfo ci) {
		var pose = CombatFlightCameraClient.computeCameraPose(level, entity, partialTick);
		if (pose == null) return;
		this.detached = pose.detached();
		this.setRotation(pose.yaw(), pose.pitch());
		this.setPosition(pose.position());
	}
}
