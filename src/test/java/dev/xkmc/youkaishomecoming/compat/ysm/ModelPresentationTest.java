package dev.xkmc.youkaishomecoming.compat.ysm;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Entity request and battle-signal contracts after preset ownership moved to OYSM. */
public final class ModelPresentationTest {
    private static int passed;
    public static void main(String[] args) {
        signalContracts();
        var disabled = YSMCompatConfig.RenderBinding.disabled();
        check("disabled model binding needs no model ID", !disabled.enabled() && disabled.modelId().isEmpty());
        equal("enabled model binding keeps its complete path", YSMCompatConfig.RenderBinding.enabled("contract/model/main", "default").modelId(), "contract/model/main");
        boolean rejectedEmpty = false;
        try { YSMCompatConfig.RenderBinding.enabled("", "default"); }
        catch (IllegalArgumentException expected) { rejectedEmpty = true; }
        check("enabled model binding still rejects empty paths", rejectedEmpty);
        check("different model entries never alias", !YsmModelPaths.same("contract/model/main", "contract/model/arrow"));
        check("pack-only paths do not alias main", !YsmModelPaths.same("contract/model", "contract/model/main"));
        check("optional dependency gate rejects a loader without OYSM", !YsmOpenYsmSupport.available(new ClassLoader(null) { }));
        System.out.println("ModelPresentationTest: " + passed + " contracts passed");
    }

	private static void signalContracts() {
		var empty = YsmPresentationSignals.EMPTY;
		check("unchanged daily state sends no new snapshot", empty.advance(YsmPresentationSignals.Trigger.IDLE, false, 100) == empty);
		var combat = empty.advance(YsmPresentationSignals.Trigger.WALK, true, 100);
		equal("combat starts on server edge", combat.event(YsmPresentationSignals.Trigger.ENTER_COMBAT).at(), 100L);
		check("holding combat does not restart event", combat.advance(YsmPresentationSignals.Trigger.WALK, true, 120) == combat);
		var fly = combat.advance(YsmPresentationSignals.Trigger.FLY, true, 120);
		equal("movement transition leaves combat clock", fly.event(YsmPresentationSignals.Trigger.ENTER_COMBAT).at(), 100L);
		equal("movement transition increments state sequence", fly.stateSequence(), 2L);
		var again = fly.advance(YsmPresentationSignals.Trigger.FLY, false, 130).advance(YsmPresentationSignals.Trigger.FLY, true, 140);
		equal("re-enter combat is a new event", again.event(YsmPresentationSignals.Trigger.ENTER_COMBAT).sequence(), 2L);
		var hurt = again.hurt(141).hurt(141);
		equal("same-tick hits each have a sequence", hurt.event(YsmPresentationSignals.Trigger.HURT).sequence(), 2L);
		equal("signal serialization", YsmPresentationSignals.fromTag(hurt.toTag()), hurt);
		var legacyTag = hurt.toTag();
		legacyTag.remove("combatMode");
		legacyTag.remove("combatModeAt");
		legacyTag.remove("combatModeSequence");
		equal("old signal NBT has no inferred combat condition",
				YsmPresentationSignals.fromTag(legacyTag).combatMode(), YsmPresentationSignals.CombatMode.NONE);
		equal("missing signals degrade to idle", YsmPresentationSignals.fromTag(new CompoundTag()), empty);
		reject("event cannot be persistent state", () -> empty.advance(YsmPresentationSignals.Trigger.HURT, false, 100));
		var cache = new YsmPresentationSignals.Cache();
		var tag = hurt.toTag();
		check("signal decode cache reused", cache.read(tag) == cache.read(tag));
	}

	private static void equal(String name, Object actual, Object expected) {
		check(name + " (actual=" + actual + ", expected=" + expected + ")", Objects.equals(actual, expected));
	}

	private static void check(String name, boolean condition) {
		if (!condition) throw new AssertionError(name);
		passed++;
	}

	private static void reject(String name, Runnable action) {
		try { action.run(); }
		catch (IllegalArgumentException | UnsupportedOperationException expected) { passed++; return; }
		throw new AssertionError(name + " was accepted");
	}
}
