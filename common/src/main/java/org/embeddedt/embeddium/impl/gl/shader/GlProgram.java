package org.embeddedt.embeddium.impl.gl.shader;

import org.taumc.celeritas.lwjgl.GL20;
import org.taumc.celeritas.lwjgl.GL30;
import org.taumc.celeritas.lwjgl.GL32;
import org.taumc.celeritas.lwjgl.GL43;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

import org.embeddedt.embeddium.impl.gl.GlObject;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.gl.debug.GLDebug;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniform;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformBlock;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * An OpenGL shader program.
 */
public class GlProgram<T> extends GlObject implements ShaderBindingContext {
    private static final Logger LOGGER = LogManager.getLogger(GlProgram.class);

    private final T shaderInterface;

    protected GlProgram(int program, Function<ShaderBindingContext, T> interfaceFactory) {
        this.setHandle(program);
        try {
            this.shaderInterface = interfaceFactory.apply(this);
        } catch (RuntimeException | Error e) {
            this.setHandle(0);
            throw e;
        }
    }

    public T getInterface() {
        return this.shaderInterface;
    }

    public static Builder builder(String identifier) {
        return new Builder(identifier);
    }

    public void bind() {
        LWJGL.glUseProgram(this.handle());
    }

    public void unbind() {
        LWJGL.glUseProgram(0);
    }

    @Override
    protected void destroyInternal() {
        LWJGL.glDeleteProgram(this.handle());
    }

    @Override
    public <U extends GlUniform<?>> @Nullable U bindUniformIfPresent(String name, IntFunction<U> factory) {
        int index = LWJGL.glGetUniformLocation(this.handle(), name);

        if (index < 0) {
            return null;
        }

        return factory.apply(index);
    }

    @Override
    public @Nullable GlUniformBlock bindUniformBlockIfPresent(String name, int bindingPoint) {
        int index = LWJGL.glGetUniformBlockIndex(this.handle(), name);

        if (index < 0) {
            return null;
        }

        LWJGL.glUniformBlockBinding(this.handle(), index, bindingPoint);

        return new GlUniformBlock(bindingPoint);
    }

    private static <U> GlProgram<U> finishProgram(int program, String name, Function<ShaderBindingContext, U> factory) {
        String log = LWJGL.glGetProgramInfoLog(program, 4096);

        if (!log.isEmpty()) {
            LOGGER.warn("Program link log for " + name + ": " + log);
        }

        if (LWJGL.glGetProgrami(program, GL20.GL_LINK_STATUS) != GL20.GL_TRUE) {
            throw new RuntimeException("Shader program linking failed for " + name + ", see log for details");
        }

        return new GlProgram<>(program, factory);
    }

