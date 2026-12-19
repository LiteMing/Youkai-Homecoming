package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.latvian.mods.kubejs.event.EventJS;
import dev.xkmc.youkaishomecoming.content.spell.client.SpellCardPresentationSnapshot;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

public final class YHDanmakuSpellCardPresentationEventJS extends EventJS {

	private final SpellCardPresentationSnapshot presentation;
	@Nullable
	private final Entity entity;

	YHDanmakuSpellCardPresentationEventJS(SpellCardPresentationSnapshot presentation, @Nullable Entity entity) {
		this.presentation = presentation;
		this.entity = entity;
	}

	public SpellCardPresentationSnapshot getPresentation() { return presentation; }

	@Nullable
	public Entity getEntity() { return entity; }
}
