package dev.xkmc.fastprojectileapi.spellcircle;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileWriter;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

public class CustomSpellCircleStorage {

	private static final Logger LOGGER = LoggerFactory.getLogger("YoukaiHomecoming/SpellCircleStorage");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final String DIR_NAME = "youkaishomecoming_spell_circles";

	public static File getGlobalStorageDir() {
		return new File(FMLPaths.GAMEDIR.get().toFile(), DIR_NAME);
	}

	public static File getWorldStorageDir(MinecraftServer server) {
		return new File(server.getWorldPath(LevelResource.ROOT).toFile(), DIR_NAME);
	}

	public static File getCircleFile(MinecraftServer server, ResourceLocation id) {
		return getCircleFile(getWorldStorageDir(server), id);
	}

	public static File getGlobalCircleFile(ResourceLocation id) {
		return getCircleFile(getGlobalStorageDir(), id);
	}

	private static File getCircleFile(File root, ResourceLocation id) {
		File nsDir = new File(root, id.getNamespace());
		nsDir.mkdirs();
		String fileName = id.getPath().replace('/', '_') + ".json";
		return new File(nsDir, fileName);
	}

	public static void saveCircle(MinecraftServer server, ResourceLocation id, SpellComponent component) {
		saveCircles(getCircleFile(server, id), Map.of(id, component));
	}

	public static File saveGlobalCircle(ResourceLocation id, SpellComponent component) {
		File file = getGlobalCircleFile(id);
		saveCircles(file, Map.of(id, component));
		return file;
	}

	public static void saveCircles(MinecraftServer server, ResourceLocation id, Map<ResourceLocation, SpellComponent> components) {
		saveCircles(getCircleFile(server, id), components);
	}

	public static File saveGlobalCircles(ResourceLocation id, Map<ResourceLocation, SpellComponent> components) {
		File file = getGlobalCircleFile(id);
		saveCircles(file, components);
		return file;
	}

	private static void saveCircles(File file, Map<ResourceLocation, SpellComponent> components) {
		try {
			JsonObject map = new JsonObject();
			for (var entry : components.entrySet()) {
				entry.getValue().invalidateCache();
				map.add(entry.getKey().toString(), GSON.toJsonTree(entry.getValue()));
			}
			JsonObject root = new JsonObject();
			root.add("map", map);
			try (var writer = new FileWriter(file)) {
				GSON.toJson(root, writer);
			}
			LOGGER.info("Saved {} custom spell circles to {}", components.size(), file.getPath());
		} catch (Exception e) {
			LOGGER.error("Failed to save spell circles to {}", file.getPath(), e);
		}
	}

	public static void deleteCircle(MinecraftServer server, ResourceLocation id) {
		deleteCircleFromDir(getWorldStorageDir(server), id);
		deleteCircleFromDir(getGlobalStorageDir(), id);
	}

	private static void deleteCircleFromDir(File dir, ResourceLocation id) {
		if (!dir.exists() || !dir.isDirectory()) {
			return;
		}
		deleteCircleRecursive(dir, id.toString());
	}

	private static void deleteCircleRecursive(File file, String id) {
		if (file.isDirectory()) {
			File[] children = file.listFiles();
			if (children != null) {
				for (File child : children) {
					deleteCircleRecursive(child, id);
				}
			}
			String[] remain = file.list();
			if (remain != null && remain.length == 0 && !file.delete()) {
				LOGGER.warn("Failed to delete empty spell circle directory {}", file.getPath());
			}
			return;
		}
		if (!file.getName().endsWith(".json")) {
			return;
		}
		deleteCircleFromFile(file, id);
	}

	private static void deleteCircleFromFile(File file, String id) {
		try {
			String content = Files.readString(file.toPath());
			var json = JsonParser.parseString(content);
			if (!json.isJsonObject()) {
				return;
			}
			JsonObject object = json.getAsJsonObject();
			JsonObject map = object.has("map") && object.get("map").isJsonObject()
					? object.getAsJsonObject("map") : object;
			if (map.remove(id) == null) {
				return;
			}
			if (map.entrySet().isEmpty()) {
				if (!file.delete()) {
					LOGGER.warn("Failed to delete empty spell circle file {}", file.getPath());
				}
			} else {
				try (var writer = new FileWriter(file)) {
					GSON.toJson(object, writer);
				}
			}
			LOGGER.info("Deleted custom spell circle {} from {}", id, file.getPath());
		} catch (Exception e) {
			LOGGER.warn("Failed to delete spell circle {} from {}: {}", id, file.getPath(), e.getMessage());
		}
	}

	public static Map<ResourceLocation, SpellComponent> loadAllIntoConfig(MinecraftServer server) {
		Map<ResourceLocation, SpellComponent> definitions = new LinkedHashMap<>();
		loadStorageDir("global", getGlobalStorageDir(), definitions);
		loadStorageDir("world", getWorldStorageDir(server), definitions);
		var merged = YoukaisHomecoming.SPELL.getMerged().map;
		definitions.forEach((id, component) -> merged.put(id.toString(), component));
		return definitions;
	}

	private static void loadStorageDir(String label, File dir, Map<ResourceLocation, SpellComponent> definitions) {
		LOGGER.info("Loading {} custom spell circles from {}", label, dir.getPath());
		if (!dir.exists() || !dir.isDirectory()) {
			LOGGER.info("No {} custom spell circle directory found at {}", label, dir.getPath());
			return;
		}
		loadRecursive(dir, definitions);
	}

	private static void loadRecursive(File dir, Map<ResourceLocation, SpellComponent> definitions) {
		File[] files = dir.listFiles();
		if (files == null) return;
		for (File file : files) {
			if (file.isDirectory()) {
				loadRecursive(file, definitions);
			} else if (file.getName().endsWith(".json")) {
				loadCircleFile(file, definitions);
			}
		}
	}

	private static void loadCircleFile(File file, Map<ResourceLocation, SpellComponent> definitions) {
		try {
			String content = Files.readString(file.toPath());
			var json = JsonParser.parseString(content);
			if (!json.isJsonObject()) {
				return;
			}
			JsonObject object = json.getAsJsonObject();
			JsonObject map = object.has("map") && object.get("map").isJsonObject()
					? object.getAsJsonObject("map") : object;
			for (var entry : map.entrySet()) {
				ResourceLocation id = ResourceLocation.tryParse(entry.getKey());
				if (id == null) {
					LOGGER.warn("Skipping custom spell circle with invalid id {} in {}", entry.getKey(), file.getPath());
					continue;
				}
				SpellComponent component = GSON.fromJson(entry.getValue(), SpellComponent.class);
				if (component == null) {
					continue;
				}
				component.invalidateCache();
				definitions.put(id, component);
				LOGGER.info("Loaded custom spell circle {} from {}", id, file.getPath());
			}
		} catch (Exception e) {
			LOGGER.warn("Failed to read spell circle file {}: {}", file.getPath(), e.getMessage());
		}
	}

	public static void syncAllToPlayer(ServerPlayer player, Map<ResourceLocation, SpellComponent> definitions) {
		// The integrated client's config sync can rebuild the shared merged map.
		// Send the independent file snapshot so that rebuild cannot erase our payload.
		for (var entry : definitions.entrySet()) {
			YoukaisHomecoming.HANDLER.toClientPlayer(new SpellCircleDefinitionToClient(entry.getKey(), entry.getValue()), player);
		}
	}

}
