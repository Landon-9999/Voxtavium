import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import javax.tools.ToolProvider;

public final class EntityLayerShaderCheck {
    public static void main(String[] args) throws Exception {
        Path output = Files.createTempDirectory("voxtavium-entity-layers-");
        try {
            Path source = output.resolve("EntityLayerFixture.java");
            Files.writeString(source, fixture());
            int result = ToolProvider.getSystemJavaCompiler().run(null, null, null,
                    "-d", output.toString(), source.toString());
            if (result != 0) throw new AssertionError("Layer fixture compilation failed");
            try (var loader = new URLClassLoader(new java.net.URL[]{output.toUri().toURL()})) {
                loader.loadClass("EntityLayerFixture").getMethod("run").invoke(null);
            }
        } finally {
            try (var paths = Files.walk(output)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static String fixture() throws Exception {
        String pipeline = Files.readString(Path.of("forge122/src/shaders/java/net/irisshaders/iris/pipeline/VintageIrisRenderingPipeline.java"));
        String blend = Files.readString(Path.of("common-shaders/src/main/java/net/irisshaders/iris/gl/blending/BlendModeStorage.java"));
        String hooks = Files.readString(Path.of("forge122/src/shaders/java/org/taumc/celeritas/mixin/shaders/MixinGlStateManager_BlendOverride.java"));
        String dispatch = Files.readString(Path.of("forge122/src/shaders/java/org/taumc/celeritas/impl/shaders/EntityLayerShaderState.java"));
        String layer = Files.readString(Path.of("forge122/src/shaders/java/org/taumc/celeritas/mixin/core/render/EntityLayerShaderMixin.java"));
        StringBuilder source = new StringBuilder("""
                import java.util.*;
                public final class EntityLayerFixture {
                    static final int GL_ONE = 1;
                    static int assertions;
                    @interface Nullable {}
                    static class CommonShadowRenderer { static boolean ACTIVE; }
                    static class GL11 {
                        static final int GL_ONE = 1;
                        static int glGetInteger(int key) { return Program.active; }
                    }
                    static class GL20 { static final int GL_CURRENT_PROGRAM = 35725; }
                    static class CapturedRenderingState {
                        static final CapturedRenderingState INSTANCE = new CapturedRenderingState();
                        int entity;
                        int getCurrentRenderedEntity() { return entity; }
                        void setCurrentEntity(int id) { entity = id; }
                    }
                    record BlendMode(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {}
                    static class CallbackInfo {
                        boolean cancelled;
                        void cancel() { cancelled = true; }
                    }
                    static class GlStateManager {
                        static final BlendState blendState = new BlendState();
                        static class BooleanState {
                            boolean currentState;
                            void setEnabled() { currentState = true; }
                            void setDisabled() { currentState = false; }
                        }
                        static class BlendState {
                            final BooleanState blend = new BooleanState();
                            int srcFactor = 1, dstFactor, srcFactorAlpha = 1, dstFactorAlpha;
                        }
                        static void enableBlend() {
                            var ci = new CallbackInfo();
                            BlendHooks.celeritas$deferEnableBlend(ci);
                            if (!ci.cancelled) {
                                BlendHooks.celeritas$trackLayerEnableBlend(blendState.blend);
                            }
                        }
                        static void disableBlend() {
                            var ci = new CallbackInfo();
                            BlendHooks.celeritas$deferDisableBlend(ci);
                            if (!ci.cancelled) {
                                BlendHooks.celeritas$trackLayerDisableBlend(blendState.blend);
                            }
                        }
                        static void blendFunc(int src, int dst) {
                            var ci = new CallbackInfo();
                            BlendHooks.celeritas$deferBlendFunc(src, dst, ci);
                            if (!ci.cancelled) {
                                blendState.srcFactor = blendState.srcFactorAlpha = src;
                                blendState.dstFactor = blendState.dstFactorAlpha = dst;
                                BlendHooks.celeritas$trackLayerBlend(src);
                            }
                        }
                        static void tryBlendFuncSeparate(int src, int dst, int srcAlpha, int dstAlpha) {
                            var ci = new CallbackInfo();
                            BlendHooks.celeritas$deferBlendFuncSeparate(src, dst, srcAlpha, dstAlpha, ci);
                            if (!ci.cancelled) {
                                blendState.srcFactor = src;
                                blendState.dstFactor = dst;
                                blendState.srcFactorAlpha = srcAlpha;
                                blendState.dstFactorAlpha = dstAlpha;
                                BlendHooks.celeritas$trackLayerBlend(src);
                            }
                        }
                    }
                    static class StateManager {
                        boolean isBlendEnabled() { return GlStateManager.blendState.blend.currentState; }
                        BlendMode getBlendMode() {
                            var state = GlStateManager.blendState;
                            return new BlendMode(state.srcFactor, state.dstFactor, state.srcFactorAlpha, state.dstFactorAlpha);
                        }
                        void enableBlend() { GlStateManager.enableBlend(); }
                        void disableBlend() { GlStateManager.disableBlend(); }
                        void glBlendFuncSeparate(int a, int b, int c, int d) { GlStateManager.tryBlendFuncSeparate(a, b, c, d); }
                    }
                    static final StateManager GL_STATE_MANAGER = new StateManager();
                    static class IrisRenderSystem {
                        static void disableBufferBlend(int index) {}
                        static void enableBufferBlend(int index) {}
                        static void blendFuncSeparatei(int index, int a, int b, int c, int d) {}
                    }
                    static class BlendModeOverride {
                        final BlendMode mode;
                        BlendModeOverride(BlendMode mode) { this.mode = mode; }
                        void apply() { BlendModeStorage.overrideBlend(mode); }
                    }
                    static class BufferBlendOverride {}
                    static class VintageAlphaTestStorage {
                        static boolean locked;
                        static boolean isLocked() { return locked; }
                        static void overrideOff() { locked = true; }
                        static void restore() { locked = false; }
                    }
                    static class Program {
                        static int active;
                        final int id;
                        boolean fail;
                        Program(int id) { this.id = id; }
                        void use() { if (fail) throw new IllegalStateException("bind failure"); active = id; }
                        static void unbind() { active = 0; }
                    }
                    static class GlFramebuffer {
                        static int active;
                        final int id;
                        GlFramebuffer(int id) { this.id = id; }
                        void bind() { active = id; }
                    }
                    static class VintageStageProgram {
                        final Program program;
                        final GlFramebuffer framebufferBeforeTranslucent;
                        final GlFramebuffer framebufferAfterTranslucent;
                        BlendModeOverride blendOverride;
                        final List<BufferBlendOverride> bufferBlendOverrides = List.of();
                        boolean alphaTestOff;
                        VintageStageProgram(int id) {
                            program = new Program(id);
                            framebufferBeforeTranslucent = new GlFramebuffer(id);
                            framebufferAfterTranslucent = new GlFramebuffer(id + 1);
                        }
                    }
                    static class CustomUniforms { void push(Program program) {} }
                    static class GbufferPrograms {
                        static void runPhaseChangeNotifier() {}
                        static void runFallbackEntityListener() {}
                        static void runFallbackBlockEntityListener() {}
                    }
                    static class OpenGlHelper {
                        static int lightmapTexUnit = 1;
                        static float lastBrightnessX, lastBrightnessY;
                        static void setLightmapTextureCoords(int unit, float x, float y) {
                            lastBrightnessX = x;
                            lastBrightnessY = y;
                            EntityLayerShaderState.lightmapChanged(unit, x, y);
                        }
                    }
                    static class IrisCommon {
                        static final Manager manager = new Manager();
                        static Manager getPipelineManager() { return manager; }
                    }
                    static class Manager { Object pipeline; Object getPipelineNullable() { return pipeline; } }
                    static class EntityLivingBase {}
                    interface LayerRenderer<E extends EntityLivingBase> {
                        void doRenderLayer(E entity, float a, float b, float c, float d, float e, float f, float g);
                    }
                    interface Draw { void render(); }
                    enum WorldRenderingPhase { NONE, DESTROY, ENTITIES }
                    static class CeleritasVintage {
                        final CeleritasVintage advanced = this;
                        boolean useShaderSkyAlphaTest;
                        static CeleritasVintage options() { return new CeleritasVintage(); }
                    }
                    static class VintageIrisRenderingPipeline {
                        boolean vintageEntityCompatRenderingActive;
                        boolean vintageBlockEntityCompatRenderingActive, vintageShadowEntityRenderingActive;
                        boolean vintageShadowBlockRenderingActive, vintageEntityEyesRenderingActive;
                        boolean vintageEntityEyesAlphaLocked, vintageEntityLayerFullbright;
                        boolean vintageEntityLayerBlendObserved, vintageEntityLayerStateChanging;
                        boolean isBeforeTranslucent = true;
                        int vintageEntityLayerDepth, vintageEntityLayerEyesOwnerDepth;
                        record EntityProgram(VintageStageProgram stage) {}
                        EntityProgram vintageOpaqueEntity = new EntityProgram(new VintageStageProgram(11));
                        EntityProgram vintageTranslucentEntity = new EntityProgram(new VintageStageProgram(17));
                        Program vintageEntityOutlineProgram = new Program(23);
                        WorldRenderingPhase vintageEntityOutlineParentPhase;
                        int vintageEntityOutlinePreviousEntity;
                        VintageStageProgram vintageDamagedBlockProgram = new VintageStageProgram(25);
                        VintageStageProgram vintageSkyBasicProgram, vintageSkyTexturedProgram;
                        boolean vintageDamagedBlockOwnsAlpha, vintageSkyAlphaTestOwned;
                        WorldRenderingPhase phase = WorldRenderingPhase.NONE, vintageDamagedBlockParentPhase;
                        WorldRenderingPhase getPhase() { return phase; }
                        void setPhase(WorldRenderingPhase value) { phase = value; }
                        void bindDefault() { GlFramebuffer.active = 0; }
                        EntityProgram vintageActiveEntity;
                        Program vintageEntityCompatProgram = new Program(12);
                        Program vintageBlockEntityCompatProgram = new Program(13);
                        Program vintageShadowEntityProgram = new Program(14);
                        Program vintageShadowBlockProgram = new Program(15);
                        GlFramebuffer vintageEntityCompatFramebuffer = new GlFramebuffer(12);
                        GlFramebuffer vintageBlockEntityCompatFramebufferBeforeTranslucent = new GlFramebuffer(13);
                        GlFramebuffer vintageBlockEntityCompatFramebufferAfterTranslucent = new GlFramebuffer(13);
                        GlFramebuffer vintageShadowEntityFramebuffer = new GlFramebuffer(14);
                        GlFramebuffer vintageShadowBlockFramebuffer = new GlFramebuffer(15);
                        VintageStageProgram vintageEntityEyesProgram = new VintageStageProgram(20);
                        BlendModeOverride vintageEntityCompatBlendOverride;
                        BlendModeOverride vintageBlockEntityCompatBlendOverride, vintageShadowEntityBlendOverride;
                        BlendModeOverride vintageShadowBlockBlendOverride;
                        List<BufferBlendOverride> vintageEntityCompatBufferBlendOverrides = List.of();
                        List<BufferBlendOverride> vintageBlockEntityCompatBufferBlendOverrides = List.of();
                        List<BufferBlendOverride> vintageShadowBlockBufferBlendOverrides = List.of();
                        List<BufferBlendOverride> vintageShadowEntityBufferBlendOverrides = List.of();
                        final Deque<VintageStageProgram> vintageSourceBlockEntityPrograms = new ArrayDeque<>();
                        final CustomUniforms customUniforms = new CustomUniforms();
                        void celeritas$applyBlendOverrides(BlendModeOverride mode, List<BufferBlendOverride> buffers) {
                            if (mode != null) mode.apply();
                        }
                        void celeritas$restoreBlendOverrides(BlendModeOverride mode, List<BufferBlendOverride> buffers) {
                            if (mode != null) BlendModeStorage.restoreBlend();
                        }
                        void celeritas$applySourceAlphaTestOverride() { VintageAlphaTestStorage.overrideOff(); }
                        void celeritas$restoreSourceAlphaTest() { VintageAlphaTestStorage.restore(); }
                        void bindVintageEntityLightmap() {
                            OpenGlHelper.setLightmapTextureCoords(1, 240, 240);
                        }
                        void celeritas$pushVintageEntityCustomUniforms(Program program, boolean shadow) {}
                        void celeritas$pushVintageShadowBlockEntityCustomUniforms() {}
                """);
        for (String signature : new String[]{
                "private EntityProgram celeritas$selectEntityProgram(",
                "public boolean beginVintageEntityOutlineRendering(", "public void endVintageEntityOutlineRendering(",
                "public boolean beginVintageDamagedBlockRendering(", "public void endVintageDamagedBlockRendering(",
                "private boolean celeritas$bindVintageStage(", "private void celeritas$unbindVintageStage(",
                "public int beginVintageEntityLayerRendering(", "public void endVintageEntityLayerRendering(",
                "public void updateVintageEntityLayerLightmap(", "public void updateVintageEntityLayerBlend(",
                "private void celeritas$updateVintageEntityLayerEyes(", "public boolean setVintageEntityEyesRendering(",
                "private boolean celeritas$setVintageEntityEyesRendering(", "private void celeritas$bindVintageEntityEyesProgram(",
                "private void celeritas$suspendVintageEntityRendering(", "private void celeritas$resumeVintageEntityRendering(",
                "private void celeritas$restoreBlockEntityParentBlend(", "public void updateVintageBlockEntityUniforms(",
                "private void celeritas$bindVintageSourceBlockEntityProgram("}) source.append(extract(pipeline, signature));
        source.append("}\nstatic class BlendModeStorage {\n");
        source.append(blend.substring(blend.indexOf('{') + 1, blend.lastIndexOf('}')));
        source.append("}\nstatic class BlendHooks {\n");
        for (String signature : new String[]{
                "private static void celeritas$deferDisableBlend(", "private static void celeritas$deferEnableBlend(",
                "private static void celeritas$deferBlendFunc(", "private static void celeritas$deferBlendFuncSeparate(",
                "private static void celeritas$trackLayerEnableBlend(",
                "private static void celeritas$trackLayerDisableBlend(",
                "private static int celeritas$trackLayerBlend("}) source.append(extract(hooks, signature));
        source.append("}\nstatic class EntityLayerShaderState {\n");
        source.append(dispatch.substring(dispatch.indexOf('{') + 1, dispatch.lastIndexOf('}')));
        source.append("}\n");
        source.append(extract(layer, "private void celeritas$renderShaderLayer("));
        source.append("""
                    static final EntityLayerFixture fixture = new EntityLayerFixture();
                    static void render(Draw draw) {
                        fixture.celeritas$renderShaderLayer((entity, a, b, c, d, e, f, g) -> draw.render(),
                                new EntityLivingBase(), 0, 0, 0, 0, 0, 0, 0);
                    }
                    static void require(boolean value, String message) {
                        assertions++;
                        if (!value) throw new AssertionError(message);
                    }
                    static VintageIrisRenderingPipeline parent(int kind, boolean overridden) {
                        EntityLayerShaderState.setActivePipeline(null);
                        CommonShadowRenderer.ACTIVE = false;
                        BlendModeStorage.blendLocked = false;
                        GlStateManager.blendState.blend.currentState = false;
                        GlStateManager.blendState.srcFactor = GlStateManager.blendState.srcFactorAlpha = 1;
                        GlStateManager.blendState.dstFactor = GlStateManager.blendState.dstFactorAlpha = 0;
                        VintageAlphaTestStorage.locked = false;
                        var p = new VintageIrisRenderingPipeline();
                        p.vintageActiveEntity = kind == 0 || kind == 4
                                ? p.celeritas$selectEntityProgram(kind == 4 ? 1 : 0) : null;
                        p.vintageEntityCompatRenderingActive = kind == 1;
                        p.vintageBlockEntityCompatRenderingActive = kind == 2 || kind == 3;
                        var mode = overridden ? new BlendModeOverride(new BlendMode(770, 771, 1, 0)) : null;
                        if (p.vintageActiveEntity != null) p.vintageActiveEntity.stage.blendOverride = mode;
                        p.vintageEntityCompatBlendOverride = mode;
                        p.vintageBlockEntityCompatBlendOverride = mode;
                        p.vintageEntityEyesProgram.blendOverride = new BlendModeOverride(new BlendMode(770, 1, 1, 1));
                        if (kind == 3) {
                            var block = new VintageStageProgram(16);
                            block.blendOverride = mode;
                            p.vintageSourceBlockEntityPrograms.push(block);
                            VintageAlphaTestStorage.locked = true;
                        }
                        if (!p.vintageBlockEntityCompatRenderingActive) p.celeritas$resumeVintageEntityRendering();
                        else p.updateVintageBlockEntityUniforms();
                        IrisCommon.manager.pipeline = p;
                        return p;
                    }
                    static void fullbright(boolean packed) {
                        OpenGlHelper.setLightmapTextureCoords(1, packed ? 0xF0F0 : 240, packed ? 0 : 240);
                    }
                    static void additive() {
                        GlStateManager.enableBlend();
                        GlStateManager.blendFunc(1, 1);
                    }
                    public static void run() {
                        for (int kind = 0; kind < 5; kind++) for (boolean overridden : new boolean[]{false, true})
                        for (boolean packed : new boolean[]{false, true}) for (boolean lightFirst : new boolean[]{false, true}) {
                            var p = parent(kind, overridden);
                            int parentProgram = Program.active;
                            if (kind == 4) require(parentProgram == 17, "Forge pass 1 did not select translucent entities");
                            boolean parentAlpha = VintageAlphaTestStorage.locked;
                            p.isBeforeTranslucent = !lightFirst;
                            render(() -> {
                                if (lightFirst) { fullbright(packed); additive(); }
                                else { additive(); fullbright(packed); }
                                require(Program.active == 20, "Full-bright additive layer did not select eyes");
                                require(GlFramebuffer.active == (lightFirst ? 21 : 20), "Incorrect eye framebuffer");
                                require(p.vintageEntityLayerEyesOwnerDepth == 1, "Layer did not own inferred eye scope");
                                require(p.vintageEntityLayerFullbright, "Shader lightmap bind corrupted source marker");
                                render(() -> require(Program.active == 20, "Nested layer lost outer eye scope"));
                                require(p.vintageEntityEyesRenderingActive, "Nested cleanup closed outer eye scope");
                            });
                            require(Program.active == parentProgram && !p.vintageEntityEyesRenderingActive,
                                    "Layer cleanup failed to restore parent");
                            if (kind == 4) require(GlFramebuffer.active == (lightFirst ? 18 : 17),
                                    "Translucent parent restored the wrong framebuffer");
                            require(VintageAlphaTestStorage.locked == parentAlpha, "Parent alpha lock changed");
                            require(p.vintageEntityLayerDepth == 0 && EntityLayerShaderState.getActivePipeline() == null,
                                    "Layer context leaked");
                        }
                        var missing = parent(0, false);
                        missing.vintageTranslucentEntity = null;
                        require(missing.celeritas$selectEntityProgram(1) == missing.vintageOpaqueEntity,
                                "Missing translucent entity program did not fall back to ordinary entities");
                        parent(0, false);
                        render(() -> {
                            fullbright(true);
                            BlendModeStorage.overrideBlend(new BlendMode(1, 1, 1, 1));
                            require(Program.active == 11, "Shaderpack blend override inferred an emissive source layer");
                            require(!EntityLayerShaderState.getActivePipeline().vintageEntityLayerBlendObserved,
                                    "Shaderpack blend override armed source blend detection");
                            BlendModeStorage.restoreBlend();
                            require(Program.active == 11, "Shaderpack blend restore inferred an emissive layer");
                        });
                        var p = parent(0, true);
                        final int expected = Program.active;
                        render(() -> {
                            fullbright(true);
                            GlStateManager.enableBlend();
                            GlStateManager.blendFunc(768, 1);
                            require(Program.active == expected, "Armor glint misclassified as eyes");
                            GlStateManager.blendFunc(770, 771);
                            require(Program.active == expected, "Ordinary translucent layer misclassified as eyes");
                            GlStateManager.blendFunc(1, 1);
                            require(Program.active == 20, "Deferred additive source blend ignored");
                            GlStateManager.disableBlend();
                            require(Program.active == expected, "Blend disable did not restore parent before later draws");
                        });
                        p = parent(0, false);
                        final int normal = Program.active;
                        render(() -> {
                            additive();
                            OpenGlHelper.setLightmapTextureCoords(1, 239, 240);
                            require(Program.active == normal, "Partial block light misclassified as full-bright");
                            OpenGlHelper.setLightmapTextureCoords(0, 0xF0F0, 0);
                            require(Program.active == normal, "Non-lightmap texture unit changed eye role");
                            fullbright(false);
                            require(Program.active == 20, "Standard full-bright lightmap not recognized");
                            OpenGlHelper.setLightmapTextureCoords(1, 32, 64);
                            require(Program.active == normal, "Normal lightmap did not end inferred eye role");
                        });
                        parent(0, false);
                        additive();
                        fullbright(true);
                        render(() -> require(Program.active == 11, "Inherited state inferred an emissive layer"));
                        render(() -> { fullbright(true); require(Program.active == 11, "Untracked blend inferred eyes"); });
                        render(() -> { additive(); require(Program.active == 11, "Inherited lightmap inferred eyes"); });
                        for (int kind = 0; kind < 5; kind++) {
                            var active = parent(kind, true);
                            int original = Program.active;
                            var error = new IllegalArgumentException("layer failure");
                            try {
                                render(() -> { additive(); fullbright(true); throw error; });
                                throw new AssertionError("Layer exception swallowed");
                            } catch (IllegalArgumentException observed) {
                                require(observed == error, "Layer exception replaced");
                            }
                            require(Program.active == original && !active.vintageEntityEyesRenderingActive,
                                    "Exceptional cleanup failed to restore parent");
                            require(active.vintageEntityLayerDepth == 0 && EntityLayerShaderState.getActivePipeline() == null,
                                    "Exceptional cleanup leaked context");
                            active = parent(kind, true);
                            active.vintageEntityEyesProgram.program.fail = true;
                            try {
                                render(() -> { additive(); fullbright(true); });
                                throw new AssertionError("Bind exception swallowed");
                            } catch (IllegalStateException observed) {
                                require(Program.active == original && !active.vintageEntityEyesRenderingActive,
                                        "Failed bind did not restore parent");
                            }
                        }
                        p = parent(0, true);
                        p.setVintageEntityEyesRendering(true);
                        render(() -> { additive(); fullbright(true); GlStateManager.disableBlend(); });
                        require(p.vintageEntityEyesRenderingActive, "Layer closed externally owned fog eye scope");
                        p.setVintageEntityEyesRendering(false);
                        require(Program.active == 11, "External eye scope did not restore parent");
                        p = parent(0, true);
                        CommonShadowRenderer.ACTIVE = true;
                        render(() -> { additive(); fullbright(true); require(Program.active == 11, "Shadow routed to eyes"); });
                        CommonShadowRenderer.ACTIVE = false;
                        p.vintageEntityEyesProgram = null;
                        render(() -> { additive(); fullbright(true); require(Program.active == 11, "Missing eye stage changed role"); });
                        IrisCommon.manager.pipeline = null;
                        render(() -> { additive(); fullbright(true); require(Program.active == 11, "Shaderless draw changed program"); });
                        parent(0, true);
                        render(() -> {
                            additive(); fullbright(true);
                            IrisCommon.manager.pipeline = null;
                            render(() -> {
                                require(EntityLayerShaderState.getActivePipeline() == null, "Shaderless nested layer inherited shader context");
                                GlStateManager.disableBlend();
                                OpenGlHelper.setLightmapTextureCoords(1, 32, 64);
                            });
                            require(EntityLayerShaderState.getActivePipeline() != null, "Outer shader context not restored");
                            require(Program.active == 20, "Shaderless nested layer changed outer eye role");
                        });
                        require(Program.active == 11 && EntityLayerShaderState.getActivePipeline() == null, "Final shader context leaked");
                        for (boolean before : new boolean[]{true, false}) {
                            var damage = new VintageIrisRenderingPipeline();
                            damage.isBeforeTranslucent = before;
                            VintageAlphaTestStorage.locked = !before;
                            GlFramebuffer.active = 99;
                            Program.active = 0;
                            CapturedRenderingState.INSTANCE.setCurrentEntity(12);
                            require(damage.beginVintageEntityOutlineRendering(34) && Program.active == 23
                                            && GlFramebuffer.active == 99 && damage.vintageActiveEntity == null
                                            && CapturedRenderingState.INSTANCE.getCurrentRenderedEntity() == 34,
                                    "Glowing shader stole the mask framebuffer or world entity state");
                            require(!damage.beginVintageDamagedBlockRendering() && damage.beginVintageEntityLayerRendering() < 0,
                                    "A nested world stage entered the outline mask");
                            damage.endVintageEntityOutlineRendering();
                            require(Program.active == 0 && GlFramebuffer.active == 99 && damage.phase == WorldRenderingPhase.NONE
                                            && CapturedRenderingState.INSTANCE.getCurrentRenderedEntity() == 12,
                                    "Mask draw did not restore vanilla state");
                            damage.vintageEntityOutlineProgram.fail = true;
                            try {
                                damage.beginVintageEntityOutlineRendering(34);
                                throw new AssertionError("Mask bind failure swallowed");
                            } catch (IllegalStateException bindFailure) {
                                require(damage.vintageEntityOutlineParentPhase == null && GlFramebuffer.active == 99
                                                && CapturedRenderingState.INSTANCE.getCurrentRenderedEntity() == 12,
                                        "Failed mask bind leaked entity state");
                            }
                            Program.active = 51;
                            require(!damage.beginVintageEntityOutlineRendering(34) && Program.active == 51
                                            && GlFramebuffer.active == 99, "Outline draw displaced a foreign shader");
                            Program.active = 0;
                            damage.vintageEntityOutlineProgram = null;
                            require(!damage.beginVintageEntityOutlineRendering(34) && Program.active == 0
                                            && GlFramebuffer.active == 99, "Missing pack program changed the vanilla mask");
                            damage.vintageEntityOutlineProgram = new Program(23);
                            require(damage.beginVintageDamagedBlockRendering() && Program.active == 25
                                            && GlFramebuffer.active == (before ? 25 : 26)
                                            && damage.phase == WorldRenderingPhase.DESTROY, "Wrong damage stage or target");
                            damage.endVintageDamagedBlockRendering();
                            require(Program.active == 0 && GlFramebuffer.active == 0 && damage.phase == WorldRenderingPhase.NONE
                                            && VintageAlphaTestStorage.locked == !before, "Damage draw leaked state");
                            CommonShadowRenderer.ACTIVE = true;
                            require(!damage.beginVintageDamagedBlockRendering() && !damage.beginVintageEntityOutlineRendering(34),
                                    "Damage or glowing stage entered a shadow draw");
                            CommonShadowRenderer.ACTIVE = false;
                            damage.vintageDamagedBlockProgram = null;
                            require(!damage.beginVintageDamagedBlockRendering() && Program.active == 0,
                                    "Missing damage program changed the active shader");
                        }
                        System.out.println("PASS: " + assertions + " shared layer classification, ownership, deferred blend and failure assertions");
                    }
                }
                """);
        return source.toString();
    }

    private static String extract(String source, String signature) {
        int start = source.indexOf(signature);
        if (start < 0) throw new AssertionError("Missing source method: " + signature);
        int opening = source.indexOf('{', start);
        int depth = 1;
        for (int end = opening + 1; end < source.length(); end++) {
            char c = source.charAt(end);
            if (c == '{') depth++;
            if (c == '}' && --depth == 0) return source.substring(start, end + 1) + "\n";
        }
        throw new AssertionError("Unclosed source method: " + signature);
    }
}
