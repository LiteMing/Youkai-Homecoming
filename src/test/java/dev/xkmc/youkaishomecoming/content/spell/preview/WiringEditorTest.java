package dev.xkmc.youkaishomecoming.content.spell.preview;

import dev.xkmc.youkaishomecoming.content.spell.action.DelayAction;
import dev.xkmc.youkaishomecoming.content.spell.action.SpellActions;
import dev.xkmc.youkaishomecoming.content.spell.action.TrackActions;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;

import java.util.List;

/** Exercise the panel's path and display rules without constructing a game screen. */
public final class WiringEditorTest {
	public static void run() {
		var one = NumberProvider.constant(1);
		var track = new TrackActions.Track("a", one, false, List.of());
		var root = ActionListPanel.ActionPath.topLevel("tick", 0);
		var child = root.child("body", 1).child("body", 2);
		if (ActionEditorPanel.enclosingTrack(child, path -> path.equals(root) ? track
				: new SpellActions.SequenceAction(List.of())) != track) throw new AssertionError("inline track");
		if (ActionEditorPanel.enclosingTrack(child, path -> path.equals(root) ? track
				: new DelayAction(one, List.of())) != null) throw new AssertionError("delayed track");
		if (ActionEditorPanel.enclosingTrack(ActionListPanel.ActionPath.topLevel("enter", 0).child("body", 1),
				path -> track) != null) throw new AssertionError("on_enter track");
		var left = ActionEditorPanel.moverSectionKey(child, "/L0/S0/S1/S2/L0", false, 0);
		var right = ActionEditorPanel.moverSectionKey(child, "/L0/S0/S1/S2/L1", false, 0);
		if (left.equals(right)) throw new AssertionError("deep sibling collapse");
		if (!"41…60   Σ=80".equals(ActionEditorPanel.timeline(NumberProvider.constant(20), 20, 20, 20))
				|| !"6…6   Σ=6".equals(ActionEditorPanel.timeline(one, 5, 0, 0))) throw new AssertionError("timeline");
	}
}
