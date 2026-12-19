package dev.xkmc.youkaishomecoming.compat.stg;

import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathMode;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.EntitySpellProxyEntity;
import dev.xkmc.youkaishomecoming.content.spell.action.DataDrivenShooterSpell;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterData;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterFacing;
import dev.xkmc.youkaishomecoming.init.registrate.YHEntities;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Public, mod-agnostic entry point for spawning deterministic fixed-position YH spell waves
 * and standalone multi-phase Shooter entities (including YSM-rendered Boss Shooters)
 * from stage directors, KubeJS, or external encounter mods.
 */
public final class StageWaveRuntime {

	private StageWaveRuntime() {
	}

	@Nullable
	public static EntitySpellProxyEntity spawnWave(
			ServerLevel level,
			Vec3 position,
			float yaw,
			float pitch,
			ResourceLocation spellId,
			int spawnerDurationTicks,
			@Nullable LivingEntity target,
			@Nullable Consumer<ShooterEntity> onShooterSpawned) {
		if (level == null || position == null || spellId == null) {
			return null;
		}
		SpellDefinition definition = SpellRegistry.get(spellId);
		if (definition == null) {
			return null;
		}
		int clampedDuration = Math.max(1, Math.min(20 * 60 * 5, spawnerDurationTicks));
		EntitySpellProxyEntity proxy = new EntitySpellProxyEntity(YHEntities.ENTITY_SPELL_PROXY.get(), level);
		proxy.setClearShooterDanmakuOnDiscard(true);
		proxy.setOnShooterSpawned(onShooterSpawned);
		proxy.spawnAtPosition(position, yaw, pitch, definition, clampedDuration, target);
		if (!level.addFreshEntity(proxy)) {
			return null;
		}
		return proxy;
	}

	/**
	 * Spawn a standalone {@link ShooterEntity} directly executing any {@link SpellDefinition}
	 * (including multi-phase boss spells with {@code spellcard_init} break/timeout transitions)
	 * with an optional YSM character model, humanoid hitbox, and boss health bar.
	 */
	@Nullable
	public static ShooterEntity spawnShooterSpell(
			ServerLevel level,
			Vec3 position,
			float yaw,
			float pitch,
			ResourceLocation spellId,
			int health,
			float damage,
			int lifetimeTicks,
			@Nullable ResourceLocation circle,
			@Nullable String ysmModel,
			@Nullable String ysmTexture,
			@Nullable String ysmClip,
			@Nullable String displayName,
			boolean bossBar,
			float hitboxWidth,
			float hitboxHeight,
			ShooterFacing.Mode facingMode,
			@Nullable LivingEntity target) {
		return spawnShooterSpell(level, position, yaw, pitch, spellId, health, damage, lifetimeTicks, circle,
				ysmModel, ysmTexture, ysmClip, displayName, bossBar, false, hitboxWidth, hitboxHeight, facingMode, target);
	}

	/** Opt in to Boss damage defenses independently of the visual health bar. */
	@Nullable
	public static ShooterEntity spawnShooterSpell(
			ServerLevel level,
			Vec3 position,
			float yaw,
			float pitch,
			ResourceLocation spellId,
			int health,
			float damage,
			int lifetimeTicks,
			@Nullable ResourceLocation circle,
			@Nullable String ysmModel,
			@Nullable String ysmTexture,
			@Nullable String ysmClip,
			@Nullable String displayName,
			boolean bossBar,
			boolean bossDefense,
			float hitboxWidth,
			float hitboxHeight,
			ShooterFacing.Mode facingMode,
			@Nullable LivingEntity target) {
		if (level == null || position == null || spellId == null) {
			return null;
		}
		SpellDefinition definition = SpellRegistry.get(spellId);
		if (definition == null) {
			return null;
		}
		int clampedHealth = Math.max(1, Math.min(1_000_000, health));
		int clampedLife = Math.max(20, Math.min(20 * 60 * 30, lifetimeTicks));
		ResourceLocation resolvedCircle = circle != null ? circle : ShooterData.DEFAULT_CIRCLE;
		ShooterData data = new ShooterData(clampedHealth, Math.max(0f, damage), clampedLife, resolvedCircle, true);
		DataDrivenShooterSpell spell = new DataDrivenShooterSpell(definition, null);

		ShooterEntity shooter = new ShooterEntity(YHEntities.SHOOTER.get(), level);
		shooter.setup(null, target, data, spell);
		shooter.setBossDefense(bossDefense);
		shooter.setDanmakuDeathMode(DanmakuDeathMode.CLEAR);
		shooter.moveTo(position.x, position.y, position.z, yaw, pitch);
		shooter.setYHeadRot(yaw);
		shooter.yBodyRot = yaw;
		shooter.yBodyRotO = yaw;

		if (hitboxWidth > 0 && hitboxHeight > 0) {
			shooter.configureHitbox(hitboxWidth, hitboxHeight);
		}
		if (displayName != null && !displayName.isBlank()) {
			shooter.setCustomName(Component.literal(displayName));
		}
		if (ysmModel != null && !ysmModel.isBlank()) {
			shooter.setYsmRenderOverride(
					ysmModel.trim(),
					ysmTexture == null ? "" : ysmTexture.trim(),
					ysmClip == null ? "" : ysmClip.trim(),
					0,
					"changed");
		}
		ShooterFacing.Mode mode = facingMode != null ? facingMode : ShooterFacing.Mode.TARGET;
		shooter.configureFacing(ShooterFacing.DEFAULT.withMode(mode), shooter);

		if (!level.addFreshEntity(shooter)) {
			return null;
		}
		if (bossBar) {
			Component title = (displayName != null && !displayName.isBlank())
					? Component.literal(displayName)
					: (definition.display != null && !definition.display.name().isBlank()
					? Component.literal(definition.display.name())
					: shooter.getDisplayName());
			shooter.enableBossBar(title, BossEvent.BossBarColor.RED);
		}
		return shooter;
	}
}
