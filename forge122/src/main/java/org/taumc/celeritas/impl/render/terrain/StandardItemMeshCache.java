package org.taumc.celeritas.impl.render.terrain;

import it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.color.ItemColors;
import net.minecraft.item.ItemStack;

import java.util.Arrays;
import java.util.List;

public final class StandardItemMeshCache {
    private static final int MAX_ENTRIES = 128;
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final int INTS_PER_QUAD = 28;
    private static final int BYTES_PER_QUAD = INTS_PER_QUAD * Integer.BYTES * 2;

    private final Reference2ObjectLinkedOpenHashMap<IBakedModel, Entry> entries = new Reference2ObjectLinkedOpenHashMap<>();
    private final ReferenceLinkedOpenHashSet<IBakedModel> recentMisses = new ReferenceLinkedOpenHashSet<>();
    private final RetainedItemGlint.TintRuns tintRuns = new RetainedItemGlint.TintRuns();
    private int retainedBytes;

    public boolean draw(IBakedModel model, List<BakedQuad> quads, ItemColors colors, ItemStack stack, boolean anaglyph) {
        int count = quads.size();
        if (count == 0 || count > MAX_BYTES / BYTES_PER_QUAD) return false;
        RetainedItemGlint.TintRuns runs = null;
        if (colors != null) {
            if (!StandardItemModel.collectTintRuns(quads, this.tintRuns)) return false;
            if (this.tintRuns.size > 1 || this.tintRuns.indices[0] != -1) runs = this.tintRuns;
        }
        Entry entry = this.entries.getAndMoveToLast(model);
        if (entry != null && !entry.matches(quads, count)) {
            this.discard(this.entries.remove(model));
            entry = null;
        }
        if (entry == null) {
            if (!this.recentMisses.remove(model)) {
                if (this.recentMisses.size() == MAX_ENTRIES) this.recentMisses.removeFirst();
                this.recentMisses.add(model);
                return false;
            }
            int bytes = count * BYTES_PER_QUAD;
            while (this.entries.size() >= MAX_ENTRIES || this.retainedBytes + bytes > MAX_BYTES) {
                this.discard(this.entries.removeFirst());
            }
            entry = new Entry(quads, count);
            this.entries.putAndMoveToLast(model, entry);
            this.retainedBytes += bytes;
        }
        if (runs != null) {
            for (int i = 0; i < runs.size; i++) {
                if (runs.indices[i] == -1) continue;
                int tint = ItemQuadWriter.resolveTint(colors, stack, runs.indices[i], anaglyph);
                runs.colors[i] = ItemVertexColors.multiply(runs.baseColors[i], tint);
            }
        }
        entry.mesh.draw(runs);
        return true;
    }

    public void clear() {
        this.recentMisses.clear();
        while (!this.entries.isEmpty()) this.discard(this.entries.removeFirst());
    }

    private void discard(Entry entry) {
        entry.mesh.delete();
        this.retainedBytes -= entry.snapshot.length * Integer.BYTES * 2;
    }

    private static final class Entry {
        private final int[] snapshot;
        private final RetainedItemGlint mesh;

        private Entry(List<BakedQuad> quads, int count) {
            this.snapshot = new int[count * INTS_PER_QUAD];
            for (int i = 0; i < count; i++) {
                System.arraycopy(quads.get(i).getVertexData(), 0, this.snapshot, i * INTS_PER_QUAD, INTS_PER_QUAD);
            }
            this.mesh = new RetainedItemGlint(this.snapshot);
        }

        private boolean matches(List<BakedQuad> quads, int count) {
            if (count != this.snapshot.length / INTS_PER_QUAD) return false;
            for (int i = 0; i < count; i++) {
                int offset = i * INTS_PER_QUAD;
                if (!Arrays.equals(this.snapshot, offset, offset + INTS_PER_QUAD,
                        quads.get(i).getVertexData(), 0, INTS_PER_QUAD)) return false;
            }
            return true;
        }
    }
}
