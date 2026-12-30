package dev.fastpacks.preview;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What shows over a hovered pack: a grid of its textures (some cycling every 1.5 seconds), the resolution
 * it guesses from them, and whether the pack has animations, a lightmap and sounds. No Minecraft dependencies: built on
 * a worker thread.
 */
public final class HoverPreview {
    public final List<Item> items;
    public final int resolution;
    public final boolean animations, lightmap, sounds;

    HoverPreview(List<Item> items, boolean lightmap, boolean sounds) {
        this.items = Collections.unmodifiableList(items);
        this.resolution = resolution(items);
        boolean animated = false;
        for (Item item : items) animated |= item.firstAnimated();
        this.animations = animated;
        this.lightmap = lightmap;
        this.sounds = sounds;
    }

    /**
     * A cell of the grid, which is a picture, several that alternate or several on top of each other.
     */
    public abstract static class Item {
        abstract boolean firstAnimated();

        /**
         * Adds the sizes that count for the resolution guess.
         */
        abstract void countSizes(Map<Integer, Integer> sizes);
        public abstract void collect(List<Image> out);
    }

    /**
     * A picture from the pack, or the default one of the game if the pack has none ({@code shared}).
     */
    public static final class Image extends Item {
        public final int width, height, targetWidth, targetHeight;
        public final boolean animated, shared;

        /**
         * The pixels until they are uploaded.
         *
         * <p>The texture itself belongs to the render thread.
         */
        public volatile BufferedImage pixels;
        public Object texture;

        Image(BufferedImage pixels, int width, int height, boolean animated, boolean shared, int targetWidth, int targetHeight) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
            this.animated = animated;
            this.shared = shared;
            this.targetWidth = targetWidth;
            this.targetHeight = targetHeight;
        }

        @Override boolean firstAnimated() { return animated; }
        @Override void countSizes(Map<Integer, Integer> sizes) {
            if (shared || width != height) return;
            Integer n = sizes.get(width);
            sizes.put(width, n == null ? 1 : n + 1);
        }
        @Override public void collect(List<Image> out) { out.add(this); }
    }

    /**
     * Pictures that are shown one after the other.
     */
    public static final class Cycle extends Item {
        public final List<Image> images;
        Cycle(List<Image> images) { this.images = images; }

        @Override boolean firstAnimated() { return images.get(0).animated; }
        /**
         * Only the last picture of a cycle counts.
         */
        @Override void countSizes(Map<Integer, Integer> sizes) { images.get(images.size() - 1).countSizes(sizes); }
        @Override public void collect(List<Image> out) { out.addAll(images); }
    }

    /**
     * Pictures on top of each other in one cell, such as a heart over its outline.
     */
    public static final class Layered extends Item {
        public final List<Image> images;

        Layered(List<Image> images) { this.images = images; }

        @Override boolean firstAnimated() { return !images.isEmpty() && images.get(0).animated; }
        @Override void countSizes(Map<Integer, Integer> sizes) { for (Image image : images) image.countSizes(sizes); }
        @Override public void collect(List<Image> out) { out.addAll(images); }
    }

    /**
     * The guess at a pack's resolution from the widths of its own square pictures: the most common width
     * when it is at least 80% of them, otherwise a larger width that is common enough (more than 38%), otherwise the
     * most common one.
     */
    static int resolution(List<Item> items) {
        Map<Integer, Integer> sizes = new HashMap<>();
        for (Item item : items) item.countSizes(sizes);
        if (sizes.isEmpty()) return 16;
        int topSize = 0, topCount = -1;
        double total = 0;
        for (Map.Entry<Integer, Integer> e : sizes.entrySet()) {
            total += e.getValue();
            if (e.getValue() > topCount) { topSize = e.getKey(); topCount = e.getValue(); }
        }
        if (topCount / total >= 0.8) return topSize;
        double enough = 0.38;
        if (sizes.size() == 2) {
            int larger = Collections.max(sizes.keySet()), smaller = Collections.min(sizes.keySet());
            return sizes.get(larger) / total > enough ? larger : smaller;
        }
        List<Integer> bigger = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : sizes.entrySet()) if (e.getKey() >= topSize && e.getValue() > 1) bigger.add(e.getKey());
        if (bigger.isEmpty()) return topSize;
        if (bigger.size() <= 2) {
            int largest = Collections.max(bigger);
            return sizes.get(largest) / total > enough ? largest : topSize;
        }
        double log2 = Math.log(2), topLog = Math.log(topSize) / log2, shift = 0;
        for (int size : bigger) shift += (Math.log(size) / log2 - topLog) * sizes.get(size);
        shift /= topCount;
        if (shift > 0.5) {
            int guess = (int) Math.pow(2, topLog + Math.round(shift));
            Integer count = sizes.get(guess);
            if ((count == null ? 0 : count) / (total - topCount) > enough) return guess;
        }
        return topSize;
    }
}
