package dev.xkmc.youkaishomecoming.content.spell.action;

import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.spell.definition.*;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyModifiers;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.SpellCard;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * A SpellCard implementation that executes data-driven SpellActions each tick.
 * Used by SpawnShooterAction to give a ShooterEntity a data-driven behavior.
 * <p>
 * Internally creates a minimal single-phase SpellDefinition + SpellRuntime
 * so that actions have access to phaseTick, variables, etc.
 */
@SerialClass
public class DataDrivenShooterSpell extends SpellCard {

	private static final ResourceLocation SHOOTER_PHASE =
			new ResourceLocation("youkaishomecoming", "shooter/main");
	private static final ResourceLocation SHOOTER_ID =
			new ResourceLocation("youkaishomecoming", "shooter_spell");

	private final List<SpellAction> tickActions;
	private SpellRuntime runtime;
	private SpellDefinition definition;
	@Nullable
	private final SpellRuntime parentRuntime;

	@SerialClass.SerialField
	private int tick;

	public DataDrivenShooterSpell(List<SpellAction> tickActions, @Nullable SpellRuntime parentRuntime) {
		this.tickActions = tickActions;
		this.parentRuntime = parentRuntime;
		var phase = new PhaseDefinition(SHOOTER_PHASE,
				List.of(), tickActions, List.of(), List.of(), List.of());
		var display = new SpellDisplay("", "", java.util.Optional.empty(), java.util.Optional.empty());
		this.definition = new SpellDefinition(SHOOTER_ID, display, SpellItemForm.NONE,
				SHOOTER_PHASE, Map.of(SHOOTER_PHASE, phase),
				dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyProfile.DEFAULT);
		this.runtime = new SpellRuntime(definition);
		inheritPlayerPermissions();
	}

	/** Full multi-phase SpellDefinition constructor for boss/character Shooter entities. */
	public DataDrivenShooterSpell(SpellDefinition definition, @Nullable SpellRuntime parentRuntime) {
		this.tickActions = List.of();
		this.parentRuntime = parentRuntime;
		this.definition = definition;
		this.runtime = new SpellRuntime(definition);
		this.runtime.reset();
		inheritPlayerPermissions();
	}

	public DataDrivenShooterSpell(List<SpellAction> tickActions) {
		this(tickActions, null);
	}

	/** No-arg constructor for serialization. Will have null tickActions until deserialized. */
	public DataDrivenShooterSpell() {
		this(List.of());
	}

	public SpellRuntime getRuntime() {
		return runtime;
	}

	public void replaceRuntime(SpellRuntime replacement) {
		this.runtime = replacement;
		this.definition = replacement.getDefinition();
		inheritPlayerPermissions();
	}

	@Override
	public void hurt(CardHolder holder, net.minecraft.world.damagesource.DamageSource source, float amount) {
		runtime.hurt(holder, source, amount);
	}

	@Override
	public void tick(CardHolder holder) {
		inheritPlayerPermissions();
		if (parentRuntime != null) {
			// 实时同步/共享父级符卡的最新变量（如跳动的 $x）
			for (var entry : parentRuntime.getVariables().entrySet()) {
				this.runtime.setVariable(entry.getKey(), entry.getValue());
			}
		}
		// Delegate to runtime which handles phaseTick/totalTick increment
		// and executes the onTick actions from the single-phase definition
		if (holder instanceof dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity shooter && shooter.needsFacingEvaluation()) {
			shooter.evaluateFacing(new SpellContext(holder, definition, runtime,
					definition.difficulty.resolve(holder.self().getHealth() / holder.self().getMaxHealth())));
		}
		runtime.tick(holder);
		tick++;
	}

	private void inheritPlayerPermissions() {
		if (parentRuntime != null && parentRuntime.hasPlayerPermissions()) {
			runtime.setPermissionLevel(parentRuntime.permissionLevel());
		}
	}

	@Override
	public void reset() {
		tick = 0;
		runtime.reset();
	}

	public boolean ownsRuntime(SpellRuntime candidate) {
		return runtime == candidate;
	}
}
