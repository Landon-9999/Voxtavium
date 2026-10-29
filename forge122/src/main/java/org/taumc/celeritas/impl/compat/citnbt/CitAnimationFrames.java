package org.taumc.celeritas.impl.compat.citnbt;

import java.util.Properties;
import java.util.TreeMap;

public final class CitAnimationFrames {
    private final int[] tiles;
    private final int[] durations;
    private final boolean interpolate;
    private final long interval;
    private int frame;
    private int elapsed;

    public CitAnimationFrames(Properties properties, int tileCount) {
        if (tileCount <= 0) throw new IllegalArgumentException("Animation has no tiles");
        int duration = integer(properties.getProperty("duration", "1"), "duration", 1);
        String interpolation = properties.getProperty("interpolate", "false").trim();
        if (!interpolation.equals("true") && !interpolation.equals("false")) {
            throw new IllegalArgumentException("interpolate must be true or false");
        }
        this.interpolate = Boolean.parseBoolean(interpolation);
        this.interval = (long) integer(properties.getProperty("skip", "0"), "skip", 0) + 1;
        TreeMap<Integer, Integer> explicitTiles = new TreeMap<>();
        TreeMap<Integer, Integer> explicitDurations = new TreeMap<>();
        for (String key : properties.stringPropertyNames()) {
            if (key.startsWith("tile.")) {
                explicitTiles.put(integer(key.substring(5), key, 0), integer(properties.getProperty(key), key, 0));
            } else if (key.startsWith("duration.")) {
                explicitDurations.put(integer(key.substring(9), key, 0), integer(properties.getProperty(key), key, 1));
            }
        }
        int count = explicitTiles.isEmpty() ? tileCount : explicitTiles.size();
        this.tiles = new int[count];
        this.durations = new int[count];
        if (!explicitTiles.isEmpty() && explicitTiles.lastKey() != count - 1) {
            throw new IllegalArgumentException("tile indices must be consecutive starting at zero");
        }
        for (int i = 0; i < count; i++) {
            int tile = explicitTiles.isEmpty() ? i : explicitTiles.get(i);
            if (tile >= tileCount) throw new IllegalArgumentException("tile." + i + " exceeds source tile count");
            this.tiles[i] = tile;
            this.durations[i] = explicitDurations.getOrDefault(i, duration);
        }
        if (!explicitDurations.isEmpty() && explicitDurations.lastKey() >= count) {
            throw new IllegalArgumentException("duration override exceeds animation frame count");
        }
    }

    public int tile() {
        return this.tiles[this.frame];
    }

    public int nextTile() {
        return this.tiles[(this.frame + 1) % this.tiles.length];
    }

    public int elapsed() {
        return this.elapsed;
    }

    public int duration() {
        return this.durations[this.frame];
    }

    public boolean interpolates() {
        return this.interpolate;
    }

    public boolean advance() {
        if (++this.elapsed >= this.duration()) {
            int previous = this.tile();
            this.elapsed = 0;
            this.frame = (this.frame + 1) % this.tiles.length;
            return previous != this.tile();
        }
        return this.interpolate && this.tile() != this.nextTile() && this.elapsed % this.interval == 0;
    }

    public static int mix(int first, int second, int elapsed, int duration) {
        if (duration <= 0 || elapsed < 0 || elapsed > duration) {
            throw new IllegalArgumentException("Invalid interpolation time");
        }
        long remaining = duration - elapsed;
        int result = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            long channel = ((first >>> shift) & 255) * remaining
                    + ((second >>> shift) & 255) * (long) elapsed;
            result |= (int) (channel / duration) << shift;
        }
        return result;
    }

    private static int integer(String value, String name, int minimum) {
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed >= minimum) return parsed;
        } catch (NumberFormatException ignored) {
        }
        throw new IllegalArgumentException(name + " must be an integer >= " + minimum);
    }
}
