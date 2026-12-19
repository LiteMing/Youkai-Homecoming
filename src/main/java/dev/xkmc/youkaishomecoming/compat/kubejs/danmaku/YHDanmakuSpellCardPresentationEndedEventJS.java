package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.latvian.mods.kubejs.event.EventJS;

public final class YHDanmakuSpellCardPresentationEndedEventJS extends EventJS {

	private final int entityId;
	private final String spellId;
	private final long sequence;
	private final String reason;

	YHDanmakuSpellCardPresentationEndedEventJS(int entityId, String spellId, long sequence, String reason) {
		this.entityId = entityId;
		this.spellId = spellId;
		this.sequence = sequence;
		this.reason = reason;
	}

	public int getEntityId() { return entityId; }
	public String getSpellId() { return spellId; }
	public long getSequence() { return sequence; }
	public String getReason() { return reason; }
}
