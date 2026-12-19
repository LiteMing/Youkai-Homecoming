package dev.xkmc.youkaishomecoming.content.entity.youkai;

import dev.xkmc.youkaishomecoming.content.entity.goal.YoukaiFlyCompanionGoal;
import dev.xkmc.youkaishomecoming.content.entity.goal.YoukaiFlightGoal;
import dev.xkmc.youkaishomecoming.content.entity.flight.ActorChunkLease;

import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import dev.xkmc.youkaishomecoming.content.spell.game.TouhouSpellCards;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jetbrains.annotations.Nullable;

@SerialClass
public class GeneralYoukaiEntity extends YoukaiEntity {

	private static final ResourceLocation SPELL = YoukaisHomecoming.loc("ex_rumia");
	public static final String COMBAT_AI_MODE_TAG = "CombatAiMode";

	public enum CombatAiMode {
		DEFAULT, LEGACY, FLIGHT, STATIC;

		public static CombatAiMode parse(String raw) {
			if (raw == null || raw.isBlank()) return DEFAULT;
			return switch (raw.trim().toLowerCase(java.util.Locale.ROOT)) {
				case "legacy" -> LEGACY;
				case "flight" -> FLIGHT;
				case "static" -> STATIC;
				case "default" -> DEFAULT;
				default -> throw new IllegalArgumentException("Unknown combat AI mode: " + raw + " (use legacy, flight, static, or default)");
			};
		}
	}

	private int tickAggressive;
	private YoukaiFlightGoal flightGoal;
	private ActorChunkLease chunkLease;
	private YoukaiFlyCompanionGoal<GeneralYoukaiEntity> companionGoal;
	private CombatAiMode combatAiMode = CombatAiMode.DEFAULT;

	public YoukaiFlightGoal flightGoal() { return flightGoal; }

	public CombatAiMode getCombatAiMode() { return combatAiMode; }

	public boolean isStaticCombatAi() {
		return combatAiMode == CombatAiMode.STATIC;
	}

	public boolean usesLegacyCombatAi() {
		if (combatAiMode == CombatAiMode.LEGACY || combatAiMode == CombatAiMode.STATIC) return true;
		if (combatAiMode == CombatAiMode.FLIGHT) return false;
		try {
			return dev.xkmc.youkaishomecoming.init.data.YHModConfig.COMMON.flightDefaultLegacyCombatAi.get();
		} catch (IllegalStateException e) {
			return false;
		}
	}

	public void setCombatAiMode(CombatAiMode mode) {
		CombatAiMode next = mode == null ? CombatAiMode.DEFAULT : mode;
		boolean wasLegacy = usesLegacyCombatAi();
		this.combatAiMode = next;
		boolean nowLegacy = usesLegacyCombatAi();
		if (!wasLegacy && nowLegacy && flightGoal != null && !flightGoal.hasRoute()) {
			stopFlightGoal();
		}
		if (isStaticCombatAi() && !isFlightControlled() && !isSpellMovementControlled()
				&& !isBeaten() && !isSleeping()) {
			getNavigation().stop();
			resetFlightDodge();
		}
	}

	@Override
	public ActorChunkLease actorChunkLeases() {
		if (chunkLease == null) chunkLease = new ActorChunkLease(this);
		return chunkLease;
	}

	@Override
	public YoukaiFlyCompanionGoal<?> companionFlightGoal() { return companionGoal; }

	public GeneralYoukaiEntity(EntityType<? extends GeneralYoukaiEntity> pEntityType, Level pLevel) {
		super(pEntityType, pLevel);
	}


