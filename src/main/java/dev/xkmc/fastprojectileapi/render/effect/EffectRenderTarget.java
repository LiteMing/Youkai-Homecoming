package dev.xkmc.fastprojectileapi.render.effect;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/** Private depth snapshot, with a caller-selected color attachment borrowed only while drawing. */
public class EffectRenderTarget implements AutoCloseable {

	private int framebuffer = -1;
	private int depthTexture = -1;
	private int layerColor = -1;
	private int width, height, format;
	private int sourceDepth = -1;
	private boolean captured;

	public void invalidate() {
		captured = false;
	}

	public boolean capture(RenderTarget source) {
		RenderSystem.assertOnRenderThread();
		captured = false;
		if (!source.useDepth || source.getDepthTextureId() < 0 || source.width <= 0 || source.height <= 0) {
			return false;
		}
		int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
		try {
			GlStateManager._bindTexture(source.getDepthTextureId());
			int sourceFormat = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
			if (framebuffer < 0 || width != source.width || height != source.height || format != sourceFormat) {
				close();
				width = source.width;
				height = source.height;
				format = sourceFormat;
				allocate();
			}
			GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
			if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) return false;
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source.frameBufferId);
			// A GUI/mod scissor must not clip the saved world depth.
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
			GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height,
					GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
			sourceDepth = source.getDepthTextureId();
			captured = true;
			return true;
		} finally {
			GlStateManager._bindTexture(texture);
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
			if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
		}
	}

	private void allocate() {
		depthTexture = GlStateManager._genTexture();
		GlStateManager._bindTexture(depthTexture);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL30.GL_CLAMP_TO_EDGE);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL30.GL_CLAMP_TO_EDGE);
		boolean stencil = format == GL30.GL_DEPTH24_STENCIL8 || format == GL30.GL_DEPTH32F_STENCIL8;
		int type = stencil ? (format == GL30.GL_DEPTH32F_STENCIL8
				? GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV : GL30.GL_UNSIGNED_INT_24_8) : GL11.GL_FLOAT;
		// Exact matching is required for depth blits, including Oculus's float/stencil formats.
		GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, width, height, 0,
				stencil ? GL30.GL_DEPTH_STENCIL : GL11.GL_DEPTH_COMPONENT, type, (ByteBuffer) null);
		framebuffer = GlStateManager.glGenFramebuffers();
		GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
		GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,
				stencil ? GL30.GL_DEPTH_STENCIL_ATTACHMENT : GL30.GL_DEPTH_ATTACHMENT,
				GL11.GL_TEXTURE_2D, depthTexture, 0);
		GL11.glDrawBuffer(GL11.GL_NONE);
		GL11.glReadBuffer(GL11.GL_NONE);
	}

	public boolean matches(RenderTarget scene) {
		return captured && sourceDepth == scene.getDepthTextureId()
				&& width == scene.width && height == scene.height;
	}

	/** Caller restores framebuffer/viewport state and always detaches the borrowed color in finally. */
	public boolean bindSceneColor(RenderTarget scene) {
		return bindColor(scene, scene.getColorTextureId());
	}

	/** Independently owned RGBA16F layer; each producer defines its color-space/blending contract. */
	public boolean bindLayerColor(RenderTarget scene) {
		if (!matches(scene)) return false;
		if (layerColor < 0) {
			int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			try {
				layerColor = GlStateManager._genTexture();
				GlStateManager._bindTexture(layerColor);
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL30.GL_CLAMP_TO_EDGE);
				GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL30.GL_CLAMP_TO_EDGE);
				GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, width, height, 0,
						GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
			} finally {
				GlStateManager._bindTexture(texture);
			}
		}
		return bindColor(scene, layerColor);
	}

	public int layerColor() { return layerColor; }

	public boolean bindColor(RenderTarget scene, int color) {
		if (!matches(scene)) return false;
		GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
		GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
				GL11.GL_TEXTURE_2D, color, 0);
		GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
		return GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
	}

	public void detachSceneColor() {
		if (framebuffer < 0) return;
		GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
		GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
				GL11.GL_TEXTURE_2D, 0, 0);
		GL11.glDrawBuffer(GL11.GL_NONE);
	}

	@Override
	public void close() {
		captured = false;
		sourceDepth = -1;
		if (framebuffer >= 0) GlStateManager._glDeleteFramebuffers(framebuffer);
		if (depthTexture >= 0) GlStateManager._deleteTexture(depthTexture);
		if (layerColor >= 0) GlStateManager._deleteTexture(layerColor);
		framebuffer = depthTexture = layerColor = -1;
	}
}
