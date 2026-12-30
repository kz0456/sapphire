package dev.hcfopt;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.DefaultResourcePack;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.DataBufferInt;
import java.awt.image.DirectColorModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * Decodes lazily loaded textures off the game thread.
 *
 * <p>Vanilla loads a {@link SimpleTexture} the first time something binds it, which can be a PNG decode and an upload in
 * the middle of a frame.
 *
 * <p>At the end of every resource reload, the textures the game can bind lazily are decoded on worker threads and
 * registered as {@code TextureManager.bindTexture} would. These are vanilla's own, the extra ones of the selected packs
 * (sky layers and random mob skins included) and every texture this install has loaded lazily in a world before.
 *
 * <p>{@link SimpleTexture#loadTexture} takes the decoded pixels. The texture object, its blur and clamp metadata and the
 * upload stay vanilla's.
 */
public final class TextureWarmer {
    private static final String[] DIRS = {
            "textures/entity/", "textures/models/", "textures/gui/", "textures/misc/", "textures/environment/",
            "textures/particle/", "textures/map/", "textures/painting/", "textures/font/"};

    /**
     * The most decoded pixels kept waiting, which stops a long learned list from filling the heap.
     */
    private static final long MAX_PIXELS = 48L << 20;

    /**
     * The time spent per frame on registering decoded textures while no world is loaded.
     */
    private static final long FRAME_BUDGET_NANOS = 3_000_000L;
    private static final String STEVE = "textures/entity/steve.png";
    private static final String LEARNED_FILE = "hcfopt-warm-textures.txt";

    /**
     * Whether to log every texture still decoded while a world is loaded, with its caller (-Dhcfopt.warmlog=true).
     */
    private static final boolean LOG_MISSES = Boolean.getBoolean("hcfopt.warmlog");

    private static final class Decoded {
        final int generation;
        final int width;
        final int height;
        final int[] pixels;

        Decoded(int generation, int width, int height, int[] pixels) {
            this.generation = generation;
            this.width = width;
            this.height = height;
            this.pixels = pixels;
        }
    }

    private static final ConcurrentHashMap<ResourceLocation, Decoded> DECODED = new ConcurrentHashMap<ResourceLocation, Decoded>();
    private static final ConcurrentLinkedQueue<ResourceLocation> READY = new ConcurrentLinkedQueue<ResourceLocation>();
    private static final Set<String> LEARNED = ConcurrentHashMap.newKeySet();
    private static volatile int generation;
    private static final java.util.concurrent.atomic.AtomicLong PENDING = new java.util.concurrent.atomic.AtomicLong();
    private static volatile boolean learnedLoaded;
    private static volatile List<String> vanillaPaths;

    private TextureWarmer() {
    }

    /**
     * Invoked on the game thread when a resource reload starts.
     *
     * <p>Drops everything decoded for the old packs.
     */
    public static void reloadStarting() {
        generation++;
        DECODED.clear();
        READY.clear();
        PENDING.set(0);
    }

    /**
     * Invoked on the game thread when a resource reload is done.
     *
     * <p>Decodes every lazily bound texture of the packs on all but one core and registers each as soon as it is decoded.
     * Whatever is not registered here (time limit, failure) stays decoded for the menu frames or the first bind.
     */
    public static void reloadFinished(TextureManager manager, Collection<?> loadedKeys) {
        if (!HcfOptMod.config().masterEnabled) return;
        final int gen = generation;
        long start = System.nanoTime();
        Set<ResourceLocation> loaded = new HashSet<ResourceLocation>();
        for (Object key : loadedKeys) {
            if (key instanceof ResourceLocation) loaded.add((ResourceLocation) key);
        }
        loadLearned();
        Set<ResourceLocation> wanted = new LinkedHashSet<ResourceLocation>();
        for (String learned : LEARNED) {
            ResourceLocation location = parse(learned);
            if (location != null) wanted.add(location);
        }
        for (String path : vanillaPaths()) wanted.add(new ResourceLocation(path));
        for (String path : packPaths()) wanted.add(new ResourceLocation(path));
        wanted.removeAll(loaded);
        for (java.util.Iterator<ResourceLocation> it = wanted.iterator(); it.hasNext(); ) {
            if (manager.getTexture(it.next()) != null) it.remove();
        }
        if (wanted.isEmpty()) return;

        final IResourceManager resources = Minecraft.getMinecraft().getResourceManager();
        int threads = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() - 1));
        ExecutorService pool = Executors.newFixedThreadPool(threads, new ThreadFactory() {
            private int n;

            @Override
            public synchronized Thread newThread(Runnable task) {
                Thread thread = new Thread(task, "Sapphire texture decode #" + ++n);
                thread.setDaemon(true);
                return thread;
            }
        });
        CompletionService<ResourceLocation> done = new ExecutorCompletionService<ResourceLocation>(pool);
        int submitted = 0;
        for (final ResourceLocation location : wanted) {
            done.submit(new Callable<ResourceLocation>() {
                @Override
                public ResourceLocation call() {
                    if (gen != generation || PENDING.get() > MAX_PIXELS) return null;
                    Decoded decoded = decode(gen, resources, location);
                    if (decoded == null || gen != generation) return null;
                    DECODED.put(location, decoded);
                    PENDING.addAndGet(decoded.pixels.length);
                    return location;
                }
            });
            submitted++;
        }
        int registered = 0;
        long pixels = 0;
        long deadline = start + 60_000_000_000L;
        try {
            for (int i = 0; i < submitted; i++) {
                long left = deadline - System.nanoTime();
                Future<ResourceLocation> next = left > 0 ? done.poll(left, TimeUnit.NANOSECONDS) : null;
                if (next == null) {
                    HcfOptMod.LOG.warn("Texture warmer stopped waiting after 60 s; the rest load when first used");
                    break;
                }
                ResourceLocation location = next.get();
                if (location == null) continue;
                Decoded decoded = DECODED.get(location);
                if (decoded == null || manager.getTexture(location) != null) continue;
                pixels += decoded.pixels.length;
                if (register(manager, location)) registered++;
            }
        } catch (Throwable t) {
            HcfOptMod.problemOnce("texture warmer", t);
        } finally {
            pool.shutdown();
        }
        // anything decoded late is picked up by the menu frames
        for (ResourceLocation location : DECODED.keySet()) {
            if (manager.getTexture(location) == null) READY.add(location);
        }
        HcfOptMod.LOG.info("Texture warmer loaded {} of {} lazily bound textures ({} MB) in {} ms on {} threads",
                registered, submitted, pixels * 4 >> 20, (System.nanoTime() - start) / 1_000_000L, threads);
    }

    /**
     * Decodes and registers every lazily bound texture of the current packs that is not loaded yet.
     *
     * <p>Used by the warm-up run, and must be called on the game thread.
     */
    public static void preloadAllTextures() {
        Minecraft mc = Minecraft.getMinecraft();
        reloadFinished(mc.getTextureManager(), java.util.Collections.emptyList());
    }

    /**
     * Registers a texture the way TextureManager.bindTexture does for one it has not seen yet.
     */
    private static boolean register(TextureManager manager, ResourceLocation location) {
        try {
            return manager.loadTexture(location, new SimpleTexture(location));
        } catch (Throwable t) {
            // the game would meet the same failure on first bind, so it is left to that path
            DECODED.remove(location);
            HcfOptMod.problemOnce("texture warmer register " + location, t);
            return false;
        }
    }
    private static Decoded decode(int gen, IResourceManager resources, ResourceLocation location) {
        InputStream in = null;
        try {
            in = resources.getResource(location).getInputStream();
            BufferedImage image = ImageIO.read(in);
            if (image == null) return null;
            return new Decoded(gen, image.getWidth(), image.getHeight(), TexturePixels.argb(image));
        } catch (Throwable t) {
            // missing in every pack or unreadable, which the game thread will find out the vanilla way
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * Returns the decoded image for {@code location}, or null to let vanilla decode it.
     *
     * <p>The pixels are handed over once, apart from the default skin, which every new skin uploads as its placeholder.
     */
    public static BufferedImage take(ResourceLocation location) {
        BufferedImage image = take0(location);
        if (image == null && LOG_MISSES && location != null && Minecraft.getMinecraft().theWorld != null) {
            HcfOptMod.LOG.info("[warmlog] decoded in a world: {}", location, new Throwable("where"));
        }
        return image;
    }

    private static BufferedImage take0(ResourceLocation location) {
        if (location == null) return null;
        Decoded decoded = STEVE.equals(location.getResourcePath()) && "minecraft".equals(location.getResourceDomain())
                ? DECODED.get(location) : DECODED.remove(location);
        if (decoded == null) return null;
        if (decoded.generation != generation) {
            DECODED.remove(location);
            return null;
        }
        if (decoded.pixels.length > 0 && !STEVE.equals(location.getResourcePath())) PENDING.addAndGet(-decoded.pixels.length);
        return wrap(decoded);
    }

    private static BufferedImage wrap(Decoded decoded) {
        DirectColorModel model = (DirectColorModel) ColorModel.getRGBdefault();
        WritableRaster raster = Raster.createPackedRaster(new DataBufferInt(decoded.pixels, decoded.pixels.length),
                decoded.width, decoded.height, decoded.width, model.getMasks(), null);
        return new BufferedImage(model, raster, false, null);
    }

    /**
     * Registers decoded textures for a few milliseconds while no world is loaded.
     *
     * <p>Invoked on the game thread at the start of a frame.
     */
    public static void frame(Minecraft mc) {
        if (READY.isEmpty() || mc.theWorld != null) return;
        TextureManager manager = mc.getTextureManager();
        if (manager == null) return;
        long end = System.nanoTime() + FRAME_BUDGET_NANOS;
        ResourceLocation location;
        while ((location = READY.poll()) != null) {
            if (DECODED.containsKey(location) && manager.getTexture(location) == null) register(manager, location);
            if (System.nanoTime() > end) break;
        }
    }

    /**
     * Remembers a texture that bindTexture is about to create lazily for the next sessions.
     *
     * <p>Invoked on the game thread.
     */
    public static void noteLazy(Minecraft mc, ResourceLocation location) {
        if (mc.theWorld == null || location == null) return;
        String key = location.toString();
        if (LEARNED.contains(key) || !learnedLoaded) return;
        if ("minecraft".equals(location.getResourceDomain()) && covered(location.getResourcePath())) return;
        if (LEARNED.add(key)) saveLearnedAsync(mc.mcDataDir);
    }

    private static boolean covered(String path) {
        for (String dir : DIRS) {
            if (path.startsWith(dir)) return true;
        }
        return false;
    }

    private static ResourceLocation parse(String text) {
        text = text.trim();
        if (text.isEmpty() || text.startsWith("#")) return null;
        return new ResourceLocation(text);
    }

    private static void loadLearned() {
        if (learnedLoaded) return;
        try {
            File file = learnedFile(Minecraft.getMinecraft().mcDataDir);
            if (file.isFile()) {
                for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                    if (parse(line) != null) LEARNED.add(line.trim());
                }
            }
        } catch (Throwable t) {
            HcfOptMod.problemOnce("texture warmer list", t);
        }
        learnedLoaded = true;
    }

    private static File learnedFile(File gameDir) {
        return new File(new File(gameDir, "config"), LEARNED_FILE);
    }

    private static void saveLearnedAsync(final File gameDir) {
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                synchronized (LEARNED_FILE) {
                    try {
                        File file = learnedFile(gameDir);
                        file.getParentFile().mkdirs();
                        List<String> lines = new ArrayList<String>(LEARNED);
                        java.util.Collections.sort(lines);
                        File tmp = new File(file.getPath() + ".tmp");
                        Writer out = new OutputStreamWriter(Files.newOutputStream(tmp.toPath()), StandardCharsets.UTF_8);
                        try {
                            out.write("# textures Sapphire loaded lazily in a world; decoded early after each resource reload\n");
                            for (String line : lines) out.write(line + "\n");
                        } finally {
                            out.close();
                        }
                        Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    } catch (Throwable t) {
                        HcfOptMod.problemOnce("texture warmer save", t);
                    }
                }
            }
        }, "Sapphire texture list");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * The folders of textures that only packs have: custom sky layers and random mob skins.
     */
    private static final String[] PACK_DIRS = {"mcpatcher/sky/", "mcpatcher/mob/", "optifine/sky/", "optifine/mob/", "optifine/random/"};

    /**
     * Returns the lazily bound texture paths of the selected packs ("textures/...", "mcpatcher/sky/..."), read from
     * their files.
     */
    private static List<String> packPaths() {
        List<String> paths = new ArrayList<String>();
        try {
            for (Object entry : Minecraft.getMinecraft().getResourcePackRepository().getRepositoryEntries()) {
                Object pack = ((net.minecraft.client.resources.ResourcePackRepository$Entry) entry).getResourcePack();
                if (!(pack instanceof dev.hcfopt.mixin.ResourcePackFileAccess)) continue;
                File file = ((dev.hcfopt.mixin.ResourcePackFileAccess) pack).hcfopt$file();
                if (file == null) continue;
                if (file.isDirectory()) {
                    File root = new File(file, "assets/minecraft");
                    walk(root, root, paths);
                } else if (file.isFile()) {
                    java.util.zip.ZipFile zip = new java.util.zip.ZipFile(file);
                    try {
                        for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
                            String name = e.nextElement().getName();
                            int at = name.indexOf("assets/minecraft/");
                            if (at < 0 || !name.endsWith(".png")) continue;
                            String path = name.substring(at + "assets/minecraft/".length());
                            if (packCovered(path)) paths.add(path);
                        }
                    } finally {
                        zip.close();
                    }
                }
            }
        } catch (Throwable t) {
            HcfOptMod.problemOnce("texture warmer pack paths", t);
        }
        return paths;
    }

    private static void walk(File root, File dir, List<String> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) {
                walk(root, file, out);
            } else if (file.getName().endsWith(".png")) {
                String path = root.toURI().relativize(file.toURI()).getPath();
                if (packCovered(path)) out.add(path);
            }
        }
    }

    private static boolean packCovered(String path) {
        if (!path.equals(path.toLowerCase(java.util.Locale.ROOT))) return false;
        if (covered(path)) return true;
        for (String dir : PACK_DIRS) {
            if (path.startsWith(dir)) return true;
        }
        return false;
    }

    /**
     * Returns vanilla's lazily bound texture paths ("textures/..."), read once from the jar that serves the default
     * pack.
     */
    private static List<String> vanillaPaths() {
        List<String> paths = vanillaPaths;
        if (paths != null) return paths;
        paths = new ArrayList<String>();
        try {
            URL url = DefaultResourcePack.class.getResource("/assets/minecraft/textures/gui/widgets.png");
            if (url != null && "jar".equals(url.getProtocol())) {
                JarURLConnection connection = (JarURLConnection) url.openConnection();
                connection.setUseCaches(false);
                JarFile jar = new JarFile(new File(connection.getJarFileURL().toURI()));
                try {
                    for (Enumeration<? extends ZipEntry> e = jar.entries(); e.hasMoreElements(); ) {
                        String name = e.nextElement().getName();
                        if (!name.startsWith("assets/minecraft/") || !name.endsWith(".png")) continue;
                        String path = name.substring("assets/minecraft/".length());
                        if (covered(path)) paths.add(path);
                    }
                } finally {
                    jar.close();
                }
            }
        } catch (Throwable t) {
            HcfOptMod.problemOnce("texture warmer paths", t);
        }
        vanillaPaths = paths;
        return paths;
    }
}
