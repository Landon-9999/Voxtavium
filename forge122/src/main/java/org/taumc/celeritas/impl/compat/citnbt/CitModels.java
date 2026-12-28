package org.taumc.celeritas.impl.compat.citnbt;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.MapMaker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.client.ItemModelMesherForge;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.client.model.IModel;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.client.model.ModelLoaderRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.mixin.compat.citnbt.CitModelBakeryAccessor;
import org.taumc.celeritas.mixin.compat.citnbt.CitModelLoaderAccessor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Mod.EventBusSubscriber(modid = CeleritasVintage.MODID, value = Side.CLIENT)
public final class CitModels {
    private static ModelLoader loader;
    private static boolean registriesReady;
    private static final Map<CitRule, Map<ModelResourceLocation, IModel>> PENDING = new IdentityHashMap<>();
    private static final Map<CitRule, Map<ModelResourceLocation, IBakedModel>> BAKED = new IdentityHashMap<>();
    private static final Map<CitRule, IBakedModel> DEFAULTS = new IdentityHashMap<>();
    private static final Map<ResourceLocation, IModel> CUSTOM = new LinkedHashMap<>();
    private static final Map<ResourceLocation, IBakedModel> CUSTOM_BAKED = new HashMap<>();
    private static final Map<IBakedModel, ModelResourceLocation> NAMES = new MapMaker().weakKeys().makeMap();

    private CitModels() {
    }

    @SubscribeEvent
    public static void onModelRegistry(ModelRegistryEvent event) {
        registriesReady = true;
    }

    private static void clearModels() {
        PENDING.clear();
        BAKED.clear();
        DEFAULTS.clear();
        CUSTOM.clear();
        CUSTOM_BAKED.clear();
        NAMES.clear();
    }

