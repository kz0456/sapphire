package dev.fastpacks.gui;

import dev.sapphire.text.T;
import dev.fastpacks.FastPacks;
import dev.fastpacks.pack.PackFileHolder;
import dev.fastpacks.preview.HoverPreview;
import dev.fastpacks.preview.HoverPreviewReader;
import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.ResourcePackListEntryFound;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * The pack preview of the Vanilla screen.
 *
 * <p>While a pack in either list is hovered, a small card at the bottom of the other list shows its textures in inventory
 * slots, its resolution and what else it has. The packs on screen are read ahead, so the card shows at once and changes
 * from row to row without a blink. After a click or a key, it stays hidden until the pointer has moved on.
 */
public final class HoverPreviews {
    private static final int MAX_PACKS = 32;

    /**
     * The bytes of pictures kept before the packs that were hovered longest ago are released.
     */
    private static final long MAX_BYTES = 96L << 20;

    /**
     * The seconds the card takes to fade in and out.
     */
    private static final float FADE = 0.1f;

    /**
     * How long the card stays between two rows, and how long scrolling must have stopped before it shows another pack.
     */
    private static final long HOLD = 80_000_000L, SCROLLED = 120_000_000L;

    /**
     * How far the pointer has to move before the card returns after a click or key. This is half a row in GUI units.
     */
    private static final int GONE_ON = 18;

    /**
     * The size of a slot and its texture as in an inventory, the gap between slots, the margin of the card and how far
     * it is above the end of the list, all in GUI units.
     */
    private static final int SLOT = 18, TEXTURE = 16, GAP = 2, MARGIN = 6, LIFT = 4, COLUMNS = 8;

    /**
     * The height of the line above the slots including the space below it, and the size of its text.
     */
    private static final int HEAD = 12;
    private static final float TEXT = 9f;

    /**
     * The largest share of the list the card can take.
     *
     * <p>In a lower list, it only has its first row.
     */
    private static final float SHARE = 0.55f;
    private static final int FILL = 0x141312, EDGE = 0x2F2C29, WHITE = 0xF2F0ED, GREY = 0x9A9793;

    /**
     * The ticks for which each picture of a cycling slot is shown.
     */
    private static final int CYCLE = 30;

    /**
     * The threads that read packs.
     *
     * <p>One reads those on screen ahead, and the other reads the hovered one if it was not its turn yet.
     */
    private static final ExecutorService AHEAD = worker("FastPacks-Previews", Thread.MIN_PRIORITY), NOW = worker("FastPacks-HoverPreview", Thread.NORM_PRIORITY);

    /**
     * The previews by pack file, with the one requested longest ago first.
     */
    private static final LinkedHashMap<File, Slot> CACHE = new LinkedHashMap<>(32, 0.75f, true);
    private static long ticks, frame;

    /**
     * The pack hovered in this frame, and the one before it.
     */
    private static File hovered, before;
    private static boolean hoveredLeft;

    /**
     * The pack on the card. The fields below are its side, when its pictures began and how visible the card is from 0
     * to 1.
     */
    private static File card;
    private static boolean cardLeft;
    private static long cardTick;
    private static float open;
    private static long frameAt, seenAt, quietUntil;

    /**
     * The position of the pointer, and where it was when a click or key closed the card.
     */
    private static int pointerX, pointerY, dismissedX, dismissedY;
    private static boolean dismissed, moved;

    /**
     * The pack for which the text at the right of the card was measured.
     */
    private static HoverPreview extrasOf;
    private static String extras = "";
    private static float extrasEnd, sizeStart;

    private HoverPreviews() {}

