package dev.xkmc.youkaishomecoming.content.spell.spellcard;

import dev.xkmc.youkaishomecoming.content.entity.danmaku.IYHDanmaku;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemLaserEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.TextDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.spell.definition.DanmakuColor;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterData;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.init.data.YHDamageTypes;
import dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public interface CardHolder {

	Vec3 center();

	Vec3 forward();

	@Nullable
	Vec3 target();

	RandomSource random();

	ItemDanmakuEntity prepareDanmaku(int life, Vec3 vec, YHDanmaku.Bullet type, DanmakuColor color);

	default ItemDanmakuEntity prepareDanmaku(int life, Vec3 vec, YHDanmaku.Bullet type, DyeColor color) {
		return prepareDanmaku(life, vec, type, DanmakuColor.of(color));
	}

	ItemLaserEntity prepareLaser(int life, Vec3 pos, Vec3 vec, float len, YHDanmaku.Laser type, DyeColor color);

	TextDanmakuEntity prepareTextDanmaku(int life, Vec3 pos, Vec3 dir, float size, String text, int textColor);

	void shoot(Entity danmaku);

	LivingEntity self();

	/** Whether this holder's spell may move its caster, independently of continuing projectile output. */
	default boolean allowsSpellMovement() {
		LivingEntity caster = self();
		return !(caster instanceof CardHolder holder) || holder == this || holder.allowsSpellMovement();
	}

	/** Explicit spell movement takes precedence over a caster's ordinary movement Goal this tick. */
	default void claimSpellMovement() {
		LivingEntity caster = self();
		if (caster instanceof CardHolder holder && holder != this) holder.claimSpellMovement();
	}

	/** Player STG power exposed to data-driven spells. Non-player casters have no power resource. */
	default double casterPower() {
		return 0;
	}

	default DamageSource getDanmakuDamageSource(IYHDanmaku danmaku) {
		return YHDamageTypes.danmaku(danmaku);
	}

	@Nullable
	Vec3 targetVelocity();

	ShooterEntity prepareShooter(ShooterData data, SpellCard spell);

	@Nullable
	LivingEntity targetEntity();

	float getDamage(YHDanmaku.IDanmakuType type);

}
