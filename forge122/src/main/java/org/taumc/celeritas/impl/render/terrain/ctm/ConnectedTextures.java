package org.taumc.celeritas.impl.render.terrain.ctm;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.IBlockAccess;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.citnbt.CitResources;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public final class ConnectedTextures {
    private static final Comparator<ResourceLocation> ORDER = Comparator.comparingInt(CitResources::priority).reversed()
            .thenComparing(id -> id.getPath().startsWith("mcpatcher/"))
            .thenComparing(ResourceLocation::getPath).thenComparing(ResourceLocation::getNamespace);
    private static final List<CtmRule> pending = new ArrayList<>();
    private static volatile ConnectedTextures active;
    static final CtmRule[] NONE = new CtmRule[0];
    final Map<Block, CtmRule[]> byBlock = new IdentityHashMap<>();
    final Map<TextureAtlasSprite, CtmRule[]> bySprite = new IdentityHashMap<>();

    private ConnectedTextures() {
    }

    public static void register(TextureMap atlas, IResourceManager resources) {
        pending.clear();
        var paths = CitResources.entries().stream()
                .filter(id -> id.getPath().endsWith(".properties") && CitResources.isCtmPath(id.getPath()))
                .sorted(ORDER).toList();
        for (var id : paths) {
            try (var resource = resources.getResource(id); var stream = resource.getInputStream()) {
                Properties properties = new Properties();
                properties.load(stream);
                pending.add(new CtmRule(id, properties, pending.size(), atlas));
            } catch (IOException | IllegalArgumentException e) {
                CeleritasVintage.logger().warn("Skipping CTM rule {}: {}", id, e.getMessage());
            }
        }
    }

    public static void finishRegistration(TextureMap atlas) {
        if (pending.isEmpty()) {
            active = null;
            return;
        }
        Map<Block, List<CtmRule>> blocks = new IdentityHashMap<>();
        Map<String, List<CtmRule>> sprites = new HashMap<>();
        for (var rule : pending) {
            for (int i = 0; i < rule.tiles.length; i++) {
                var tile = rule.tiles[i];
                if (tile != null && atlas.getAtlasSprite(tile.getIconName()) != tile) {
                    rule.tiles[i] = null;
                    rule.skip[i] = true;
                }
            }
            if (!rule.matchTiles.isEmpty()) {
                for (String name : rule.matchTiles) sprites.computeIfAbsent(name, ignored -> new ArrayList<>()).add(rule);
            } else {
                for (Block block : rule.filters.blocks()) blocks.computeIfAbsent(block, ignored -> new ArrayList<>()).add(rule);
            }
        }
        pending.clear();
        var result = new ConnectedTextures();
        blocks.forEach((block, rules) -> result.byBlock.put(block, rules.toArray(NONE)));
        sprites.forEach((name, rules) -> {
            TextureAtlasSprite sprite = atlas.getAtlasSprite(name);
            if (sprite != atlas.getMissingSprite()) result.bySprite.put(sprite, rules.toArray(NONE));
        });
        active = result.byBlock.isEmpty() && result.bySprite.isEmpty() ? null : result;
    }

    public static CtmMesher mesher(IBlockAccess world, CtmMesher previous) {
        var registry = active;
        if (registry == null) return null;
        return previous != null && previous.rules == registry ? previous : new CtmMesher(registry, world);
    }
}
