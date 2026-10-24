package dev.xkmc.youkaishomecoming.compat.stg;

import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicSpellTargetToServer;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Client state projection and server-validated requests for scripts and integrations. */
@OnlyIn(Dist.CLIENT)
public final class YHStgClient {

	private YHStgClient() {
	}

	public static boolean isClassicControlEnabled() {
		return ClassicControlClient.isEnabled();
	}

	public static String getControlMode() {
		return isClassicControlEnabled() ? "classic" : "modern";
	}

	/** Requests an explicit spell aim target; null releases it. True means queued, not accepted. */
	public static boolean setSpellAimTarget(@Nullable LivingEntity target) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null || minecraft.getConnection() == null) return false;
		if (target != null && (!isClassicControlEnabled() || !target.isAlive()
				|| target.level() != minecraft.level || target == minecraft.player)) return false;
		YoukaisHomecoming.HANDLER.toServer(new ClassicSpellTargetToServer(target == null ? -1 : target.getId()));
		return true;
	}
}
