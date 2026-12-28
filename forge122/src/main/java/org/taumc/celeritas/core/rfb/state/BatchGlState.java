// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.core.rfb.state;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;

public final class BatchGlState {
    public static final int ENABLE = 1, DISABLE = 2, ACTIVE_TEXTURE = 3, VAO = 4, BUFFER = 5,
            BINDINGS = 6, PUSH_ATTRIB = 7, POP_ATTRIB = 8, OPAQUE = 9, BEGIN = 10, END = 11,
            LIST = 12, RENDER_MODE = 13, FOG = 14, LIGHT = 15, MATERIAL = 16, LIGHT_MODEL = 17,
            COLOR_MATERIAL = 18, END_LIST = 19, CALL_LIST = 20, DELETE_LISTS = 21, GEN_LISTS = 22,
            INDEXED_BUFFER = 23, INDEXED_BUFFERS = 24, BUFFER_STORAGE = 25, NAMED_BUFFER_STORAGE = 26,
            DELETE_BUFFERS = 27, DELETE_VAOS = 28, MATRIX_MODE = 29, BIND_SAMPLERS = 30, DELETE_SAMPLERS = 31;
    private static final int SHADE_MODEL = 32;
    private static final AtomicLong LIST_REVISION = new AtomicLong();
    private static final int[] CAPS = {GL11.GL_LIGHTING, GL11.GL_COLOR_MATERIAL, GL11.GL_LIGHT0,
            GL11.GL_LIGHT1, GL11.GL_NORMALIZE, 0x803A, GL11.GL_FOG, GL14.GL_COLOR_SUM,
            GL11.GL_LIGHT2, GL11.GL_LIGHT3, GL11.GL_LIGHT4, GL11.GL_LIGHT5, GL11.GL_LIGHT6,
            GL11.GL_LIGHT7, GL11.GL_CLIP_PLANE0, GL11.GL_CLIP_PLANE1, GL11.GL_CLIP_PLANE2,
            GL11.GL_CLIP_PLANE3, GL11.GL_CLIP_PLANE4, GL11.GL_CLIP_PLANE5};
    private static final int[] TARGETS = {GL11.GL_TEXTURE_1D, GL11.GL_TEXTURE_2D, 0x806F, GL13.GL_TEXTURE_CUBE_MAP};
    private static final int[] TEXGEN = {GL11.GL_TEXTURE_GEN_S, GL11.GL_TEXTURE_GEN_T, GL11.GL_TEXTURE_GEN_R, GL11.GL_TEXTURE_GEN_Q};
    private static final MethodHandle GET_STATE;
    private static final MethodHandle SET_STATE;
    private static final boolean TRACK_SAMPLERS;

    static {
        MethodHandle getter = null, setter = null;
        try {
            for (String type : new String[]{"GL11", "GL11C", "GL13C", "GL15C", "GL30C", "EXTDrawBuffers2"}) {
                Class.forName("org.lwjgl.opengl." + type, false, BatchGlState.class.getClassLoader())
                        .getDeclaredField("celeritas$batchStateTracked");
            }
            getter = MethodHandles.publicLookup().findGetter(GLCapabilities.class, "celeritas$batchState", Object.class);
            setter = MethodHandles.publicLookup().findSetter(GLCapabilities.class, "celeritas$batchState", Object.class);
        } catch (ReflectiveOperationException exception) {
            getter = setter = null;
        }
        GET_STATE = getter;
        SET_STATE = setter;
        TRACK_SAMPLERS = getter != null && tracksSamplers();
    }

    private static boolean tracksSamplers() {
        try {
            GL33C.class.getDeclaredField("celeritas$batchStateTracked");
            GL44C.class.getDeclaredField("celeritas$batchStateTracked");
            return true;
        } catch (NoSuchFieldException ignored) {
            return false;
        }
    }

