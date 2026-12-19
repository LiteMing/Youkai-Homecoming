package dev.xkmc.youkaishomecoming.content.spell.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/** Contract test for public SpellCardPresentationClient pose sampling and lifecycle notifications. */
public final class SpellCardPresentationApiTest {
	private static int checks;

	public static void main(String[] args) {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		testPosePhases();
		testLifecycleCallbacks();
		System.out.println("SpellCardPresentationApiTest: " + checks + " contracts passed");
	}

	private static void testPosePhases() {
		var entry = new SpellCardPresentationClient.Entry(
				"youkaishomecoming:reimu_fantasy", ItemStack.EMPTY, 0xffff3355, 100L,
				10, 8, 22, true,
				0.0, 0.0, 0.0,
				0.55f, 0.92f, 1L);

		// Facing +Z (bodyYaw = 0), right vector is (-1, 0, 0)
		var hold = SpellCardPresentationClient.samplePose(7, entry, 5.0f, 10, 64, 20, 1.8f, 0.0f, "minecraft:player", false);
		check("hold phase detected", "hold".equals(hold.snapshot().getPhase()));
		check("hold phase progress = 0.5", Math.abs(hold.snapshot().getPhaseProgress() - 0.5f) < 1e-4f);
		check("hold scale matches heldScale", Math.abs(hold.snapshot().getScale() - 0.55f) < 1e-4f);
		check("hold right-hand card sits to right of caster", hold.snapshot().getX() < 10.0);
		check("hold color preserved", hold.snapshot().getColor() == 0xffff3355);

		var midThrow = SpellCardPresentationClient.samplePose(7, entry, 14.0f, 10, 64, 20, 1.8f, 0.0f, "minecraft:player", false);
		check("throw phase detected", "throw".equals(midThrow.snapshot().getPhase()));
		check("throw scale interpolates between held and display",
				midThrow.snapshot().getScale() > 0.55f && midThrow.snapshot().getScale() < 0.92f);
		check("throw forward moves ahead of hold", midThrow.snapshot().getZ() > hold.snapshot().getZ());

		var floating = SpellCardPresentationClient.samplePose(7, entry, 24.0f, 10, 64, 20, 1.8f, 0.0f, "minecraft:player", false);
		check("float phase detected", "float".equals(floating.snapshot().getPhase()));
		check("float scale reaches displayScale", Math.abs(floating.snapshot().getScale() - 0.92f) < 1e-4f);
		check("float card centered horizontally in front of caster", Math.abs(floating.snapshot().getX() - 10.0) < 1e-4);
		check("float card forward ~0.72 blocks ahead", Math.abs(floating.snapshot().getZ() - 20.72) < 0.03);

		var fading = SpellCardPresentationClient.samplePose(7, entry, 39.0f, 10, 64, 20, 1.8f, 0.0f, "minecraft:player", false);
		check("tail fades alpha near zero", fading.snapshot().getAlpha() < 0.05f);
	}

	private static void testLifecycleCallbacks() {
		SpellCardPresentationClient.resetForTests();
		List<String> events = new ArrayList<>();
		SpellCardPresentationClient.setLifecycleListener(new SpellCardPresentationClient.LifecycleListener() {
			@Override
			public void onStarted(SpellCardPresentationSnapshot snapshot) {
				events.add("start:" + snapshot.getEntityId() + ":" + snapshot.getSpellId() + ":" + snapshot.getSequence());
			}

			@Override
			public void onEnded(int entityId, String spellId, long sequence, String reason) {
				events.add("end:" + entityId + ":" + spellId + ":" + sequence + ":" + reason);
			}
		});

		SpellCardPresentationClient.accept(42, "test:spell_a", 100L, 10, 8, 22, true, 0, 0, 0, 0.55, 0.92, 1L);
		// Out-of-order lower sequence is ignored
		SpellCardPresentationClient.accept(42, "test:stale", 100L, 10, 8, 22, true, 0, 0, 0, 0.55, 0.92, 1L);
		// Replacing active entry emits replaced then start
		SpellCardPresentationClient.accept(42, "test:spell_b", 105L, 10, 8, 22, false, 0, 0, 0, 0.55, 0.92, 2L);
		// Explicit clear emits cleared
		SpellCardPresentationClient.accept(42, "", 110L, 0, 0, 0, false, 0, 0, 0, 0.55, 0.92, 3L);

		check("lifecycle sequence exact", events.equals(List.of(
				"start:42:test:spell_a:1",
				"end:42:test:spell_a:1:replaced",
				"start:42:test:spell_b:2",
				"end:42:test:spell_b:2:cleared"
		)));
		SpellCardPresentationClient.resetForTests();
	}

	private static void check(String message, boolean condition) {
		if (!condition) throw new AssertionError(message);
		checks++;
	}
}
