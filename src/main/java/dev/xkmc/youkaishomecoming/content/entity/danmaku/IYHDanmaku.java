package dev.xkmc.youkaishomecoming.content.entity.danmaku;

import dev.xkmc.youkaishomecoming.content.capability.DanmakuProtection;
import dev.xkmc.fastprojectileapi.collision.EntityInfo;
import dev.xkmc.fastprojectileapi.entity.GrazingEntity;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.entity.youkai.SpellCertificationEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationContactGateway;
import dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuDamageType;
import dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.events.GeneralEventHandlers;
import dev.xkmc.youkaishomecoming.init.data.YHDamageTypes;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;

public interface IYHDanmaku extends GrazingEntity {

	float GRAZE_RANGE = 1.5f;

	float damage(Entity target);

	SimplifiedProjectile self();

	/** Originating data-driven spell ID, or empty for projectiles without that provenance. */
	default String sourceSpellId() { return ""; }

	/** Resolved spawn metadata exposed to data-driven projectile callbacks. */
	default double callbackSourceSize() { return 1.0; }
	default double callbackSourceSpread() { return 0.0; }
	default double callbackSourceLifetime() { return 0.0; }
	default DanmakuColor callbackSourceColor() { return DanmakuColor.WHITE; }

	default boolean canHitDanmakuTarget(EntityInfo target) {
		return true;
	}

	default void restrictPlayerSpellDamage(@Nullable LivingEntity target) {
	}

	/** True only for projectiles emitted through a player spell-card holder. */
	default boolean isPlayerSpellProjectile() {
		return false;
	}

	default void setHarmfulPlayerSnapshot(java.util.Collection<java.util.UUID> playerIds) {
	}

	default boolean hasHarmfulPlayerSnapshot() {
		return false;
	}

	default boolean isHarmfulToPlayer(java.util.UUID playerId) {
		return true;
	}

	static boolean canPlayerSpellHit(IYHDanmaku projectile, EntityInfo candidate,
			boolean restricted, @Nullable java.util.UUID targetId) {
		if (!candidate.canReceiveDanmaku()) return false;
		if (!restricted) return true;
		if (targetId != null && targetId.equals(candidate.rootUuid())) return true;
		if (candidate.entity() instanceof Player) {
			// New projectiles use one authoritative snapshot for collision and client
			// fading. Explicit targets were accepted above.
			return canHitPlayerFromSnapshot(projectile.hasHarmfulPlayerSnapshot(),
					projectile.isHarmfulToPlayer(candidate.rootUuid()));
		}
		return candidate.untargetedPlayerSpellTarget();
	}

	static boolean canHitPlayerFromSnapshot(boolean snapshotPresent, boolean listed) {
		return snapshotPresent && listed;
	}

	@Override
	default float grazeRange() {
		return GRAZE_RANGE;
	}

	@Override
	default AABB alterHitBox(EntityInfo x, float radius, float graze) {
		if (x.ownerTrackedByYoukai() && x.entity() instanceof YoukaiEntity) {
			return x.boundingBox().inflate(GRAZE_RANGE);
		}
		return alterEntityHitBox(x, radius, graze);
	}

	default boolean shouldHurt(@Nullable Entity owner, Entity e) {
		if (owner == null || e instanceof DanmakuHostProxy) return false;
		if (owner instanceof YoukaiEntity youkai) {
			if (e instanceof LivingEntity le) {
				return youkai.shouldHurt(le);
			}
			return false;
		}
		return true;
	}

	/**
	 * Returns the per-danmaku damage type override, or null if none is set.
	 * Override this in subclasses that support data-driven damage type configuration.
	 */
	@Nullable
	default DanmakuDamageType getDamageTypeOverride() {
		return null;
	}

	default DamageSource source() {
		// Per-danmaku damage type override (set by data-driven fire_danmaku/fire_laser actions)
		DanmakuDamageType override = getDamageTypeOverride();
		if (override != null) {
			DamageSource dmgType = override.resolve(this);
			if (self().getOwner() instanceof LivingEntity le)
				dmgType = GeneralEventHandlers.modifyDamageType(le, dmgType, this);
			return dmgType;
		}
		DamageSource dmgType = YHDamageTypes.danmaku(this);
		if (self().getOwner() instanceof CardHolder youkai) {
			dmgType = youkai.getDanmakuDamageSource(this);
		}
		if (self().getOwner() instanceof LivingEntity le)
			dmgType = GeneralEventHandlers.modifyDamageType(le, dmgType, this);
		return dmgType;
	}

