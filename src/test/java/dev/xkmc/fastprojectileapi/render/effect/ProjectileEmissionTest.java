package dev.xkmc.fastprojectileapi.render.effect;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.xkmc.fastprojectileapi.render.core.DanmakuRenderStates;
import dev.xkmc.fastprojectileapi.render.core.DisplayType;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Short real-GL material/export regression; deliberately does not launch Minecraft. */
public final class ProjectileEmissionTest {

	private static int checks;
	private static final ShaderInstance[][] shaders = new ShaderInstance[2][DisplayType.values().length];

	public static void main(String[] args) throws Exception {
		check(GLFW.glfwInit(), "GLFW");
		GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
		GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
		GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
		long window = GLFW.glfwCreateWindow(32, 32, "YH emission check", 0, 0);
		check(window != 0, "hidden GL context");
		try {
			GLFW.glfwMakeContextCurrent(window); GL.createCapabilities(); RenderSystem.initRenderThread();
			RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
			RenderSystem.getModelViewStack().setIdentity(); RenderSystem.applyModelViewMatrix();
			loadShaders();
			verifyShaders();
			net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
			verifyNativeProfiles(); verifyReplay();
			check(GL11.glGetError() == GL11.GL_NO_ERROR, "no GL errors");
			System.out.println("ProjectileEmissionTest passed: " + checks + " checks; GPU="
					+ GL11.glGetString(GL11.GL_RENDERER) + "; no Minecraft/shader-pack acceptance");
		} finally {
			for (var row : shaders) for (var shader : row) if (shader != null) shader.close();
			GLFW.glfwDestroyWindow(window); GLFW.glfwTerminate();
		}
	}

	private static void loadShaders() throws Exception {
		Path root = Path.of("src/main/resources");
		PathPackResources pack = new PathPackResources("emission-test", root, false);
		ResourceProvider resources = id -> {
			Path file = root.resolve("assets").resolve(id.getNamespace()).resolve(id.getPath());
			return Files.exists(file) ? Optional.of(new Resource(pack, () -> Files.newInputStream(file))) : Optional.empty();
		};
		var field = ProjectileEmissionShaders.class.getDeclaredField("PROGRAMS"); field.setAccessible(true);
		ShaderInstance[][] production = (ShaderInstance[][]) field.get(null);
		for (int t = 0; t < 2; t++) for (DisplayType display : DisplayType.values()) {
			var id = new ResourceLocation("youkaishomecoming", "projectile_emission_"
					+ (t == 1 ? "textured_" : "color_") + display.getName());
			var shader = new ShaderInstance(resources, id,
					t == 1 ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR);
			shaders[t][display.ordinal()] = production[t][display.ordinal()] = shader;
			check(GL20.glGetProgrami(shader.getId(), GL20.GL_LINK_STATUS) != 0, "actual shader JSON links " + id);
		}
	}

