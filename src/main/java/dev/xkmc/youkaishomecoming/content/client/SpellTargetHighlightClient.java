package dev.xkmc.youkaishomecoming.content.client;

import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

/** Client-only spell aim presentation, independent of the authoritative lock-on state. */
@OnlyIn(Dist.CLIENT)
public final class SpellTargetHighlightClient {

	private static boolean enabled = true;
	@Nullable private static LivingEntity highlightedTarget;

	private SpellTargetHighlightClient() {}

	/** Session-local script gate; the client's configuration remains the master switch. */
	public static void setEnabled(boolean value) {
		enabled = value;
		if (!value) clearTarget();
	}

	public static boolean isEnabled() {
		return enabled && YHModConfig.CLIENT.spellTargetHighlightEnabled.get();
	}

	public static void tick() {
		Player player = Minecraft.getInstance().player;
		highlightedTarget = canHighlightTarget(player) ? findAimedTarget(player) : null;
	}

	public static boolean shouldHighlight(Entity entity) {
		Player player = Minecraft.getInstance().player;
		return entity == highlightedTarget && canHighlightTarget(player)
				&& isEligibleTarget(player, highlightedTarget);
	}

	public static boolean canHighlightTarget(@Nullable Player player) {
		return player != null && isEnabled() && GrazeCapability.HOLDER.get(player).isInDanmakuCombat()
				&& (GrazeHelper.isSpellStack(player.getMainHandItem()) || GrazeHelper.isSpellStack(player.getOffhandItem()))
				&& DanmakuClientState.canUseSpellAttacks(player);
	}

	/** Prevent YH's target and duel indicators from marking excluded spell entities. */
	public static boolean shouldSuppressTargetMark(Entity entity) {
		Player player = Minecraft.getInstance().player;
		return player != null && isForbiddenSpellTarget(player, entity);
	}

	public static boolean isForbiddenSpellTarget(Player player, @Nullable Entity entity) {
		return entity instanceof LivingEntity living && GrazeHelper.isForbiddenSpellAimTarget(player, living);
	}

	/** Aim queries stay available when highlighting is disabled. Never changes a server target. */
	@Nullable
	public static LivingEntity findAimedTarget(Player player) {
		var start = player.getEyePosition();
		var ray = player.getViewVector(1).scale(GrazeHelper.SPELL_TARGET_RANGE);
		var hit = ProjectileUtil.getEntityHitResult(player, start, start.add(ray),
				player.getBoundingBox().expandTowards(ray).inflate(1),
				entity -> entity instanceof LivingEntity living && entity.isAlive() && entity.isPickable()
						&& !entity.isSpectator() && GrazeHelper.canAimSpellAt(player, living),
				(double) GrazeHelper.SPELL_TARGET_RANGE * GrazeHelper.SPELL_TARGET_RANGE);
		return hit != null && hit.getEntity() instanceof LivingEntity target
				&& isEligibleTarget(player, target) ? target : null;
	}

	public static boolean isEligibleTarget(Player player, @Nullable LivingEntity target) {
		if (target == null || target == player || !target.isAlive() || target.isRemoved()
				|| target.level() != player.level() || !target.isPickable() || target.isSpectator()
				|| !GrazeHelper.canAimSpellAt(player, target)
				|| target.isAlliedTo(player) || player.isAlliedTo(target)
				|| player.distanceToSqr(target) > (double) GrazeHelper.SPELL_TARGET_RANGE * GrazeHelper.SPELL_TARGET_RANGE) return false;
		// Aimed neutral mobs are valid attack intents. Player highlighting also supports invitations;
		// it does not itself grant the PvP consent required by the server.
		return !(target instanceof ShooterEntity) || GrazeHelper.isValidPlayerSpellTarget(player, target);
	}

	public static void clearTarget() {
		highlightedTarget = null;
	}

	public static void reset() {
		clearTarget();
		enabled = true;
	}
}