    private final FloatBuffer scratch = BufferUtils.createFloatBuffer(16);
    private final Bindings bindings = new Bindings();
    private int[] targets, texgen, attribMasks;
    private int enabled, activeTexture, maxTextureUnits, attribDepth, vaoBinding;
    private int pending;
    private int colorMaterialFace, colorMaterialParameter;
    private boolean querying, insideBegin, compiling;
    private boolean listDirty = true, enablesDirty = true, lightingDirty = true, fogDirty = true,
            renderModeDirty = true, stackDirty = true, vaoDirty = true, uniformBufferDirty = true,
            slotDirty = true;
    private boolean samplerZeroDirty = true;
    private int samplerZero;
    private boolean standardLights;
    private boolean colorMaterialDirty = true;
    private boolean matrixModeDirty = true;
    private int matrixMode;
    private boolean lightingCompatible, fogCompatible, renderModeCompatible;
    private int[] safeLists;
    private int compilingList;
    private boolean safeCompilation;
    private long listRevision = LIST_REVISION.get();

    public static BatchGlState current() {
        if (GET_STATE == null) return null;
        try {
            GLCapabilities caps = GL.getCapabilities();
            Object value = GET_STATE.invokeExact(caps);
            if (value == null) {
                value = new BatchGlState();
                SET_STATE.invokeExact(caps, value);
            }
            return (BatchGlState) value;
        } catch (RuntimeException | Error exception) {
            throw exception;
        } catch (Throwable exception) {
            throw new IllegalStateException("Unable to access batching state", exception);
        }
    }

    public void before(int operation) {
        if (querying) return;
        pending++;
        if (operation == LIST || operation == END_LIST || operation == DELETE_LISTS || operation == GEN_LISTS) {
            checkListRevision();
            listRevision = LIST_REVISION.incrementAndGet();
        }
    }

