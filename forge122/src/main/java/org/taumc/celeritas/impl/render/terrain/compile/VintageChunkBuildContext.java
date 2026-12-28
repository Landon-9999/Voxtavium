package org.taumc.celeritas.impl.render.terrain.compile;

//? if 1.10.2 {
//?}
import lombok.Getter;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.irisshaders.iris.shaderpack.materialmap.VintageWorldRenderingSettings;
import net.minecraft.block.BlockBush;
import net.minecraft.block.BlockCrops;
import net.minecraft.block.BlockDoublePlant;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.BlockLilyPad;
import net.minecraft.block.BlockReed;
import net.minecraft.block.BlockSapling;
import net.minecraft.block.BlockTallGrass;
import net.minecraft.block.BlockVine;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.IFluidBlock;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildBuffers;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildContext;
import org.embeddedt.embeddium.impl.render.chunk.data.MinecraftBuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.sprite.SpriteTransparencyLevel;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexExtendedData;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.ExtendedChunkVertex;
import org.embeddedt.embeddium.impl.util.QuadUtil;
import org.lwjgl.opengl.GL11C;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.betterfoliage.BetterFoliageCompat;
import org.taumc.celeritas.impl.extensions.SpriteExtension;
import org.taumc.celeritas.impl.extensions.TextureMapExtension;
import org.taumc.celeritas.impl.render.terrain.EmissiveChunkVertex;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;
import org.taumc.celeritas.impl.render.terrain.ctm.ConnectedTextures;
import org.taumc.celeritas.impl.render.terrain.ctm.CtmMesher;
import org.taumc.celeritas.impl.shaders.ShaderWaterSprite;
import org.taumc.celeritas.impl.world.WorldSlice;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public class VintageChunkBuildContext extends ChunkBuildContext {
    public static final BlockRenderLayer[] LAYERS = new BlockRenderLayer[] {
            BlockRenderLayer.SOLID,
            BlockRenderLayer.CUTOUT_MIPPED,
            BlockRenderLayer.CUTOUT,
            BlockRenderLayer.TRANSLUCENT
    };
    public final BetterFoliageCompat.Capture foliageCapture;
    public final boolean extended;
    private CtmMesher ctm;
    private final Material[] overlayMaterials = new Material[LAYERS.length];
    private final boolean emissive;
    private final EmissiveTextures.TerrainUsage terrainProbe;
    private final TextureMapExtension textureAtlas;
    private final net.minecraft.client.renderer.BufferBuilder[] worldRenderers = new net.minecraft.client.renderer.BufferBuilder[LAYERS.length];
    private final boolean[] usedWorldRenderers = new boolean[LAYERS.length];
    private final ArrayList<QuadMetadata>[] quadMetadataByLayer;
    private int offX, offY, offZ;
    @Getter
    private final WorldSlice worldSlice;
    private final RenderPassConfiguration<?> renderPassConfiguration;
    private final boolean useRenderPassOptimization;
    private Map<ResourceLocation, BlockRenderLayer> blockRenderLayers;
    private Object2IntMap<IBlockState> blockStateIds;
    private boolean preserveModdedFluidMaterials;
    private boolean useShaderUnmappedBlockIds;
    private final IBlockState[] materialStates;
    private final int[] materialIds;

    public VintageChunkBuildContext(WorldClient world, RenderPassConfiguration renderPassConfiguration) {
        super(renderPassConfiguration);
        this.renderPassConfiguration = renderPassConfiguration;
        this.worldSlice = new WorldSlice(world);
        this.textureAtlas = (TextureMapExtension) Minecraft.getMinecraft().getTextureMapBlocks();
        this.useRenderPassOptimization = CeleritasVintage.options().performance.useRenderPassOptimizations;
        var vertexType = renderPassConfiguration.defaultSolidMaterial().pass.vertexType();
        this.extended = vertexType instanceof ExtendedChunkVertex;
        this.emissive = vertexType instanceof EmissiveChunkVertex;
        this.terrainProbe = !this.extended && !this.emissive ? EmissiveTextures.terrainUsage() : null;
        this.foliageCapture = this.extended ? new BetterFoliageCompat.Capture() : null;
        this.materialStates = this.extended ? new IBlockState[1024] : null;
        this.materialIds = this.extended ? new int[this.materialStates.length] : null;
        this.quadMetadataByLayer = this.extended ? new ArrayList[LAYERS.length] : null;
        if (this.extended) {
            for (int i = 0; i < LAYERS.length; i++) {
                this.quadMetadataByLayer[i] = new ArrayList<>();
            }
        }
    }

    public void setupTranslation(int x, int y, int z) {
        this.offX = x;
        this.offY = y;
        this.offZ = z;
        this.ctm = ConnectedTextures.mesher(this.worldSlice, this.ctm);
        if (!this.extended) return;
        this.blockRenderLayers = VintageWorldRenderingSettings.INSTANCE.getBlockRenderLayers();
        var ids = VintageWorldRenderingSettings.INSTANCE.getBlockStateIds();
        var options = CeleritasVintage.options();
        if (ids != this.blockStateIds || this.preserveModdedFluidMaterials != options.quality.preserveModdedFluidMaterials
                || this.useShaderUnmappedBlockIds != options.advanced.useShaderUnmappedBlockIds) {
            this.blockStateIds = ids;
            this.preserveModdedFluidMaterials = options.quality.preserveModdedFluidMaterials;
            this.useShaderUnmappedBlockIds = options.advanced.useShaderUnmappedBlockIds;
            Arrays.fill(this.materialStates, null);
        }
    }

    public net.minecraft.client.renderer.BufferBuilder getBufferForLayer(BlockRenderLayer layer) {
        var builder = this.worldRenderers[layer.ordinal()];
        if (builder == null) {
            builder = new net.minecraft.client.renderer.BufferBuilder(131072);
            this.worldRenderers[layer.ordinal()] = builder;
        }
        if (!this.usedWorldRenderers[layer.ordinal()]) {
            builder.begin(GL11C.GL_QUADS, DefaultVertexFormats.BLOCK);
            builder.setTranslation(-this.offX, -this.offY, -this.offZ);
            this.usedWorldRenderers[layer.ordinal()] = true;
        }
        return builder;
    }

    public boolean trackQuads() {
        return this.extended || this.ctm != null;
    }

    public void recordRenderedQuads(BlockRenderLayer layer, int startVertex, int endVertex, IBlockState state, BlockPos pos) {
        if (this.ctm != null) this.ctm.record(layer, startVertex, endVertex, state, pos);
        if (!this.extended) return;
        BlockRenderLayer override = this.blockRenderLayers.isEmpty() ? null : this.blockRenderLayers.get(state.getBlock().getRegistryName());
        Material overrideMaterial = override == null ? null : this.renderPassConfiguration.getMaterialForRenderType(override);
        for (var range : this.foliageCapture.ranges) {
            if (range.startVertex() < startVertex || range.endVertex() > endVertex) {
                continue;
            }
            this.recordQuadRange(layer, startVertex, range.startVertex(), state, state, pos, overrideMaterial);
            this.recordQuadRange(layer, range.startVertex(), range.endVertex(), range.state(), state, pos, overrideMaterial);
            startVertex = range.endVertex();
        }
        this.recordQuadRange(layer, startVertex, endVertex, state, state, pos, overrideMaterial);
    }

    private void recordQuadRange(BlockRenderLayer layer, int startVertex, int endVertex,
                                 IBlockState materialState, IBlockState sourceState, BlockPos pos, Material overrideMaterial) {
        int startQuad = startVertex / 4;
        int endQuad = endVertex / 4;

        if (endQuad <= startQuad) {
            return;
        }

        int x = pos.getX() - this.offX, y = pos.getY() - this.offY, z = pos.getZ() - this.offZ;
        short renderType = shaderRenderType(materialState);
        QuadMetadata underlay = null;
        if (layer == BlockRenderLayer.TRANSLUCENT && overrideMaterial == null && renderType == 0) {
            var solids = this.quadMetadataByLayer[BlockRenderLayer.SOLID.ordinal()];
            if (!solids.isEmpty()) {
                var last = solids.get(solids.size() - 1);
                if (last.localX == x && last.localY == y && last.localZ == z && last.overrideMaterial == null) {
                    underlay = last;
                }
            }
        }
        this.quadMetadataByLayer[layer.ordinal()].add(new QuadMetadata(
                startQuad, endQuad, shaderBlockId(materialState), renderType,
                materialState.getBlock() == Blocks.WATER || materialState.getBlock() == Blocks.FLOWING_WATER,
                x, y, z, (byte) sourceState.getLightValue(), overrideMaterial, underlay));
    }

    public void convertVanillaDataToCeleritasData(ChunkBuildBuffers buffers) {
        var renderers = this.worldRenderers;
        var used = this.usedWorldRenderers;
        for (int i = 0; i < renderers.length; i++) {
            if(!used[i]) {
                continue;
            }
            var bufferBuilder = Objects.requireNonNull(renderers[i]);
            bufferBuilder.finishDrawing();
            used[i] = false;
            ByteBuffer rawBuffer = bufferBuilder.getByteBuffer();
            var material = buffers.getRenderPassConfiguration().getMaterialForRenderType(LAYERS[i]);
            var metadata = this.extended ? this.quadMetadataByLayer[i] : null;
            copyBlockData(rawBuffer, buffers, material, metadata, i);
            if (this.extended) metadata.clear();
        }
    }

    @Override
    public void cleanup() {
        super.cleanup();
        if (this.ctm != null) this.ctm.clear();
        this.worldSlice.reset();
        for (int i = 0; i < LAYERS.length; i++) {
            if (this.usedWorldRenderers[i]) {
                this.worldRenderers[i].finishDrawing();
                this.usedWorldRenderers[i] = false;
            }
            if (this.extended) this.quadMetadataByLayer[i].clear();
        }
    }

    private Material selectMaterial(Material material, TextureAtlasSprite sprite) {
        if (material.pass == this.renderPassConfiguration.defaultTranslucentMaterial().pass) {
            return material;
        }

        if (sprite != null && sprite.getClass() == TextureAtlasSprite.class && !sprite.hasAnimationMetadata() && this.useRenderPassOptimization) {
            var transparencyLevel = SpriteTransparencyLevel.Holder.getTransparencyLevel(sprite);
            if (transparencyLevel == SpriteTransparencyLevel.OPAQUE) {
                // Downgrade to solid
                return this.renderPassConfiguration.defaultSolidMaterial();
            }
        }
        return material;
    }

    private static final int BLOCK_VERTEX_FORMAT_SIZE;

    static {
        var format = DefaultVertexFormats.BLOCK;
        int size = 0;
        for (int i = 0; i < format.getElementCount(); i++) {
            size += format.getElement(i).getSize();
        }
        BLOCK_VERTEX_FORMAT_SIZE = size;
    }

    private void copyBlockData(ByteBuffer source, ChunkBuildBuffers buffers, Material material, ArrayList<QuadMetadata> quadMetadata, int layer) {
        int vsize = BLOCK_VERTEX_FORMAT_SIZE;
        int numQuads = source.limit() / (vsize * 4);
        long ptr = LWJGL.memAddress(source);
        var quad = ChunkVertexEncoder.Vertex.uninitializedQuad();
        var animatedSpritesList = ((MinecraftBuiltRenderSectionData<TextureAtlasSprite, TileEntity>)buffers.getSectionContextBundle()).animatedSprites;
        int metadataIndex = 0;
        for(int q = 0; q < numQuads; q++) {
            float uSum = 0, vSum = 0;
            for(int v = 0; v < 4; v++) {
                var vertex = quad[v];
                vertex.x = LWJGL.memGetFloat(ptr);
                vertex.y = LWJGL.memGetFloat(ptr + 4);
                vertex.z = LWJGL.memGetFloat(ptr + 8);
                vertex.color = LWJGL.memGetInt(ptr + 12);
                vertex.u = LWJGL.memGetFloat(ptr + 16);
                vertex.v = LWJGL.memGetFloat(ptr + 20);
                uSum += vertex.u;
                vSum += vertex.v;
                vertex.light = LWJGL.memGetInt(ptr + 24);
                ptr += vsize;
            }
            TextureAtlasSprite sprite = this.textureAtlas.celeritas$findFromUV(uSum * 0.25f, vSum * 0.25f);
            QuadMetadata metadata = this.extended ? findMetadata(quadMetadata, q, metadataIndex) : null;
            if (metadata != null && metadata.vanillaWater && sprite != null) {
                TextureAtlasSprite water = ShaderWaterSprite.remap(sprite, quad);
                uSum += (water.getMinU() - sprite.getMinU()) * 4.0f;
                vSum += (water.getMinV() - sprite.getMinV()) * 4.0f;
                sprite = water;
            }
            int trueNormal = QuadUtil.calculateNormal(quad);
            ModelQuadFacing facing = QuadUtil.findNormalFace(trueNormal);
            if (metadata != null) {
                while (metadataIndex + 1 < quadMetadata.size() && q >= quadMetadata.get(metadataIndex).endQuad) {
                    metadataIndex++;
                }
            }
            Material quadMaterial = material;
            if (metadata != null && metadata.underlay != null && facing.isDirection()) {
                var base = metadata.underlay;
                var solid = this.worldRenderers[BlockRenderLayer.SOLID.ordinal()].getByteBuffer();
                quadMaterial = CoplanarOverlay.select(quad, solid, vsize, base.startQuad, base.endQuad, q - metadata.startQuad,
                        material, overlayMaterial(BlockRenderLayer.TRANSLUCENT));
            }
            int count = this.ctm == null ? 0 : this.ctm.apply(layer, q, facing, sprite, quad);
            if (count == 0) {
                pushQuad(buffers, animatedSpritesList, quadMaterial, metadata, quad, sprite, null, facing, trueNormal, uSum, vSum);
            } else {
                for (int i = count - 1; i >= 0; i--) {
                    var part = this.ctm.part(i);
                    uSum = vSum = 0;
                    if (this.extended) {
                        for (var v : part.vertices) {
                            uSum += v.u;
                            vSum += v.v;
                        }
                    }
                    pushQuad(buffers, animatedSpritesList, quadMaterial, metadata, part.vertices, part.sprite, part.layer,
                            facing, trueNormal, uSum, vSum);
                }
            }
        }
        if (this.extended) ChunkVertexExtendedData.clear();
    }

    private Material overlayMaterial(BlockRenderLayer layer) {
        int index = layer.ordinal();
        Material material = this.overlayMaterials[index];
        if (material == null) {
            material = this.renderPassConfiguration.getMaterialForRenderType(layer).asOverlay();
            this.overlayMaterials[index] = material;
        }
        return material;
    }

    private void pushQuad(ChunkBuildBuffers buffers, Collection<TextureAtlasSprite> animatedSprites, Material material,
                          QuadMetadata metadata, ChunkVertexEncoder.Vertex[] quad, TextureAtlasSprite sprite,
                          BlockRenderLayer overlayLayer, ModelQuadFacing facing, int trueNormal, float uSum, float vSum) {
        var overlay = (this.emissive || this.terrainProbe != null) && sprite != null
                ? ((SpriteExtension) sprite).celeritas$getEmissiveOverlay() : null;
        if (this.emissive) {
            for (var vertex : quad) {
                vertex.emissiveU = overlay == null ? -1.0f : vertex.u * overlay.scaleU() + overlay.offsetU();
                vertex.emissiveV = overlay == null ? -1.0f : vertex.v * overlay.scaleV() + overlay.offsetV();
            }
        } else if (overlay != null) {
            this.terrainProbe.markUsed();
        }
        if (sprite != null && (sprite.hasAnimationMetadata() || overlay != null && overlay.sprite().hasAnimationMetadata())) {
            animatedSprites.add(sprite);
        }
        Material selected = overlayLayer != null ? overlayMaterial(overlayLayer)
                : metadata != null && metadata.overrideMaterial != null ? metadata.overrideMaterial : selectMaterial(material, sprite);
        if (this.extended) {
            int midTexCoord = ChunkVertexExtendedData.encodeMidTexCoord(uSum * 0.25f, vSum * 0.25f);
            int tangent = ChunkVertexExtendedData.computeTangent(quad, trueNormal);
            if (metadata != null) {
                ChunkVertexExtendedData.set(
                        metadata.blockId,
                        metadata.renderType,
                        midTexCoord,
                        trueNormal,
                        tangent,
                        metadata.localX,
                        metadata.localY,
                        metadata.localZ,
                        metadata.lightValue);
            } else {
                ChunkVertexExtendedData.clear();
                ChunkVertexExtendedData.setGeometry(midTexCoord, trueNormal, tangent);
            }
        }
        buffers.get(selected).getVertexBuffer(facing).push(quad, selected);
    }

    private static QuadMetadata findMetadata(ArrayList<QuadMetadata> metadata, int quad, int startIndex) {
        for (int i = startIndex; i < metadata.size(); i++) {
            QuadMetadata entry = metadata.get(i);
            if (quad < entry.startQuad) {
                return null;
            }
            if (quad < entry.endQuad) {
                return entry;
            }
        }
        return null;
    }

    private int shaderBlockId(IBlockState state) {
        int slot = System.identityHashCode(state) & (this.materialStates.length - 1);
        if (this.materialStates[slot] == state) return this.materialIds[slot];
        int id = this.resolveBlockId(state, this.blockStateIds);
        this.materialStates[slot] = state;
        this.materialIds[slot] = id;
        return id;
    }

    private int resolveBlockId(IBlockState state, Object2IntMap<IBlockState> mappedBlockIds) {
        int mappedId = mappedBlockIds.getOrDefault(state, -1);
        if (mappedId != -1) return mappedId;

        Block block = state.getBlock();
        int fluidId = shaderFluidFallbackId(state, mappedBlockIds);
        if (fluidId != -1) {
            return fluidId;
        }

        int fallbackId = shaderFallbackBlockId(state, block, mappedBlockIds);
        if (fallbackId != -1) {
            return fallbackId;
        }

        if (this.useShaderUnmappedBlockIds) {
            return -1;
        }

        int id = Block.getIdFromBlock(block);

        if (id == 8) {
            return 9;
        }
        if (id == 10) {
            return 11;
        }

        return id;
    }

    private int shaderFluidFallbackId(IBlockState state, Object2IntMap<IBlockState> mappedBlockIds) {
        if (this.preserveModdedFluidMaterials
                && state.getBlock() instanceof IFluidBlock fluidBlock) {
            Fluid fluid = fluidBlock.getFluid();
            if (fluid != FluidRegistry.WATER && fluid != FluidRegistry.LAVA) {
                return genericMaterialFallbackId();
            }
        }
        net.minecraft.block.material.Material material = state.getMaterial();
        if (material == net.minecraft.block.material.Material.WATER) {
            return mappedIdForBlocks(mappedBlockIds, Blocks.WATER, Blocks.FLOWING_WATER);
        }
        if (material == net.minecraft.block.material.Material.LAVA) {
            return mappedIdForBlocks(mappedBlockIds, Blocks.LAVA, Blocks.FLOWING_LAVA);
        }
        return -1;
    }

    private static int shaderFallbackBlockId(IBlockState state, Block block, Object2IntMap<IBlockState> mappedBlockIds) {
        ResourceLocation registryName = Block.REGISTRY.getNameForObject(block);
        if (registryName == null || "minecraft".equals(registryName.getNamespace())) {
            return -1;
        }

        String path = registryName.getPath().toLowerCase(Locale.ROOT);

        if (isLeavesLike(state, block, path)) {
            return mappedIdForBlocks(mappedBlockIds, Blocks.LEAVES, Blocks.LEAVES2);
        }
        if (isVineLike(state, block, path)) {
            return mappedIdForBlocks(mappedBlockIds, Blocks.VINE);
        }
        if (isLilyPadLike(block, path)) {
            return mappedIdForBlocks(mappedBlockIds, Blocks.WATERLILY);
        }
        if (isPlantLike(state, block)) {
            return mappedIdForBlocks(mappedBlockIds, Blocks.TALLGRASS, Blocks.SAPLING, Blocks.YELLOW_FLOWER, Blocks.RED_FLOWER);
        }

        return genericMaterialFallbackId();
    }

    private static int genericMaterialFallbackId() {
        // Unknown modded blocks should not be guessed as stone/iron/wood here:
        // shaderpacks attach PBR, POM, emissive, and lighting rules to those IDs.
        // Material 0 keeps the texture in the shader's neutral path.
        return 0;
    }

    private static int mappedIdForBlocks(Object2IntMap<IBlockState> mappedBlockIds, Block... blocks) {
        for (Block block : blocks) {
            for (IBlockState state : block.getBlockState().getValidStates()) {
                if (mappedBlockIds.containsKey(state)) {
                    int mappedId = mappedBlockIds.getInt(state);
                    if (mappedId != -1) {
                        return mappedId;
                    }
                }
            }
        }

        return -1;
    }

    private static boolean isLeavesLike(IBlockState state, Block block, String path) {
        return block instanceof BlockLeaves
                || state.getMaterial() == net.minecraft.block.material.Material.LEAVES
                || containsAny(path, "leaves", "leaf");
    }

    private static boolean isVineLike(IBlockState state, Block block, String path) {
        return block instanceof BlockVine
                || state.getMaterial() == net.minecraft.block.material.Material.VINE
                || containsAny(path, "vine", "ivy");
    }

    private static boolean isLilyPadLike(Block block, String path) {
        return block instanceof BlockLilyPad
                || containsAny(path, "lily_pad", "lilypad", "waterlily", "water_lily", "frogbit", "duckweed");
    }

    private static boolean isPlantLike(IBlockState state, Block block) {
        net.minecraft.block.material.Material material = state.getMaterial();
        if (material == net.minecraft.block.material.Material.GRASS
                || material == net.minecraft.block.material.Material.GROUND
                || material == net.minecraft.block.material.Material.ROCK) {
            return false;
        }

        return block instanceof BlockBush
                || block instanceof BlockCrops
                || block instanceof BlockDoublePlant
                || block instanceof BlockReed
                || block instanceof BlockSapling
                || block instanceof BlockTallGrass
                || material == net.minecraft.block.material.Material.PLANTS
                || material == net.minecraft.block.material.Material.CACTUS;
    }

    private static boolean containsAny(String value, String... needles) {
        for (String needle : needles) {
            if (value.contains(needle)) {
                return true;
            }
        }

        return false;
    }

    private static short shaderRenderType(IBlockState state) {
        return state.getMaterial().isLiquid() ? (short) 1 : (short) 0;
    }

    private record QuadMetadata(int startQuad, int endQuad, int blockId, short renderType, boolean vanillaWater,
                                int localX, int localY, int localZ, byte lightValue, Material overrideMaterial,
                                QuadMetadata underlay) {
    }
}
