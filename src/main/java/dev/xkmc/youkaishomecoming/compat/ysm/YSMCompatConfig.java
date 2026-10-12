package dev.xkmc.youkaishomecoming.compat.ysm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.commons.lang3.StringUtils;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

public final class YSMCompatConfig {

	private static final String RESOURCE_DIR = "models/ysm";
	private static final String DEFAULT_TEXTURE = "default";
	private static final Path EXTERNAL_CONFIG = FMLPaths.CONFIGDIR.get().resolve(YoukaisHomecoming.MODID).resolve("model_bindings.json");
	/** Native player predicates also read model rules from OpenYSM's animation worker. */
	private static final Map<String, ModelRule> MODEL_RULES = new java.util.concurrent.ConcurrentHashMap<>();
	private static final Map<ResourceLocation, RenderBinding> DEFAULT_BINDINGS = new ConcurrentHashMap<>();
	private static final Map<String, List<String>> DEFAULT_EXPRESSIONS = Map.of(
			"angry", List.of("angry", "combat", "extra10", "attack", "attacked", "idle"),
			"cast", List.of("cast", "swing_hand", "extra10"),
			"charge", List.of("charge", "extra10", "extra11"),
			"special", List.of("special", "extra11", "extra12", "extra13")
	);

	private YSMCompatConfig() {
	}

