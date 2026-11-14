package dev.xkmc.fastprojectileapi.spellcircle;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.xkmc.fastprojectileapi.render.effect.EffectTexture;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Tiny hidden GL test, not a Minecraft/Oculus visual acceptance test. */
public final class SpellCircleOverlayTest {

	private static int checks;

	public static void main(String[] args) throws Exception {
		check(GLFW.glfwInit(), "GLFW initialized");
		GLFW.glfwDefaultWindowHints();
		GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
		GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
		GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
		long window = GLFW.glfwCreateWindow(32, 32, "YH circle offscreen check", 0, 0);
		check(window != 0, "hidden context created");
		try {
			GLFW.glfwMakeContextCurrent(window);
			GL.createCapabilities();
			RenderSystem.initRenderThread();
			verifyCompatibilityConfig();
			int vertex = shader(GL20.GL_VERTEX_SHADER, """
					#version 150
					const vec2 positions[6] = vec2[6](vec2(-1,-1), vec2(1,-1), vec2(1,1),
					    vec2(-1,-1), vec2(1,1), vec2(-1,1));
					void main() { gl_Position = vec4(positions[gl_VertexID], 0, 1); }
					""");
			int fragment = shader(GL20.GL_FRAGMENT_SHADER, """
					#version 150
					out vec4 color;
					void main() { color = vec4(1, 1, 1, 0.5); }
					""");
			int program = GL20.glCreateProgram();
			GL20.glAttachShader(program, vertex);
			GL20.glAttachShader(program, fragment);
			GL20.glLinkProgram(program);
			check(GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != 0, GL20.glGetProgramInfoLog(program));
			GL20.glUseProgram(program);
			int vao = GL30.glGenVertexArrays();
			GL30.glBindVertexArray(vao);
			try {
				for (int format : new int[]{GL30.GL_DEPTH_COMPONENT24, GL30.GL_DEPTH_COMPONENT32F,
						GL30.GL_DEPTH24_STENCIL8, GL30.GL_DEPTH32F_STENCIL8}) {
					verifyDepth(format);
				}
				verifyPoseSnapshot();
				verifyEmissionLayer();
			} finally {
				GL30.glDeleteVertexArrays(vao);
				GL20.glUseProgram(0);
				GL20.glDeleteProgram(program);
				GL20.glDeleteShader(vertex);
				GL20.glDeleteShader(fragment);
			}
			System.out.println("SpellCircleOverlayTest passed: " + checks + " checks; GPU="
					+ GL11.glGetString(GL11.GL_RENDERER) + "; no Minecraft/shader-pack acceptance");
		} finally {
			GLFW.glfwDestroyWindow(window);
			GLFW.glfwTerminate();
		}
	}

	private static void verifyCompatibilityConfig() {
		var config = CommentedConfig.inMemory();
		YHModConfig.CLIENT_SPEC.correct(config);
		YHModConfig.CLIENT_SPEC.setConfig(config);
		check(YHModConfig.CLIENT.shaderEmissionCompatibility.get(), "client emission compatibility defaults on");
		check(!YHModConfig.COMMON_SPEC.getValues().contains("shaderEmissionCompatibility"), "emission switch is client-only");
		int layer = GlStateManager._genTexture();
		GlStateManager._bindTexture(layer);
		try (EffectTexture circle = new SpellCircleShader.LayerTexture();
				EffectTexture projectile = new EffectTexture(() -> YHModConfig.CLIENT.shaderEmissionCompatibility.get())) {
			for (EffectTexture texture : new EffectTexture[]{circle, projectile}) {
				int fallback = texture.getId();
				texture.publish(layer);
				check(texture.getId() == layer && texture.consumed(), "enabled producer exports current layer");
				YHModConfig.CLIENT.shaderEmissionCompatibility.set(false);
				check(!texture.wantsLayer(), "disabled producer stops capture/replay requests");
				check(!texture.consumed(), "disabled export preserves circle overlay fallback");
				check(texture.getId() == fallback, "disabled sampler returns transparent fallback");
				texture.publish(layer);
				YHModConfig.CLIENT.shaderEmissionCompatibility.set(true);
				check(texture.getId() == fallback && !texture.consumed(), "re-enable cannot revive a disabled publication");
				check(texture.wantsLayer(), "re-enable permits subsequent frames without reload");
				texture.publish(layer);
				check(texture.getId() == layer, "fresh publication resumes export");
				YHModConfig.CLIENT.shaderEmissionCompatibility.set(false);
				check(texture.getId() == fallback, "sampler alone observes live disable");
				YHModConfig.CLIENT.shaderEmissionCompatibility.set(true);
				check(texture.getId() == fallback, "disabled sampler clears stale layer");
			}
		} finally {
			YHModConfig.CLIENT.shaderEmissionCompatibility.set(true);
			GlStateManager._deleteTexture(layer);
		}
	}