	protected void registerGoals() {
		super.registerGoals();
		registerCombatGoals();
		goalSelector.addGoal(6, new FloatGoal(this));
		goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8) {
			@Override public boolean canUse() { return !isStaticCombatAi() && super.canUse(); }
			@Override public boolean canContinueToUse() { return !isStaticCombatAi() && super.canContinueToUse(); }
		});
		goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 24));
		goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		targetSelector.addGoal(1, new MultiHurtByTargetGoal(this, GeneralYoukaiEntity.class));
		targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, true,
				entity -> !isSleeping() && wouldAttack(entity)));
	}

	protected void registerCombatGoals() {
		registerCombatGoals(true);
	}

	/** Legacy mobs keep their simple attack movement; explicit flight routes remain available. */
	protected final void registerCombatGoals(boolean automaticCombat) {
		flightGoal = new YoukaiFlightGoal(this, automaticCombat);
		companionGoal = new YoukaiFlyCompanionGoal<>(this);
		if (automaticCombat) {
			goalSelector.addGoal(4, companionGoal);
			goalSelector.addGoal(5, flightGoal);
			// Retain legacy attack goal as fallback when per-entity or config mode selects LEGACY AI.
			goalSelector.addGoal(6, new YoukaiAttackGoal<>(this, this::isStaticCombatAi));
		} else {
			goalSelector.addGoal(3, flightGoal);
			goalSelector.addGoal(4, new YoukaiAttackGoal<>(this, this::isStaticCombatAi));
			goalSelector.addGoal(5, companionGoal);
		}
	}

	protected boolean wouldAttack(LivingEntity entity) {
		if (shouldIgnore(entity)) return false;
		return entity.hasEffect(YHEffects.YOUKAIFYING.get());
	}

	@Override
	public boolean shouldHurt(LivingEntity le) {
		if (shouldIgnore(le)) return false;
		return super.shouldHurt(le) || wouldAttack(le);
	}

	@Override
	protected void customServerAiStep() {
		LivingEntity target = getTarget();
		if (isStaticCombatAi() && target != null
				&& !isFlightControlled() && !isSpellMovementControlled() && !isSleeping() && !isBeaten()) {
			getLookControl().setLookAt(target, 10.0F, 10.0F);
		}
		super.customServerAiStep();
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide()) {
			if (shouldShowSpellCircle()) {
				if (tickAggressive < 20)
					tickAggressive++;
			} else if (tickAggressive > 0) {
				tickAggressive--;
			}
		}
	}

	@Override
	public boolean shouldShowSpellCircle() {
		return level().isClientSide() ? clientInDanmakuCombat || isAggressive() : getTarget() != null;
	}

	@Override
	public @Nullable ResourceLocation getSpellCircle() {
		if (!shouldShowSpellCircle()) {
			return null;
		}
		return SPELL;
	}

	@Override
	public float getCircleSize(float pTick) {
		return tickAggressive == 0 ? 0 : Math.min(1, (tickAggressive + pTick) / 20f);
	}

	@Nullable
	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor pLevel, DifficultyInstance pDifficulty, MobSpawnType pReason, @Nullable SpawnGroupData pSpawnData, @Nullable CompoundTag pDataTag) {
		initSpellCard();
		return super.finalizeSpawn(pLevel, pDifficulty, pReason, pSpawnData, pDataTag);
	}

	@Override
	public void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		if (combatAiMode != CombatAiMode.DEFAULT) {
			tag.putString(COMBAT_AI_MODE_TAG, combatAiMode.name().toLowerCase(java.util.Locale.ROOT));
		}
	}

	@Override
	public void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		if (tag.contains(COMBAT_AI_MODE_TAG, net.minecraft.nbt.Tag.TAG_STRING)) {
			try {
				combatAiMode = CombatAiMode.parse(tag.getString(COMBAT_AI_MODE_TAG));
			} catch (IllegalArgumentException ignored) {
				combatAiMode = CombatAiMode.DEFAULT;
			}
		} else {
			combatAiMode = CombatAiMode.DEFAULT;
		}
		if (tag.contains("SpellRuntime") && spellRuntime == null) {
			var runtimeTag = tag.getCompound("SpellRuntime");
			var spellId = ResourceLocation.tryParse(runtimeTag.getString("DefinitionId"));
			if (spellId != null) {
				var def = SpellRegistry.get(spellId);
				if (def != null) {
					setSpellRuntime(new SpellRuntime(def));
				}
			}
		}
		String id = getModelId();
		// Reconstruct spell if:
		// 1. spellCard is completely null (legacy fallback), OR
		// 2. spellCard exists but card is null AND no spellRuntime (migrated data-driven spell lost on save/load)
		if (!id.isEmpty() && (spellCard == null || (spellCard.card == null && spellRuntime == null))) {
			TouhouSpellCards.setSpell(this, id);
		}
		// Restore SpellRuntime state AFTER reconstruction
		if (tag.contains("SpellRuntime") && spellRuntime != null) {
			spellRuntime.loadFromTag(tag.getCompound("SpellRuntime"));
		}
	}

	public void initSpellCard() {
	}

}
