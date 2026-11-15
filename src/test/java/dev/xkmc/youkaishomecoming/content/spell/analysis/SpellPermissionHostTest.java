package dev.xkmc.youkaishomecoming.content.spell.analysis;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.mojang.authlib.GameProfile;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.SpellCombatEntryTest;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dedicated.DedicatedPlayerList;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.ServerOpList;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.level.storage.WorldData;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.Nullable;
import sun.misc.Unsafe;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.UUID;

/** Real vanilla permission lookup and YH resolution without starting a world or client. */
public final class SpellPermissionHostTest {

	private static int checks;

	public static void main(String[] args) throws Exception {
		if (args.length == 0) {
			SpellCombatEntryTest.runWithoutModRegistration(SpellPermissionHostTest.class);
			return;
		}
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		var config = CommentedConfig.inMemory();
		YHModConfig.COMMON_SPEC.correct(config);
		YHModConfig.COMMON_SPEC.setConfig(config);
		YHModConfig.COMMON.spellPermissionCardProgression.set(false);

		TestServer server = allocate(TestServer.class);
		server.players = allocate(TestPlayerList.class);
		set(PlayerList.class, server.players, "server", server);
		set(PlayerList.class, server.players, "ops", new ServerOpList(new File("build/focused-tests/host-permission-ops.json")));
		server.worldData = (WorldData) Proxy.newProxyInstance(WorldData.class.getClassLoader(), new Class<?>[]{WorldData.class},
				(proxy, method, values) -> {
					if (method.getName().equals("getAllowCommands")) return server.commands;
					throw new AssertionError("Unexpected world access: " + method.getName());
				});
		TestPlayer host = player(server, "host"), guest = player(server, "guest");
		server.setSingleplayerProfile(host.getGameProfile());
		host.creative = true;
		check("creative host without cheats has no vanilla command permission", !host.hasPermissions(2));
		check("creative singleplayer host defaults to four", SpellPermissionService.effectiveLevel(host) == 4);
		check("creative host bypasses the non-spell limiter", SpellPermissionService.bypassesNonSpellLimiter(host));
		YHModConfig.COMMON.spellPermissionCardProgression.set(true);
		check("host default does not depend on card progression", SpellPermissionService.effectiveLevel(host) == 4);
		YHModConfig.COMMON.spellPermissionCardProgression.set(false);
		host.creative = false;
		check("survival owner without cheats keeps base permission", SpellPermissionService.effectiveLevel(host) == 1);
		check("survival owner without cheats keeps the limiter", !SpellPermissionService.bypassesNonSpellLimiter(host));
		guest.creative = true;
		check("unprivileged creative LAN guest keeps base permission", SpellPermissionService.effectiveLevel(guest) == 1);

		server.players.setAllowCheatsForAllPlayers(true);
		check("LAN cheats give the survival host vanilla command permission", host.hasPermissions(2));
		check("LAN cheats give the host YH permission four", SpellPermissionService.effectiveLevel(host) == 4);
		check("LAN host bypasses the non-spell limiter", SpellPermissionService.bypassesNonSpellLimiter(host));
		check("vanilla LAN guest command permissions remain effective", SpellPermissionService.effectiveLevel(guest) == 4);
		for (int override = 0; override <= 4; override++) {
			set(GrazeCapability.class, host.graze, "spellPermissionOverride", override);
			check("manual LAN host override wins: " + override, SpellPermissionService.effectiveLevel(host) == override);
			check("LAN limiter follows the effective override: " + override,
					SpellPermissionService.bypassesNonSpellLimiter(host) == (override == 4));
		}
		host.graze.clearSpellPermissionOverride();
		check("reset restores LAN host default", SpellPermissionService.effectiveLevel(host) == 4);
		server.players.setAllowCheatsForAllPlayers(false);
		check("removing LAN cheats immediately restores survival default", SpellPermissionService.effectiveLevel(host) == 1);
		server.commands = true;
		check("world cheats also give the owner permission four", SpellPermissionService.effectiveLevel(host) == 4);
		server.commands = false;
		host.creative = true;
		for (int override = 0; override <= 4; override++) {
			set(GrazeCapability.class, host.graze, "spellPermissionOverride", override);
			check("manual creative host override wins: " + override, SpellPermissionService.effectiveLevel(host) == override);
		}
		host.graze.clearSpellPermissionOverride();
		check("reset restores creative host default", SpellPermissionService.effectiveLevel(host) == 4);

		server.setSingleplayerProfile(null);
		check("creative dedicated-server player is not promoted", SpellPermissionService.effectiveLevel(host) == 1);
		server.players.getOps().add(new ServerOpListEntry(host.getGameProfile(), 2, false));
		check("existing dedicated-server OP default remains four", SpellPermissionService.effectiveLevel(host) == 4);
		check("trusted non-player execution remains four", SpellPermissionService.effectiveLevel(null) == 4);
		System.out.println("SpellPermissionHostTest: " + checks + " checks passed");
	}

	private static TestPlayer player(TestServer server, String name) throws Exception {
		TestPlayer player = allocate(TestPlayer.class);
		set(ServerPlayer.class, player, "server", server);
		player.profile = new GameProfile(UUID.randomUUID(), name);
		player.graze = new TestGraze();
		player.graze.player = player;
		return player;
	}

	private static final class TestServer extends DedicatedServer {
		TestPlayerList players;
		WorldData worldData;
		boolean commands;
		private TestServer() { super(null, null, null, null, null, null, null, null); }
		@Override public DedicatedPlayerList getPlayerList() { return players; }
		@Override public WorldData getWorldData() { return worldData; }
		@Override public int getOperatorUserPermissionLevel() { return 2; }
		@Override public boolean isSingleplayerOwner(GameProfile profile) {
			return getSingleplayerProfile() != null && getSingleplayerProfile().equals(profile);
		}
	}

	private static final class TestPlayerList extends DedicatedPlayerList {
		private TestPlayerList() { super(null, null, null); }
	}

	private static final class TestPlayer extends ServerPlayer {
		GameProfile profile;
		TestGraze graze;
		boolean creative;
		private TestPlayer() { super(null, null, null); }
		@Override public boolean isCreative() { return creative; }
		@Override public GameProfile getGameProfile() { return profile; }
		@Override public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
			return capability == GrazeCapability.CAPABILITY ? LazyOptional.of(() -> graze).cast() : LazyOptional.empty();
		}
	}

	private static final class TestGraze extends GrazeCapability {
		@Override public void sync() {}
	}

	@SuppressWarnings("unchecked")
	private static <T> T allocate(Class<T> type) throws Exception {
		Field field = Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return (T) ((Unsafe) field.get(null)).allocateInstance(type);
	}

	private static void set(Class<?> owner, Object target, String name, Object value) throws Exception {
		Field field = owner.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static void check(String label, boolean condition) {
		if (!condition) throw new AssertionError(label);
		checks++;
	}
}
