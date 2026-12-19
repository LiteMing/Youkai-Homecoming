package dev.xkmc.youkaishomecoming.content.entity.boss;

import com.electronwill.nightconfig.core.CommentedConfig;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.init.data.YHDamageTypes;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.core.Holder;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;

public final class BossDanmakuBucketTest {
	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(BossDanmakuBucketTest.class, args)) return;
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		var settings = CommentedConfig.inMemory();
		YHModConfig.COMMON_SPEC.correct(settings);
		YHModConfig.COMMON_SPEC.setConfig(settings);

		var danmaku = source(true, true, false);
		if (BossDanmakuBucket.appliesTo(danmaku)) throw new AssertionError("old configs default to legacy");
		YHModConfig.COMMON.bossDanmakuSettlementMode.set(BossDanmakuBucket.Mode.SOFT_DECAY_BUCKET);
		if (!BossDanmakuBucket.appliesTo(danmaku)) throw new AssertionError("standard danmaku opts in");
		if (BossDanmakuBucket.appliesTo(source(true, false, false))
				|| BossDanmakuBucket.appliesTo(source(true, true, true))
				|| BossDanmakuBucket.appliesTo(source(false, true, false))) {
			throw new AssertionError("unrelated damage keeps its original rules");
		}

		var pool = new BossDanmakuBucket();
		expect(10, pool.settleAtPower(100, 200, 20, 0, 80), "per-hit cap");
		expect(12, pool.settleAtPower(100, 200, 20, 4, 80), "mixed Power takes tokens from the same pool");
		expect(2, pool.settleAtPower(100, 200, 20, 0, 80), "overflow decays");
		expect(6, pool.settleAtPower(110, 200, 20, 0, 80), "refill scales with elapsed ticks");
		expect(0, pool.settleAtPower(110, 200, 20, 0, Float.NaN), "invalid damage stays zero");
		expect(10, pool.settleAtPower(10, 200, 20, 0, 80), "clock rewind starts a fresh pool");
		expect(.1f, new BossDanmakuBucket().settleAtPower(100, 2, 20, 0, 1), "low-health shooter uses its own cap");
		System.out.println("BossDanmakuBucketTest passed");
	}

	private static DamageSource source(boolean danmaku, boolean bypassCooldown, boolean bypassProtection) {
		return new DamageSource(Holder.direct(new DamageType("boss_bucket_test", 0))) {
			@Override public boolean is(TagKey<DamageType> tag) {
				return tag.equals(YHDamageTypes.DANMAKU_TYPE) && danmaku
						|| tag.equals(DamageTypeTags.BYPASSES_COOLDOWN) && bypassCooldown
						|| tag.equals(DamageTypeTags.BYPASSES_INVULNERABILITY) && bypassProtection;
			}
		};
	}

	private static void expect(float expected, float actual, String name) {
		if (Math.abs(expected - actual) > 1e-5f) throw new AssertionError(name + ": " + actual);
	}
}
