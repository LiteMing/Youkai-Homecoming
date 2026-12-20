package dev.xkmc.youkaishomecoming.content.spell.action;

import java.util.List;

/** An editable single branch with the serialized key "body". */
public interface BodyAction extends SpellAction {
	List<SpellAction> body();
	BodyAction withBody(List<SpellAction> body);
}
