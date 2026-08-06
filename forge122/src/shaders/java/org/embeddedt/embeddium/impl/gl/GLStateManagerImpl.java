package org.embeddedt.embeddium.impl.gl;

import com.mitchej123.glsm.GLStateManagerService;
import net.irisshaders.iris.gl.blending.BlendMode;
import net.irisshaders.iris.gl.blending.ColorMask;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import org.taumc.celeritas.CeleritasVintage;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.IntBuffer;
import java.util.Arrays;

public class GLStateManagerImpl implements GLStateManagerService {
    private static final int UNKNOWN_TEXTURE = -1;
    private final IntBuffer viewportBuffer = BufferUtils.createIntBuffer(4);
    private int[] shaderTextureBindings;
    private boolean shaderTextureBindingCacheEnabled;
    private int activeTextureUnit;

    @Override
    public int glGetInteger(int pname) {
        return GL11.glGetInteger(pname);
    }

    @Override
    public String glGetString(int pname) {
        return GL11.glGetString(pname);
    }

    @Override
    public void glBindFramebuffer(int target, int framebuffer) {
        OpenGlHelper.glBindFramebuffer(target, framebuffer);
    }

    @Override
    public int glCheckFramebufferStatus(int target) {
        return OpenGlHelper.glCheckFramebufferStatus(target);
    }

    @Override
    public void glDeleteFramebuffers(int framebuffer) {
        OpenGlHelper.glDeleteFramebuffers(framebuffer);
    }

    @Override
    public int glGenFramebuffers() {
        return OpenGlHelper.glGenFramebuffers();
    }

    @Override
    public int glGetProgrami(int program, int pname) {
        return OpenGlHelper.glGetProgrami(program, pname);
    }

    @Override
    public void glAttachShader(int program, int shader) {
        OpenGlHelper.glAttachShader(program, shader);
    }

    @Override
    public void glDeleteShader(int shader) {
        OpenGlHelper.glDeleteShader(shader);
    }

    @Override
    public int glCreateShader(int type) {
        return OpenGlHelper.glCreateShader(type);
    }

    @Override
    public void glCompileShader(int shader) {
        OpenGlHelper.glCompileShader(shader);
    }

    @Override
    public int glGetShaderi(int shader, int pname) {
        return OpenGlHelper.glGetShaderi(shader, pname);
    }

    @Override
    public void glUseProgram(int program) {
        OpenGlHelper.glUseProgram(program);
    }

    @Override
    public int glCreateProgram() {
        return OpenGlHelper.glCreateProgram();
    }

    @Override
    public void glDeleteProgram(int program) {
        OpenGlHelper.glDeleteProgram(program);
    }

    @Override
    public void glLinkProgram(int program) {
        OpenGlHelper.glLinkProgram(program);
    }

    @Override
    public int glGetUniformLocation(int program, CharSequence name) {
        return OpenGlHelper.glGetUniformLocation(program, name);
    }

    @Override
    public void glUniform1i(int location, int value) {
        OpenGlHelper.glUniform1i(location, value);
    }

    @Override
    public int glGetAttribLocation(int program, CharSequence name) {
        return OpenGlHelper.glGetAttribLocation(program, name);
    }

    @Override
    public void glBindAttribLocation(int program, int index, CharSequence name) {
        GL20.glBindAttribLocation(program, index, name);
    }

    @Override
    public int glGenVertexArrays() {
        return GL30.glGenVertexArrays();
    }

    @Override
    public void glBindVertexArray(int array) {
        GL30.glBindVertexArray(array);
    }

    @Override
    public void glCopyTexSubImage2D(int target, int level, int xoffset, int yoffset, int x, int y, int width, int height) {
        GL11.glCopyTexSubImage2D(target, level, xoffset, yoffset, x, y, width, height);
    }

    @Override
    public void enableCullFace() {
        GlStateManager.enableCull();
        GL11.glEnable(GL11.GL_CULL_FACE);
    }

