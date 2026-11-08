package org.taumc.celeritas.impl.compat.citnbt;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.taumc.celeritas.impl.render.terrain.SpawnerPreviewGlint;

public final class CitGlint {
    private static final double SCROLL_UNITS_PER_SECOND = 1.0 / 24.0;
    private static final EnumFacing[] FACES = EnumFacing.values();
    private static final IdentityHashMap<CitRule, Effect> EFFECTS = new IdentityHashMap<>();
    private static List<CitRule> rules;
    private static State available = new State();
    private static ItemStack item = ItemStack.EMPTY;

    private CitGlint() {
    }

    public static ItemStack swapItem(ItemStack stack) {
        ItemStack previous = item;
        item = stack;
        return previous;
    }

    public static boolean hasEffect(ItemStack stack, EnumHand hand) {
        return CitRegistry.enabled() && !stack.isEmpty() && CitRegistry.hasEnchantment(stack, hand);
    }

    public static boolean renderItem(RenderItem renderer, IBakedModel model) {
        if (!CitRegistry.enabled()) return false;
        if (SpawnerPreviewGlint.isSuppressed()) return true;
        State state = acquire();
        try {
            List<CitRule> layers = state.layers;
            CitRegistry.collectEnchantments(item, CitRegistry.hand(), layers);
            if (layers.isEmpty()) return !CitRegistry.useGlint();
            state.capture();
            prepare();
            double seconds = Minecraft.getSystemTime() / 1000.0;
            for (int i = 0; i < layers.size(); i++) {
                apply(layers.get(i), seconds, false);
                Tessellator tessellator = Tessellator.getInstance();
                BufferBuilder buffer = tessellator.getBuffer();
                buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.ITEM);
                for (EnumFacing face : FACES) {
                    renderer.renderQuads(buffer, model.getQuads(null, face, 0), -1, ItemStack.EMPTY);
                }
                renderer.renderQuads(buffer, model.getQuads(null, null, 0), -1, ItemStack.EMPTY);
                tessellator.draw();
            }
        } finally {
            try {
                state.restore();
            } finally {
                release(state);
            }
        }
        return true;
    }

    public static boolean renderArmor(EntityLivingBase entity, ModelBase model, float limbSwing,
            float limbSwingAmount, float partialTicks, float age, float yaw, float pitch, float scale) {
        if (!CitRegistry.enabled()) return false;
        if (SpawnerPreviewGlint.isSuppressed()) return true;
        State state = acquire();
        try {
            List<CitRule> layers = state.layers;
            CitRegistry.collectEnchantments(CitArmorContext.stack(), EnumHand.MAIN_HAND, layers);
            if (layers.isEmpty()) return !CitRegistry.useGlint();
            state.capture();
            state.blackFog();
            prepare();
            double seconds = (entity.ticksExisted + partialTicks) / 20.0;
            for (int i = 0; i < layers.size(); i++) {
                apply(layers.get(i), seconds, true);
                model.render(entity, limbSwing, limbSwingAmount, age, yaw, pitch, scale);
            }
        } finally {
            try {
                state.restore();
            } finally {
                release(state);
            }
        }
        return true;
    }

    private static State acquire() {
        State state = available;
        if (state == null) return new State();
        available = state.next;
        state.next = null;
        return state;
    }

    private static void release(State state) {
        state.layers.clear();
        state.next = available;
        available = state;
    }

    private static void prepare() {
        List<CitRule> current = CitRegistry.rules();
        if (rules != current) {
            EFFECTS.clear();
            rules = current;
        }
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GlStateManager.enableTexture2D();
        GlStateManager.depthMask(false);
        GlStateManager.depthFunc(GL11.GL_EQUAL);
        GlStateManager.disableLighting();
        GlStateManager.color(1, 1, 1, 1);
    }

    private static void apply(CitRule rule, double seconds, boolean armor) {
        Effect effect = EFFECTS.get(rule);
        if (effect == null) {
            effect = new Effect(rule);
            EFFECTS.put(rule, effect);
        }
        Minecraft.getMinecraft().getTextureManager().bindTexture(effect.texture);
        if (effect.width == 0) {
            effect.width = Math.max(1, GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH));
            effect.height = Math.max(1, GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT));
        }
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(effect.src, effect.dst, effect.srcAlpha, effect.dstAlpha);
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.loadIdentity();
        float reference = armor ? 128.0f / 3.0f : 1024.0f;
        float scaleX = reference / effect.width;
        float scaleY = reference / effect.height;
        GlStateManager.translate((float) ((seconds * effect.scrollX * scaleX) % 1.0),
                (float) ((seconds * effect.scrollY * scaleY) % 1.0), 0);
        GlStateManager.scale(scaleX, scaleY, 1);
        GlStateManager.translate(0.5f, 0.5f, 0);
        GlStateManager.rotate(rule.rotation, 0, 0, 1);
        GlStateManager.translate(-0.5f, -0.5f, 0);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.resetColor();
        GlStateManager.color(1, 1, 1, 1);
    }

    private static final class Effect {
        final ResourceLocation texture;
        final double scrollX;
        final double scrollY;
        int width;
        int height;
        int src = GL11.GL_SRC_ALPHA;
        int dst = GL11.GL_ONE;
        int srcAlpha;
        int dstAlpha;

        Effect(CitRule rule) {
            texture = CitArmorContext.texture(rule.texture);
            double rotation = Math.toRadians(rule.rotation);
            double speed = rule.speed * SCROLL_UNITS_PER_SECOND;
            scrollX = speed * Math.cos(rotation);
            scrollY = speed * Math.sin(rotation);
            String blend = rule.blend == null ? "add" : rule.blend.trim().toLowerCase(Locale.ROOT);
            switch (blend) {
                case "alpha": dst = GL11.GL_ONE_MINUS_SRC_ALPHA; break;
                case "subtract": src = GL11.GL_ONE_MINUS_DST_COLOR; dst = GL11.GL_ZERO; break;
                case "multiply": src = GL11.GL_DST_COLOR; dst = GL11.GL_ONE_MINUS_SRC_ALPHA; break;
                case "dodge": src = GL11.GL_ONE; break;
                case "burn": src = GL11.GL_ZERO; dst = GL11.GL_ONE_MINUS_SRC_COLOR; break;
                case "screen": src = GL11.GL_ONE; dst = GL11.GL_ONE_MINUS_SRC_COLOR; break;
                case "overlay": src = GL11.GL_DST_COLOR; dst = GL11.GL_SRC_COLOR; break;
                case "replace": src = GL11.GL_ONE; dst = GL11.GL_ZERO; break;
                case "add": break;
                default:
                    String[] factors = blend.split("\\s+");
                    src = Integer.parseInt(factors[0]);
                    dst = Integer.parseInt(factors[1]);
                    if (factors.length == 4) {
                        srcAlpha = Integer.parseInt(factors[2]);
                        dstAlpha = Integer.parseInt(factors[3]);
                        return;
                    }
            }
            srcAlpha = src;
            dstAlpha = dst;
        }

    }

    public static final class State {
        private final FloatBuffer color = BufferUtils.createFloatBuffer(16);
        private final ArrayList<CitRule> layers = new ArrayList<>();
        private FloatBuffer fogColor;
        private State next;
        private int activeTexture;
        private int matrixMode;
        private int texture;
        private int depthFunc;
        private int src;
        private int dst;
        private int srcAlpha;
        private int dstAlpha;
        private boolean lighting;
        private boolean blend;
        private boolean depthMask;
        private boolean textureEnabled;
        private float brightnessX;
        private float brightnessY;
        private boolean captured;
        private boolean fogCaptured;

        public void capture() {
            activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            textureEnabled = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
            depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
            depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
            lighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
            blend = GL11.glIsEnabled(GL11.GL_BLEND);
            src = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
            dst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
            srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
            dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
            color.clear();
            GL11.glGetFloatv(GL11.GL_CURRENT_COLOR, color);
            brightnessX = OpenGlHelper.lastBrightnessX;
            brightnessY = OpenGlHelper.lastBrightnessY;
            GlStateManager.matrixMode(GL11.GL_TEXTURE);
            GlStateManager.pushMatrix();
            captured = true;
        }

        private void blackFog() {
            if (fogColor == null) fogColor = BufferUtils.createFloatBuffer(16);
            fogColor.clear();
            GL11.glGetFloatv(GL11.GL_FOG_COLOR, fogColor);
            fogCaptured = true;
            Minecraft.getMinecraft().entityRenderer.setupFogColor(true);
        }

        public void restore() {
            if (!captured) return;
            captured = false;
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GlStateManager.matrixMode(GL11.GL_TEXTURE);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(matrixMode);
            GlStateManager.bindTexture(texture);
            if (textureEnabled) GlStateManager.enableTexture2D(); else GlStateManager.disableTexture2D();
            GlStateManager.setActiveTexture(activeTexture);
            GlStateManager.depthFunc(depthFunc);
            GlStateManager.depthMask(depthMask);
            if (lighting) GlStateManager.enableLighting(); else GlStateManager.disableLighting();
            GlStateManager.tryBlendFuncSeparate(src, dst, srcAlpha, dstAlpha);
            if (blend) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
            GlStateManager.resetColor();
            GlStateManager.color(color.get(0), color.get(1), color.get(2), color.get(3));
            if (fogCaptured) {
                fogCaptured = false;
                GlStateManager.glFog(GL11.GL_FOG_COLOR, fogColor);
            }
            OpenGlHelper.lastBrightnessX = brightnessX;
            OpenGlHelper.lastBrightnessY = brightnessY;
        }
    }
}