    private static void deleteResources(int program, List<GlShader.Deferred> shaders, Throwable failure) {
        Throwable primary = failure;

        if (shaders != null) {
            for (int i = 0; i < shaders.size(); i++) {
                try {
                    shaders.get(i).delete();
                } catch (RuntimeException | Error cleanup) {
                    if (failure == null) {
                        failure = cleanup;
                    } else if (failure != cleanup) {
                        failure.addSuppressed(cleanup);
                    }
                }
            }
        }

        if (program != 0) {
            try {
                LWJGL.glDeleteProgram(program);
            } catch (RuntimeException | Error cleanup) {
                if (failure == null) {
                    failure = cleanup;
                } else if (failure != cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
        }

        if (primary == null) {
            if (failure instanceof RuntimeException exception) {
                throw exception;
            } else if (failure instanceof Error error) {
                throw error;
            }
        }
    }

    public static class Builder {
        private final String name;
        private int program;
        private List<GlShader.Deferred> deferredShaders;

        public Builder(String name) {
            this.name = name;
            this.program = LWJGL.glCreateProgram();
        }

        public Builder attachShader(GlShader shader) {
            this.checkOwned();
            try {
                LWJGL.glAttachShader(this.program, shader.handle());
                return this;
            } catch (RuntimeException | Error e) {
                this.delete(e);
                throw e;
            }
        }

        public Builder attachShader(GlShader.Deferred shader) {
            this.checkOwned();
            try {
                if (this.deferredShaders == null) {
                    this.deferredShaders = new ArrayList<>();
                }
                this.deferredShaders.add(shader);
                shader.attachTo(this.program);
                return this;
            } catch (RuntimeException | Error e) {
                try {
                    shader.delete();
                } catch (RuntimeException | Error cleanup) {
                    if (e != cleanup) {
                        e.addSuppressed(cleanup);
                    }
                }
                this.delete(e);
                throw e;
            }
        }

        /**
         * Links the attached shaders to this program and returns a user-defined container which wraps the shader
         * program. This container can, for example, provide methods for updating the specific uniforms of that shader
         * set.
         *
         * @param factory The factory which will create the shader program's interface
         * @param <U> The interface type for the shader program
         * @return An instantiated shader container as provided by the factory
         */
        public <U> GlProgram<U> link(Function<ShaderBindingContext, U> factory) {
            if (this.deferredShaders != null) {
                return this.linkDeferred().finish(factory);
            }

            this.checkOwned();
            try {
                this.submitLink();
                GlProgram<U> linked = finishProgram(this.program, this.name, factory);
                this.program = 0;
                return linked;
            } catch (RuntimeException | Error e) {
                this.delete(e);
                throw e;
            }
        }

        public Deferred linkDeferred() {
            this.checkOwned();
            try {
                this.submitLink();
                Deferred linked = new Deferred(this.name, this.program, this.deferredShaders);
                this.program = 0;
                this.deferredShaders = null;
                return linked;
            } catch (RuntimeException | Error e) {
                this.delete(e);
                throw e;
            }
        }

        private void submitLink() {
            LWJGL.glLinkProgram(this.program);
            GLDebug.nameObject(GL43.GL_PROGRAM, this.program, this.name);
        }

        public void delete() {
            this.delete(null);
        }

        private void delete(Throwable failure) {
            int program = this.program;
            List<GlShader.Deferred> shaders = this.deferredShaders;
            this.program = 0;
            this.deferredShaders = null;
            deleteResources(program, shaders, failure);
        }

        private void checkOwned() {
            if (this.program == 0) {
                throw new IllegalStateException("Program builder has already been consumed");
            }
        }

        public Builder bindAttribute(String name, int index) {
            this.checkOwned();
            try {
                LWJGL.glBindAttribLocation(this.program, index, name);
                return this;
            } catch (RuntimeException | Error e) {
                this.delete(e);
                throw e;
            }
        }

        public Builder bindAttributes(GlVertexFormat format, int firstAttributeIndex) {
            this.checkOwned();
            try {
                int index = firstAttributeIndex;

                for (var attribute : format.getAttributes()) {
                    this.bindAttribute(attribute.getName(), index++);
                }

                return this;
            } catch (RuntimeException | Error e) {
                this.delete(e);
                throw e;
            }
        }

        public Builder bindFragmentData(String name, int index) {
            this.checkOwned();
            try {
                LWJGL.glBindFragDataLocation(this.program, index, name);
                return this;
            } catch (RuntimeException | Error e) {
                this.delete(e);
                throw e;
            }
        }
    }

    public static final class Deferred {
        private final String name;
        private int program;
        private final List<GlShader.Deferred> shaders;

        private Deferred(String name, int program, List<GlShader.Deferred> shaders) {
            this.name = name;
            this.program = program;
            this.shaders = shaders;
        }

        public <U> GlProgram<U> finish(Function<ShaderBindingContext, U> factory) {
            if (this.program == 0) {
                throw new IllegalStateException("Program submission has already been consumed");
            }

            try {
                if (this.shaders != null) {
                    for (int i = 0; i < this.shaders.size(); i++) {
                        this.shaders.get(i).await().delete();
                    }
                }
                GlProgram<U> linked = finishProgram(this.program, this.name, factory);
                this.program = 0;
                return linked;
            } catch (RuntimeException | Error e) {
                this.delete(e);
                throw e;
            }
        }

        public void delete() {
            this.delete(null);
        }

        private void delete(Throwable failure) {
            int program = this.program;
            this.program = 0;
            deleteResources(program, this.shaders, failure);
        }
    }
}
