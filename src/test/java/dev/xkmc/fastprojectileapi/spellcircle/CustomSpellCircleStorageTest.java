package dev.xkmc.fastprojectileapi.spellcircle;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xkmc.l2serial.network.SerialPacketBase;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.Map;

public final class CustomSpellCircleStorageTest {
	public static void main(String[] args) throws Exception {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		verifyEditorNetworkAndRestartRoundTrip();
		verifyUtf8JsonWrite();
		System.out.println("CustomSpellCircleStorageTest passed");
	}

	private static void verifyEditorNetworkAndRestartRoundTrip() throws Exception {
		String expected = "ᚾᛅᛏᚢᚱᛅ";
		String fixture = """
				{"map":{
				  "archi:daiyousei_ex":{"strokes":[],"items":[],"texts":[],"layers":[
				    {"children":["archi:daiyousei_ex_child_1"]},
				    {"children":["archi:daiyousei_ex_child_2"]},
				    {"children":["archi:daiyousei_ex_child_3"]}
				  ],"player_stg_resources":false},
				  "archi:daiyousei_ex_child_1":{"strokes":[],"items":[],"texts":[],"layers":[],"player_stg_resources":false},
				  "archi:daiyousei_ex_child_2":{"strokes":[],"items":[],"texts":[],"layers":[],"player_stg_resources":false},
				  "archi:daiyousei_ex_child_3":{"strokes":[],"items":[],"texts":[
				    {"text":"ᚾᛅᛏᚢᚱᛅ","color":"0xFFFFFFFF","char_spacing":0.0,"radius":24.0,
				     "arc_span":360.0,"flip":false,"scale":{"value":1.0,"delta":0.0,"amplitude":0.0,"period":0.0,"dt":0.0},
				     "alpha":{"value":1.0,"delta":0.0,"amplitude":0.0,"period":0.0,"dt":0.0}}
				  ],"layers":[],"player_stg_resources":false}
			}}
			""";
		Gson gson = new Gson();
		JsonObject inputRoot = JsonParser.parseString(fixture).getAsJsonObject();
		Map<ResourceLocation, SpellComponent> components = new LinkedHashMap<>();
		for (var entry : inputRoot.getAsJsonObject("map").entrySet()) {
			components.put(new ResourceLocation(entry.getKey()), gson.fromJson(entry.getValue(), SpellComponent.class));
		}
		assertText(expected, findRuneText(components));
		verifyDuplicateCopies(inputRoot, gson, expected);

		SpellCircleEditorSyncToServer outgoing = new SpellCircleEditorSyncToServer(
				new ResourceLocation("archi", "daiyousei_ex"), components);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		Path file = Files.createTempFile("youkai-spell-circle-runes", ".json");
		try {
			outgoing.write(buffer);
			SpellCircleEditorSyncToServer incoming = SerialPacketBase.serial(SpellCircleEditorSyncToServer.class, buffer);
			JsonObject receivedRoot = JsonParser.parseString(incoming.componentJson).getAsJsonObject();
			Map<ResourceLocation, SpellComponent> received = new LinkedHashMap<>();
			for (var entry : receivedRoot.getAsJsonObject("map").entrySet()) {
				received.put(new ResourceLocation(entry.getKey()), gson.fromJson(entry.getValue(), SpellComponent.class));
			}
			assertText(expected, findRuneText(received));

			CustomSpellCircleStorage.writeJson(file.toFile(), receivedRoot);
			JsonObject restartedRoot = CustomSpellCircleStorage.readJson(file.toFile()).getAsJsonObject();
			SpellComponent restarted = gson.fromJson(
					restartedRoot.getAsJsonObject("map").get("archi:daiyousei_ex_child_3"), SpellComponent.class);
			assertText(expected, restarted.texts.get(0).text);

			FriendlyByteBuf syncBuffer = new FriendlyByteBuf(Unpooled.buffer());
			try {
				new SpellCircleDefinitionToClient(new ResourceLocation("archi", "daiyousei_ex_child_3"), restarted)
						.write(syncBuffer);
				SpellCircleDefinitionToClient syncPacket = SerialPacketBase.serial(
						SpellCircleDefinitionToClient.class, syncBuffer);
				SpellComponent synced = gson.fromJson(syncPacket.componentJson, SpellComponent.class);
				assertText(expected, synced.texts.get(0).text);
			} finally {
				syncBuffer.release();
			}
		} finally {
			buffer.release();
			Files.deleteIfExists(file);
		}
	}

