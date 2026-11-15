package dev.xkmc.youkaishomecoming.compat.touhoulittlemaid.fairy;

import com.github.tartaricacid.touhoulittlemaid.entity.monster.IHasPowerPoint;
import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.entity.UntargetedPlayerSpellHostile;
import dev.xkmc.youkaishomecoming.content.entity.fairy.FairyEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.spell.game.TouhouSpellCards;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

@SerialClass
public class SmallFairy extends FairyEntity implements IHasPowerPoint, UntargetedPlayerSpellHostile {

	private static final int MIN_POWER_POINT = 300;
	private static final int MAX_POWER_POINT = 500;

	public static AttributeSupplier.Builder createAttributes() {
		return YoukaiEntity.createAttributes()
				.add(Attributes.MAX_HEALTH, 10)
				.add(Attributes.ATTACK_DAMAGE, 2);
	}

	public SmallFairy(EntityType<? extends FairyEntity> type, Level level) {
		super(type, level);
	}

	@Override
	protected void registerCombatGoals() {
		registerCombatGoals(false);
	}

	@Override
	public float percentageDamage(LivingEntity le) {
		return super.percentageDamage(le) / 2;
	}

	@Override
	public int getPowerPoint() {
		return MIN_POWER_POINT + random().nextInt(MAX_POWER_POINT - MIN_POWER_POINT + 1);
	}

	@Override
	public boolean canEnterBeatenState() {
		return YHModConfig.COMMON.smallFairyCanBeBeaten.get();
	}

	@Override
	protected void tickDeath() {
		super.tickDeath();
		dropPowerPoint(this);
	}

	@Override
	public void initSpellCard() {
		TouhouSpellCards.setSpell(this, "fairy:" + random().nextInt(18));
	}

	@Override
	public double getStopRange() {
		return 4;
	}

	@Override
	public boolean shouldShowSpellCircle() {
		return false;
	}

	@Override
	public boolean shouldTickSpell() {
		return getTarget() != null;
	}

	@Override
	protected boolean shouldDespawnInPeaceful() {
		return true;
	}

}