    /** Common setup publishes content defaults through OYSM's binding contract. */
    public static void initialize(JsonObject root) {
        MODEL_RULES.clear();
        DEFAULT_BINDINGS.clear();
        loadDocument("packaged defaults", root);
        loadExternalConfig();
        rip.ysm.api.entity.EntityModelBindingAPI.registerDefaults(YoukaisHomecoming.MODID, entity -> {
            if (entity instanceof YsmRenderOverrideTarget target && !target.getYsmModelOverride().isBlank())
                return new rip.ysm.api.entity.EntityModelBindingAPI.Binding(target.getYsmModelOverride(), target.getYsmTextureOverride());
            var binding = defaultBinding(net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()));
            return binding == null || !binding.enabled() ? null :
                    new rip.ysm.api.entity.EntityModelBindingAPI.Binding(binding.modelId(), binding.textureName());
        });
    }

	public static void reload(ResourceManager manager) {
		MODEL_RULES.clear();
		DEFAULT_BINDINGS.clear();
		for (Map.Entry<ResourceLocation, Resource> entry : manager.listResources(RESOURCE_DIR, id -> id.getPath().endsWith(".json")).entrySet()) {
			ResourceLocation id = entry.getKey();
			try (InputStreamReader reader = new InputStreamReader(entry.getValue().open(), StandardCharsets.UTF_8)) {
				loadDocument(id.toString(), JsonParser.parseReader(reader).getAsJsonObject());
			} catch (Exception ex) {
				YoukaisHomecoming.LOGGER.warn("Failed to load YH/YSM compat config {}", id, ex);
			}
		}
		loadExternalConfig();
	}

	public static Map<ResourceLocation, RenderBinding> defaultBindings() {
		return Collections.unmodifiableMap(new LinkedHashMap<>(DEFAULT_BINDINGS));
	}

	public static RenderBinding defaultBinding(ResourceLocation entityId) {
		return DEFAULT_BINDINGS.get(entityId);
	}

	/** Model IDs declared by built-in/resource-pack or external default mappings. */
	public static List<String> configuredModelIds() {
		TreeSet<String> ids = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		ids.addAll(MODEL_RULES.keySet());
		DEFAULT_BINDINGS.values().stream().filter(RenderBinding::enabled).map(RenderBinding::modelId).forEach(ids::add);
		return List.copyOf(ids);
	}

	public static String expressionToken(String modelId, String expression) {
		List<String> candidates = expressionAnimations(modelId, expression);
		if (candidates.isEmpty()) {
			return expression;
		}
		return expression + "=" + String.join("+", candidates);
	}

	public static String debugExpressionMapping(String modelId, String expression) {
		List<String> candidates = expressionAnimations(modelId, expression);
		return candidates.isEmpty() ? expression + " -> (none)" : expression + " -> " + String.join(", ", candidates);
	}

	private static List<String> expressionAnimations(String modelId, String expression) {
		ModelRule rule = MODEL_RULES.get(modelId);
		if (rule != null) {
			List<String> configured = rule.expressions().get(expression);
			if (configured != null) {
				return configured;
			}
		}
		return DEFAULT_EXPRESSIONS.getOrDefault(expression, List.of(expression));
	}

	private static void loadExternalConfig() {
		if (!Files.isRegularFile(EXTERNAL_CONFIG)) return;
		try (InputStreamReader reader = new InputStreamReader(Files.newInputStream(EXTERNAL_CONFIG), StandardCharsets.UTF_8)) {
			loadDocument(EXTERNAL_CONFIG.toString(), JsonParser.parseReader(reader).getAsJsonObject());
		} catch (Exception ex) {
			YoukaisHomecoming.LOGGER.warn("Failed to load external YH/YSM default config {}", EXTERNAL_CONFIG, ex);
		}
	}

	private static void loadDocument(String source, JsonObject root) {
		if (root.has("entities") && root.get("entities").isJsonObject()) {
			for (Map.Entry<String, JsonElement> entityEntry : root.getAsJsonObject("entities").entrySet()) {
				if (entityEntry.getValue().isJsonObject()) {
					loadBinding(source, entityEntry.getKey(), entityEntry.getValue().getAsJsonObject());
				}
			}
		}
		if (root.has("models") && root.get("models").isJsonObject()) {
			for (Map.Entry<String, JsonElement> modelEntry : root.getAsJsonObject("models").entrySet()) {
				if (modelEntry.getValue().isJsonObject()) {
					loadRule(source, modelEntry.getKey(), modelEntry.getValue().getAsJsonObject());
				}
			}
		} else if (root.has("model")) {
			loadRule(source, root.get("model").getAsString(), root);
		}
		if (root.has("entity") && root.has("model")) {
			loadBinding(source, root.get("entity").getAsString(), root);
		}
	}

	private static void loadBinding(String source, String entityIdText, JsonObject object) {
		ResourceLocation entityId = ResourceLocation.tryParse(entityIdText);
		if (entityId == null) {
			YoukaisHomecoming.LOGGER.warn("Ignoring YH/YSM compat config {} with invalid entity id {}", source, entityIdText);
			return;
		}
		boolean enabled = !object.has("enabled") || object.get("enabled").getAsBoolean();
		if (!enabled) {
			DEFAULT_BINDINGS.put(entityId, RenderBinding.disabled());
			YoukaisHomecoming.LOGGER.debug("Loaded disabled YH/YSM binding {} from {}", entityId, source);
			return;
		}
		String modelId = object.has("model") ? object.get("model").getAsString().trim() : "";
		if (StringUtils.isBlank(modelId)) {
			YoukaisHomecoming.LOGGER.warn("Ignoring YH/YSM compat config {} binding {} with blank model id", source, entityId);
			return;
		}
		String texture = object.has("texture") ? object.get("texture").getAsString().trim() : DEFAULT_TEXTURE;
		if (StringUtils.isBlank(texture)) {
			texture = DEFAULT_TEXTURE;
		}
		DEFAULT_BINDINGS.put(entityId, RenderBinding.enabled(modelId, texture, parseParameters(object)));
		YoukaisHomecoming.LOGGER.debug("Loaded YH/YSM binding {} -> {} / {} from {}", entityId, modelId, texture, source);
	}

	private static Map<String, Float> parseParameters(JsonObject object) {
		if (!object.has("parameters") || !object.get("parameters").isJsonObject()) return Map.of();
		Map<String, Float> result = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> entry : object.getAsJsonObject("parameters").entrySet()) {
			if (result.size() >= 128 || !entry.getValue().isJsonPrimitive()
					|| !entry.getValue().getAsJsonPrimitive().isNumber()) continue;
			float value;
			try { value = entry.getValue().getAsFloat(); }
			catch (RuntimeException ignored) { continue; }
			if (!Float.isFinite(value) || Math.abs(value) > 1_000_000_000.0) continue;
			try { result.put(normalizeParameter(entry.getKey()), value); }
			catch (IllegalArgumentException ignored) { }
		}
		return result;
	}

    static String normalizeParameter(String name) {
        String value = name.trim().toLowerCase(java.util.Locale.ROOT);
        if (value.startsWith("variable.")) value = "v." + value.substring(9);
        if (value.length() > 128 || !value.matches("v\\.(?:roaming\\.)?[a-z_][a-z0-9_]*") || value.equals("v.roaming"))
            throw new IllegalArgumentException("Invalid numeric model input");
        return value;
    }

	private static void loadRule(String source, String modelId, JsonObject object) {
		if (StringUtils.isBlank(modelId)) {
			YoukaisHomecoming.LOGGER.warn("Ignoring YH/YSM compat config {} with blank model id", source);
			return;
		}
		Map<String, List<String>> expressions = new LinkedHashMap<>();
		if (object.has("expressions") && object.get("expressions").isJsonObject()) {
			for (Map.Entry<String, JsonElement> entry : object.getAsJsonObject("expressions").entrySet()) {
				List<String> animations = parseAnimationList(entry.getValue());
				if (!animations.isEmpty()) {
					expressions.put(entry.getKey(), animations);
				}
			}
		}
		MODEL_RULES.put(modelId, new ModelRule(expressions));
		YoukaisHomecoming.LOGGER.debug("Loaded YH/YSM compat config {} for model {}", source, modelId);
	}

	private static List<String> parseAnimationList(JsonElement element) {
		List<String> result = new ArrayList<>();
		if (element.isJsonArray()) {
			JsonArray array = element.getAsJsonArray();
			for (JsonElement item : array) {
				addAnimation(result, item);
			}
		} else {
			addAnimation(result, element);
		}
		return result;
	}

	private static void addAnimation(List<String> result, JsonElement element) {
		if (!element.isJsonPrimitive()) {
			return;
		}
		String value = element.getAsString();
		if (StringUtils.isBlank(value) || value.contains("+") || StringUtils.containsWhitespace(value)) {
			return;
		}
		result.add(value);
	}

	private record ModelRule(Map<String, List<String>> expressions) {
	}

	public record RenderBinding(String modelId, String textureName, boolean enabled, Map<String, Float> parameters) {

	public RenderBinding {
		// Single choke point: command text, config JSON and saved data may all carry a quoted
		// id (chat copy-paste, StringArgumentType.escapeIfRequired). Normalize it here so the
		// binding resolves to the real model instead of silently matching nothing.
		modelId = !enabled && (modelId == null || modelId.isBlank()) ? "" : YsmModelPaths.modelId(modelId);
		// Binding appearance uses the same bounded numeric literals as presets, but never expires.
		parameters = new YsmPresetBridge.Preset("binding", modelId, "", "", 0, parameters).parameters();
	}

		public RenderBinding(String modelId, String textureName, boolean enabled) {
			this(modelId, textureName, enabled, Map.of());
		}

		public static RenderBinding enabled(String modelId, String textureName) {
			return new RenderBinding(modelId, textureName, true);
		}

		public static RenderBinding enabled(String modelId, String textureName, Map<String, Float> parameters) {
			return new RenderBinding(modelId, textureName, true, parameters);
		}

		public static RenderBinding disabled() {
			return new RenderBinding("", "", false);
		}
	}
}
