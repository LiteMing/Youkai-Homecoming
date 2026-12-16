package dev.xkmc.youkaishomecoming.content.spell.certification;

import dev.xkmc.youkaishomecoming.content.entity.youkai.SpellCertificationEntity;
import dev.xkmc.youkaishomecoming.content.capability.DanmakuProtection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.entity.PartEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuProxyEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.EntitySpellProxyEntity;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;

/**
 * Idempotent No-Hit contact gateway (design doc §8, D8).
 * <p>
 * Main entry is {@code IYHDanmaku.hurtTarget} (before hurt-time invul checks,
 * auto-bomb and damage events); {@code YHAttackListener.onHurt} is the legacy
 * fallback for any danmaku damage event that still surfaces. Both funnel here;
 * the state machine's transition to FAILED makes the gateway naturally
 * idempotent (a second contact on an already-failed trial does nothing).
 */
public final class CertificationContactGateway {

	private CertificationContactGateway() {
	}

	/** Child shooters and player proxies inherit their caster's trial boundary. */
	public static Entity caster(Entity owner) {
		for (int depth = 0; depth < 8; depth++) {
			if (owner instanceof SpellCertificationEntity) break;
			Entity next;
			if (owner instanceof DanmakuProxyEntity proxy) next = proxy.owner();
			else if (owner instanceof EntitySpellProxyEntity proxy) next = proxy.owner();
			else if (owner instanceof ShooterEntity shooter) next = shooter.getOwner();
			else break;
			if (next == null || next == owner) break;
			owner = next;
		}
		return owner;
	}

	/** Photography erases bullets. Neither side may use it to assist a no-bomb trial. */
	public static boolean blocksCapture(Entity source) {
		Entity owner = caster(source);
		return owner instanceof SpellCertificationEntity
				|| owner instanceof ServerPlayer player && CertificationManager.INSTANCE.isOccupyingCombat(player);
	}

	/** Exclude unrelated targets both at collision selection and at damage resolution. */
	public static boolean blocksContact(Entity source, Entity target) {
		while (target instanceof PartEntity<?> part) target = part.getParent();
		Entity owner = caster(source);
		if (owner instanceof SpellCertificationEntity trial) {
			return !(target instanceof ServerPlayer player) || trial.controller() == null
					|| !trial.controller().isActive() || trial.controller().author() != player;
		}
		if (target instanceof SpellCertificationEntity trial) {
			return !(owner instanceof ServerPlayer player) || trial.controller() == null
					|| !trial.controller().isActive() || trial.controller().author() != player;
		}
		return target instanceof ServerPlayer victim && CertificationManager.INSTANCE.isOccupyingCombat(victim)
				|| owner instanceof ServerPlayer player && CertificationManager.INSTANCE.isOccupyingCombat(player);
	}

	public static void onCertificationContact(SpellCertificationEntity entity, ServerPlayer target) {
		onCertificationContact(entity, target, true);
	}

	public static void onCertificationContact(SpellCertificationEntity entity, ServerPlayer target, boolean danmaku) {
		if (entity == null || entity.controller() == null
				|| danmaku && DanmakuProtection.isProtected(target)) return;
		entity.controller().onProjectileContact(target);
	}
}
