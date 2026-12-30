package dev.fastpacks.pack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ZipMetadata {
    public static final String NAME = "pack.mcmeta";
    private static final int MAX_REPAIR_SIZE = 1024 * 1024;
    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    private ZipMetadata() { }

    public static InputStream open(ZipFile zip, ZipEntry entry) throws IOException {
        long size = entry.getSize();
        if (size < 0 || size > MAX_REPAIR_SIZE) return zip.getInputStream(entry);

        byte[] bytes;
        try (InputStream input = zip.getInputStream(entry); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > MAX_REPAIR_SIZE) throw new IOException("Oversized pack.mcmeta");
                output.write(buffer, 0, count);
            }
            bytes = output.toByteArray();
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException legacyEncoding) {
            // some older pack editors write the section sign in Windows-1252
            text = new String(bytes, WINDOWS_1252);
        }
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        return new ByteArrayInputStream(repairStringEscapes(text).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Returns the pack_format in pack.mcmeta, or -1 if there is none.
     */
    public static int packFormat(File pack) {
        try {
            if (pack.isDirectory()) {
                try (InputStream in = new FileInputStream(new File(pack, NAME))) { return packFormat(in); }
            }
            try (ZipFile zip = new ZipFile(pack)) {
                ZipEntry entry = zip.getEntry(NAME);
                if (entry == null) entry = zip.getEntry(WrappedZips.findRoot(zip.entries()) + NAME);
                return entry == null ? -1 : packFormat(open(zip, entry));
            }
        } catch (Exception unreadable) {
            return -1;
        }
    }

    private static int packFormat(InputStream in) {
        JsonObject pack = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("pack");
        return pack != null && pack.has("pack_format") ? pack.get("pack_format").getAsInt() : -1;
    }

    private static String repairStringEscapes(String text) {
        StringBuilder result = new StringBuilder(text.length());
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') quoted = !quoted;
            if (quoted && c == '\\' && i + 1 < text.length()) {
                char escaped = text.charAt(++i);
                if (escaped != ' ' && escaped != '!') {
                    result.append(c);
                    // keep literal backslashes for old escapes that mean nothing in JSON
                    if ("\"\\/bfnrtu".indexOf(escaped) < 0) result.append(c);
                }
                c = escaped;
            }
            result.append(c);
        }
        return result.toString();
    }
}
