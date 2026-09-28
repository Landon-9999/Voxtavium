package net.irisshaders.iris.compat.dh;

// SPDX-License-Identifier: LGPL-3.0-or-later

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.irisshaders.iris.gl.program.ProgramSamplers;
import net.irisshaders.iris.gl.program.ProgramUniforms;
import net.irisshaders.iris.shadows.CommonShadowRenderer;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.GlStateManager;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public final class DistantHorizonsShadowRenderer {
    private static Bindings bindings;
    private static boolean unavailable;

    private DistantHorizonsShadowRenderer() {
    }

    public static boolean isEnabled(DHCompat compat) {
        if (unavailable || compat.getInstance() == null) {
            return false;
        }
        return ((DHCompatInternal) compat.getInstance()).shouldOverrideShadow;
    }

    public static void render(DHCompat compat, Viewport viewport, boolean translucent) {
        if (!isEnabled(compat)) {
            return;
        }
        DHCompatInternal instance = (DHCompatInternal) compat.getInstance();
        instance.getShadowFrustum().setViewport(viewport);
        boolean alphaTest = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        try {
            if (bindings == null) {
                bindings = new Bindings();
            }
            bindings.render(translucent);
        } catch (Exception | LinkageError e) {
            unavailable = true;
            IRIS_LOGGER.warn("Unable to render Distant Horizons shadows.", e);
        } finally {
            instance.releaseShadowOverrides();
            instance.getShadowFrustum().setViewport(null);
            if (alphaTest) {
                GlStateManager.enableAlpha();
            } else {
                GlStateManager.disableAlpha();
            }
            ProgramUniforms.clearActiveUniforms();
            ProgramSamplers.clearActiveSamplers();
        }
    }

    private static final class Bindings {
        private final Object client;
        private final Object state;
        private final Field modelView;
        private final Field projection;
        private final Field partialTicks;
        private final Field level;
        private final Constructor<?> matrix;
        private final Constructor<?> glState;
        private final Method wrapLevel;
        private final Method opaque;
        private final Method translucent;
        private final Matrix4f transposedMatrix = new Matrix4f();
        private final float[] matrixValues = new float[16];

        private Bindings() throws ReflectiveOperationException {
            ClassLoader loader = DistantHorizonsShadowRenderer.class.getClassLoader();
            Class<?> api = Class.forName("com.seibel.distanthorizons.core.api.internal.ClientApi", false, loader);
            client = api.getField("INSTANCE").get(null);
            state = api.getField("RENDER_STATE").get(null);
            modelView = state.getClass().getField("mcModelViewMatrix");
            projection = state.getClass().getField("mcProjectionMatrix");
            partialTicks = state.getClass().getField("partialTickTime");
            level = state.getClass().getField("clientLevelWrapper");
            matrix = modelView.getType().getConstructor(float[].class);
            glState = Class.forName("com.seibel.distanthorizons.common.render.openGl.glObject.GLState", false, loader)
                    .getConstructor();
            wrapLevel = Class.forName("com.seibel.distanthorizons.common.wrappers.world.ClientLevelWrapper", false, loader)
                    .getMethod("getWrapper", WorldClient.class);
            opaque = api.getMethod("renderLods");
            translucent = api.getMethod("renderDeferredLodsForShaders");
        }

        private Object matrix(Matrix4f value) throws ReflectiveOperationException {
            value.transpose(transposedMatrix).get(matrixValues);
            return matrix.newInstance((Object) matrixValues);
        }

        private void render(boolean transparent) throws Exception {
            Object previousView = modelView.get(state);
            Object previousProjection = projection.get(state);
            Object previousLevel = level.get(state);
            float previousTicks = partialTicks.getFloat(state);
            try (AutoCloseable savedGlState = (AutoCloseable) glState.newInstance()) {
                modelView.set(state, matrix(CommonShadowRenderer.MODELVIEW));
                projection.set(state, matrix(CommonShadowRenderer.PROJECTION));
                level.set(state, wrapLevel.invoke(null, Minecraft.getMinecraft().world));
                partialTicks.setFloat(state, CapturedRenderingState.INSTANCE.getTickDelta());
                (transparent ? translucent : opaque).invoke(client);
            } finally {
                modelView.set(state, previousView);
                projection.set(state, previousProjection);
                level.set(state, previousLevel);
                partialTicks.setFloat(state, previousTicks);
            }
        }
    }
}