	private static void verifyEmissionLayer() throws Exception {
		Path root = Path.of("src/main/resources");
		PathPackResources pack = new PathPackResources("circle-test", root, false);
		ResourceProvider resources = id -> {
			Path file = root.resolve("assets").resolve(id.getNamespace()).resolve(id.getPath());
			return Files.exists(file) ? Optional.of(new Resource(pack, () -> Files.newInputStream(file))) : Optional.empty();
		};
		TestTarget scene = new TestTarget(GL30.GL_DEPTH_COMPONENT32F, 16, 16);
		SpellCircleDepthTarget layer = new SpellCircleDepthTarget();
		SpellCircleShader.LayerTexture exported = new SpellCircleShader.LayerTexture();
		int fallback = exported.getId();
		float[] empty = new float[4];
		GlStateManager._bindTexture(fallback);
		GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_FLOAT, empty);
		near(empty[3], 0, "idle exported texture starts transparent");
		int vbo = GL20.glGenBuffers();
		int composite = 0, cv = 0, cf = 0;
		try (ShaderInstance unlit = new ShaderInstance(resources,
				new ResourceLocation("youkaishomecoming", "spell_circle_unlit"), DefaultVertexFormat.NEW_ENTITY)) {
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
			RenderSystem.depthMask(true);
			GL11.glDepthMask(true); // Earlier negative controls intentionally use raw GL state.
			GL11.glClearDepth(1);
			GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
			check(layer.capture(scene), "emission layer captures opaque depth");
			check(layer.bindLayerColor(scene), "RGBA16F export target complete");
			GL11.glViewport(0, 0, 16, 16);
			GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[]{0, 0, 0, 0});
			GL20.glBindBuffer(GL20.GL_ARRAY_BUFFER, vbo);
			float[] vertices = new float[6 * 9];
			float[] positions = {-1,-1, 1,-1, 1,1, -1,-1, 1,1, -1,1};
			for (int i = 0; i < 6; i++) {
				int offset = i * 9;
				vertices[offset] = positions[i * 2]; vertices[offset + 1] = positions[i * 2 + 1];
				vertices[offset + 3] = 0.5f; vertices[offset + 4] = 0.25f;
				vertices[offset + 5] = 0.75f; vertices[offset + 6] = 0.5f;
			}
			GL20.glBufferData(GL20.GL_ARRAY_BUFFER, vertices, GL20.GL_STATIC_DRAW);
			for (int attr = 0; attr < 3; attr++) {
				String name = new String[]{"Position", "Color", "UV0"}[attr];
				int location = GL20.glGetAttribLocation(unlit.getId(), name);
				check(location >= 0, "actual unlit attribute " + name);
				GL20.glEnableVertexAttribArray(location);
				GL20.glVertexAttribPointer(location, new int[]{3, 4, 2}[attr], GL11.GL_FLOAT, false, 36,
						new long[]{0, 12, 28}[attr]);
			}
			GlStateManager._bindTexture(fallback);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 1, 1, 0,
					GL11.GL_RGBA, GL11.GL_FLOAT, new float[]{1, 1, 1, 1});
			unlit.setSampler("Sampler0", fallback);
			unlit.MODEL_VIEW_MATRIX.set(new Matrix4f()); unlit.PROJECTION_MATRIX.set(new Matrix4f());
			unlit.COLOR_MODULATOR.set(1f, 1f, 1f, 1f);
			RenderSystem.disableCull(); RenderSystem.enableDepthTest(); RenderSystem.depthMask(false);
			unlit.apply();
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
			GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
			unlit.clear();
			near(color(8)[0], 0.25f, "unlit red premultiplied exactly once");
			near(color(8)[1], 0.125f, "unlit green ignores directional light");
			near(color(8)[2], 0.375f, "unlit blue ignores lightmap");
			near(color(8)[3], 0.5f, "export opacity uses separate alpha blend factors");
			check(unlit.getUniform("Light0_Direction") == null, "no directional light uniform");
			int layerId = layer.layerColor();
			exported.beginFrame(); exported.publish(layerId);
			check(!exported.consumed(), "publishing alone must not suppress fallback");
			check(exported.getId() == layerId && exported.wantsLayer() && exported.consumed(),
					"active sampler consumes exactly the current layer");
			exported.beginFrame();
			check(exported.getId() == fallback && !exported.consumed(), "idle frame cannot export or consume previous frame");
			exported.beginFrame(); exported.beginFrame();
			check(!exported.wantsLayer(), "inactive shader stops allocating export frames");
			exported.publish(layerId);
			cv = shader(GL20.GL_VERTEX_SHADER, """
					#version 150
					const vec2 p[3] = vec2[3](vec2(-1,-1), vec2(3,-1), vec2(-1,3));
					void main() { gl_Position = vec4(p[gl_VertexID], 0, 1); }
					""");
			cf = shader(GL20.GL_FRAGMENT_SHADER, "#version 150\nuniform vec2 screenSize;\n"
					+ "const float PBR_BRIGHTNESS=1.0; const float PI=3.14159265359;\n"
					+ Files.readString(Path.of("tools/shaderpacks/helian_yh_circle.glsl"))
					+ "\nout vec4 color; void main(){ color=vec4(yhCompositeSpellCircle(vec3(0.1,0.2,0.3),"
					+ "gl_FragCoord.xy/screenSize),1); }");
			composite = GL20.glCreateProgram();
			GL20.glAttachShader(composite, cv); GL20.glAttachShader(composite, cf); GL20.glLinkProgram(composite);
			check(GL20.glGetProgrami(composite, GL20.GL_LINK_STATUS) != 0, "actual Helian include links");
			GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, scene.frameBufferId);
			RenderSystem.disableDepthTest(); RenderSystem.disableBlend();
			GL20.glUseProgram(composite);
			GL20.glUniform2f(GL20.glGetUniformLocation(composite, "screenSize"), 16, 16);
			GL20.glUniform1i(GL20.glGetUniformLocation(composite, "yhSpellCircle"), 0);
			RenderSystem.activeTexture(GL20.GL_TEXTURE0); GlStateManager._bindTexture(layerId);
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
			near(color(8)[0], 0.05f + (float)Math.pow(0.5, 2.2) * (float)Math.PI * 0.25f,
					"Helian restores linear emission without squaring alpha");
			near(color(8)[2], 0.15f + (float)Math.pow(0.75, 2.2) * (float)Math.PI * 0.25f,
					"Helian emission reuses native PBR energy");
			GlStateManager._bindTexture(fallback);
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
			near(color(8)[0], 0.1f, "missing or idle layer never draws checkerboard");
			near(color(8)[2], 0.3f, "missing or idle layer preserves scene");
			exported.close();
			check(GL11.glIsTexture(layerId), "texture manager close never deletes overlay-owned texture");
			check(GL11.glGetError() == GL11.GL_NO_ERROR, "emission path has no GL errors");
		} finally {
			GL20.glUseProgram(0); GL20.glBindBuffer(GL20.GL_ARRAY_BUFFER, 0); GL20.glDeleteBuffers(vbo);
			if (composite != 0) GL20.glDeleteProgram(composite);
			if (cv != 0) GL20.glDeleteShader(cv); if (cf != 0) GL20.glDeleteShader(cf);
			exported.close(); layer.close(); scene.destroyBuffers();
		}
	}

	private static void verifyDepth(int format) {
		TestTarget scene = new TestTarget(format, 16, 16);
		SpellCircleDepthTarget overlay = new SpellCircleDepthTarget();
		try {
			GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, scene.frameBufferId);
			GL11.glViewport(0, 0, 16, 16);
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
			GL11.glDepthMask(true);
			GL11.glClearColor(0.8f, 0.1f, 0.1f, 1);
			GL11.glClearDepth(0.2);
			GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
			GL11.glEnable(GL11.GL_SCISSOR_TEST);
			GL11.glScissor(8, 0, 8, 16);
			GL11.glClearDepth(0.9);
			GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
			// Intentionally leave a tiny scissor enabled during capture.
			GL11.glScissor(0, 0, 1, 1);
			GlStateManager._bindTexture(scene.getColorTextureId());
			check(overlay.capture(scene), "capture format " + format);
			check(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) == scene.frameBufferId,
					"capture restores draw framebuffer");
			check(GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) == scene.frameBufferId,
					"capture restores read framebuffer");
			check(GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D) == scene.getColorTextureId(),
					"capture restores texture binding");
			check(GL11.glIsEnabled(GL11.GL_SCISSOR_TEST), "capture restores scissor");
			GL11.glScissor(8, 0, 8, 16);
			GL11.glClearColor(0.1f, 0.3f, 0.7f, 1);
			GL11.glClearDepth(0.1); // Later glass is nearer than the circle (depth 0.5).
			GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
			GL11.glEnable(GL11.GL_DEPTH_TEST);
			GL11.glDepthFunc(GL11.GL_LEQUAL);
			GL11.glDepthMask(false);
			GL11.glEnable(GL11.GL_BLEND);
			GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
			near(color(12)[0], 0.1f, "negative control: glass depth rejects late circle");
			check(overlay.bindSceneColor(scene), "borrow final scene color");
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, scene.frameBufferId);
			float[] wall = color(4);
			near(wall[0], 0.8f, "solid wall still occludes circle");
			near(wall[1], 0.1f, "solid wall color is preserved");
			float[] glass = color(12);
			near(glass[0], 0.55f, "circle blends over glass, retaining its alpha");
			near(glass[1], 0.65f, "glass color remains below transparent circle");
			near(glass[2], 0.85f, "glass color remains below transparent circle");
			float[] depth = new float[1];
			GL11.glReadPixels(4, 8, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, depth);
			near(depth[0], 0.2f, "main opaque depth is untouched");
			GL11.glReadPixels(12, 8, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, depth);
			near(depth[0], 0.1f, "main glass depth is untouched");
			check(overlay.bindLayerColor(scene), "owned export color works with depth format " + format);
			GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[]{0, 0, 0, 0});
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
			GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
			near(color(4)[0], 0, "solid wall leaves export transparent");
			near(color(12)[0], 0.5f, "export retains circle over later glass");
			scene.width++;
			check(!overlay.matches(scene), "resized target rejected");
			scene.width--;
			scene.replaceDepthId(-1);
			check(!overlay.matches(scene), "recreated depth rejected");
			scene.replaceDepthId(scene.originalDepth);
			overlay.detachSceneColor();
			overlay.invalidate();
			check(!overlay.matches(scene), "stale frame rejected");
			overlay.close();
			check(GL11.glIsTexture(scene.getColorTextureId()), "borrowed scene color is not deleted");
			check(GL11.glIsTexture(scene.getDepthTextureId()), "scene depth is not deleted");
			check(GL11.glGetError() == GL11.GL_NO_ERROR, "no GL error for format " + format);
		} finally {
			overlay.close();
			scene.destroyBuffers();
		}
	}

	private static float[] color(int x) {
		float[] values = new float[4];
		GL11.glReadPixels(x, 8, 1, 1, GL11.GL_RGBA, GL11.GL_FLOAT, values);
		return values;
	}

	private static void verifyPoseSnapshot() {
		PoseStack pose = new PoseStack();
		pose.translate(2, 3, 4);
		pose.scale(2, 3, 4);
		Quaternionf front = new Quaternionf().rotateY(0.3f);
		Matrix4f expectedPose = new Matrix4f(pose.last().pose());
		Matrix3f expectedNormal = new Matrix3f(pose.last().normal());
		Quaternionf expectedFront = new Quaternionf(front);
		SpellCircleOverlay.Draw draw = new SpellCircleOverlay.Draw(null, pose, 123, 0.25f, front);
		pose.translate(99, 99, 99);
		pose.scale(9, 9, 9);
		front.identity();
		check(draw.pose.equals(expectedPose), "entity pose copied before renderer mutates it");
		check(draw.normal.equals(expectedNormal), "normal matrix copied");
		check(draw.front.equals(expectedFront), "camera orientation copied");
		check(draw.light == 123 && draw.partialTick == 0.25f, "render parameters preserved");
		check(new SpellCircleOverlay.Draw(null, pose, 0, 0, null).front == null, "nullable front preserved");
	}

	private static int shader(int type, String source) {
		int shader = GL20.glCreateShader(type);
		GL20.glShaderSource(shader, source);
		GL20.glCompileShader(shader);
		check(GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) != 0, GL20.glGetShaderInfoLog(shader));
		return shader;
	}

	private static void near(float actual, float expected, String label) {
		check(Math.abs(actual - expected) < 0.012f, label + ": actual=" + actual);
	}

	private static void check(boolean value, String label) {
		checks++;
		if (!value) throw new AssertionError(label);
	}

	private static final class TestTarget extends RenderTarget {
		final int originalDepth;

		TestTarget(int format, int width, int height) {
			super(true);
			this.width = viewWidth = width;
			this.height = viewHeight = height;
			colorTextureId = GlStateManager._genTexture();
			GlStateManager._bindTexture(colorTextureId);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0,
					GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
			depthBufferId = originalDepth = GlStateManager._genTexture();
			GlStateManager._bindTexture(depthBufferId);
			boolean stencil = format == GL30.GL_DEPTH24_STENCIL8 || format == GL30.GL_DEPTH32F_STENCIL8;
			int type = stencil ? (format == GL30.GL_DEPTH32F_STENCIL8
					? GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV : GL30.GL_UNSIGNED_INT_24_8) : GL11.GL_FLOAT;
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, width, height, 0,
					stencil ? GL30.GL_DEPTH_STENCIL : GL11.GL_DEPTH_COMPONENT, type, (ByteBuffer) null);
			frameBufferId = GlStateManager.glGenFramebuffers();
			GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, frameBufferId);
			GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
					GL11.GL_TEXTURE_2D, colorTextureId, 0);
			GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,
					stencil ? GL30.GL_DEPTH_STENCIL_ATTACHMENT : GL30.GL_DEPTH_ATTACHMENT,
					GL11.GL_TEXTURE_2D, depthBufferId, 0);
			check(GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE,
					"test target complete");
		}

		void replaceDepthId(int id) {
			depthBufferId = id;
		}
	}
}