    private static ExecutorService worker(final String name, final int priority) {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            t.setPriority(priority);
            return t;
        });
    }

    private static final class Slot {
        final AtomicBoolean started = new AtomicBoolean();
        volatile HoverPreview preview;
        volatile boolean read, dropped;
        volatile long bytes;

        /**
         * Whether it was moved ahead of the others. The fields below are its last frame on screen and its pictures that
         * are not textures yet.
         */
        boolean hurried;
        long seen;
        List<HoverPreview.Image> waiting;
    }

    /**
     * Advance the cycling pictures.
     *
     * <p>Called every client tick while the screen is open.
     */
    static void tick() { ticks++; }

    /**
     * Invoked before the lists are drawn.
     *
     * <p>No pack is hovered until a row says so.
     */
    static void beginFrame(int mouseX, int mouseY) {
        frame++;
        before = hovered;
        hovered = null;
        moved = mouseX != pointerX || mouseY != pointerY;
        pointerX = mouseX;
        pointerY = mouseY;
        if (dismissed && Math.abs(mouseX - dismissedX) + Math.abs(mouseY - dismissedY) >= GONE_ON) dismissed = false;
    }

    /**
     * Hide the card after a click or a key until the pointer moves on.
     */
    static void dismiss() {
        dismissed = true;
        dismissedX = pointerX;
        dismissedY = pointerY;
    }

    /**
     * Invoked by every row of a pack for this version as it is drawn.
     *
     * @param over Whether the row is hovered.
     */
    public static void row(Object row, int x, int y, boolean over) {
        VanillaPacks screen = VanillaPacks.current();
        if (screen == null || !screen.previews() || !(row instanceof ResourcePackListEntryFound)) return;
        // rows that are scrolled out of the list are drawn too, and one of them can be hovered under the search box or
        // the switches
        int bottom = x < screen.width / 2 ? screen.height - 71 : screen.height - PackLists.SELECTED_GAP - 51;
        if (y + 32 <= 32 || y >= bottom) return;
        if (pointerY < 32 || pointerY >= bottom) over = false;
        try {
            Object entry = ((ResourcePackListEntryFound) row).m_87276799();
            File file = entry instanceof PackFileHolder ? ((PackFileHolder) entry).fastpacks$packFile() : null;
            if (file == null) return;
            Slot slot = slot(file, over);
            if (slot != null) slot.seen = frame;
            if (!over) return;
            hovered = file;
            hoveredLeft = x < screen.width / 2;
        } catch (Throwable error) {
            FastPacks.reportOnce("pack preview", error);
        }
    }

    /**
     * Draw the card over the list the hovered row is not in.
     *
     * <p>Called after the lists are drawn.
     * @param left The rectangle of the left list as {@code {x1, y1, x2, y2}} in GUI units.
     * @param right The rectangle of the right list.
     */
    static void drawCard(int[] left, int[] right) {
        long now = System.nanoTime();
        float dt = frameAt == 0 ? 0 : Math.min(0.05f, (now - frameAt) / 1e9f);
        frameAt = now;
        try {
            // there is another pack under a pointer that did not move, so the list is scrolling
            if (!moved && hovered != null && before != null && !hovered.equals(before)) quietUntil = now + SCROLLED;
            Slot next = hovered == null ? null : CACHE.get(hovered);
            boolean read = next != null && next.read, known = next != null && next.preview != null;
            // for a row of the other list, the card fades out first and then opens on the other side
            if (known && !dismissed && now >= quietUntil && !hovered.equals(card) && (card == null || cardLeft == hoveredLeft)) {
                card = hovered;
                cardLeft = hoveredLeft;
                cardTick = ticks;
            }
            // the last pack stays until the next one is read. one that cannot be read has no card
            boolean wanted = hovered != null && !dismissed && !(read && !known) && cardLeft == hoveredLeft;
            if (wanted) seenAt = now;
            else if (hovered == null && !dismissed && now - seenAt < HOLD) wanted = true;
            open = wanted && card != null ? Math.min(1, open + Math.max(dt, 0.004f) / FADE) : Math.max(0, open - dt / FADE);
            if (open == 0) card = null;
            Slot shown = card == null ? null : CACHE.get(card);
            if (shown != null && shown.preview != null) render(shown.preview, cardLeft ? right : left, open * open * (3 - 2 * open));
            prepare();
        } catch (Throwable error) {
            FastPacks.reportOnce("pack preview", error);
        }
    }

    /**
     * Returns the place of a pack in the cache.
     *
     * <p>A pack seen for the first time starts being read. Returns null if there is no room to read ahead.
     */
    private static Slot slot(final File file, boolean now) {
        Slot slot = CACHE.get(file);
        if (slot == null) {
            if (!room(now)) return null;
            slot = new Slot();
            CACHE.put(file, slot);
            if (!now) read(AHEAD, file, slot);
        }
        if (now && !slot.hurried) {
            slot.hurried = true;
            if (!slot.started.get()) read(NOW, file, slot);
        }
        return slot;
    }

    private static void read(ExecutorService worker, final File file, final Slot slot) {
        worker.execute(() -> {
            if (slot.dropped || !slot.started.compareAndSet(false, true)) return;
            try {
                HoverPreview preview = HoverPreviewReader.read(file);
                long bytes = 0;
                for (HoverPreview.Image image : images(preview)) {
                    java.awt.image.BufferedImage pixels = image.pixels;
                    if (!image.shared && pixels != null) bytes += 4L * pixels.getWidth() * pixels.getHeight();
                }
                slot.bytes = bytes;
                slot.preview = preview;
            } catch (Throwable unreadable) { slot.preview = null; }
            slot.read = true;
        });
    }

    /**
     * Make room for one more pack.
     *
     * <p>Reading ahead never releases a pack that is on screen.
     */
    private static boolean room(boolean now) {
        long total = 0;
        for (Slot s : CACHE.values()) total += s.bytes;
        Iterator<Map.Entry<File, Slot>> it = CACHE.entrySet().iterator();
        while (it.hasNext() && (CACHE.size() >= MAX_PACKS || total > MAX_BYTES)) {
            Map.Entry<File, Slot> oldest = it.next();
            Slot s = oldest.getValue();
            if (oldest.getKey().equals(card)) continue;
            if (!now && s.seen >= frame - 1) return false;
            total -= s.bytes;
            it.remove();
            release(s);
        }
        return true;
    }

    /**
     * Turn one picture per frame into a texture, so that nothing has to wait for them on hover.
     */
    private static void prepare() {
        for (Slot slot : CACHE.values()) {
            if (slot.preview == null || slot.seen < frame - 1) continue;
            if (slot.waiting == null) slot.waiting = images(slot.preview);
            while (!slot.waiting.isEmpty())
                if (upload(slot.waiting.remove(slot.waiting.size() - 1))) return;
        }
    }

    /**
     * Upload a picture.
     *
     * @return Whether it was not a texture yet.
     */
    private static boolean upload(HoverPreview.Image image) {
        if (image.texture != null || image.pixels == null) return false;
        image.texture = PackPicture.add(image.pixels);
        image.pixels = null;
        return true;
    }

    private static List<HoverPreview.Image> images(HoverPreview preview) {
        List<HoverPreview.Image> images = new ArrayList<>();
        for (HoverPreview.Item item : preview.items) item.collect(images);
        return images;
    }

    /**
     * Release the textures of every pack when the screen closes.
     *
     * <p>The game's default pictures are kept.
     */
    static void clear() {
        for (Slot s : CACHE.values()) release(s);
        CACHE.clear();
        hovered = before = card = null;
        extrasOf = null;
        open = 0;
        frameAt = quietUntil = 0;
        dismissed = false;
    }

    private static void release(Slot slot) {
        slot.dropped = true;
        HoverPreview preview = slot.preview;
        if (preview == null) return;
        for (HoverPreview.Image image : images(preview)) {
            if (image.shared || image.texture == null) continue;
            PackPicture.delete((ResourceLocation) image.texture);
            image.texture = null;
        }
    }

    /**
     * Draw the card in the middle over the end of {@code list}, with everything on whole device pixels.
     */
    private static void render(HoverPreview preview, int[] list, float alpha) {
        int scale = Gl.scale(Minecraft.getMinecraft()), count = preview.items.size();
        int rows = (count + COLUMNS - 1) / COLUMNS, wide = COLUMNS * SLOT + (COLUMNS - 1) * GAP + 2 * MARGIN;
        while (rows > 1 && height(rows) + LIFT > (list[3] - list[1]) * SHARE) rows--;
        int tall = height(rows), x = (list[0] + list[2] - wide) / 2, y = list[3] - LIFT - tall;
        // in a 4:3 window, the lists go past the edges of the screen
        x = Math.max(2, Math.min(VanillaPacks.current().width - wide - 2, x));
        float px = 1f / scale;
        SmoothDraw.roundRect(x, y, wide, tall, 3, 0, tint(EDGE, alpha));
        SmoothDraw.roundRect(x + px, y + px, wide - 2 * px, tall - 2 * px, 3 - px, 0, tint(FILL, alpha));
        x += MARGIN;
        y += MARGIN;
        String size = preview.resolution + "x";
        float right = x + wide - 2 * MARGIN, room = wide - 2 * MARGIN - SmoothDraw.width(SmoothDraw.light(), TEXT, size) - 8;
        if (extrasOf != preview) {
            extrasOf = preview;
            extras = extras(preview, room);
            extrasEnd = SmoothDraw.ink(SmoothDraw.light(), TEXT, extras)[1];
            sizeStart = SmoothDraw.ink(SmoothDraw.light(), TEXT, size)[0];
        }
        // capitals start 2 units below the top of their box
        SmoothDraw.text(SmoothDraw.light(), TEXT, size, snap(x - sizeStart, scale), y - 2, tint(WHITE, alpha), false);
        if (!extras.isEmpty())
            SmoothDraw.text(SmoothDraw.light(), TEXT, extras, snap(right - extrasEnd, scale), y - 2, tint(GREY, alpha), false);
        y += HEAD;
        for (int i = 0; i < count && i < rows * COLUMNS; i++) {
            int left = x + i % COLUMNS * (SLOT + GAP), top = y + i / COLUMNS * (SLOT + GAP);
            SmoothDraw.roundRect(left, top, SLOT, SLOT, 1, 0, Math.round(0x12 * alpha) << 24 | 0xFFFFFF);
            drawItem(preview.items.get(i), left + (SLOT - TEXTURE) / 2f, top + (SLOT - TEXTURE) / 2f, scale, alpha);
        }
        Gl.white();
    }

    private static int height(int rows) { return 2 * MARGIN + HEAD + rows * SLOT + (rows - 1) * GAP; }

    private static int tint(int rgb, float alpha) { return Math.round(255 * alpha) << 24 | rgb; }

    /**
     * Returns what else the pack has, such as "Animations \u00B7 Sounds \u00B7 Lightmap", with as many of them as fit.
     */
    private static String extras(HoverPreview preview, float room) {
        String line = "";
        String[] parts = {preview.animations ? "Animations" : null, preview.sounds ? "Sounds" : null, preview.lightmap ? "Lightmap" : null};
        for (String part : parts) {
            if (part == null) continue;
            String longer = line.isEmpty() ? T.t(part) : line + " \u00B7 " + T.t(part);
            if (SmoothDraw.width(SmoothDraw.light(), TEXT, longer) <= room) line = longer;
        }
        return line;
    }

    private static float snap(float value, int scale) { return Math.round(value * scale) / (float) scale; }

    /**
     * Draw a texture in its square at (x, y).
     */
    private static void drawItem(HoverPreview.Item item, float x, float y, int scale, float alpha) {
        if (item instanceof HoverPreview.Image) drawImage((HoverPreview.Image) item, x, y, scale, alpha);
        else if (item instanceof HoverPreview.Cycle) {
            List<HoverPreview.Image> images = ((HoverPreview.Cycle) item).images;
            drawImage(images.get((int) ((ticks - cardTick) / CYCLE % images.size())), x, y, scale, alpha);
        } else for (HoverPreview.Image image : ((HoverPreview.Layered) item).images) drawImage(image, x, y, scale, alpha);
    }

    /**
     * Draw a picture.
     *
     * <p>Blocks and items fill the square. Hearts and particles are slightly smaller, with pixels of the same size where
     * this fits.
     */
    private static void drawImage(HoverPreview.Image image, float x, float y, int scale, float alpha) {
        upload(image);
        if (image.texture == null) return;
        int square = TEXTURE * scale, w = square, h = square;
        if (image.targetWidth < 12) {
            int most = Math.round(square * 0.86f), big = Math.max(image.width, image.height);
            int side = big <= most ? most / big * big : most;
            if (side < most * 2 / 3) side = most;
            w = Math.round((float) side * image.width / big);
            h = Math.round((float) side * image.height / big);
        } else if (image.width != image.height) {
            int big = Math.max(image.width, image.height);
            w = Math.round((float) square * image.width / big);
            h = Math.round((float) square * image.height / big);
        }
        float px = 1f / scale;
        x = snap(x, scale) + (square - w) / 2 * px;
        y = snap(y, scale) + (square - h) / 2 * px;
        float x2 = x + w * px, y2 = y + h * px;
        Minecraft.getMinecraft().getTextureManager().bindTexture((ResourceLocation) image.texture);
        // large pictures are scaled down smoothly, and small ones keep their square pixels
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        Gl.beginBlend(true);
        Gl.color(Math.round(255 * alpha) << 24 | 0xFFFFFF);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0, 1); GL11.glVertex2f(x, y2);
        GL11.glTexCoord2f(1, 1); GL11.glVertex2f(x2, y2);
        GL11.glTexCoord2f(1, 0); GL11.glVertex2f(x2, y);
        GL11.glTexCoord2f(0, 0); GL11.glVertex2f(x, y);
        GL11.glEnd();
        Gl.endBlend();
    }
}
