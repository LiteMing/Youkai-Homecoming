package dev.xkmc.youkaishomecoming.content.spell.client;

/**
 * Immutable client-side presentation snapshot for a live {@code show_spell_card}
 * declaration cue. Shared by renderers, KubeJS/Photon VFX adapters, and camera
 * controllers (e.g. CMDCam) so all observers agree on the exact 3D card pose.
 */
public final class SpellCardPresentationSnapshot {

	private final int entityId;
	private final String spellId;
	private final String casterType;
	private final long startedAt;
	private final long sequence;
	private final int holdTicks;
	private final int throwTicks;
	private final int floatTicks;
	private final int duration;
	private final float age;
	private final String phase;
	private final float phaseProgress;
	private final float progress;
	private final double x, y, z;
	private final double casterX, casterY, casterZ;
	private final float casterHeight;
	private final double facingX, facingZ;
	private final float rotation;
	private final float scale;
	private final float alpha;
	private final int color;
	private final boolean rightHand;
	private final boolean firstPersonHidden;

	public SpellCardPresentationSnapshot(
			int entityId, String spellId, String casterType,
			long startedAt, long sequence,
			int holdTicks, int throwTicks, int floatTicks,
			float age, String phase, float phaseProgress, float progress,
			double x, double y, double z,
			double casterX, double casterY, double casterZ, float casterHeight,
			double facingX, double facingZ,
			float rotation, float scale, float alpha, int color,
			boolean rightHand, boolean firstPersonHidden) {
		this.entityId = entityId;
		this.spellId = spellId;
		this.casterType = casterType;
		this.startedAt = startedAt;
		this.sequence = sequence;
		this.holdTicks = holdTicks;
		this.throwTicks = throwTicks;
		this.floatTicks = floatTicks;
		this.duration = holdTicks + throwTicks + floatTicks;
		this.age = age;
		this.phase = phase;
		this.phaseProgress = phaseProgress;
		this.progress = progress;
		this.x = x;
		this.y = y;
		this.z = z;
		this.casterX = casterX;
		this.casterY = casterY;
		this.casterZ = casterZ;
		this.casterHeight = casterHeight;
		this.facingX = facingX;
		this.facingZ = facingZ;
		this.rotation = rotation;
		this.scale = scale;
		this.alpha = alpha;
		this.color = color;
		this.rightHand = rightHand;
		this.firstPersonHidden = firstPersonHidden;
	}

	public int getEntityId() { return entityId; }
	public String getSpellId() { return spellId; }
	public String getCasterType() { return casterType; }
	public long getStartedAt() { return startedAt; }
	public long getSequence() { return sequence; }
	public int getHoldTicks() { return holdTicks; }
	public int getThrowTicks() { return throwTicks; }
	public int getFloatTicks() { return floatTicks; }
	public int getDuration() { return duration; }
	public float getAge() { return age; }
	public String getPhase() { return phase; }
	public float getPhaseProgress() { return phaseProgress; }
	public float getProgress() { return progress; }
	public double getX() { return x; }
	public double getY() { return y; }
	public double getZ() { return z; }
	public double getCasterX() { return casterX; }
	public double getCasterY() { return casterY; }
	public double getCasterZ() { return casterZ; }
	public float getCasterHeight() { return casterHeight; }
	public double getFacingX() { return facingX; }
	public double getFacingZ() { return facingZ; }
	public float getRotation() { return rotation; }
	public float getScale() { return scale; }
	public float getAlpha() { return alpha; }
	public int getColor() { return color; }
	public boolean isRightHand() { return rightHand; }
	public boolean isFirstPersonHidden() { return firstPersonHidden; }
}
