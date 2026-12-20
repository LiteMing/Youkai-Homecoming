package dev.xkmc.youkaishomecoming.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatGlideRenderScope;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderDispatcher.class)
public abstract class CombatGlideRenderDispatcherMixin {

	@WrapOperation(method = "render",
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
	private <T extends Entity> void youkaishomecoming$visualGlideRenderScope(
			EntityRenderer<T> renderer, T entity, float yaw, float partialTick,
			PoseStack pose, MultiBufferSource buffer, int light, Operation<Void> original) {
		if (!(entity instanceof LocalPlayer player) || !CombatFlightGlideClient.isVisualGlideActive(player)
				|| dev.xkmc.youkaishomecoming.compat.ysm.YSMClientCompat.isGuiRenderContext()) {
			original.call(renderer, entity, yaw, partialTick, pose, buffer, light);
			return;
		}
		boolean prevScope = CombatGlideRenderScope.enter();
		boolean prevFlying = player.getAbilities().flying;
		// OpenYSM checks abilities.flying before elytra_fly; hide it only inside this render frame.
		player.getAbilities().flying = false;
		try {
			original.call(renderer, entity, yaw, partialTick, pose, buffer, light);
		} finally {
			player.getAbilities().flying = prevFlying;
			CombatGlideRenderScope.exit(prevScope);
		}
	}
}
