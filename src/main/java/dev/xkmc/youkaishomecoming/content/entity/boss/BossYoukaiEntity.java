package dev.xkmc.youkaishomecoming.content.entity.boss;

import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.entity.youkai.CombatProgress;
import dev.xkmc.youkaishomecoming.content.entity.youkai.GeneralYoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.spell.SpellProgressColor;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHDamageTypes;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fluids.FluidType;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

@SerialClass
public class BossYoukaiEntity extends GeneralYoukaiEntity {

	public static AttributeSupplier.Builder createAttributes() {
		return YoukaiEntity.createAttributes()
				.add(Attributes.MAX_HEALTH, 200)
				.add(Attributes.ATTACK_DAMAGE, 10)
				.add(Attributes.FOLLOW_RANGE, 128);
	}


	protected final ServerBossEvent bossEvent = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.RED,
			BossEvent.BossBarOverlay.NOTCHED_20);
	private boolean ticking = false;

	@SerialClass.SerialField
	private ResourceLocation spawnDimension;

	public BossYoukaiEntity(EntityType<? extends BossYoukaiEntity> pEntityType, Level pLevel) {
		super(pEntityType, pLevel);
		setPersistenceRequired();
		// Boss bar only shows during combat (see customServerAiStep).
		bossEvent.setVisible(false);
	}

	@Override
	public boolean shouldHurt(LivingEntity le) {
		if (shouldIgnore(le))
			return false;
		return le instanceof Enemy || super.shouldHurt(le);
	}

	@Override
	public boolean canBeAffected(MobEffectInstance ins) {
		return acceptsEffectWithImmunity(ins.getEffect());
	}

	@Override
	public void tick() {
		if (spawnDimension == null) {
			spawnDimension = level().dimension().location();
		} else if (!spawnDimension.equals(level().dimension().location())) {
			if (!YHModConfig.COMMON.canReimuTeleportToOtherDimension.get())
				discard();
		}
		ticking = true;
		double maxSpeed = 0.5;
		if (!isFlightControlled() && getDeltaMovement().length() > maxSpeed) {
			setDeltaMovement(getDeltaMovement().normalize().scale(maxSpeed));
		}
		validateData();
		super.tick();
		ticking = false;
	}

	@Override
	public void aiStep() {
		if (hurtCD < 1000)
			hurtCD++;
		super.aiStep();

		if (!getActiveEffectsMap().isEmpty()) {
			var effectsToRemove = getActiveEffectsMap().keySet().stream()
					.filter(effect -> !acceptsEffectWithImmunity(effect))
					.toList();

			for (var effect : effectsToRemove) {
				removeEffect(effect);
			}
		}
	}

	private int hurtCD = 0;
	private boolean hurtCall = false;
	private boolean chaotic = false;
	private final BossDanmakuBucket danmakuBucket = new BossDanmakuBucket();

	protected int getCD(DamageSource source) {
		if (BossDanmakuBucket.appliesTo(source)) {
			return BossDanmakuBucket.minIntervalTicks();
		}
		if (!YHModConfig.COMMON.reimuExtraDamageCoolDown.get())
			return 10;
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY))
			return 10;
		if (source.getEntity() instanceof Player pl && pl.getAbilities().instabuild)
			return 10;
		if (source.is(YHDamageTypes.DANMAKU))
			return 20;
		if (source.is(DamageTypeTags.BYPASSES_COOLDOWN))
			return 30;
		return 50;
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (ticking || source.getEntity() == this) {
			if (!source.is(DamageTypes.GENERIC_KILL))
				return false;
			else {
				var target = getTarget();
				if (target != null && amount >= getCombatProgress() && !isRemoved()) {
					trySummonReinforcementOnDeath(target);
					discard();
				}
			}
		}
		if (getTarget() instanceof Player && !(source.getEntity() instanceof Player))
			return false;
		if (source.getEntity() instanceof LivingEntity le) {
			setLastHurtByMob(le);
			targets.checkTarget();
		}
		if (!source.is(DamageTypes.GENERIC_KILL) || source.getEntity() != null) {
			if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) &&
					!(source.getEntity() instanceof LivingEntity))
				return false;
			if (source.getEntity() instanceof LivingEntity le) {
				if (shouldIgnore(le))
					return false;
			}
			int cd = getCD(source);
			if (hurtCD < cd) {
				return false;
			}
		}
		boolean softDecay = BossDanmakuBucket.appliesTo(source);
		if (!softDecay) hurtCD = 0;
		boolean previousHurtCall = hurtCall;
		hurtCall = true;
		try {
			boolean accepted = super.hurt(source, amount);
			if (accepted && softDecay) {
				hurtCD = 0;
				hurtTime = Math.min(hurtTime, 4);
			}
			return accepted;
		} finally {
			hurtCall = previousHurtCall;
		}
	}

	@Override
	public boolean canSwimInFluidType(FluidType type) {
		return true;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	private float illegalDamage = 0;

	protected void notifyIllegalDamage(float amount, @Nullable Entity causer) {
		illegalDamage += amount;
		if (illegalDamage > 200) {
			setFlag(32, true);
		}
	}

	protected float clampDamage(DamageSource source, float amount) {
		if (!hurtCall) {
			notifyIllegalDamage(amount, source.getEntity());
			return 0;
		}
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			if (source.getEntity() instanceof LivingEntity le) {
				if (le instanceof ServerPlayer sp) {
					if (sp.isCreative()) {
						return amount;
					}
				}
			} else {
				if (source.is(DamageTypes.FELL_OUT_OF_WORLD)) {
					if (amount > 4) {
						notifyIllegalDamage(amount - 4, source.getEntity());
					}
					return Math.min(4, amount);
				}
				if (source.is(DamageTypes.GENERIC_KILL)) {
					return amount;
				}
			}
		}
		int reduction = damageLimit();
		if (BossDanmakuBucket.appliesTo(source)) {
			return danmakuBucket.settle(level().getGameTime(), getMaxHealth(), reduction, source, amount);
		}
		float ans = Math.min(getMaxHealth() / reduction, amount);
		if (YHModConfig.COMMON.reimuDamageReduction.get() && !source.is(YHDamageTypes.DANMAKU_TYPE))
			ans /= nonDanmakuReduction();
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			notifyIllegalDamage(amount - ans, source.getEntity());
		}
		return ans;
	}

	protected int damageLimit() {
		return 20;
	}

	protected int nonDanmakuReduction() {
		return 5;
	}

	@Override
	protected final void actuallyHurt(DamageSource source, float amount) {
		if (!hurtCall) {
			notifyIllegalDamage(amount, source.getEntity());
			return;
		}
		super.actuallyHurt(source, amount);
	}

	@Override
	protected void hurtFinal(DamageSource source, float amount) {
		if (!Float.isFinite(amount))
			return;
		amount = clampDamage(source, amount);
		if (amount <= 0)
			return;
		super.hurtFinal(source, amount);
	}

	@Override
	public void setHealth(float val) {
		if (!Float.isFinite(val))
			return;
		if (level().isClientSide()) {
			setCombatProgress(val);
		}
		float health = getCombatProgress();
		if (tickCount > 5 && val <= health) {
			notifyIllegalDamage(health - val, null);
			return;
		}
		setCombatProgress(val);
	}

	@Override
	public void setCombatProgress(float amount) {
		if (combatProgress != null) {
			float health = combatProgress.progress;
			// A 600 HP spell on a 200 HP entity legitimately projects to 200 in
			// vanilla data. Only an unexpected loss in that projection is illegal.
			float expectedVanilla = CombatProgress.vanillaHealth(health, getMaxHealth());
			if (expectedVanilla > getVanillaProgress()) {
				notifyIllegalDamage(expectedVanilla - getVanillaProgress(), null);
			}
			if (health > getCombatProgress()) {
				notifyIllegalDamage(health - getCombatProgress(), null);
				setFlag(32, true);
			}
		}
		super.setCombatProgress(amount);
	}

	public void heal(float original) {
		var heal = ForgeEventFactory.onLivingHeal(this, original);
		heal = Math.max(original, heal);
		if (heal <= 0)
			return;
		float f = getCombatProgress();
		if (f > 0) {
			setHealth(f + heal);
		}
	}

	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		if (hasCustomName()) {
			bossEvent.setName(getDisplayName());
		}

	}

	public void setCustomName(@Nullable Component pName) {
		super.setCustomName(pName);
		bossEvent.setName(getDisplayName());
	}

	@SerialClass.SerialField
	protected int noTargetTime;

	@Override
	protected void customServerAiStep() {
		if (isBeaten()) {
			bossEvent.setVisible(false);
			return;
		}
		super.customServerAiStep();
		if (combatProgress != null && getCombatProgress() != combatProgress.progress) {
			bossEvent.setProgress(random().nextFloat());
			return;
		}
		updateBossBarProjection();
		if (getTarget() == null || !getTarget().isAlive()) {
			chaotic = false;
			noTargetTime++;
			boolean doHeal = noTargetTime >= 20 && tickCount % 20 == 0;
			doHeal |= getCombatProgress() < getMaxHealth();
			if (doHeal && getLastHurtByMob() instanceof Player player && player.getAbilities().instabuild) {
				if (tickCount - getLastHurtByMobTimestamp() < 100) {
					doHeal = false;
				}
			}
			if (doHeal) {
				setHealth(getMaxHealth());
				if (getFlag(32)) {
					setFlag(32, false);
				}
			}
		} else {
			noTargetTime = 0;
		}
		// Boss bar only during combat: shown while a target exists, hidden
		// 40 ticks after losing it (mirrors MaidenEntity; moved here so all
		// bosses share the same non-combat visibility behavior).
		if (noTargetTime == 0) {
			bossEvent.setVisible(true);
		}
		if (noTargetTime > 40) {
			bossEvent.setVisible(false);
		}
	}

	private void updateBossBarProjection() {
		float progress = getCombatProgress();
		float maximum = combatProgress == null ? getMaxHealth()
				: combatProgress.getMaxProgress(getMaxHealth());
		Component name = getDisplayName();
		if (spellRuntime != null && spellRuntime.getSpellHealthTotal() > 0) {
			int total = spellRuntime.getSpellHealthTotal();
			int completed = Math.min(total, spellRuntime.getSpellHealthCompleted());
			int segmentMaximum = spellRuntime.getSpellMaxHealth();
			double remaining = total - completed;
			if (segmentMaximum > 0) {
				remaining = Math.max(0, remaining - segmentMaximum)
						+ Mth.clamp(progress, 0, segmentMaximum);
			}
			progress = (float) remaining;
			maximum = total;

			int duration = spellRuntime.getSpellDurationTicks();
			if (duration > 0) {
				int remainingTicks = Math.max(0, duration - spellRuntime.getSpellElapsedTicks());
				int remainingSeconds = (remainingTicks + 19) / 20;
				name = Component.empty().append(name).append(Component.literal(
						"  " + remainingSeconds + "s").withStyle(ChatFormatting.AQUA));
			}
		}
		bossEvent.setProgress(maximum <= 0 ? 0 : Mth.clamp(progress / maximum, 0, 1));
		bossEvent.setName(name);
		bossEvent.setColor(SpellProgressColor.bossBarColor(this, BossEvent.BossBarColor.RED));
	}

	@Override
	public void beginDanmakuDefeat() {
		super.beginDanmakuDefeat();
		bossEvent.setVisible(false);
	}

	public boolean isChaotic() {
		return getFlag(32) || chaotic || combatProgress != null && getCombatProgress() != combatProgress.progress;
	}

	public void startSeenByPlayer(ServerPlayer pPlayer) {
		super.startSeenByPlayer(pPlayer);
		this.bossEvent.addPlayer(pPlayer);
	}

	public void stopSeenByPlayer(ServerPlayer pPlayer) {
		super.stopSeenByPlayer(pPlayer);
		this.bossEvent.removePlayer(pPlayer);
	}

	@Override
	public boolean canChangeDimensions() {
		return YHModConfig.COMMON.canReimuTeleportToOtherDimension.get();
	}

	@Override
	public void checkDespawn() {
		// Boss 永远不应被原版远距离清除机制移除
		this.noActionTime = 0;
	}


}
