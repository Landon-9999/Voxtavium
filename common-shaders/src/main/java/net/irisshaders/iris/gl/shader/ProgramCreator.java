// This file is based on code from Sodium by JellySquid, licensed under the LGPLv3 license.

package net.irisshaders.iris.gl.shader;

import java.util.List;

import static com.mitchej123.glsm.GLStateManagerService.GL_STATE_MANAGER;
import static com.mitchej123.glsm.RenderSystemService.RENDER_SYSTEM;

import net.irisshaders.iris.gl.IrisRenderSystem;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.shader.GlShader;
import org.lwjgl.opengl.GL20C;

public class ProgramCreator {
	private static final Logger LOGGER = LogManager.getLogger(ProgramCreator.class);

	public static Submitted submit(String name, List<GlShader.Deferred> shaders) {
		RENDER_SYSTEM.assertOnRenderThread();
		int program = 0;
		try {
			program = GL_STATE_MANAGER.glCreateProgram();

			GL_STATE_MANAGER.glBindAttribLocation(program, 11, "iris_Entity");
			GL_STATE_MANAGER.glBindAttribLocation(program, 10, "celeritas_BlockEntityId");
			GL_STATE_MANAGER.glBindAttribLocation(program, 11, "mc_Entity");
			GL_STATE_MANAGER.glBindAttribLocation(program, 12, "mc_midTexCoord");
			GL_STATE_MANAGER.glBindAttribLocation(program, 13, "at_tangent");
			GL_STATE_MANAGER.glBindAttribLocation(program, 14, "at_midBlock");

			GL_STATE_MANAGER.glBindAttribLocation(program, 0, "Position");
			GL_STATE_MANAGER.glBindAttribLocation(program, 1, "UV0");

			for (GlShader.Deferred shader : shaders) {
				shader.attachTo(program);
			}

			GL_STATE_MANAGER.glLinkProgram(program);

//		GLDebug.nameObject(KHRDebug.GL_PROGRAM, program, name);

			return new Submitted(name, program, shaders);
		} catch (RuntimeException | Error e) {
			deleteShaders(shaders, 0, e);
			if (program != 0) {
				deleteProgram(program, e);
			}
			throw e;
		}
	}

	private static void deleteShaders(List<GlShader.Deferred> shaders, int first, Throwable failure) {
		for (int i = first; i < shaders.size(); i++) {
			try {
				shaders.get(i).delete();
			} catch (RuntimeException | Error cleanupFailure) {
				failure.addSuppressed(cleanupFailure);
			}
		}
	}

	private static void deleteProgram(int program, Throwable failure) {
		try {
			GL_STATE_MANAGER.glDeleteProgram(program);
		} catch (RuntimeException | Error cleanupFailure) {
			failure.addSuppressed(cleanupFailure);
		}
	}

	public static final class Submitted {
		private final String name;
		private final int program;
		private final List<GlShader.Deferred> shaders;
		private boolean done;

		private Submitted(String name, int program, List<GlShader.Deferred> shaders) {
			this.name = name;
			this.program = program;
			this.shaders = shaders;
		}

		public String getName() {
			return name;
		}

		public int finish() {
			RENDER_SYSTEM.assertOnRenderThread();
			if (done) {
				throw new IllegalStateException("Program " + name + " was already finished or deleted");
			}
			done = true;

			List<GlShader> compiled = null;
			int deletedShaders = 0;
			try {
				compiled = GlShader.Deferred.awaitAll(shaders);

				for (GlShader shader : compiled) {
					IrisRenderSystem.detachShader(program, shader.handle());
				}
				while (deletedShaders < compiled.size()) {
					compiled.get(deletedShaders++).delete();
				}

				String log = IrisRenderSystem.getProgramInfoLog(program);
				if (!log.isEmpty()) {
					LOGGER.warn("Program link log for " + name + ": " + log);
				}

				if (GL_STATE_MANAGER.glGetProgrami(program, GL20C.GL_LINK_STATUS) != GL20C.GL_TRUE) {
					throw new ShaderCompileException(name, log);
				}

				return program;
			} catch (GlShader.CompileException e) {
				ShaderCompileException failure = new ShaderCompileException(e.getShaderName(), e.getLog());
				failure.initCause(e);
				deleteProgram(program, failure);
				throw failure;
			} catch (RuntimeException | Error e) {
				if (compiled != null) {
					for (int i = deletedShaders; i < compiled.size(); i++) {
						try {
							compiled.get(i).delete();
						} catch (RuntimeException | Error cleanupFailure) {
							e.addSuppressed(cleanupFailure);
						}
					}
				}
				deleteProgram(program, e);
				throw e;
			}
		}

		public void delete() {
			RENDER_SYSTEM.assertOnRenderThread();
			if (done) {
				return;
			}
			done = true;

			int deletedShaders = 0;
			try {
				while (deletedShaders < shaders.size()) {
					shaders.get(deletedShaders++).delete();
				}
			} catch (RuntimeException | Error e) {
				deleteShaders(shaders, deletedShaders, e);
				deleteProgram(program, e);
				throw e;
			}
			GL_STATE_MANAGER.glDeleteProgram(program);
		}
	}
}
