package dev.xkmc.youkaishomecoming.compat.ysm;

import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuProxyEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.spell.action.TrailCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.item.PlayerHolder;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import dev.xkmc.youkaishomecoming.content.spell.preview.PreviewCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntimeHost;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.LivingCardHolder;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Server authority and lifetime for spell-authored exact clips, independent of the caster's renderer. */
@Mod.EventBusSubscriber(modid = YoukaisHomecoming.MODID)
public final class YsmSpellPresentation {

	private record Entry(CardHolder source, SpellRuntime runtime, String owner, long expiresAt) {
		boolean active(LivingEntity caster) {
			LivingEntity sourceEntity = source.self();
			return caster.isAlive() && !caster.isRemoved() && sourceEntity.isAlive() && !sourceEntity.isRemoved()
					&& (!(source instanceof net.minecraft.world.entity.Entity entity) || entity.isAlive() && !entity.isRemoved())
					&& sourceEntity.level() == caster.level() && !runtime.isFinished()
					&& (!(source instanceof SpellRuntimeHost host) || host.getSpellRuntime() == runtime)
					&& (!(source instanceof PlayerHolder holder) || SpellContainer.isActiveItemSpell(holder.player(), holder.spell()))
					&& (!(source instanceof DanmakuProxyEntity proxy) || !proxy.isGenerationStopped())
					&& !(caster instanceof YoukaiEntity youkai && youkai.isBeaten())
					&& !caster.hasEffect(YHEffects.BEATEN.get()) && (expiresAt == 0 || caster.level().getGameTime() < expiresAt);
		}
	}

	// Preview runtimes can be reset on the client thread of an integrated server.
	private static final Map<LivingEntity, Entry> REQUESTS = new ConcurrentHashMap<>();
	private static long sequence;

	private YsmSpellPresentation() { }

	public static CardHolder source(CardHolder holder) {
		while (holder instanceof TrailCardHolder trail) holder = trail.delegate();
		return holder;
	}

	public static LivingEntity caster(CardHolder holder) {
		holder = source(holder);
		if (holder instanceof SpellRuntimeHost host) return host.spellCircleDisplayEntity();
		// A visible shooter is its own animation target, even when its damage owner is a player.
		if (holder instanceof LivingEntity entity) return entity;
		if (holder instanceof LivingCardHolder living) return living.shooter();
		return holder.self();
	}

	public static void apply(SpellContext ctx, String clip, int duration) {
		CardHolder source = source(ctx.holder());
		if (source instanceof PreviewCardHolder preview) {
			if (clip.isBlank()) preview.clearYsmRenderOverride("animation");
			else YsmRenderConfig.clip(clip, duration).apply(preview);
			return;
		}
		LivingEntity caster = caster(source);
		if (!(caster.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
		// Initial spell visuals and explicit action requests have separate lifetimes.
		if (caster instanceof YsmRenderOverrideTarget target) target.clearYsmRenderOverride("animation");
		if (clip.isBlank()) {
			clear(caster);
			return;
		}
		SpellRuntime runtime = source instanceof SpellRuntimeHost host && host.getSpellRuntime() != null
				? host.getSpellRuntime() : ctx.runtime();
        if (!YsmOpenYsmSupport.available()) return;
        clear(caster);
        String owner = "youkaishomecoming:spell:" + (++sequence);
        if (!YsmPresentationRequests.play(caster, clip, duration, owner)) return;
        long expiresAt = duration <= 0 ? 0 : level.getGameTime() + duration;
        REQUESTS.put(caster, new Entry(source, runtime, owner, expiresAt));
	}

	public static void clearRuntime(SpellRuntime runtime) {
		var iterator = REQUESTS.entrySet().iterator();
		while (iterator.hasNext()) {
			var entry = iterator.next();
			if (entry.getValue().runtime() != runtime) continue;
			iterator.remove();
			YsmPresentationRequests.release(entry.getKey(), entry.getValue().owner());
		}
	}

    private static void clear(LivingEntity caster) {
        Entry entry = REQUESTS.remove(caster);
        if (entry != null) YsmPresentationRequests.release(caster, entry.owner());
    }

	@SubscribeEvent
	public static void tick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		var iterator = REQUESTS.entrySet().iterator();
		while (iterator.hasNext()) {
			var entry = iterator.next();
			if (entry.getValue().active(entry.getKey())) continue;
			iterator.remove();
			YsmPresentationRequests.release(entry.getKey(), entry.getValue().owner());
		}
	}

	@SubscribeEvent
	public static void stopped(ServerStoppedEvent event) {
		REQUESTS.clear();
	}
}
