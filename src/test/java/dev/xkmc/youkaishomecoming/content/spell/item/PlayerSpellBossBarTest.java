package dev.xkmc.youkaishomecoming.content.spell.item;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuProxyEntity;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import sun.misc.Unsafe;

/** Exercises the real shared self/opponent BossBar title builder across runtime replacements. */
public final class PlayerSpellBossBarTest {
    public static void main(String[] args) throws Exception {
        if (SpellTestBootstrap.enter(PlayerSpellBossBarTest.class, args)) return;
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var container = new SpellContainer();
        var cached = SpellContainer.class.getDeclaredField("spellBarName");
        cached.setAccessible(true);
        cached.set(container, Component.literal("Original item"));
        var name = SpellContainer.class.getDeclaredMethod("spellBossBarName", ServerPlayer.class, DanmakuProxyEntity.class);
        name.setAccessible(true);
        var player = allocate(TestPlayer.class);
        var proxy = allocate(TestProxy.class);
        proxy.runtime = runtime("Opening");
        check("initial runtime title", ((Component) name.invoke(container, player, proxy)).getString().equals("player - Opening  5s"));
        proxy.runtime = runtime("After timeout");
        check("runtime replacement updates title without restarting the card",
                ((Component) name.invoke(container, player, proxy)).getString().equals("player - After timeout  5s"));
        proxy.elapsed = 40;
        check("countdown still follows the current proxy",
                ((Component) name.invoke(container, player, proxy)).getString().equals("player - After timeout  3s"));
        proxy.runtime = null;
        check("ordinary non-runtime item title is retained",
                ((Component) name.invoke(container, player, proxy)).getString().equals("player - Original item  3s"));
        System.out.println("PlayerSpellBossBarTest: 4 checks passed");
    }

    private static SpellRuntime runtime(String name) {
        return new SpellRuntime(SpellDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"id\":\"youkaishomecoming:bar_test\",\"display\":{\"name\":\"" + name + "\"},"
                        + "\"entry_phase\":\"youkaishomecoming:bar_test/main\",\"phases\":{\"youkaishomecoming:bar_test/main\":{\"id\":\"youkaishomecoming:bar_test/main\"}}}"))
                .getOrThrow(false, error -> {}));
    }

    private static final class TestPlayer extends ServerPlayer {
        private TestPlayer() { super(null, null, null); }
        @Override public Component getDisplayName() { return Component.literal("player"); }
    }

    private static final class TestProxy extends DanmakuProxyEntity {
        SpellRuntime runtime;
        int elapsed;
        private TestProxy() { super(null, null); }
        @Override public SpellRuntime getSpellRuntime() { return runtime; }
        @Override public int spellDurationTicks() { return 100; }
        @Override public int spellElapsedTicks() { return elapsed; }
    }

    @SuppressWarnings("unchecked")
    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (T) ((Unsafe) field.get(null)).allocateInstance(type);
    }

    private static void check(String label, boolean pass) {
        if (!pass) throw new AssertionError(label);
    }
}
