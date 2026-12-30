package dev.motionblur;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads and writes config/motionblur.json without a JSON library.
 */
public final class MotionBlurConfig {
    private MotionBlurConfig() { }

    public static final class Data {
        public boolean enabled;
        public int level = 5;
        public boolean blurMenus = true;
        public int frameSkip = 1;
        public int toggleKey;
        public int type = MotionBlurSettings.PHOSPHOR;
        public int unityStrength = 3;
        public int samples = 8;
        public boolean blurHand = true;
        public boolean smoothSwings = true;
        public boolean smoothFov = true;
        public boolean smoothHandSway = true;
        public boolean handOnly;

        /**
         * See {@link AlphaMath#DEFAULT_REFERENCE_FPS}, where 0 is {@link AlphaMath#UNSCALED}. Can only be set in the
         * file.
         */
        public int referenceFps = AlphaMath.UNSCALED;

        public void sanitize() {
            level = AlphaMath.clamp(level, 0, 10);
            frameSkip = AlphaMath.clamp(frameSkip, 1, 10);
            if (toggleKey < 0) toggleKey = 0;
            type = AlphaMath.clamp(type, MotionBlurSettings.PHOSPHOR, MotionBlurSettings.HYBRID);
            unityStrength = AlphaMath.clamp(unityStrength, 1, 10);
            samples = AlphaMath.clamp(samples, 4, 32);
            referenceFps = AlphaMath.configuredReference(referenceFps);
        }
    }

    public static Data load(File file) throws Exception {
        Data data = new Data();
        if (!file.isFile()) return data;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        try (FileInputStream in = new FileInputStream(file)) {
            for (int read; (read = in.read(buffer)) >= 0;) bytes.write(buffer, 0, read);
        }
        String json = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        data.enabled = readBoolean(json, "enabled", data.enabled);
        data.level = readInt(json, "level", data.level);
        data.blurMenus = readBoolean(json, "blurMenus", data.blurMenus);
        data.frameSkip = readInt(json, "frameSkip", data.frameSkip);
        data.toggleKey = readInt(json, "toggleKey", data.toggleKey);
        data.type = readInt(json, "type", data.type);
        data.unityStrength = readInt(json, "unityStrength", data.unityStrength);
        data.samples = readInt(json, "samples", data.samples);
        data.blurHand = readBoolean(json, "blurHand", data.blurHand);
        data.smoothSwings = readBoolean(json, "smoothSwings", data.smoothSwings);
        data.smoothFov = readBoolean(json, "smoothFov", data.smoothFov);
        data.smoothHandSway = readBoolean(json, "smoothHandSway", data.smoothHandSway);
        data.handOnly = readBoolean(json, "handOnly", data.handOnly);
        data.referenceFps = readInt(json, "referenceFps", AlphaMath.DEFAULT_REFERENCE_FPS);
        data.sanitize();
        return data;
    }

    public static void save(File file, Data data) throws Exception {
        data.sanitize();
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new java.io.IOException("Could not create " + parent);
        }
        String json = "{\n"
            + "  \"enabled\": " + data.enabled + ",\n"
            + "  \"level\": " + data.level + ",\n"
            + "  \"blurMenus\": " + data.blurMenus + ",\n"
            + "  \"frameSkip\": " + data.frameSkip + ",\n"
            + "  \"toggleKey\": " + data.toggleKey + ",\n"
            + "  \"type\": " + data.type + ",\n"
            + "  \"unityStrength\": " + data.unityStrength + ",\n"
            + "  \"samples\": " + data.samples + ",\n"
            + "  \"blurHand\": " + data.blurHand + ",\n"
            + "  \"smoothSwings\": " + data.smoothSwings + ",\n"
            + "  \"smoothFov\": " + data.smoothFov + ",\n"
            + "  \"smoothHandSway\": " + data.smoothHandSway + ",\n"
            + "  \"handOnly\": " + data.handOnly + ",\n"
            + "  \"referenceFps\": " + data.referenceFps + "\n"
            + "}\n";
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static boolean readBoolean(String json, String key, boolean fallback) {
        Matcher match = pattern(key, "(true|false)").matcher(json);
        return match.find() ? Boolean.parseBoolean(match.group(1)) : fallback;
    }

    private static int readInt(String json, String key, int fallback) {
        Matcher match = pattern(key, "(-?\\d+)").matcher(json);
        if (!match.find()) return fallback;
        try { return Integer.parseInt(match.group(1)); }
        catch (NumberFormatException ignored) { return fallback; }
    }

    private static Pattern pattern(String key, String value) {
        return Pattern.compile("\\\"" + Pattern.quote(key) + "\\\"\\s*:\\s*" + value, Pattern.CASE_INSENSITIVE);
    }
}
