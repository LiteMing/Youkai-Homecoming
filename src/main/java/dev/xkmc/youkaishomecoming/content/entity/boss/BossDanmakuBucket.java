package dev.xkmc.youkaishomecoming.content.entity.boss;

import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.init.data.YHDamageTypes;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Shared soft-decay DPS token bucket for Boss danmaku settlement (both {@link BossYoukaiEntity}
 * and Boss-defense {@link ShooterEntity}).
 *
 * <p>Decouples high-frequency STG hit feel from Boss time-to-kill:
 * <ul>
 *   <li>Steady-state 0P DPS baseline equals {@code maxHealth / damageLimit} (matching legacy
 *       {@code BossYoukaiEntity}'s {@code maxHealth / 20} per 20-tick cooldown).</li>
 *   <li>Scales linearly with the attacking player's effective Power level:
 *       {@code 1.0 + power * bossDanmakuBucketPowerScale} (default {@code 0.25/P}: 0P = 1.0x, 4P = 2.0x).</li>
 *   <li>Damage within bucket tokens lands at 100%; overflow above the bucket softly decays by
 *       {@code bossDanmakuBucketOverflowRatio} (default 0.20) instead of being silently swallowed.</li>
 * </ul>
 */
public final class BossDanmakuBucket {

	public enum Mode {
		LEGACY_COOLDOWN,
		SOFT_DECAY_BUCKET
	}

	private long lastGameTime = Long.MIN_VALUE;
	private double tokens = Double.NaN;

	public static boolean isSoftDecayEnabled() {
		return YHModConfig.COMMON.bossDanmakuSettlementMode.get() == Mode.SOFT_DECAY_BUCKET;
	}

	public static boolean usesSoftDecayBucket(Entity target, DamageSource source) {
		return (target instanceof BossYoukaiEntity || target instanceof ShooterEntity shooter && shooter.hasBossDefense())
				&& appliesTo(source);
	}

	public static boolean appliesTo(DamageSource source) {
		// Danmaku damage already bypasses vanilla cooldown via the damage-type tag.
		// Damage types without that tag still follow both legacy cooldown layers.
		return source.is(YHDamageTypes.DANMAKU_TYPE) && source.is(DamageTypeTags.BYPASSES_COOLDOWN)
				&& !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && isSoftDecayEnabled();
	}

	public static int minIntervalTicks() {
		return YHModConfig.COMMON.bossDanmakuBucketMinIntervalTicks.get();
	}

	public float settle(long gameTime, float maxHealth, int damageLimit, DamageSource source, float incomingAmount) {
		double power = source.getEntity() instanceof Player player ? GrazeHelper.getEffectivePowerLevel(player) : 0;
		return settleAtPower(gameTime, maxHealth, damageLimit, power, incomingAmount);
	}

	float settleAtPower(long gameTime, float maxHealth, int damageLimit, double power, float incomingAmount) {
		if (!Float.isFinite(incomingAmount) || incomingAmount <= 0 || !Float.isFinite(maxHealth) || maxHealth <= 0) {
			return 0;
		}
		double baseDps = maxHealth / (double) Math.max(1, damageLimit);
		double capacity = baseDps * YHModConfig.COMMON.bossDanmakuBucketBurstSeconds.get();
		if (lastGameTime == Long.MIN_VALUE || gameTime < lastGameTime) {
			tokens = capacity;
		} else {
			tokens = Math.min(capacity, tokens + baseDps * (gameTime - lastGameTime) / 20);
		}
		lastGameTime = gameTime;

		// Keep one shared pool in zero-Power units. Hitting with a different
		// Power level changes that hit's conversion rate, not the pool refill.
		double powerMultiplier = 1 + (Double.isFinite(power) ? Math.max(0, power) : 0)
				* YHModConfig.COMMON.bossDanmakuBucketPowerScale.get();
		double requested = Math.min(incomingAmount / powerMultiplier, baseDps);
		double full = Math.min(requested, tokens);
		tokens -= full;
		double overflow = (requested - full) * YHModConfig.COMMON.bossDanmakuBucketOverflowRatio.get();
		return (float) ((full + overflow) * powerMultiplier);
	}
}
