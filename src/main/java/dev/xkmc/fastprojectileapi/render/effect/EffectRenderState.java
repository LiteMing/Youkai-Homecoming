package dev.xkmc.fastprojectileapi.render.effect;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/** State boundary shared by independent effect exporters; never clears a scene attachment. */
public final class EffectRenderState implements AutoCloseable {

	private final int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
	private final int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
	private final int[] viewport = new int[4];
	private final boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
	private final boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
	private final boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
	private final int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
	private final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
	private final boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
	private final int srcRgb = GL11.glGetInteger(GL20.GL_BLEND_SRC_RGB);
	private final int dstRgb = GL11.glGetInteger(GL20.GL_BLEND_DST_RGB);
	private final int srcAlpha = GL11.glGetInteger(GL20.GL_BLEND_SRC_ALPHA);
	private final int dstAlpha = GL11.glGetInteger(GL20.GL_BLEND_DST_ALPHA);
	private final ByteBuffer colorMask = BufferUtils.createByteBuffer(4);
	private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
	private final int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
	private final int textureBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
	private final ShaderInstance shader = RenderSystem.getShader();
	private final Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
	private final Matrix4f textureMatrix = new Matrix4f(RenderSystem.getTextureMatrix());
	private final int shaderTexture0 = RenderSystem.getShaderTexture(0);
	private final VertexSorting sorting = RenderSystem.getVertexSorting();
	private final float[] color = RenderSystem.getShaderColor().clone();
	private final float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
	private final PoseStack view = RenderSystem.getModelViewStack();

	public EffectRenderState() {
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
		GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMask);
		view.pushPose();
	}

	public void use(Matrix4f projection, Matrix4f modelView, VertexSorting sorting, int width, int height) {
		RenderSystem.viewport(0, 0, width, height);
		GL11.glDisable(GL11.GL_SCISSOR_TEST);
		RenderSystem.setProjectionMatrix(projection, sorting);
		view.setIdentity(); view.mulPoseMatrix(modelView); RenderSystem.applyModelViewMatrix();
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.setShaderFogStart(Float.MAX_VALUE); RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
	}

	@Override
	public void close() {
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
		RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
		if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST); else GL11.glDisable(GL11.GL_SCISSOR_TEST);
		view.popPose(); RenderSystem.applyModelViewMatrix(); RenderSystem.setProjectionMatrix(projection, sorting);
		RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
		RenderSystem.setShaderFogStart(fogStart); RenderSystem.setShaderFogEnd(fogEnd);
		RenderSystem.setShader(() -> shader); GlStateManager._glUseProgram(program);
		RenderSystem.setTextureMatrix(textureMatrix);
		RenderSystem.setShaderTexture(0, shaderTexture0);
		if (depthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
		RenderSystem.depthMask(depthWrite); RenderSystem.depthFunc(depthFunc);
		if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
		if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
		RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
		RenderSystem.colorMask(colorMask.get(0) != 0, colorMask.get(1) != 0,
				colorMask.get(2) != 0, colorMask.get(3) != 0);
		RenderSystem.activeTexture(activeTexture); GlStateManager._bindTexture(textureBinding);
	}
}
