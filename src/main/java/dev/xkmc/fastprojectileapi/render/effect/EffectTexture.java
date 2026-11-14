package dev.xkmc.fastprojectileapi.render.effect;

import net.minecraft.client.renderer.texture.DynamicTexture;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Frame-scoped TextureManager view; owns its transparent fallback, never the producer's GPU texture. */
public class EffectTexture extends DynamicTexture {

	private int frame;
	private int requestedFrame = -2;
	private int layer = -1;
	private boolean consumed;
	private final BooleanSupplier enabled;

	public EffectTexture() {
		this(() -> true);
	}

	public EffectTexture(BooleanSupplier enabled) {
		super(1, 1, true);
		this.enabled = Objects.requireNonNull(enabled);
		// getId is called during super construction; zero is never a published layer.
		upload();
	}

	public void beginFrame() { frame++; invalidate(); }
	public boolean wantsLayer() { return enabled() && requestedFrame >= frame - 1; }
	public boolean consumed() { return enabled() && consumed; }
	public void publish(int id) { layer = enabled() ? id : -1; consumed = false; }
	public void invalidate() { publish(-1); }

	private boolean enabled() {
		// The superclass calls getId before the supplier is assigned.
		if (enabled != null && !enabled.getAsBoolean()) {
			layer = -1;
			consumed = false;
			return false;
		}
		return true;
	}

	@Override
	public int getId() {
		requestedFrame = frame;
		if (enabled() && layer > 0) { consumed = true; return layer; }
		return super.getId();
	}
}