	default void hurtTarget(EntityHitResult result) {
		if (self().level().isClientSide) return;
		var e = result.getEntity();
		if (DanmakuProtection.isProtected(e)) return;
		if (e instanceof DanmakuHostProxy) return;
		if (e instanceof Player player && !GrazeHelper.canReceiveDanmaku(player)) return;
		// Certification No-Hit contact must precede hurt-time invul checks, auto-bomb
		// and damage events (design doc §8, D8): a hit is a hit even under i-frames.
		if (CertificationContactGateway.blocksContact(self().getOwner(), e)) return;
		if (e instanceof ServerPlayer sp && CertificationContactGateway.caster(self().getOwner()) instanceof SpellCertificationEntity cert) {
			CertificationContactGateway.onCertificationContact(cert, sp);
			return;
		}
		var source = source();
		// Accepted STG contacts must reach the resource state machine before
		// hurt-time suppression. Ordinary Youkai hits retain the legacy guard below.
		if (self().getOwner() instanceof YoukaiEntity youkai && e instanceof Player player) {
			var graze = GrazeCapability.HOLDER.get(player);
			if (graze.prepareDanmakuHitContext(youkai) && graze.shouldAbsorbDanmakuFrom(youkai)) {
				youkai.danmakuHitTarget(this, source, player);
				return;
			}
		}
		// Command-bound spells can be hosted by an ordinary Mob or by an invisible
		// EntitySpellProxyEntity. Their projectile owner is therefore not a
		// YoukaiEntity, so the normal hurt event is the only path in older code.
		// Resolve the STG contact here, before vanilla hurt-time and damage handling,
		// so /yhspell set has the same authoritative resource/combat behavior as a
		// native Youkai spell. The hurt listener remains a fallback for externally
		// generated danmaku damage events.
		if (self().getOwner() instanceof LivingEntity attacker && e instanceof Player player
				&& !(attacker instanceof YoukaiEntity)) {
			var graze = GrazeCapability.HOLDER.get(player);
			if (graze.prepareDanmakuHitContext(attacker) && graze.shouldAbsorbDanmakuFrom(attacker)) {
				graze.performDanmakuHit(attacker, damage(player), isPlayerSpellProjectile());
				return;
			}
		}
		if (e instanceof LivingEntity le
				&& !dev.xkmc.youkaishomecoming.content.entity.boss.BossDanmakuBucket.usesSoftDecayBucket(le, source)) {
			if (le.hurtTime > 0 && (YHModConfig.COMMON.invulFrameForDanmaku.get() || e instanceof Player || e instanceof YoukaiEntity)) {
				DamageSource last = le.getLastDamageSource();
				if (last != null && last.getDirectEntity() instanceof IYHDanmaku) {
					return;
				}
			}
		}
		LivingEntity target = null;
		while (e instanceof PartEntity<?> pe) {
			e = pe.getParent();
		}
		if (e instanceof LivingEntity le) target = le;
		var owner = self().getOwner();
		if (target != null && owner instanceof YoukaiEntity youkai) {
			youkai.danmakuHitTarget(this, source, target);
			return;
		}
		e.hurt(source, damage(e));
	}

	static AABB alterEntityHitBox(EntityInfo x, float radius, float graze) {
		var box = x.boundingBox();
		if (x.ownerTrackedByYoukai() && x.entity() instanceof YoukaiEntity) {
			return DanmakuHitBox.scaled(x.entity(), box).inflate(GRAZE_RANGE);
		}
		if (graze > 0) return box.inflate(radius + graze);
		return DanmakuHitBox.scaled(x.entity(), box).inflate(radius);
	}

	static AABB alterEntityHitBox(Entity x, float radius, float graze) {
		var box = x.getBoundingBox();
		if (graze > 0) return box.inflate(radius + graze);
		return DanmakuHitBox.scaled(x, box).inflate(radius);
	}

}
