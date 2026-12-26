package org.embeddedt.embeddium.impl.util.collections.quadtree;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class QuadTreeTest {
    @Test
    void sparseAtlasWithTinySpritesAndCrossingBounds() {
        var corner = new Rect2i(8188, 8188, 4, 4);
        var middle = new Rect2i(4092, 4092, 8, 8);
        var tree = new QuadTree<>(new Rect2i(0, 0, 8192, 8192), 4, List.of(corner, middle), sprite -> sprite);

        assertSame(corner, tree.find(8191, 8191));
        assertSame(middle, tree.find(4092, 4092));
        assertSame(middle, tree.find(4099, 4099));
        assertNull(tree.find(4100, 4099));
        assertNull(tree.find(8192, 8191));
        assertNull(tree.find(0, 0));
    }

    @Test
    void rectangularAtlasesRespectOffsetsAndExclusiveEdges() {
        for (int width : new int[]{32, 64}) {
            int height = 96 - width;
            var bounds = new Rect2i(7, 11, width, height);
            var sprites = List.of(new Rect2i(7, 11, 4, 4), new Rect2i(7 + width / 2, 11, 4, 4),
                    new Rect2i(7, 11 + height / 2, 4, 4), new Rect2i(7 + width - 4, 11 + height - 4, 4, 4),
                    new Rect2i(7 + width / 2 - 4, 11 + height / 2 - 4, 8, 8));
            var tree = new QuadTree<>(bounds, 4, sprites, sprite -> sprite);
            for (int x = 6; x <= 7 + width; x++) {
                for (int y = 10; y <= 11 + height; y++) {
                    Rect2i expected = null;
                    for (var sprite : sprites) {
                        if (sprite.contains(x, y)) expected = sprite;
                    }
                    assertSame(expected, tree.find(x, y));
                }
            }
        }
    }
}
