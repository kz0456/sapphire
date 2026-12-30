package dev.sapphire.warmup;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.TreeSet;

/**
 * Records the classes loaded by the game, so that the next start can load them on a background thread at the main menu
 * instead of on first use in a world.
 *
 * <p>{@code ClassWarmer} of hcfopt reads the same file. The list combines the warm-up run and every normal session, and is
 * written when the JVM shuts down. It has one dotted runtime class name per line. Mixin classes, lambdas and generated
 * classes are left out, as they must never be loaded directly.
 */
public final class ClassRecorder {
    static final int LIMIT = 40000;

    private ClassRecorder() {
    }

    /**
     * Returns the folder given by {@code sapphire.cacheRoot}, which is the player's game folder during the launcher's
     * warm-up run, or this game folder.
     */
    public static File cacheRoot(File gameDir) {
        String root = System.getProperty("sapphire.cacheRoot");
        return root != null && !root.trim().isEmpty() ? new File(root) : gameDir;
    }

    public static File listFile(File gameDir) {
        return new File(new File(cacheRoot(gameDir), "sapphire-cache"), "classes.txt");
    }

    /**
     * Merge the loaded classes into the list.
     *
     * @return The number of names written, or -1.
     */
    public static synchronized int record(File gameDir) {
        try {
            ClassLoader loader = ClassRecorder.class.getClassLoader();
            TreeSet<String> names = new TreeSet<String>();
            File file = listFile(gameDir);
            read(file, names);
            int before = names.size();
            for (Class<?> type : loaded(loader)) {
                String name = type.getName();
                if (keep(name)) names.add(name);
            }
            if (names.size() == before && file.isFile()) return before;
            while (names.size() > LIMIT) names.pollLast();
            write(file, names);
            return names.size();
        } catch (Throwable error) {
            System.out.println("[warmup] class list not recorded: " + error);
            return -1;
        }
    }

    static boolean keep(String name) {
        return !name.contains(".mixin.") && !name.contains("$$") && !name.contains("/") && !name.startsWith("java.")
                && !name.startsWith("jdk.") && !name.startsWith("sun.") && !name.startsWith("dev.sapphire.warmup.")
                && !name.startsWith("org.spongepowered.asm.synthetic.");
    }

    @SuppressWarnings("unchecked")
    static Collection<Class<?>> loaded(ClassLoader loader) throws Throwable {
        Object value = classesOf(loader);
        for (int attempt = 0; ; attempt++) {
            try {
                if (value instanceof Map) return new ArrayList<Class<?>>(((Map<?, Class<?>>) value).values());
                synchronized (value) {
                    return new ArrayList<Class<?>>((Collection<Class<?>>) value);
                }
            } catch (java.util.ConcurrentModificationException retry) {
                if (attempt > 5) throw retry;
            }
        }
    }

    /**
     * Returns {@code ClassLoader.classes}, the list that keeps the classes of a loader alive.
     *
     * <p>Reflection hides the fields of {@link ClassLoader} since Java 12, so it is read through a private method handle
     * lookup. The runtime opens java.lang for this.
     */
    static Object classesOf(ClassLoader loader) throws Throwable {
        try {
            java.lang.invoke.MethodHandles.Lookup lookup = (java.lang.invoke.MethodHandles.Lookup) java.lang.invoke.MethodHandles.class
                    .getMethod("privateLookupIn", Class.class, java.lang.invoke.MethodHandles.Lookup.class)
                    .invoke(null, ClassLoader.class, java.lang.invoke.MethodHandles.lookup());
            return lookup.findGetter(ClassLoader.class, "classes", ArrayList.class).invokeWithArguments(loader);
        } catch (NoSuchMethodException java8) {
            Field field = ClassLoader.class.getDeclaredField("classes");
            field.setAccessible(true);
            return field.get(loader);
        }
    }

    static void read(File file, Collection<String> names) {
        if (!file.isFile()) return;
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
            try {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#") && keep(line)) names.add(line);
                }
            } finally {
                reader.close();
            }
        } catch (Exception ignored) {
            // a damaged list is created again from what this session loaded
        }
    }

    static void write(File file, Collection<String> names) throws Exception {
        File dir = file.getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("cannot create " + dir);
        File next = new File(dir, file.getName() + ".next");
        Writer out = new OutputStreamWriter(new FileOutputStream(next), StandardCharsets.UTF_8);
        try {
            out.write("# Classes this Sapphire install has loaded; preloaded at the main menu. Safe to delete.\n");
            for (String name : names) out.write(name + "\n");
        } finally {
            out.close();
        }
        java.nio.file.Files.move(next.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    }
}
