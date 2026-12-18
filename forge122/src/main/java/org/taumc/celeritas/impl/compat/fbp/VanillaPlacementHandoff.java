package org.taumc.celeritas.impl.compat.fbp;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.math.BlockPos;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.lwjgl.opengl.GL11;
import java.nio.FloatBuffer;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

public final class VanillaPlacementHandoff {
    public static void captureModelView(FloatBuffer target) {
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, target);
    }

    public static void restoreModelView(FloatBuffer source) {
        GL11.glLoadMatrixf(source);
    }

    public interface RetainedPlacement {
        boolean celeritas$hasVanillaHandoff();
    }

    private final WorldClient world;
    private final BlockPos pos;
    private final IBlockState state;
    private final RenderSection section;
    private final int submitted;

    public VanillaPlacementHandoff(WorldClient world, BlockPos pos, IBlockState state) {
        this.world = world;
        this.pos = pos.toImmutable();
        this.state = state;
        var renderer = CeleritasWorldRenderer.instanceNullable();
        this.section = renderer == null || renderer.getRenderSectionManager() == null ? null
                : renderer.getRenderSectionManager().getRenderSection(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
        this.submitted = this.section == null ? -1 : this.section.getLastSubmittedFrame();
    }

    public boolean finished() {
        if (Minecraft.getMinecraft().world != this.world || !this.world.isBlockLoaded(this.pos)
                || this.world.getBlockState(this.pos) != this.state || this.section == null || this.section.isDisposed()) return true;
        if (this.section.getLastFullBuildFrame() <= this.submitted) return false;
        var renderer = CeleritasWorldRenderer.instanceNullable();
        if (renderer == null || renderer.getRenderSectionManager() == null) return true;
        var manager = renderer.getRenderSectionManager();
        var viewport = renderer.getParticleCullingViewport();
        if (viewport != null && !viewport.isSphereVisible(this.pos.getX() + 0.5, this.pos.getY() + 0.5,
                this.pos.getZ() + 0.5, 0.866026f)) return true;
        var lists = manager.getRenderLists().iterator();
        while (lists.hasNext()) {
            var list = lists.next();
            if (list.getRegion() != this.section.getRegion()) continue;
            var sections = list.sectionsWithGeometryIterator();
            if (sections == null) continue;
            while (sections.hasNext()) {
                if (list.getRegion().getSection(sections.nextByteAsInt()) == this.section) return true;
            }
        }
        return false;
    }

    public void render(BufferBuilder buffer) {
        Tessellator tessellator = Tessellator.getInstance();
        var format = buffer.getVertexFormat();
        int mode = buffer.getDrawMode();
        tessellator.draw();
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int shade = GL11.glGetInteger(GL11.GL_SHADE_MODEL);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        try {
            Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
            GlStateManager.shadeModel(GL11.GL_SMOOTH);
            GlStateManager.disableCull();
            GlStateManager.depthMask(true);
            buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
            buffer.setTranslation(-Particle.interpPosX, -Particle.interpPosY, -Particle.interpPosZ);
            var dispatcher = Minecraft.getMinecraft().getBlockRendererDispatcher();
            try {
                dispatcher.getBlockModelRenderer().renderModel(new PlacementBlockAccess(this.world, this.pos, this.state),
                        dispatcher.getModelForState(this.state), this.state, this.pos, buffer, false);
                FbpBlockTextures.placement(this.world, this.pos, this.state, buffer);
            } catch (RuntimeException | Error failure) {
                buffer.finishDrawing();
                buffer.reset();
                throw failure;
            }
            tessellator.draw();
        } finally {
            buffer.setTranslation(0, 0, 0);
            GlStateManager.bindTexture(texture);
            GlStateManager.shadeModel(shade);
            if (cull) GlStateManager.enableCull(); else GlStateManager.disableCull();
            GlStateManager.depthMask(depthMask);
            buffer.begin(mode, format);
        }
    }
}
