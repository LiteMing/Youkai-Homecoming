package dev.xkmc.youkaishomecoming.compat.kubejs.spell;

import dev.latvian.mods.kubejs.KubeJSPlugin;
import dev.latvian.mods.kubejs.script.BindingsEvent;
import dev.latvian.mods.kubejs.script.ScriptType;
import dev.latvian.mods.kubejs.util.ClassFilter;
import dev.xkmc.youkaishomecoming.compat.kubejs.stg.YHStgKubeJSClientBridge;
import dev.xkmc.youkaishomecoming.compat.kubejs.stg.YHStgKubeJSEvents;
import dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuClient;
import dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuKubeJSClientBridge;
import dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuKubeJSEvents;
import dev.xkmc.youkaishomecoming.compat.stg.YHStg;
import dev.xkmc.youkaishomecoming.compat.stg.YHStgClient;
import dev.xkmc.youkaishomecoming.compat.kubejs.YHCompanionApi;
import dev.xkmc.youkaishomecoming.compat.kubejs.YHFlightApi;
import dev.xkmc.youkaishomecoming.compat.kubejs.YHSleepApi;
import dev.xkmc.youkaishomecoming.compat.kubejs.YHDanmakuApi;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellActions;
import dev.xkmc.youkaishomecoming.content.spell.condition.SpellConditions;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntimeAccess;

public class YHSpellKubeJSPlugin extends KubeJSPlugin {

	@Override
	public void registerEvents() {
		YHSpellKubeJSEvents.GROUP.register();
		YHStgKubeJSEvents.GROUP.register();
		YHDanmakuKubeJSEvents.GROUP.register();
	}

	@Override
	public void registerBindings(BindingsEvent event) {
		event.add("SpellRegistry", SpellRegistry.class);
		event.add("YHSpellRuntime", SpellRuntimeAccess.class);
		event.add("YHSpellMarket", YHSpellMarket.class);
		event.add("YHSpellConfig", YHSpellConfig.class);
		event.add("YHStg", YHStg.class);
        if (event.getType() == ScriptType.SERVER) event.add("YHCompanion", YHCompanionApi.class);
		if (event.getType() == ScriptType.SERVER) event.add("YHFlight", YHFlightApi.class);
		if (event.getType() == ScriptType.SERVER) event.add("YHSleep", YHSleepApi.class);
		if (event.getType() == ScriptType.SERVER) event.add("YHDanmaku", YHDanmakuApi.class);
		event.add("SpellConditions", SpellConditions.class);
		event.add("SpellActions", SpellActions.class);
		if (event.getType() == ScriptType.CLIENT) {
			event.add("YHStgClient", YHStgClient.class);
			event.add("YHDanmakuClient", YHDanmakuClient.class);
		}
	}

	@Override
	public void registerClasses(ScriptType type, ClassFilter filter) {
		filter.allow("dev.xkmc.youkaishomecoming.compat.stg");
		if (type == ScriptType.CLIENT) {
			filter.deny("dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.");
			filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuClient");
			filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuProjectileSnapshot");
			filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuProjectileSpawnEventJS");
			filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuProjectileEventJS");
			filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuProjectileRemovedEventJS");
			filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuProjectilesResetEventJS");
			filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuWorldProjectileEventJS");
			filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuSpellCardPresentationEventJS");
			filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.danmaku.YHDanmakuSpellCardPresentationEndedEventJS");
			filter.allow("dev.xkmc.youkaishomecoming.content.spell.client.SpellCardPresentationSnapshot");
		}
        if (type == ScriptType.SERVER) filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.YHCompanionApi");
		if (type == ScriptType.SERVER) filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.YHFlightApi");
		if (type == ScriptType.SERVER) filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.YHSleepApi");
		if (type == ScriptType.SERVER) filter.allow("dev.xkmc.youkaishomecoming.compat.kubejs.YHDanmakuApi");
		filter.allow("dev.xkmc.youkaishomecoming.content.spell");
	}

	@Override
	public void initStartup() {
		KubeJSSpellActions.register();
		KubeJSSpellConditions.register();
		RegisterSpellsEventJS.fireAndRegister();
	}

	@Override
	public void clientInit() {
		YHStgKubeJSClientBridge.register();
		YHDanmakuKubeJSClientBridge.register();
	}
}