    public void after(int operation, int first, int second, boolean success) {
        if (querying) return;
        pending--;
        if (operation == BIND_SAMPLERS || operation == DELETE_SAMPLERS) {
            if (operation == DELETE_SAMPLERS || first == 0) samplerZeroDirty = true;
            return;
        }
        if (operation == RENDER_MODE) renderModeDirty = true;
        boolean listMutation = operation == LIST || operation == END_LIST || operation == DELETE_LISTS || operation == GEN_LISTS;
        if (listMutation) {
            checkListRevision();
            listRevision = LIST_REVISION.incrementAndGet();
        }
        if (!success) {
            safeCompilation = false;
            if (listMutation && safeLists != null) Arrays.fill(safeLists, 0);
            invalidateServerState();
            vaoDirty = true;
            listDirty = true;
            return;
        }
        if (compilingList != 0 && operation != BEGIN && operation != END && operation != END_LIST) {
            safeCompilation = false;
        }
        if (operation == GEN_LISTS) {
            if (first != 0 && second > 0) {
                if (safeLists == null) safeLists = new int[8192];
                for (int i = 0; i < Math.min(second, safeLists.length); i++) {
                    int id = first + i;
                    safeLists[listSlot(id)] = id;
                }
            }
            return;
        }
        if (operation == DELETE_LISTS) {
            if (safeLists != null && second > 0) {
                if (second <= safeLists.length) {
                    for (int i = 0; i < second; i++) {
                        int id = first + i;
                        if (safeLists[listSlot(id)] == id) safeLists[listSlot(id)] = 0;
                    }
                } else {
                    long start = Integer.toUnsignedLong(first);
                    long end = start + second;
                    for (int i = 0; i < safeLists.length; i++) {
                        long id = Integer.toUnsignedLong(safeLists[i]);
                        if (id >= start && id < end) safeLists[i] = 0;
                    }
                }
            }
            return;
        }
        if (operation == VAO) {
            if (first == 0 && !insideBegin && !compiling && !listDirty) {
                vaoBinding = 0;
                vaoDirty = false;
            } else if (first != vaoBinding) {
                vaoDirty = true;
            }
            return;
        }
        if (operation == DELETE_VAOS || operation == BINDINGS) {
            vaoDirty = true;
            if (operation == BINDINGS) uniformBufferDirty = slotDirty = true;
            return;
        }
        if (operation == BEGIN) {
            if (first >= GL11.GL_POINTS && first <= GL11.GL_POLYGON) insideBegin = true;
            return;
        }
        if (operation == END) {
            insideBegin = false;
            return;
        }
        if (insideBegin) {
            if (operation == MATERIAL) lightingDirty = true;
            else if (operation == OPAQUE || operation == CALL_LIST && !isSafeList(first)) invalidateServerState();
            else if (operation == LIST || operation == END_LIST) safeCompilation = false;
            return;
        }
        if (operation == LIST || operation == END_LIST) {
            updateListCompilation(operation, first, second);
            invalidateServerState();
            return;
        }
        if (listDirty || compiling) {
            invalidateServerState();
            return;
        }
        switch (operation) {
            case ENABLE, DISABLE -> {
                boolean value = operation == ENABLE;
                if (!value && (first == GL11.GL_LIGHTING || first == GL11.GL_LIGHT0
                        || first == GL11.GL_LIGHT1 || first == GL11.GL_COLOR_MATERIAL)) standardLights = false;
                if (enablesDirty) return;
                int index = indexOf(CAPS, first);
                if (index >= 0) {
                    enabled = value ? enabled | (1 << index) : enabled & ~(1 << index);
                } else if (activeTexture >= 0 && activeTexture < maxTextureUnits) {
                    index = indexOf(TARGETS, first);
                    if (index >= 0) targets[activeTexture] = setBit(targets[activeTexture], index, value);
                    index = indexOf(TEXGEN, first);
                    if (index >= 0) texgen[activeTexture] = setBit(texgen[activeTexture], index, value);
                }
            }
            case ACTIVE_TEXTURE -> {
                if (targets != null && first >= GL13.GL_TEXTURE0 && first < GL13.GL_TEXTURE0 + targets.length) {
                    activeTexture = first - GL13.GL_TEXTURE0;
                } else if (targets == null) {
                    enablesDirty = true;
                }
            }
            case BUFFER -> {
                if (first == GL31C.GL_UNIFORM_BUFFER && second != bindings.uniformBuffer) uniformBufferDirty = true;
            }
            case INDEXED_BUFFER -> {
                if (first == GL31C.GL_UNIFORM_BUFFER) {
                    uniformBufferDirty = true;
                    if (second == 0) slotDirty = true;
                }
            }
            case INDEXED_BUFFERS -> {
                if (first == GL31C.GL_UNIFORM_BUFFER && second == 0) slotDirty = true;
            }
            case BUFFER_STORAGE -> {
                if (bindings.slotBuffer != 0 && (first != GL31C.GL_UNIFORM_BUFFER
                        || uniformBufferDirty || bindings.uniformBuffer == bindings.slotBuffer)) slotDirty = true;
            }
            case NAMED_BUFFER_STORAGE -> {
                if (first != 0 && first == bindings.slotBuffer) slotDirty = true;
            }
            case DELETE_BUFFERS -> uniformBufferDirty = slotDirty = true;
            case PUSH_ATTRIB -> {
                if (attribMasks == null || stackDirty) return;
                if ((first & ~0x200fffff) != 0 && first != GL11.GL_ALL_ATTRIB_BITS) {
                    stackDirty = true;
                } else if (attribDepth < attribMasks.length) {
                    attribMasks[attribDepth++] = first;
                }
            }
            case POP_ATTRIB -> {
                if (attribMasks == null || stackDirty) {
                    invalidateServerState();
                } else if (attribDepth > 0) {
                    int mask = attribMasks[--attribDepth];
                    if ((mask & (GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_LIGHTING_BIT
                            | GL11.GL_FOG_BIT | GL11.GL_TRANSFORM_BIT)) != 0) enablesDirty = true;
                    if ((mask & GL11.GL_LIGHTING_BIT) != 0) lightingDirty = colorMaterialDirty = true;
                    if ((mask & (GL11.GL_ENABLE_BIT | GL11.GL_LIGHTING_BIT)) != 0) standardLights = false;
                    if ((mask & GL11.GL_FOG_BIT) != 0) fogDirty = true;
                    if ((mask & GL11.GL_TRANSFORM_BIT) != 0) matrixModeDirty = true;
                }
            }
            case RENDER_MODE -> {
            }
            case MATRIX_MODE -> {
                if (first == GL11.GL_MODELVIEW || first == GL11.GL_PROJECTION || first == GL11.GL_TEXTURE) {
                    matrixMode = first;
                    matrixModeDirty = false;
                } else {
                    matrixModeDirty = true;
                }
            }
            case FOG -> {
                if (first == GL14.GL_FOG_COORDINATE_SOURCE) fogDirty = true;
            }
            case LIGHT, SHADE_MODEL -> standardLights = false;
            case MATERIAL -> {
                if (second == GL11.GL_SPECULAR) lightingDirty = true;
            }
            case LIGHT_MODEL -> {
                standardLights = false;
                if (first == GL11.GL_LIGHT_MODEL_TWO_SIDE) lightingDirty = true;
            }
            case COLOR_MATERIAL -> {
                standardLights = false;
                if ((first == GL11.GL_FRONT || first == GL11.GL_BACK || first == GL11.GL_FRONT_AND_BACK)
                        && (second == GL11.GL_AMBIENT || second == GL11.GL_DIFFUSE
                        || second == GL11.GL_AMBIENT_AND_DIFFUSE || second == GL11.GL_SPECULAR
                        || second == GL11.GL_EMISSION)) {
                    if (colorMaterialDirty || colorMaterialParameter == GL11.GL_SPECULAR
                            || second == GL11.GL_SPECULAR) lightingDirty = true;
                    colorMaterialFace = first;
                    colorMaterialParameter = second;
                    colorMaterialDirty = false;
                }
            }
            case CALL_LIST -> {
                if (!isSafeList(first)) invalidateServerState();
            }
            default -> invalidateServerState();
        }
    }

