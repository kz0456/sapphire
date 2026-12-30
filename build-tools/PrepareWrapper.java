import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLConnection;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

final class PrepareWrapper {
    private static final Pattern DISTRIBUTION = Pattern.compile(".*/gradle-([0-9.]+)-(?:all|bin)\\.zip");
    private static final Map<String, String> CHECKSUMS = Map.of(
        "9.0.0", "76805e32c009c0cf0dd5d206bddc9fb22ea42e84db904b764f3047de095493f3",
        "9.2.0", "423cb469ccc0ecc31f0e4e1c309976198ccb734cdcbb7029d4bda0f18f57e8d9",
        "9.8.0", "238e777fcddd7e34f9708186085def2abd6e08e658505b38718d79d74c21abd5"
    );

    public static void main(String[] args) throws Exception {
        Path wrapper = Path.of(args[0]).resolve("gradle/wrapper");
        Properties properties = new Properties();
        try (InputStream source = Files.newInputStream(wrapper.resolve("gradle-wrapper.properties"))) {
            properties.load(source);
        }
        var distribution = DISTRIBUTION.matcher(properties.getProperty("distributionUrl", ""));
        if (!distribution.matches() || !CHECKSUMS.containsKey(distribution.group(1))) {
            throw new IOException("No wrapper checksum for this distribution");
        }
        String version = distribution.group(1);
        String checksum = CHECKSUMS.get(version);
        Path jar = wrapper.resolve("gradle-wrapper.jar");
        if (matches(jar, checksum)) return;

        String gradleHome = System.getProperty("gradle.user.home", System.getenv("GRADLE_USER_HOME"));
        Path cache = gradleHome == null || gradleHome.isBlank()
            ? Path.of(System.getProperty("user.home"), ".gradle") : Path.of(gradleHome);
        Path downloads = Files.createDirectories(cache.resolve("wrapper/launchers"));
        Path saved = downloads.resolve(checksum + ".jar");
        if (!matches(saved, checksum)) {
            URLConnection connection = URI.create("https://raw.githubusercontent.com/gradle/gradle/v" + version
                + "/gradle/wrapper/gradle-wrapper.jar").toURL().openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            try (InputStream input = connection.getInputStream()) {
                install(input, saved, checksum);
            }
        }
        try (InputStream input = Files.newInputStream(saved)) {
            install(input, jar, checksum);
        }
    }

    private static boolean matches(Path file, String expected) throws Exception {
        return Files.isRegularFile(file) && expected.equals(HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file))));
    }

    private static void install(InputStream input, Path target, String checksum) throws Exception {
        Path partial = Files.createTempFile(target.getParent(), "wrapper-", ".tmp");
        try {
            Files.copy(input, partial, StandardCopyOption.REPLACE_EXISTING);
            if (!matches(partial, checksum)) throw new IOException("Gradle wrapper checksum mismatch");
            try {
                try {
                    Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException error) {
                    Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException error) {
                if (!matches(target, checksum)) throw error;
            }
        } finally {
            Files.deleteIfExists(partial);
        }
    }
}