	private static void verifyDuplicateCopies(JsonObject bundledCircle, Gson gson, String expected) throws Exception {
		Path storage = Files.createTempDirectory("youkai-spell-circle-duplicates");
		Path namespace = Files.createDirectory(storage.resolve("archi"));
		Path bundleFile = namespace.resolve("daiyousei_ex.json");
		Path childFile = namespace.resolve("daiyousei_ex_child_3.json");
		ResourceLocation childId = new ResourceLocation("archi", "daiyousei_ex_child_3");
		try {
			CustomSpellCircleStorage.writeJson(bundleFile.toFile(), bundledCircle);
			SpellComponent staleChild = new SpellComponent();
			SpellComponent.TextLayer staleText = new SpellComponent.TextLayer();
			staleText.text = "??????";
			staleChild.texts.add(staleText);
			JsonObject staleMap = new JsonObject();
			staleMap.add(childId.toString(), gson.toJsonTree(staleChild));
			JsonObject staleRoot = new JsonObject();
			staleRoot.add("map", staleMap);
			CustomSpellCircleStorage.writeJson(childFile.toFile(), staleRoot);
			Files.setLastModifiedTime(childFile, FileTime.fromMillis(1_700_000_000_000L));
			Files.setLastModifiedTime(bundleFile, FileTime.fromMillis(1_700_000_100_000L));

			Map<ResourceLocation, SpellComponent> loaded = new LinkedHashMap<>();
			CustomSpellCircleStorage.loadStorageDir("test", storage.toFile(), loaded);
			assertText(expected, loaded.get(childId).texts.get(0).text);

			CustomSpellCircleStorage.saveCircles(childFile.toFile(), Map.of(childId, loaded.get(childId)));
			JsonObject remainingBundle = CustomSpellCircleStorage.readJson(bundleFile.toFile()).getAsJsonObject();
			if (remainingBundle.getAsJsonObject("map").has(childId.toString())) {
				throw new AssertionError("Saving a child left a duplicate copy in the parent bundle");
			}
			assertText(expected, CustomSpellCircleStorage.readJson(childFile.toFile()).getAsJsonObject()
					.getAsJsonObject("map").get(childId.toString()).getAsJsonObject()
					.getAsJsonArray("texts").get(0).getAsJsonObject().get("text").getAsString());
		} finally {
			Files.deleteIfExists(bundleFile);
			Files.deleteIfExists(childFile);
			Files.deleteIfExists(namespace);
			Files.deleteIfExists(storage);
		}
	}

	private static String findRuneText(Map<ResourceLocation, SpellComponent> components) {
		SpellComponent component = components.get(new ResourceLocation("archi", "daiyousei_ex_child_3"));
		if (component == null || component.texts == null || component.texts.isEmpty()) {
			throw new AssertionError("Sample circle text component was not loaded");
		}
		return component.texts.get(0).text;
	}

	private static void assertText(String expected, String actual) {
		if (!expected.equals(actual) || expected.codePoints().toArray().length != 6
				|| !java.util.Arrays.equals(expected.codePoints().toArray(),
						new int[]{0x16BE, 0x16C5, 0x16CF, 0x16A2, 0x16B1, 0x16C5})
				|| !java.util.Arrays.equals(expected.codePoints().toArray(), actual.codePoints().toArray())) {
			throw new AssertionError("Rune text changed: " + actual);
		}
	}

	private static void verifyUtf8JsonWrite() throws Exception {
		Path file = Files.createTempFile("youkai-spell-circle-utf8", ".json");
		String runes = "ᚾᛅᛏᚢᚱᛅ";
		try {
			JsonObject json = new JsonObject();
			json.addProperty("text", runes);
			CustomSpellCircleStorage.writeJson(file.toFile(), json);
			String restored = CustomSpellCircleStorage.readJson(file.toFile()).getAsJsonObject().get("text").getAsString();
			if (!runes.equals(restored)) {
				throw new AssertionError("Rune text changed during UTF-8 JSON save");
			}
		} finally {
			Files.deleteIfExists(file);
		}
	}
}