    private void checkListRevision() {
        long revision = LIST_REVISION.get();
        if (listRevision != revision) {
            if (safeLists != null) Arrays.fill(safeLists, 0);
            safeCompilation = false;
            listRevision = revision;
        }
    }

    private boolean isSafeList(int id) {
        checkListRevision();
        return id != 0 && safeLists != null && safeLists[listSlot(id)] == id;
    }

    private static int listSlot(int id) {
        return (id ^ (id >>> 16)) & 8191;
    }

    private void updateListCompilation(int operation, int id, int mode) {
        boolean previousSafe = operation == LIST && isSafeList(id);
        if (previousSafe) {
            safeLists[listSlot(id)] = 0;
        }
        int actual = GL11.glGetInteger(GL11.GL_LIST_INDEX);
        if (operation == LIST) {
            safeCompilation = compilingList == 0 && id != 0 && actual == id
                    && (mode == GL11.GL_COMPILE || mode == GL11.GL_COMPILE_AND_EXECUTE)
                    && (previousSafe || !GL11.glIsList(id));
        } else if (actual == 0 && compilingList != 0 && safeCompilation && GL11.glIsList(compilingList)) {
            if (safeLists == null) safeLists = new int[8192];
            safeLists[listSlot(compilingList)] = compilingList;
        } else {
            safeCompilation = false;
        }
        compilingList = actual;
        compiling = actual != 0;
        listDirty = false;
    }

