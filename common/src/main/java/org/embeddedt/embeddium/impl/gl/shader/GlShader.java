package org.embeddedt.embeddium.impl.gl.shader;

import org.taumc.celeritas.lwjgl.GL20;
import org.taumc.celeritas.lwjgl.GL43;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

import org.embeddedt.embeddium.impl.gl.GlObject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.debug.GLDebug;

import java.util.ArrayList;
import java.util.List;

/**
 * A compiled OpenGL shader object.
 */
public class GlShader extends GlObject {
    private static final Logger LOGGER = LogManager.getLogger(GlShader.class);

    private final String name;

    public GlShader(ShaderType type, String name, String src) {
        this(name, compile(type, name, src));

        try {
            this.checkCompileStatus();
        } catch (RuntimeException | Error e) {
            try {
                this.delete();
            } catch (RuntimeException | Error cleanup) {
                if (e != cleanup) {
                    e.addSuppressed(cleanup);
                }
            }
            throw e;
        }
    }

    private GlShader(String name, int handle) {
        this.name = name;
        this.setHandle(handle);
    }

    public static Deferred compileDeferred(ShaderType type, String name, String src) {
        return new Deferred(new GlShader(name, compile(type, name, src)));
    }

    private static int compile(ShaderType type, String name, String src) {
        int handle = LWJGL.glCreateShader(type.id);

        try {
            LWJGL.glShaderSourceSafe(handle, src);
            LWJGL.glCompileShader(handle);
            GLDebug.nameObject(GL43.GL_SHADER, handle, name);
            return handle;
        } catch (RuntimeException | Error e) {
            try {
                LWJGL.glDeleteShader(handle);
            } catch (RuntimeException | Error cleanup) {
                if (e != cleanup) {
                    e.addSuppressed(cleanup);
                }
            }
            throw e;
        }
    }

    private void checkCompileStatus() {
        int handle = this.handle();
        String log = LWJGL.glGetShaderInfoLog(handle, 4096);

        if (!log.isEmpty()) {
            LOGGER.warn("Shader compilation log for " + this.name + ": " + log);
        }

        if (LWJGL.glGetShaderi(handle, GL20.GL_COMPILE_STATUS) != GL20.GL_TRUE) {
            throw new CompileException(this.name, log);
        }
    }

    public String getName() {
        return this.name;
    }

    @Override
    protected void destroyInternal() {
        LWJGL.glDeleteShader(this.handle());
    }

    public static final class Deferred {
        private final GlShader shader;
        private boolean owned = true;

        private Deferred(GlShader shader) {
            this.shader = shader;
        }

        public String getName() {
            return this.shader.name;
        }

        public void attachTo(int program) {
            this.checkOwned();
            LWJGL.glAttachShader(program, this.shader.handle());
        }

        public GlShader await() {
            this.checkOwned();

            try {
                this.shader.checkCompileStatus();
                this.owned = false;
                return this.shader;
            } catch (RuntimeException | Error e) {
                try {
                    this.delete();
                } catch (RuntimeException | Error cleanup) {
                    if (e != cleanup) {
                        e.addSuppressed(cleanup);
                    }
                }
                throw e;
            }
        }

        public static List<GlShader> awaitAll(List<Deferred> shaders) {
            List<GlShader> compiled = null;

            try {
                compiled = new ArrayList<>(shaders.size());
                for (int i = 0; i < shaders.size(); i++) {
                    compiled.add(shaders.get(i).await());
                }
                return compiled;
            } catch (RuntimeException | Error e) {
                for (int i = 0; i < shaders.size(); i++) {
                    try {
                        shaders.get(i).delete();
                    } catch (RuntimeException | Error cleanup) {
                        if (e != cleanup) {
                            e.addSuppressed(cleanup);
                        }
                    }
                }
                if (compiled != null) {
                    for (int i = 0; i < compiled.size(); i++) {
                        try {
                            compiled.get(i).delete();
                        } catch (RuntimeException | Error cleanup) {
                            if (e != cleanup) {
                                e.addSuppressed(cleanup);
                            }
                        }
                    }
                }
                throw e;
            }
        }

        public void delete() {
            if (this.owned) {
                this.owned = false;
                this.shader.delete();
            }
        }

        private void checkOwned() {
            if (!this.owned) {
                throw new IllegalStateException("Shader submission has already been consumed");
            }
        }
    }

    public static final class CompileException extends RuntimeException {
        private final String shaderName;
        private final String log;

        public CompileException(String shaderName, String log) {
            super("Shader compilation failed for " + shaderName + ", see log for details");
            this.shaderName = shaderName;
            this.log = log;
        }

        public String getShaderName() {
            return this.shaderName;
        }

        public String getLog() {
            return this.log;
        }
    }
}
