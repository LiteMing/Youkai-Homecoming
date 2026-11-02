package dev.xkmc.youkaishomecoming.compat.ysm;

import rip.ysm.api.client.ExternalLivingPresentationAPI;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** YH presentation policy over OYSM's public external-model contract. */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = YoukaisHomecoming.MODID)
public final class YsmClientPresentationBridge {

	private static final Map<String, CatalogSnapshot> CATALOGS = new LinkedHashMap<>();

	private YsmClientPresentationBridge() { }

	public static Map<String, String> modelFolderNames() {
		return YSMClientCompat.isLoaded() ? ExternalLivingPresentationAPI.modelFolderNames() : Map.of();
	}

	public static YsmModelCatalog catalog(String model) {
		if (!YSMClientCompat.isLoaded()) return YsmModelCatalog.unavailable(YsmModelCatalog.Status.NOT_INSTALLED, "yes_steve_model");
		if (model == null || model.isBlank()) return YsmModelCatalog.unavailable(YsmModelCatalog.Status.MODEL_MISSING, "");
		ExternalLivingPresentationAPI.Catalog source = ExternalLivingPresentationAPI.catalog(model);
		if (!ExternalLivingPresentationAPI.isAvailable(source)) {
			CATALOGS.remove(model);
			return YsmModelCatalog.unavailable(YsmModelCatalog.Status.MODEL_NOT_READY, model);
		}
		CatalogSnapshot cached = CATALOGS.get(model);
		if (cached != null && cached.source == source) return cached.catalog;
		List<YsmModelCatalog.WheelEntry> wheel = source.wheel().stream()
				.map(entry -> new YsmModelCatalog.WheelEntry(entry.group(), entry.id(), entry.label(), entry.clipAvailable(), entry.configGroup(), entry.submenu())).toList();
		List<YsmModelCatalog.Control> controls = source.controls().stream()
				.map(control -> new YsmModelCatalog.Control(control.group(), control.groupLabel(), control.title(), control.description(),
						control.type(), control.expression(), control.parameter(), control.min(), control.max(), control.step(),
						control.choices().stream().map(choice -> new YsmModelCatalog.Choice(choice.label(), choice.expression(), choice.numericValue())).toList())).toList();
		List<String> parameterNames = ExternalLivingPresentationAPI.parameterNames(model);
		YsmModelCatalog result = new YsmModelCatalog(YsmModelCatalog.Status.READY, "", source.animations(), wheel, controls, parameterNames);
		CATALOGS.put(model, new CatalogSnapshot(source, result));
		return result;
	}

	private record CatalogSnapshot(ExternalLivingPresentationAPI.Catalog source, YsmModelCatalog catalog) { }

	public static List<String> projectileSlots(String model) {
		if (!YSMClientCompat.isLoaded() || model == null || model.isBlank()) return List.of();
		return ExternalLivingPresentationAPI.catalog(model).projectileSlots();
	}

    public static void forgetPreview(LivingEntity entity) {
        YsmClientPresentation.forgetPreview(entity);
        if (YSMClientCompat.isLoaded()) {
            rip.ysm.api.client.EntityPresentationClientAPI.forgetPreview(entity);
            ExternalLivingPresentationAPI.forget(entity);
        }
    }
}
