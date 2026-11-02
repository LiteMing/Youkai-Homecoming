package dev.xkmc.youkaishomecoming.compat.ysm;

import java.util.ArrayList;
import dev.xkmc.youkaishomecoming.content.spell.action.YsmRenderAction;

/** Exact clip schema and gameplay-caster routing, without a second preset or hint resolver. */
public final class SpellPresentationTest {
    private static int checks;
    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var action = new YsmRenderAction(" ISS:cast ", 40);
        check("exact names preserve colon and case", action.clip().equals("ISS:cast"));
        var json = YsmRenderAction.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, action).result().orElseThrow().getAsJsonObject();
        check("action serializes clip only", json.has("clip") && !json.has("hint"));
        check("action codec roundtrip", YsmRenderAction.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).result().orElseThrow().equals(action));
        for (String old : java.util.List.of("special=cast", "cast+attack", "cast idle")) {
            boolean rejected = false;
            try { new YsmRenderAction(old, 20); } catch (IllegalArgumentException expected) { rejected = true; }
            check("old combined hint is rejected: " + old, rejected);
        }
        var config = YsmRenderConfig.clip("ISS:cast", 20);
        check("initial visuals use exact clip", config.clip().equals("ISS:cast") && config.enabled());
        casterRouting();
        System.out.println("SpellPresentationTest: " + checks + " contracts passed");
    }

	private static void casterRouting() {
		var called = new ArrayList<String>();
		var host = new TestHost(called);
		YsmSpellPresentation.caster(host);
		check("proxy presentation resolves through the host's displayed owner", called.equals(java.util.List.of("spellCircleDisplayEntity")));
		var trail = new dev.xkmc.youkaishomecoming.content.spell.action.TrailCardHolder(host,
				net.minecraft.world.phys.Vec3.ZERO, new net.minecraft.world.phys.Vec3(0, 0, 1));
		check("projectile callbacks retain the original caster", YsmSpellPresentation.source(trail) == host);
		called.clear();
		var holder = new TestHolder(called);
		YsmSpellPresentation.caster(holder);
		check("legacy player spells resolve their shooter", called.equals(java.util.List.of("shooter")));
	}

	private static class TestHolder implements dev.xkmc.youkaishomecoming.content.spell.spellcard.LivingCardHolder {
		protected final ArrayList<String> called;
		TestHolder(ArrayList<String> called) { this.called = called; }
		@Override public net.minecraft.world.entity.LivingEntity self() { called.add("self"); return null; }
		@Override public net.minecraft.world.entity.LivingEntity shooter() { called.add("shooter"); return null; }
		@Override public net.minecraft.world.entity.LivingEntity targetEntity() { return null; }
		@Override public float getDamage(dev.xkmc.youkaishomecoming.init.registrate.YHDanmaku.IDanmakuType type) { return 0; }
	}

	private static final class TestHost extends TestHolder implements dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntimeHost {
		TestHost(ArrayList<String> called) { super(called); }
		@Override public net.minecraft.world.entity.LivingEntity spellCircleDisplayEntity() { called.add("spellCircleDisplayEntity"); return null; }
		@Override public net.minecraft.world.entity.LivingEntity owner() { return null; }
		@Override public dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime getSpellRuntime() { return null; }
		@Override public void setSpellRuntime(dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime runtime) { }
		@Override public void eraseDanmaku(net.minecraft.world.entity.player.Player player) { }
		@Override public void syncSpellState() { }
		@Override public boolean isBossHost() { return false; }
	}

	private static void check(String message, boolean condition) {
		if (!condition) throw new AssertionError(message);
		checks++;
	}
}