    private static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
        return -1;
    }

    private static int setBit(int bits, int index, boolean value) {
        return value ? bits | (1 << index) : bits & ~(1 << index);
    }

    private void invalidateServerState() {
        standardLights = false;
        enablesDirty = lightingDirty = colorMaterialDirty = fogDirty = stackDirty = true;
        uniformBufferDirty = slotDirty = true;
        matrixModeDirty = true;
    }

    private void refreshAttribStack() {
        if (!stackDirty) return;
        if (attribMasks == null) attribMasks = new int[GL11.glGetInteger(GL11.GL_MAX_ATTRIB_STACK_DEPTH)];
        attribDepth = GL11.glGetInteger(GL11.GL_ATTRIB_STACK_DEPTH);
        Arrays.fill(attribMasks, 0, attribDepth, GL11.GL_ALL_ATTRIB_BITS);
        stackDirty = false;
    }

    public boolean shaderModelViewCompatible() {
        if (querying || pending != 0 || insideBegin) return false;
        querying = true;
        try {
            refreshListState();
            if (compiling) return false;
            refreshAttribStack();
            if (matrixModeDirty) {
                matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
                matrixModeDirty = false;
            }
            if (renderModeDirty) {
                renderModeCompatible = GL11.glGetInteger(GL11.GL_RENDER_MODE) == GL11.GL_RENDER;
                renderModeDirty = false;
            }
            return matrixMode == GL11.GL_MODELVIEW && renderModeCompatible;
        } finally {
            querying = false;
        }
    }

    public boolean compatible() {
        if (querying || pending != 0 || insideBegin) return false;
        if (GL11.glGetInteger(GL20C.GL_CURRENT_PROGRAM) != 0
                || GL11.glGetInteger(GL11.GL_MATRIX_MODE) != GL11.GL_MODELVIEW) return false;
        querying = true;
        try {
            refreshListState();
            if (compiling) return false;
            if (targets == null) {
                maxTextureUnits = GL11.glGetInteger(GL13.GL_MAX_TEXTURE_UNITS);
                int combined = Math.max(maxTextureUnits, GL11.glGetInteger(GL20C.GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS));
                if (maxTextureUnits < 1 || combined > 1024) return false;
                targets = new int[combined];
                texgen = new int[combined];
            }
            if (renderModeDirty) {
                renderModeCompatible = GL11.glGetInteger(GL11.GL_RENDER_MODE) == GL11.GL_RENDER;
                renderModeDirty = false;
            }
            if (!renderModeCompatible) return false;
            refreshAttribStack();
            if (attribDepth < 0 || attribDepth >= attribMasks.length) return false;
            if (enablesDirty && !refreshEnables()) return false;
            if ((enabled & ((1 << 7) | (0x3f << 14))) != 0) return false;
            for (int unit = 0; unit < maxTextureUnits; unit++) {
                if (targets[unit] != 0 && (unit > 2 || texgen[unit] != 0)) return false;
            }
            if ((enabled & (1 << 6)) != 0) {
                if (fogDirty) {
                    fogCompatible = GL11.glGetInteger(GL14.GL_FOG_COORDINATE_SOURCE) == GL14.GL_FRAGMENT_DEPTH;
                    fogDirty = false;
                }
                if (!fogCompatible) return false;
            }
            if (!lightingEnabled()) return true;
            if ((enabled & (0x3f << 8)) != 0) return false;
            if (colorMaterialDirty) {
                colorMaterialParameter = GL11.glGetInteger(GL11.GL_COLOR_MATERIAL_PARAMETER);
                colorMaterialFace = GL11.glGetInteger(GL11.GL_COLOR_MATERIAL_FACE);
                colorMaterialDirty = false;
            }
            if (colorMaterialParameter != GL11.GL_AMBIENT_AND_DIFFUSE
                    || colorMaterialFace != GL11.GL_FRONT_AND_BACK) return false;
            if (lightingDirty) {
                lightingCompatible = !GL11.glGetBoolean(GL11.GL_LIGHT_MODEL_TWO_SIDE);
                scratch.clear();
                GL11.glGetMaterialfv(GL11.GL_FRONT, GL11.GL_SPECULAR, scratch);
                lightingCompatible &= scratch.get(0) == 0 && scratch.get(1) == 0 && scratch.get(2) == 0;
                lightingDirty = false;
            }
            return lightingCompatible;
        } finally {
            querying = false;
        }
    }

    private boolean refreshEnables() {
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        if (active < GL13.GL_TEXTURE0 || active >= GL13.GL_TEXTURE0 + targets.length) return false;
        enabled = 0;
        for (int i = 0; i < CAPS.length; i++) if (GL11.glIsEnabled(CAPS[i])) enabled |= 1 << i;
        try {
            for (int unit = 0; unit < maxTextureUnits; unit++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
                targets[unit] = texgen[unit] = 0;
                for (int i = 0; i < TARGETS.length; i++) if (GL11.glIsEnabled(TARGETS[i])) targets[unit] |= 1 << i;
                for (int i = 0; i < TEXGEN.length; i++) if (GL11.glIsEnabled(TEXGEN[i])) texgen[unit] |= 1 << i;
            }
            activeTexture = active - GL13.GL_TEXTURE0;
            enablesDirty = false;
            return true;
        } finally {
            GL13.glActiveTexture(active);
        }
    }

    public int lightingMode() {
        return lightingEnabled() ? ((enabled & (1 << 1)) != 0 ? 1 : 2) : 0;
    }

    public boolean lightingEnabled() {
        return (enabled & 1) != 0;
    }

    public int lightMask() {
        return (enabled >>> 2) & 3;
    }

    public int normalMode() {
        return (enabled & (1 << 4)) != 0 ? 2 : (enabled & (1 << 5)) != 0 ? 1 : 0;
    }

    public long saveClientArrayBindings() {
        return (Integer.toUnsignedLong(this.vaoBinding) << 3)
                | (this.vaoDirty ? 1 : 0)
                | (this.uniformBufferDirty ? 2 : 0)
                | (this.slotDirty ? 4 : 0);
    }

    public void restoreClientArrayBindings(long saved) {
        this.vaoBinding = (int) (saved >>> 3);
        this.vaoDirty = (saved & 1) != 0;
        this.uniformBufferDirty = (saved & 2) != 0;
        this.slotDirty = (saved & 4) != 0;
    }

    public int samplerZeroBinding() {
        if (samplerZeroDirty || !TRACK_SAMPLERS) {
            samplerZero = GL30C.glGetIntegeri(GL33C.GL_SAMPLER_BINDING, 0);
            samplerZeroDirty = false;
        }
        return samplerZero;
    }

    public void samplerZeroRestored(int sampler) {
        samplerZero = sampler;
        samplerZeroDirty = false;
    }

    private void refreshListState() {
        if (listDirty) {
            compiling = GL11.glGetInteger(GL11.GL_LIST_INDEX) != 0;
            listDirty = false;
        }
    }

    public boolean hasStandardLights() {
        return standardLights && pending == 0 && !insideBegin && !compiling && !listDirty;
    }

    public void setStandardLights(boolean enabled) {
        if (enabled && pending == 0 && !insideBegin) refreshListState();
        standardLights = enabled && pending == 0 && !insideBegin && !compiling && !listDirty;
    }

    public int vertexArrayBinding() {
        if (vaoDirty) {
            vaoBinding = GL11.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
            vaoDirty = false;
        }
        return vaoBinding;
    }

    public Bindings bindings() {
        bindings.vao = vertexArrayBinding();
        if (uniformBufferDirty) {
            bindings.uniformBuffer = GL11.glGetInteger(GL31C.GL_UNIFORM_BUFFER_BINDING);
            uniformBufferDirty = false;
        }
        if (slotDirty) {
            bindings.slotBuffer = GL30C.glGetIntegeri(GL31C.GL_UNIFORM_BUFFER_BINDING, 0);
            bindings.slotStart = bindings.slotBuffer == 0 ? 0 : GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_START, 0);
            bindings.slotSize = bindings.slotBuffer == 0 ? 0 : GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_SIZE, 0);
            slotDirty = false;
        }
        return bindings;
    }

    public void bindingsRestored() {
        vaoBinding = bindings.vao;
        vaoDirty = uniformBufferDirty = slotDirty = false;
    }

    public static final class Bindings {
        public int vao, uniformBuffer, slotBuffer;
        public long slotStart, slotSize;
    }
}
