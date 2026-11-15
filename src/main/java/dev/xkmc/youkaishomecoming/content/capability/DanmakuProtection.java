package dev.xkmc.youkaishomecoming.content.capability;

import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuProxyEntity;
import dev.xkmc.youkaishomecoming.content.spell.action.TrailCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.item.PlayerHolder;
import dev.xkmc.youkaishomecoming.content.spell.item.RuntimeItemSpell;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellProtectionSource;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntimeHost;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Server-owned contact protection, independent of firing, targeting and ordinary invulnerability. */
@Mod.EventBusSubscriber(modid = YoukaisHomecoming.MODID)
public final class DanmakuProtection {

	private record Window(ServerLevel level, long until, BooleanSupplier sourceActive) {
		boolean active(LivingEntity entity) {
			return entity.isAlive() && !entity.isRemoved() && entity.level() == level
					&& level.getGameTime() < until && sourceActive.getAsBoolean();
		}
	}

	private static final Map<LivingEntity, Map<Object, Window>> WINDOWS = new IdentityHashMap<>();

	private DanmakuProtection() { }

	/** Replaces this caller's window; zero removes only this source. Call on the server thread. */
	public static void grant(LivingEntity entity, String source, int ticks) {
		ResourceLocation id = ResourceLocation.tryParse(source);
		if (id == null) throw new IllegalArgumentException("Expected a namespaced protection source");
		set(entity, id, ticks, () -> true);
	}

	public static void clear(LivingEntity entity, String source) {
		grant(entity, source, 0);
	}

	public static boolean isProtected(Entity target) {
		while (target instanceof PartEntity<?> part) target = part.getParent();
		if (!(target instanceof LivingEntity living) || !(living.level() instanceof ServerLevel level)
				|| !level.getServer().isSameThread()) return false;
		Map<Object, Window> sources = WINDOWS.get(living);
		if (sources == null) return false;
		sources.values().removeIf(window -> !window.active(living));
		if (!sources.isEmpty()) return true;
		WINDOWS.remove(living);
		return false;
	}

	public static void grantSpell(SpellContext ctx, int ticks) {
		CardHolder holder = ctx.holder();
		while (holder instanceof TrailCardHolder trail) holder = trail.delegate();
		if (holder == null) return;
		SpellProtectionSource source = ctx.protectionSource();
		CardHolder owner = holder;
		LivingEntity caster = holder instanceof SpellRuntimeHost host && !host.isBossHost()
				&& host.owner() != null ? host.owner() : holder.self();
		if (caster == null || !sourceActive(owner, source)) return;
		set(caster, source, ticks, () -> sourceActive(owner, source));
	}

	private static boolean sourceActive(CardHolder holder, SpellProtectionSource source) {
		if (source == null || !source.isValid() || !holder.self().isAlive() || holder.self().isRemoved()) return false;
		if (holder instanceof Entity entity && entity.isRemoved()) return false;
		if (holder instanceof SpellRuntimeHost host && host.getSpellRuntime() != source.runtime()) return false;
		if (holder instanceof ShooterEntity shooter && !shooter.isSpellRuntimeActive(source.runtime())) return false;
		if (holder instanceof PlayerHolder player
				&& !SpellContainer.isActiveItemSpell(player.player(), player.spell())) return false;
		if (holder instanceof PlayerHolder player && player.spell() instanceof RuntimeItemSpell spell
				&& !spell.isActiveRuntime(source.runtime())) return false;
		return !(holder instanceof DanmakuProxyEntity proxy) || !proxy.isGenerationStopped();
	}

	private static void set(LivingEntity entity, Object source, int ticks, BooleanSupplier active) {
		if (!(entity.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
			throw new IllegalStateException("Danmaku protection requires the server thread");
		}
		if (ticks <= 0) {
			Map<Object, Window> sources = WINDOWS.get(entity);
			if (sources != null) {
				sources.remove(source);
				if (sources.isEmpty()) WINDOWS.remove(entity);
			}
			return;
		}
		long now = level.getGameTime();
		long until = now > Long.MAX_VALUE - ticks ? Long.MAX_VALUE : now + ticks;
		WINDOWS.computeIfAbsent(entity, key -> new HashMap<>()).put(source, new Window(level, until, active));
	}

	@SubscribeEvent
	public static void tick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		WINDOWS.entrySet().removeIf(entry -> {
			entry.getValue().values().removeIf(window -> !window.active(entry.getKey()));
			return entry.getValue().isEmpty();
		});
	}

	@SubscribeEvent
	public static void stopped(ServerStoppedEvent event) {
		WINDOWS.clear();
	}
}
