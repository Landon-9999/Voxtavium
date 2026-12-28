package org.taumc.celeritas.mixin.shaders;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VanillaRenderingPipeline;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntityEndPortalRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.tileentity.TileEntityEndPortal;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.entity.VanillaEndPortalRenderer;

@Mixin(TileEntityEndPortalRenderer.class)
public abstract class MixinTileEntityEndPortalRenderer_Shaders {
    @Unique
    private static final ResourceLocation celeritas$PORTAL_TEXTURE = new ResourceLocation("textures/entity/end_portal.png");

    @Unique
    private static final VertexFormat celeritas$PORTAL_FORMAT = new VertexFormat()
            .addElement(DefaultVertexFormats.POSITION_3F)
            .addElement(DefaultVertexFormats.COLOR_4UB)
            .addElement(DefaultVertexFormats.TEX_2F)
            .addElement(DefaultVertexFormats.TEX_2S)
            .addElement(DefaultVertexFormats.NORMAL_3B)
            .addElement(DefaultVertexFormats.PADDING_1B);

    @Shadow
    protected abstract float getOffset();

    @Shadow
    protected abstract int getPasses(double distanceSquared);

    @Inject(method = "render(Lnet/minecraft/tileentity/TileEntityEndPortal;DDDFIF)V", at = @At("HEAD"), cancellable = true)
    private void celeritas$renderShaderPortal(TileEntityEndPortal portal, double x, double y, double z,
            float partialTicks, int destroyStage, float alpha, CallbackInfo ci) {
        WorldRenderingPipeline current = IrisCommon.getPipelineManager().getPipelineNullable();
        if (current instanceof VanillaRenderingPipeline) {
            if (VanillaEndPortalRenderer.render(portal, x, y, z, getOffset(), getPasses(x * x + y * y + z * z))) {
                ci.cancel();
            }
            return;
        }
        int previousBlockEntityId = CapturedRenderingState.INSTANCE.getCurrentRenderedBlockEntity();
        if (!(current instanceof VintageIrisRenderingPipeline pipeline)
                || !pipeline.beginVintageEndPortalRendering(portal)) {
            return;
        }

        ci.cancel();
        try {
            Minecraft.getMinecraft().getTextureManager().bindTexture(celeritas$PORTAL_TEXTURE);
            GlStateManager.disableLighting();
            GlStateManager.disableBlend();
            GlStateManager.depthMask(true);
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

            float scroll = (Minecraft.getSystemTime() % 100000L) / 100000.0F;
            float top = (float) y + this.getOffset();
            for (EnumFacing face : EnumFacing.values()) {
                if (portal.shouldRenderFace(face)) {
                    this.celeritas$drawFace(face, (float) x, (float) y, (float) z, top, scroll);
                }
            }
        } finally {
            GL20.glDisableVertexAttribArray(12);
            GL20.glDisableVertexAttribArray(13);
            GL20.glVertexAttrib4f(12, 0.0F, 0.0F, 0.0F, 1.0F);
            GL20.glVertexAttrib4f(13, 0.0F, 0.0F, 0.0F, 1.0F);
            GlStateManager.disableBlend();
            GlStateManager.enableLighting();
            pipeline.endVintageEndPortalRendering(previousBlockEntityId);
        }
    }

    @Unique
    private void celeritas$drawFace(EnumFacing face, float x, float y, float z, float top, float scroll) {
        float x1 = x;
        float x2 = x + 1.0F;
        float z1 = z;
        float z2 = z + 1.0F;

        switch (face) {
            case DOWN -> this.celeritas$quad(face, scroll, x1, y, z2, x1, y, z1, x2, y, z1, x2, y, z2);
            case UP -> this.celeritas$quad(face, scroll, x1, top, z1, x1, top, z2, x2, top, z2, x2, top, z1);
            case NORTH -> this.celeritas$quad(face, scroll, x1, top, z1, x2, top, z1, x2, y, z1, x1, y, z1);
            case SOUTH -> this.celeritas$quad(face, scroll, x1, y, z2, x2, y, z2, x2, top, z2, x1, top, z2);
            case WEST -> this.celeritas$quad(face, scroll, x1, y, z1, x1, y, z2, x1, top, z2, x1, top, z1);
            case EAST -> this.celeritas$quad(face, scroll, x2, top, z1, x2, top, z2, x2, y, z2, x2, y, z1);
        }
    }

    @Unique
    private void celeritas$quad(EnumFacing face, float scroll,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float x4, float y4, float z4) {
        float nx = face.getXOffset();
        float ny = face.getYOffset();
        float nz = face.getZOffset();
        float tangentX = Math.abs(nx) > 0.5F ? 0.0F : 1.0F;
        float tangentZ = Math.abs(nx) > 0.5F ? 1.0F : 0.0F;
        GL20.glDisableVertexAttribArray(12);
        GL20.glDisableVertexAttribArray(13);
        GL20.glVertexAttrib2f(12, scroll + 0.1F, scroll + 0.1F);
        GL20.glVertexAttrib4f(13, tangentX, 0.0F, tangentZ, 1.0F);

        BufferBuilder builder = Tessellator.getInstance().getBuffer();
        builder.begin(GL11.GL_QUADS, celeritas$PORTAL_FORMAT);
        this.celeritas$vertex(builder, x1, y1, z1, scroll, scroll, nx, ny, nz);
        this.celeritas$vertex(builder, x2, y2, z2, scroll, scroll + 0.2F, nx, ny, nz);
        this.celeritas$vertex(builder, x3, y3, z3, scroll + 0.2F, scroll + 0.2F, nx, ny, nz);
        this.celeritas$vertex(builder, x4, y4, z4, scroll + 0.2F, scroll, nx, ny, nz);
        Tessellator.getInstance().draw();
    }

    @Unique
    private void celeritas$vertex(BufferBuilder builder, float x, float y, float z, float u, float v,
            float nx, float ny, float nz) {
        builder.pos(x, y, z)
                .color(0.075F, 0.15F, 0.2F, 1.0F)
                .tex(u, v)
                .lightmap(240, 240)
                .normal(nx, ny, nz)
                .endVertex();
    }
}
