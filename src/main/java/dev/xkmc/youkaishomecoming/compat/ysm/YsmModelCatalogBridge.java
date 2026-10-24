package dev.xkmc.youkaishomecoming.compat.ysm;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.TreeSet;

/** Narrow YH view of OYSM's loaded model-entry catalog. */
@OnlyIn(Dist.CLIENT)
public final class YsmModelCatalogBridge {
	private YsmModelCatalogBridge() { }

	public static List<String> modelIds() {
		TreeSet<String> ids = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		ids.addAll(YSMClientCompat.loadedModelIds());
		ids.addAll(YSMCompatConfig.configuredModelIds());
		return List.copyOf(ids);
	}

	/** Only package rows with a real main entry can be selected without expanding. */
	public static Map<String, String> modelFolderDefaults(List<String> models) {
		Map<String, String> defaults = new LinkedHashMap<>();
		for (String model : models) {
			String pack = parent(model);
			if (YSMClientCompat.isLoaded()) {
				var reference = rip.ysm.api.client.ExternalModelRenderAPI.resolve(model);
				if (reference.isPresent()) pack = reference.get().packId();
			}
			if (pack.isEmpty()) continue;
			defaults.putIfAbsent(pack, "");
			if (model.equals(pack + "/main")) defaults.put(pack, model);
		}
		return defaults;
	}

	/** A hint stores no model ID. Infer a browsing context from actual loaded animations. */
	public static String modelForHint(String hint, String preferred) {
		List<String> models = modelIds().stream()
				.sorted(java.util.Comparator.comparing(model -> !model.endsWith("/main"))).toList();
		String current = modelReference(preferred);
		if (models.contains(current) && (hint.isBlank() || supportsHint(current, hint))) return current;
		if (!hint.isBlank()) for (String model : models) if (supportsHint(model, hint)) return model;
		return models.contains(current) ? current : "";
	}

	private static boolean supportsHint(String model, String hint) {
		List<String> animations = YSMClientCompat.loadedAnimationNames(model);
		if (animations.contains(hint)) return true;
		String normalized = YsmAnimationHints.normalize(hint, key -> YSMCompatConfig.expressionToken(model, key));
		return YsmAnimationHints.resolve(normalized, animations::contains) != null;
	}

	public static String modelReference(String model) {
		if (model == null || model.isBlank()) return "";
		if (YSMClientCompat.isLoaded()) {
			var resolved = rip.ysm.api.client.ExternalModelRenderAPI.resolve(model);
			if (resolved.isPresent()) return resolved.get().path();
		}
		return model;
	}

	public static String parent(String path) {
		if (path == null || path.isEmpty()) return "";
		int slash = path.lastIndexOf('/');
		return slash < 0 ? "" : path.substring(0, slash);
	}

	public static String leaf(String path) {
		if (path == null || path.isEmpty()) return "";
		return path.substring(path.lastIndexOf('/') + 1);
	}

	public static boolean inside(String path, String folder) {
		return folder == null || folder.isEmpty() || path != null && path.startsWith(folder + "/");
	}

	public static String animationGroup(String clip) {
		if (clip == null || clip.isEmpty()) return "";
		String path = clip.replace('.', '/').replace('_', '/');
		if (path.contains("/")) return parent(path);
		String numberedFamily = clip.replaceFirst("[0-9]+$", "");
		return numberedFamily.equals(clip) ? "" : numberedFamily;
	}
}
