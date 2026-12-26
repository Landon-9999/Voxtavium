package org.embeddedt.embeddium.impl.util.collections.quadtree;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * @author XFactHD (used under terms of LGPL-3.0 with some small modifications)
 */
public final class QuadTree<T> extends Rect2i
{
    private static final QuadTree<?> EMPTY = new QuadTree<>(new Rect2i(0, 0, 0, 0), 0, List.of(), null);

    private static final int MAX_DEPTH = 12;

    private QuadTree<T> child0, child1, child2, child3;

    private List<Entry<T>> entries = null;

    @SuppressWarnings("unchecked")
    public static <T> QuadTree<T> empty() {
        return (QuadTree<T>)EMPTY;
    }

    public QuadTree(Rect2i rect, int minSize, Collection<T> contents, Function<T, Rect2i> sizeFactory)
    {
        super(rect);
        if (!contents.isEmpty()) {
            Objects.requireNonNull(sizeFactory);
            for (T item : contents) {
                this.insert(item, sizeFactory.apply(item), minSize, 1);
            }
            this.bake();
        }
    }

    private QuadTree(int x, int y, int width, int height) {
        super(x, y, width, height);
    }

    private void bake() {
        if (entries != null) entries = List.copyOf(entries);
        if (child0 != null) child0.bake();
        if (child1 != null) child1.bake();
        if (child2 != null) child2.bake();
        if (child3 != null) child3.bake();
    }

    private QuadTree<T> childFor(Rect2i size) {
        boolean splitX = width != height / 2;
        boolean splitY = height != width / 2;
        int w = splitX ? width / 2 : width;
        int h = splitY ? height / 2 : height;
        boolean right = splitX && size.x >= x + w;
        boolean bottom = splitY && size.y >= y + h;
        int left = right ? x + w : x;
        int top = bottom ? y + h : y;
        if (size.x < left || size.y < top || size.x + size.width > left + w || size.y + size.height > top + h) {
            return null;
        }

        if (bottom) {
            if (right) {
                if (child2 == null) child2 = new QuadTree<>(left, top, w, h);
                return child2;
            }
            if (child3 == null) child3 = new QuadTree<>(left, top, w, h);
            return child3;
        }
        if (right) {
            if (child1 == null) child1 = new QuadTree<>(left, top, w, h);
            return child1;
        }
        if (child0 == null) child0 = new QuadTree<>(left, top, w, h);
        return child0;
    }

    private void insert(T item, Rect2i size, int minSize, int depth) {
        if (depth < MAX_DEPTH && width > minSize && width % 2 == 0) {
            var child = childFor(size);
            if (child != null) {
                child.insert(item, size, minSize, depth + 1);
                return;
            }
        }

        if (entries == null) {
            entries = new ArrayList<>(1);
        }

        entries.add(new Entry<>(size, item));
    }

    public T find(int x, int y) {
        if (!this.contains(x, y)) {
            return null;
        }

        var entries = this.entries;

        if (entries != null)
        {
            //noinspection ForLoopReplaceableByForEach
            for (int i = 0; i < entries.size(); i++)
            {
                var e = entries.get(i);
                if (e.contains(x, y))
                {
                    return e.item;
                }
            }
        }

        if (child0 != null && child0.contains(x, y)) {
            return child0.find(x, y);
        }
        if (child1 != null && child1.contains(x, y)) {
            return child1.find(x, y);
        }
        if (child2 != null && child2.contains(x, y)) {
            return child2.find(x, y);
        }
        if (child3 != null && child3.contains(x, y)) {
            return child3.find(x, y);
        }

        return null;
    }

    private static class Entry<T> extends Rect2i {
        final T item;

        public Entry(Rect2i size, T item) {
            super(size);
            this.item = item;
        }
    }
}