	private static void verifyShaders() throws Exception {
		try (Scene scene = new Scene(); EffectRenderTarget target = new EffectRenderTarget()) {
			check(target.capture(scene) && target.bindLayerColor(scene), "private emission target");
			GL11.glViewport(0, 0, 16, 16); GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
			RenderSystem.disableDepthTest(); RenderSystem.disableCull(); RenderSystem.depthMask(false);
			int vao = GL30.glGenVertexArrays(), vbo = GL20.glGenBuffers(), tex = GlStateManager._genTexture();
			GL30.glBindVertexArray(vao); GL20.glBindBuffer(GL20.GL_ARRAY_BUFFER, vbo);
			GlStateManager._bindTexture(tex);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 1, 1, 0,
					GL11.GL_RGBA, GL11.GL_FLOAT, new float[]{1, 1, 1, 1});
			float[] vertices = new float[6 * 9], xy = {-1,-1, 1,-1, 1,1, -1,-1, 1,1, -1,1};
			for (int i = 0; i < 6; i++) {
				int p = i * 9; vertices[p] = xy[i*2]; vertices[p+1] = xy[i*2+1];
				vertices[p+3] = 0.5f; vertices[p+4] = 0.25f; vertices[p+5] = 0.75f; vertices[p+6] = 0.5f;
			}
			GL20.glBufferData(GL20.GL_ARRAY_BUFFER, vertices, GL20.GL_STATIC_DRAW);
			for (var row : shaders) for (var shader : row) {
				String[] names = {"Position", "Color", "UV0"};
				for (int i = 0; i < 3; i++) {
					int loc = GL20.glGetAttribLocation(shader.getId(), names[i]);
					if (loc < 0) continue;
					GL20.glEnableVertexAttribArray(loc);
					GL20.glVertexAttribPointer(loc, new int[]{3,4,2}[i], GL11.GL_FLOAT, false, 36, new long[]{0,12,28}[i]);
				}
				GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[]{0,0,0,0});
				shader.MODEL_VIEW_MATRIX.set(new Matrix4f()); shader.PROJECTION_MATRIX.set(new Matrix4f());
				shader.COLOR_MODULATOR.set(1f,1f,1f,1f); shader.setSampler("Sampler0", tex); shader.apply();
				GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6); GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
				boolean solid = shader == row[DisplayType.SOLID.ordinal()];
				boolean add = shader == row[DisplayType.ADDITIVE.ordinal()];
				near(pixel()[0], (float)Math.pow(0.5,2.2) * (solid || add ? 1f : 0.75f), "linear overlap " + shader.getName());
				near(pixel()[3], solid || add ? 0.5f : 0.75f, "native alpha blend " + shader.getName());
				shader.clear();
			}
			GlStateManager._bindTexture(target.layerColor()); GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
			verifyAdapter(target.layerColor());
			GlStateManager._deleteTexture(tex); GL20.glDeleteBuffers(vbo); GL30.glDeleteVertexArrays(vao);
			target.detachSceneColor();
		}
	}

	private static void verifyAdapter(int texture) throws Exception {
		int vs = compile(GL20.GL_VERTEX_SHADER, "#version 150\nvoid main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(p*2.-1.,0,1);}");
		int fs = compile(GL20.GL_FRAGMENT_SHADER, "#version 150\nuniform sampler2D colortex3;uniform vec2 screenSize;"
				+ "const float PBR_BRIGHTNESS=1.; const float PI=3.14159265359;\n"
				+ Files.readString(Path.of("tools/shaderpacks/helian_yh_projectile.glsl"))
				+ "\nout vec4 c; void main(){c=vec4(yhBloomRadiance(vec2(.5),2.),1);}");
		int program = GL20.glCreateProgram(); GL20.glAttachShader(program,vs); GL20.glAttachShader(program,fs);
		GL20.glLinkProgram(program); check(GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)!=0,"bloom adapter links");
		// Render to a different color attachment to avoid read/write feedback.
		try (Scene out = new Scene()) {
			RenderSystem.disableBlend(); GL20.glUseProgram(program);
			GL20.glUniform2f(GL20.glGetUniformLocation(program,"screenSize"),16,16);
			GL20.glUniform1i(GL20.glGetUniformLocation(program,"colortex3"),0);
			GL20.glUniform1i(GL20.glGetUniformLocation(program,"yhProjectileEmission"),0);
			GlStateManager._bindTexture(texture); GL11.glDrawArrays(GL11.GL_TRIANGLES,0,3);
			near(pixel()[0], (float)Math.pow(0.5,2.2) * (1f+(float)Math.PI*0.5f), "mipmapped emission has no second alpha/gamma");
			GL20.glUseProgram(0);
		}
		GL20.glDeleteProgram(program); GL20.glDeleteShader(vs); GL20.glDeleteShader(fs);
	}

	private static void verifyReplay() throws Exception {
		try (Scene scene = new Scene(); EffectRenderTarget target = new EffectRenderTarget()) {
			GL11.glClearDepth(0.9); GL11.glDepthMask(true); GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
			GL11.glClearColor(0.1f,0.2f,0.3f,1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
			check(target.capture(scene) && target.bindLayerColor(scene),"replay captures original stage depth");
			GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0); GL11.glViewport(0,0,16,16);
			RenderSystem.depthMask(true); RenderSystem.enableDepthTest(); RenderSystem.depthFunc(GL11.GL_LEQUAL);
			RenderType ordinary = material(false,true,false), shell = material(false,false,false), coreA=material(true,false,false), coreB=material(true,false,false);
			var buffers = new ProjectileEmission.EmissionBuffers();
			GL30.glClearBufferfv(GL11.GL_COLOR,0,new float[]{0,0,0,0});
			quad(buffers.getBuffer(ordinary),-0.5f,1,0,0,1); buffers.endBatch();
			near(depth(),0.25f,"ordinary danmaku writes depth");
			quad(buffers.getBuffer(ordinary),0.5f,0,1,0,1); buffers.endBatch();
			near(pixel()[0],1,"near projectile occludes far projectile");
			GL11.glClearDepth(0.9); RenderSystem.depthMask(true); GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
			GL30.glClearBufferfv(GL11.GL_COLOR,0,new float[]{0,0,0,0});
			quad(buffers.getBuffer(coreA),0,1,0,0,0.5f);
			quad(buffers.getBuffer(coreB),0,0,1,0,0.5f);
			quad(buffers.getBuffer(shell),0,0,0,1,0.5f); buffers.endBatch();
			near(depth(),0.9f,"laser shell and core never write depth");
			near(pixel()[0],0.25f,"first core stays after all shells");
			near(pixel()[1],0.5f,"second core stays after all shells");
			near(pixel()[2],0.125f,"shell behind both cores");
			RenderType prepass=DanmakuRenderStates.danmakuColorSphereDepth();
			quad(buffers.getBuffer(prepass),-0.8f,1,1,1,1); buffers.endBatch();
			near(depth(),0.1f,"sphere prepass writes depth"); near(pixel()[2],0.125f,"prepass leaves color intact");
			quad(buffers.getBuffer(shell),0,1,1,1,1); buffers.endBatch();
			near(pixel()[2],0.125f,"prepass occludes geometry behind sphere");
			// A second original stage has a different depth snapshot but shares the emission color.
			try (EffectRenderTarget second = new EffectRenderTarget()) {
				GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER,scene.frameBufferId);
				RenderSystem.depthMask(true); GL11.glClearDepth(0.2); GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
				check(second.capture(scene) && second.bindColor(scene,target.layerColor()),"second stage shares only color");
				GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
				quad(buffers.getBuffer(ordinary),0,1,1,1,1); buffers.endBatch();
				near(pixel()[2],0.125f,"new stage wall hides emission without clearing prior color");
				second.detachSceneColor();
			}
			target.detachSceneColor(); GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER,scene.frameBufferId);
			GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
			near(depth(),0.2f,"scene depth unchanged by either replay"); near(pixel()[1],0.2f,"scene color unchanged");
		}
	}

	private static void verifyNativeProfiles() throws Exception {
		var factory=DanmakuRenderStates.class.getDeclaredMethod("create",String.class,ResourceLocation.class,
				boolean.class,DisplayType.class,boolean.class,boolean.class,boolean.class);
		factory.setAccessible(true);
		var tex=new ResourceLocation("youkaishomecoming","test");
		for (DisplayType display:DisplayType.values()) for(boolean cull:new boolean[]{false,true})
			for(boolean noDepth:new boolean[]{false,true}) for(boolean shell:new boolean[]{false,true}) {
				RenderType original=(RenderType)factory.invoke(null,"test",tex,cull,display,noDepth,shell,false);
				var material=ProjectileEmissionMaterials.material(original);
				check(material.display==display && material.cull==cull && material.texture==tex
						&& material.depthWrite==(display==DisplayType.SOLID || !(noDepth||shell))
						&& !material.depthOnly && !material.core,"native material policy " + display);
			}
		var sphere=ProjectileEmissionMaterials.material(DanmakuRenderStates.danmakuSphereDepth(tex));
		check(sphere.depthOnly && sphere.depthWrite && sphere.cull,"textured sphere depth-only profile");
		var core=ProjectileEmissionMaterials.material((RenderType)factory.invoke(null,"test",tex,true,
				DisplayType.TRANSPARENT,true,false,true));
		check(core.core && !core.depthWrite,"real laser core factory marks deferred core");
	}

	private static RenderType material(boolean core, boolean write, boolean depthOnly) throws Exception {
		var factory=DanmakuRenderStates.class.getDeclaredMethod("createColor",String.class,boolean.class,DisplayType.class,boolean.class);
		factory.setAccessible(true);
		RenderType original=(RenderType)factory.invoke(null,"test",false,DisplayType.TRANSPARENT,!write);
		var nativeMaterial=ProjectileEmissionMaterials.material(original);
		check(nativeMaterial.depthWrite==write,"native depth profile retained");
		return ProjectileEmissionMaterials.track(original,null,DisplayType.TRANSPARENT,false,write,depthOnly,core);
	}
	private static void quad(VertexConsumer v,float z,float r,float g,float b,float a) {
		for(float[] xy:new float[][]{{-1,-1},{1,-1},{1,1},{-1,1}}) v.vertex(xy[0],xy[1],z).color(r,g,b,a).endVertex();
	}
	private static int compile(int type,String source) { int s=GL20.glCreateShader(type); GL20.glShaderSource(s,source); GL20.glCompileShader(s); check(GL20.glGetShaderi(s,GL20.GL_COMPILE_STATUS)!=0,GL20.glGetShaderInfoLog(s)); return s; }
	private static float[] pixel() { float[] p=new float[4]; GL11.glReadPixels(8,8,1,1,GL11.GL_RGBA,GL11.GL_FLOAT,p); return p; }
	private static float depth() { float[] p=new float[1]; GL11.glReadPixels(8,8,1,1,GL11.GL_DEPTH_COMPONENT,GL11.GL_FLOAT,p); return p[0]; }
	private static void near(float a,float b,String label) { check(Math.abs(a-b)<0.012f,label+": "+a+" != "+b); }
	private static void check(boolean pass,String label) { checks++; if(!pass) throw new AssertionError(label); }

	private static final class Scene extends RenderTarget implements AutoCloseable {
		Scene() {
			super(true); width=viewWidth=height=viewHeight=16;
			colorTextureId=GlStateManager._genTexture(); GlStateManager._bindTexture(colorTextureId);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL30.GL_RGBA16F,16,16,0,GL11.GL_RGBA,GL11.GL_FLOAT,(ByteBuffer)null);
			depthBufferId=GlStateManager._genTexture(); GlStateManager._bindTexture(depthBufferId);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL30.GL_DEPTH_COMPONENT32F,16,16,0,GL11.GL_DEPTH_COMPONENT,GL11.GL_FLOAT,(ByteBuffer)null);
			frameBufferId=GlStateManager.glGenFramebuffers(); GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER,frameBufferId);
			GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL11.GL_TEXTURE_2D,colorTextureId,0);
			GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_DEPTH_ATTACHMENT,GL11.GL_TEXTURE_2D,depthBufferId,0);
			check(GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER)==GL30.GL_FRAMEBUFFER_COMPLETE,"scene complete");
			RenderSystem.depthMask(true); GL11.glDepthMask(true); GL11.glClearDepth(1); GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
		}
		@Override public void close() { destroyBuffers(); }
	}
}
