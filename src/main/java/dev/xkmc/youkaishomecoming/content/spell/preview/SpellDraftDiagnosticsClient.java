package dev.xkmc.youkaishomecoming.content.spell.preview;

import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftContext;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellDraftDiagnostics;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** Per-screen projection. Edits reanalyze locally using a read-only server context. */
public final class SpellDraftDiagnosticsClient {
	private static final java.util.concurrent.atomic.AtomicLong REQUEST_IDS = new java.util.concurrent.atomic.AtomicLong();
	private ResourceLocation spellId;
	private SpellDefinition definition;
	private SpellDraftContext context;
	private CompoundTag contextData;
	private long requestId;
	private long firstRequestId;
	private long appliedRequestId;
	private int ticksUntilRequest;
	private boolean dirty = true;
	private SpellDraftDiagnostics.Report report = SpellDraftDiagnostics.Report.EMPTY;

	public void invalidate() { dirty = true; }
	public SpellDraftDiagnostics.Report report() { return report; }
	public boolean ready() { return context != null; }

	public void tick(SpellDefinition current) {
		if (current == null) return;
		if (!current.id.equals(spellId)) {
			spellId = current.id; context = null; contextData = null;
			report = SpellDraftDiagnostics.Report.EMPTY; ticksUntilRequest = 0; dirty = true;
			firstRequestId = 0; appliedRequestId = 0;
		}
		if (current != definition) { definition = current; dirty = true; }
		if (--ticksUntilRequest <= 0 && Minecraft.getInstance().player != null) {
			requestId = REQUEST_IDS.incrementAndGet();
			if (firstRequestId == 0) firstRequestId = requestId;
			YoukaisHomecoming.HANDLER.toServer(new SpellDraftContextRequestToServer(spellId, requestId));
			ticksUntilRequest = 20;
		}
		if (dirty && context != null) {
			report = SpellDraftDiagnostics.inspect(current, context, SpellRegistry::get); dirty = false;
		}
	}

	private void apply(SpellDraftContextToClient packet) {
		if (spellId == null || !spellId.toString().equals(packet.spellId) || packet.requestId < firstRequestId
				|| packet.requestId <= appliedRequestId || packet.requestId > requestId) return;
		appliedRequestId = packet.requestId;
		if (!packet.data.equals(contextData)) {
			context = SpellDraftContext.load(packet.data); contextData = packet.data.copy(); dirty = true;
		}
	}

	static void accept(SpellDraftContextToClient packet) {
		if (Minecraft.getInstance().screen instanceof SpellPreviewScreen screen) screen.draftDiagnostics().apply(packet);
	}
}