    @Override
    public void disableCullFace() {
        GlStateManager.disableCull();
        GL11.glDisable(GL11.GL_CULL_FACE);
    }

    @Override
    public void enableBlend() {
        GlStateManager.enableBlend();
    }

    @Override
    public void disableBlend() {
        GlStateManager.disableBlend();
    }

    @Override
    public void glBlendFuncSeparate(int srcRGB, int dstRGB, int srcAlpha, int dstAlpha) {
        GlStateManager.tryBlendFuncSeparate(srcRGB, dstRGB, srcAlpha, dstAlpha);
    }

    @Override
    public void enableDepthTest() {
        GL11.glEnable(GL11.GL_DEPTH_TEST);
    }

    @Override
    public void disableDepthTest() {
        GL11.glDisable(GL11.GL_DEPTH_TEST);
    }

    @Override
    public void glDepthFunc(int func) {
        GL11.glDepthFunc(func);
    }

    @Override
    public void glDepthMask(boolean flag) {
        GL11.glDepthMask(flag);
    }

    @Override
    public void glViewport(int x, int y, int width, int height) {
        GL11.glViewport(x, y, width, height);
    }

    @Override
    public void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        GL11.glColorMask(red, green, blue, alpha);
    }

    @Override
    public void glClearColor(float red, float green, float blue, float alpha) {
        GL11.glClearColor(red, green, blue, alpha);
    }

    @Override
    public int glGetTexLevelParameteri(int target, int level, int pname) {
        return GL11.glGetTexLevelParameteri(target, level, pname);
    }

    @Override
    public void glFramebufferTexture2D(int target, int attachment, int textarget, int texture, int level) {
        OpenGlHelper.glFramebufferTexture2D(target, attachment, textarget, texture, level);
    }

    @Override
    public int glGenTextures() {
        return GL11.glGenTextures();
    }

    @Override
    public void glGenTextures(int[] textures) {
        GL11.glGenTextures(textures);
    }

    @Override
    public void glDeleteTextures(int texture) {
        GL11.glDeleteTextures(texture);
        this.invalidateTextureBinding(texture);
    }

    @Override
    public void glDeleteTextures(int[] textures) {
        GL11.glDeleteTextures(textures);
        for (int texture : textures) {
            this.invalidateTextureBinding(texture);
        }
    }

    @Override
    public void glActiveTexture(int texture) {
        GL13.glActiveTexture(texture);
        this.activeTextureUnit = texture - GL13.GL_TEXTURE0;
    }

    @Override
    public int glGenBuffers() {
        return GL15.glGenBuffers();
    }

    @Override
    public void glBindBuffer(int target, int buffer) {
        GL15.glBindBuffer(target, buffer);
    }

    @Override
    public void glPixelStorei(int pname, int param) {
        GL11.glPixelStorei(pname, param);
    }

    @Override
    public void clear(int mask, boolean checkError) {
        GL11.glClear(mask);
        if (checkError) {
            int error = GL11.glGetError();
            if (error != GL11.GL_NO_ERROR) {
                throw new IllegalStateException("OpenGL error while clearing: " + error);
            }
        }
    }

    @Override
    public void bindTexture(int texture) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (this.updateShaderTextureBindingCacheState()) {
            this.cacheTextureBinding(this.activeTextureUnit, texture);
        }
    }

    @Override
    public int getActiveTexture() {
        return getActiveTextureUnit();
    }

    @Override
    public int getActiveTextureAccessor() {
        return getActiveTextureUnit();
    }

    @Override
    public int getBoundTexture(int internalUnit) {
        if (this.updateShaderTextureBindingCacheState()) {
            if (internalUnit >= 0 && internalUnit < GlStateManager.textureState.length) {
                return GlStateManager.textureState[internalUnit].textureName;
            }

            int[] bindings = this.getShaderTextureBindings();
            if (internalUnit >= 0 && internalUnit < bindings.length) {
                int texture = bindings[internalUnit];
                if (texture != UNKNOWN_TEXTURE) {
                    return texture;
                }

                texture = queryBoundTexture(internalUnit);
                bindings[internalUnit] = texture;
                return texture;
            }
        }

        return queryBoundTexture(internalUnit);
    }

    private static int queryBoundTexture(int internalUnit) {
        int activeTexture = GL13.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + internalUnit);
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(activeTexture);
        return texture;
    }

    @Override
    public int getActiveBoundTexture() {
        return GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    }

    @Override
    public int getViewportWidth() {
        return getViewportValue(2);
    }

    @Override
    public int getViewportHeight() {
        return getViewportValue(3);
    }

    @Override
    public boolean getDepthStateMask() {
        return GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
    }

    @Override
    public boolean isBlendEnabled() {
        if (!CeleritasVintage.options().advanced.useCachedShaderBlendState) {
            return GL11.glGetBoolean(GL11.GL_BLEND);
        }
        return GlStateManager.blendState.blend.currentState;
    }

    @Override
    public BlendMode getBlendMode() {
        if (!CeleritasVintage.options().advanced.useCachedShaderBlendState) {
            return new BlendMode(
                    GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),
                    GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
                    GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),
                    GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA)
            );
        }

        return new BlendMode(
                GlStateManager.blendState.srcFactor,
                GlStateManager.blendState.dstFactor,
                GlStateManager.blendState.srcFactorAlpha,
                GlStateManager.blendState.dstFactorAlpha
        );
    }

    @Override
    public ColorMask getColorMask() {
        return new ColorMask(true, true, true, true);
    }

    @Override
    public void setBoundTexture(int unit, int texture) {
        if (this.updateShaderTextureBindingCacheState()) {
            this.cacheTextureBinding(unit, texture);
            return;
        }

        int activeTexture = GL13.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL13.glActiveTexture(activeTexture);
    }

    private boolean updateShaderTextureBindingCacheState() {
        boolean enabled = CeleritasVintage.options().advanced.useFastShaderSamplerBinding;
        if (enabled != this.shaderTextureBindingCacheEnabled) {
            this.shaderTextureBindingCacheEnabled = enabled;
            if (this.shaderTextureBindings != null) {
                Arrays.fill(this.shaderTextureBindings, UNKNOWN_TEXTURE);
            }
        }
        return enabled;
    }

    private int[] getShaderTextureBindings() {
        if (this.shaderTextureBindings == null) {
            int textureUnits = GL11.glGetInteger(GL20.GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS);
            this.shaderTextureBindings = new int[Math.max(textureUnits, GlStateManager.textureState.length)];
            Arrays.fill(this.shaderTextureBindings, UNKNOWN_TEXTURE);
        }
        return this.shaderTextureBindings;
    }

    private void cacheTextureBinding(int unit, int texture) {
        if (unit >= 0 && unit < GlStateManager.textureState.length) {
            GlStateManager.textureState[unit].textureName = texture;
            return;
        }

        int[] bindings = this.getShaderTextureBindings();
        if (unit >= 0 && unit < bindings.length) {
            bindings[unit] = texture;
        }
    }

    private void invalidateTextureBinding(int texture) {
        for (int unit = 0; unit < GlStateManager.textureState.length; unit++) {
            if (GlStateManager.textureState[unit].textureName == texture) {
                GlStateManager.textureState[unit].textureName = 0;
            }
        }

        if (this.shaderTextureBindings != null) {
            for (int unit = 0; unit < this.shaderTextureBindings.length; unit++) {
                if (this.shaderTextureBindings[unit] == texture) {
                    this.shaderTextureBindings[unit] = 0;
                }
            }
        }
    }

    private static int getActiveTextureUnit() {
        return GL13.glGetInteger(GL13.GL_ACTIVE_TEXTURE) - GL13.GL_TEXTURE0;
    }

    private int getViewportValue(int index) {
        this.viewportBuffer.clear();
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, this.viewportBuffer);
        return this.viewportBuffer.get(index);
    }
}
