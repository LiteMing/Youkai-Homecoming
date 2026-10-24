package dev.xkmc.youkaishomecoming.content.spell.analysis;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import dev.xkmc.youkaishomecoming.content.spell.action.*;
import dev.xkmc.youkaishomecoming.content.spell.definition.PhaseDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.market.SpellMarketValidator;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/** Focused Codec and analysis contracts; does not start a game world. */
public final class PrivilegedActionsTest {

    private static final ResourceLocation ID = new ResourceLocation("yh_test", "privileged");
    private static final SpellAnalysisLimits LIMITS = new SpellAnalysisLimits(
            8, 100, 32, 256, 8192, 256, 12000, 512, 100, 10000, 1000000, 10000, 4, 20);
    private static int checks;

    public static void main(String[] args) throws Exception {
        if (SpellTestBootstrap.enter(PrivilegedActionsTest.class, args)) return;
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var config = CommentedConfig.inMemory();
        YHModConfig.COMMON_SPEC.correct(config);
        YHModConfig.COMMON_SPEC.setConfig(config);
        codecAndNbt();
        scopedBudgets();
        System.out.println("PrivilegedActionsTest: " + checks + " checks passed");
    }

    private static void codecAndNbt() throws Exception {
        for (var target : SetEntityNbtAction.Target.values()) {
            var action = new SetEntityNbtAction(target, "{NoGravity:1b,ForgeData:{test:4}}");
            check("NBT target round trip " + target, roundTrip(action).equals(action));
            check("NBT is privileged " + target, SpecialNodeCounter.policy(action) == SpellCapabilityPolicy.OP_ONLY);
        }
        check("invalid SNBT is rejected", SpellAction.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"type\":\"set_entity_nbt\",\"nbt\":\"{invalid\"}")).error().isPresent());
        boolean oldTypeRejected = false;
        try {
            action("{\"type\":\"set_entity_flag\",\"flag\":4,\"value\":true}");
        } catch (IllegalStateException e) {
            oldTypeRejected = e.getMessage().contains("Unknown action: set_entity_flag");
        }
        check("old flag type is removed", oldTypeRejected);
        var current = TagParser.parseTag("{NoGravity:0b,ForgeData:{keep:1,test:2},youkai_flags:20}");
        UUID uuid = UUID.randomUUID();
        current.putUUID("UUID", uuid);
        var merged = current.copy().merge(TagParser.parseTag("{NoGravity:1b,ForgeData:{test:4}}"));
        check("nested patch keeps siblings", merged.getCompound("ForgeData").getInt("keep") == 1
                && merged.getCompound("ForgeData").getInt("test") == 4);
        check("patch keeps unrelated fields", merged.getInt("youkai_flags") == 20 && merged.getUUID("UUID").equals(uuid));
        check("patch sets booleans", merged.getBoolean("NoGravity") && !current.getBoolean("NoGravity"));
    }

    private static void scopedBudgets() {
        SpellAction fire = fire(1);
        var exempt = new PerformanceExemptAction(List.of(fire(1000000)));
        check("wrapper Codec round trip", roundTrip(exempt).equals(exempt));
        check("wrapper is privileged", SpecialNodeCounter.policy(exempt) == SpellCapabilityPolicy.OP_ONLY);
        SpellAnalysis zero = analyze(List.of(exempt));
        check("wrapper emissions consume no budget", metrics(zero).equals(List.of(0L, 0L, 0L, 0L, 0L)));
        var nested = action("{\"type\":\"performance_exempt\",\"body\":["
                + "{\"type\":\"delay\",\"delay_ticks\":2,\"body\":["
                + "{\"type\":\"spawn_shooter\",\"count\":1000000,\"speed\":0.5,\"lifetime\":20000,\"body\":["
                + "{\"type\":\"fire_danmaku\",\"bullet\":\"ball\",\"color\":\"red\",\"count\":1000000,\"speed\":0.5,\"lifetime\":20000,"
                + "\"on_expiry\":[{\"type\":\"performance_exempt\",\"body\":[{\"type\":\"fire_laser\",\"color\":\"red\",\"lifetime\":20000}]}]}]}]}]}");
        check("deferred shooter and hook emissions exempt", metrics(analyze(List.of(nested))).equals(metrics(zero)));
        check("scope does not leak to siblings", metrics(analyze(List.of(fire, nested, fire)))
                .equals(metrics(analyze(List.of(fire, fire)))));
        check("child capabilities retained", SpecialNodeCounter.capabilities(definition(List.of(nested)))
                .containsAll(List.of(SpellCapability.PERFORMANCE_EXEMPT, SpellCapability.EXPERIMENTAL_FIRE, SpellCapability.HOOK_ON_EXPIRY)));
        check("ordinary oversized emissions rejected", rejected(() -> analyze(List.of(fire(1000000)))));
        check("ordinary lifetime still checked after scope", rejected(() -> analyze(List.of(nested,
                action("{\"type\":\"fire_laser\",\"color\":\"red\",\"lifetime\":20000}")))));
        check("ordinary certification cannot grant itself privilege", rejected(() -> SpellAnalyzer.analyze(definition(List.of(exempt)),
                SpellAnalysisProfile.CERTIFICATION, LIMITS)));
        check("unprivileged cast cannot execute wrapper", metrics(SpellAnalyzer.analyzePlayerCast(
                definition(List.of(exempt)), LIMITS, 0, 1)).equals(metrics(zero)));
        check("operator cast receives exemption", metrics(SpellAnalyzer.analyzePlayerCast(
                definition(List.of(exempt)), LIMITS, 0, 4)).equals(metrics(zero)));
        var def = definition(List.of(nested));
        var json = SpellDefinition.CODEC.encodeStart(JsonOps.INSTANCE, def).result().orElseThrow();
        SpellMarketValidator.validate(json.toString(), json, def);
        check("market raw guard recognizes scope", true);
        check("structure limits survive exemption", rejected(() -> analyze(List.of(new PerformanceExemptAction(
                java.util.Collections.nCopies(101, fire))))));
    }

    private static SpellAction fire(int count) {
        return action("{\"type\":\"fire_danmaku\",\"bullet\":\"ball\",\"color\":\"red\",\"count\":" + count + ",\"speed\":0.5,\"lifetime\":2}");
    }

    private static SpellAction action(String json) {
        return SpellAction.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result().orElseThrow();
    }

    private static SpellAction roundTrip(SpellAction action) {
        return SpellAction.CODEC.parse(JsonOps.INSTANCE, SpellAction.CODEC.encodeStart(JsonOps.INSTANCE, action)
                .result().orElseThrow()).result().orElseThrow();
    }

    private static SpellDefinition definition(List<SpellAction> actions) {
        var def = SpellDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"id\":\"yh_test:privileged\",\"display\":{\"name\":\"Test\"},\"entry_phase\":\"yh_test:privileged\","
                        + "\"phases\":{\"yh_test:privileged\":{\"id\":\"yh_test:privileged\"}}}")).result().orElseThrow();
        def.phases.put(ID, new PhaseDefinition(ID, actions, List.of(), List.of(), List.of(), List.of()));
        return def;
    }

    private static SpellAnalysis analyze(List<SpellAction> actions) {
        return SpellAnalyzer.analyzeOperatorTest(definition(actions), LIMITS);
    }

    private static List<Long> metrics(SpellAnalysis a) {
        return List.of(a.totalSpawnUpperBound(), (long) a.maxSpawnPerTick(), (long) a.peakAliveUpperBound(),
                a.projectileTicks(), a.hookExecutionUpperBound());
    }

    private static boolean rejected(Runnable action) {
        try { action.run(); return false; } catch (SpellAnalysisException e) { return true; }
    }

    private static void check(String name, boolean result) {
        checks++;
        if (!result) throw new AssertionError(name);
    }
}
