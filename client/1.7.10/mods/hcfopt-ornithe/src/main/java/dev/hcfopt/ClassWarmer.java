package dev.hcfopt;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Loads the classes a world, a fight, entities, particles, GUIs and packets need on a background thread while the main
 * menu is up.
 *
 * <p>Fabric's class loader reads, transforms and defines every game class on first use, which otherwise happens on the
 * game thread while joining a server or in the first ticks of a fight.
 *
 * <p>The built-in list is {@code warm-classes.txt}, followed by {@code <cache root>/sapphire-cache/classes.txt} from
 * Sapphire's warm-up run (one class name per line, {@code #} for comments). The cache root is
 * {@code -Dsapphire.cacheRoot}, or the game directory by default.
 *
 * <p>No static initializer runs, so nothing happens earlier than it would without this.
 */
public final class ClassWarmer {
    private static volatile boolean started;

    private ClassWarmer() {
    }

    /**
     * The path of the shared class list under the game directory.
     */
    public static final String CACHE_LIST = "sapphire-cache/classes.txt";

    public static void start(final java.io.File gameDir) {
        if (started || !HcfOptMod.config().masterEnabled) return;
        started = true;
        final ClassLoader loader = ClassWarmer.class.getClassLoader();
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                warm(loader, gameDir);
            }
        }, "Sapphire class warmer");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        thread.start();
    }

    private static void warm(ClassLoader loader, java.io.File gameDir) {
        long start = System.nanoTime();
        java.util.Set<String> names = new java.util.LinkedHashSet<String>();
        try {
            read(ClassWarmer.class.getResourceAsStream("/assets/hcfopt/warm-classes.txt"), names);
            // -Dsapphire.cacheRoot, or the game directory
            String root = System.getProperty("sapphire.cacheRoot");
            java.io.File base = root != null && !root.isEmpty() ? new java.io.File(root) : gameDir;
            java.io.File shared = base == null ? null : new java.io.File(base, CACHE_LIST);
            if (shared != null && shared.isFile()) read(new java.io.FileInputStream(shared), names);
        } catch (Throwable t) {
            HcfOptMod.problemOnce("class warmer list", t);
        }
        int loaded = 0;
        int missing = 0;
        for (String name : names) {
            try {
                Class.forName(name, false, loader);
                loaded++;
            } catch (Throwable t) {
                // not in this install, such as a renamed class or one of another mod set
                missing++;
            }
        }
        HcfOptMod.LOG.info("Class warmer loaded {} classes ({} not present) in {} ms", loaded, missing,
                (System.nanoTime() - start) / 1_000_000L);
    }

    private static void read(InputStream in, java.util.Set<String> names) throws java.io.IOException {
        if (in == null) return;
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                // mixin classes must never be loaded directly
                if (!line.isEmpty() && !line.startsWith("#") && !line.contains(".mixin.") && !line.contains("$$")) names.add(line);
            }
        } finally {
            reader.close();
        }
    }
}