    public static void loading(ModelLoader current) {
        loader = current;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void stitch(TextureStitchEvent.Pre event) {
        if (!registriesReady || event.getMap() != Minecraft.getMinecraft().getTextureMapBlocks()) return;
        clearModels();
        if (!CitRegistry.enabled()) return;
        CitResources.resolveRules();
        TextureMap atlas = event.getMap();
        for (CitRule rule : CitRegistry.rules()) {
            if (rule.type != CitRule.Type.ITEM) continue;
            try {
                if (rule.texture != null) atlas.registerSprite(rule.texture);
                for (ResourceLocation texture : rule.textures.values()) atlas.registerSprite(texture);
                if (rule.model != null) loadCustom(rule.model, atlas, new HashSet<>());
                for (ResourceLocation model : rule.models.values()) loadCustom(model, atlas, new HashSet<>());
                if (loader == null || (rule.model != null && rule.models.isEmpty())) continue;
                Map<ModelResourceLocation, IModel> variants = new LinkedHashMap<>();
                Set<ModelResourceLocation> visited = new HashSet<>();
                for (Item item : rule.items) {
                    for (String variant : ((CitModelBakeryAccessor) (Object) loader).callGetVariantNames(item)) {
                        prepare(rule, ModelLoader.getInventoryVariant(variant), variants, visited);
                    }
                }
                PENDING.put(rule, variants);
            } catch (Exception exception) {
                CeleritasVintage.logger().warn("Unable to prepare CIT item model {}", rule.id, exception);
            }
        }
    }

    private static void loadCustom(ResourceLocation id, TextureMap atlas, Set<ResourceLocation> visited) throws Exception {
        if (!visited.add(id)) return;
        IModel model = ModelLoaderRegistry.getModel(id);
        CUSTOM.put(id, model);
        for (ResourceLocation texture : model.getTextures()) {
            CitResources.registerSpriteAlias(texture);
            atlas.registerSprite(texture);
        }
        for (ResourceLocation dependency : model.getDependencies()) loadCustom(dependency, atlas, visited);
    }

    private static void prepare(CitRule rule, ModelResourceLocation id, Map<ModelResourceLocation, IModel> variants,
            Set<ModelResourceLocation> visited) {
        if (!visited.add(id)) return;
        try {
            IModel original = ((CitModelLoaderAccessor) (Object) loader).getStateModels().get(id);
            if (original == null) original = ModelLoaderRegistry.getModel(id);
            IModel replacement = retexture(rule, id, original);
            if (replacement != null) variants.put(id, replacement);
            var vanilla = original.asVanillaModel();
            if (vanilla.isPresent()) {
                for (ResourceLocation override : vanilla.get().getOverrideLocations()) {
                    prepare(rule, new ModelResourceLocation(override, "inventory"), variants, visited);
                }
            }
        } catch (Exception exception) {
            CeleritasVintage.logger().warn("Unable to prepare CIT model variant {} for {}", id, rule.id, exception);
        }
    }

    private static IModel retexture(CitRule rule, ModelResourceLocation id, IModel original) {
        String name = basename(id.getPath());
        ResourceLocation model = named(rule.models, id.getNamespace(), name);
        if (model == null) model = rule.model;
        if (model != null) return CUSTOM.get(model);
        Map<String, String> textures = new LinkedHashMap<>();
        ResourceLocation stateTexture = named(rule.textures, id.getNamespace(), name);
        var vanilla = original.asVanillaModel();
        if (vanilla.isPresent()) {
            var block = vanilla.get();
            Set<String> slots = new HashSet<>();
            for (var parent = block; parent != null; parent = parent.parent) slots.addAll(parent.textures.keySet());
            for (String slot : slots) {
                ResourceLocation source = new ResourceLocation(block.resolveTextureName(slot));
                ResourceLocation texture = named(rule.textures, source.getNamespace(), basename(source.getPath()));
                if (texture != null) textures.put(slot, texture.toString());
            }
        }
        if (stateTexture != null) return new CitTextureModel(original, stateTexture);
        if (textures.isEmpty() && rule.texture != null) return new CitTextureModel(original, rule.texture);
        return textures.isEmpty() ? null : original.retexture(ImmutableMap.copyOf(textures));
    }

    private static ResourceLocation named(Map<String, ResourceLocation> values, String namespace, String name) {
        ResourceLocation result = values.get(namespace + ":" + name);
        return result == null ? values.get(name) : result;
    }

    private static String basename(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void bake(ModelBakeEvent event) {
        if (!CitRegistry.enabled()) return;
        BAKED.clear();
        DEFAULTS.clear();
        CUSTOM_BAKED.clear();
        NAMES.clear();
        Set<ModelResourceLocation> registeredModels = CUSTOM.isEmpty() ? Set.of() : event.getModelRegistry().getKeys();
        for (var entry : CUSTOM.entrySet()) {
            try {
                IBakedModel baked = bake(entry.getValue());
                CUSTOM_BAKED.put(entry.getKey(), baked);
                ModelResourceLocation key = new ModelResourceLocation(entry.getKey(), "inventory");
                if (!registeredModels.contains(key)) event.getModelRegistry().putObject(key, baked);
            } catch (RuntimeException exception) {
                CeleritasVintage.logger().warn("Unable to bake CIT model {}", entry.getKey(), exception);
            }
        }
        Map<ModelResourceLocation, IModel> sourceModels = ((CitModelLoaderAccessor) (Object) event.getModelLoader()).getStateModels();
        IModel defaultTextureSource = null;
        for (CitRule rule : CitRegistry.rules()) {
            if (rule.type != CitRule.Type.ITEM) continue;
            Map<ModelResourceLocation, IBakedModel> variants = new HashMap<>();
            for (var entry : PENDING.getOrDefault(rule, Map.of()).entrySet()) {
                try {
                    IModel source = sourceModels.get(entry.getKey());
                    IModel replacement = source == null ? entry.getValue() : retexture(rule, entry.getKey(), source);
                    if (replacement != null) variants.put(entry.getKey(), bake(replacement));
                } catch (RuntimeException exception) {
                    CeleritasVintage.logger().warn("Unable to bake CIT variant {} for {}", entry.getKey(), rule.id, exception);
                }
            }
            BAKED.put(rule, variants);
            if (rule.model != null) {
                IBakedModel model = CUSTOM_BAKED.get(rule.model);
                if (model != null) DEFAULTS.put(rule, model);
            } else if (rule.texture != null) {
                try {
                    if (defaultTextureSource == null) defaultTextureSource = ModelLoaderRegistry.getModel(new ResourceLocation("minecraft:item/generated"));
                    DEFAULTS.put(rule, bake(new CitTextureModel(defaultTextureSource, rule.texture)));
                } catch (Exception exception) {
                    CeleritasVintage.logger().warn("Unable to bake CIT texture {}", rule.texture, exception);
                }
            }
        }
        PENDING.clear();
        CUSTOM.clear();
        loader = null;
    }

    private static IBakedModel bake(IModel model) {
        TextureMap atlas = Minecraft.getMinecraft().getTextureMapBlocks();
        return model.bake(model.getDefaultState(), DefaultVertexFormats.ITEM, id -> atlas.getAtlasSprite(id.toString()));
    }

    public static void loaded(ModelResourceLocation name, IBakedModel model) {
        if (CitRegistry.enabled() && name != null && model != null && "inventory".equals(name.getVariant())) NAMES.put(model, name);
    }

    public static IBakedModel select(IBakedModel original, ItemStack stack, World world, EntityLivingBase entity) {
        if (!CitRegistry.enabled() || stack.isEmpty()) return original;
        ModelResourceLocation name = NAMES.get(original);
        if (name == null && Minecraft.getMinecraft().getRenderItem().getItemModelMesher() instanceof ItemModelMesherForge mesher) {
            name = mesher.getLocation(stack);
        }
        for (CitRule rule : CitRegistry.candidates(CitRule.Type.ITEM, stack)) {
            if (!rule.matches(stack, CitRegistry.hand())) continue;
            ResourceLocation alternate = name == null ? null : named(rule.models, name.getNamespace(), basename(name.getPath()));
            IBakedModel replacement = alternate == null ? null : CUSTOM_BAKED.get(alternate);
            if (replacement == null && name != null) replacement = BAKED.getOrDefault(rule, Map.of()).get(name);
            if (replacement == null) replacement = DEFAULTS.get(rule);
            if (replacement != null) return replacement.getOverrides().handleItemState(replacement, stack, world, entity);
        }
        return original;
    }
}
