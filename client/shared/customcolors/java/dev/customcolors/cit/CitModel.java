package dev.customcolors.cit;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.customcolors.pack.PackAccess;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The model file of a custom item rule with its parents, where every texture name is already an atlas name.
 */
public final class CitModel {
    public static final String FLAT = "builtin/generated";

    /**
     * The parent of models drawn by the game itself, such as skulls and chests. The model only says how they are held.
     */
    public static final String GAME_DRAWN = "builtin/entity";
    private static final int MOST_PARENTS = 16;

    /**
     * The file itself, followed by its parents.
     */
    public final List<JsonObject> chain = new ArrayList<JsonObject>();

    /**
     * One of {@link #FLAT} and {@link #GAME_DRAWN}, or null for a model with its own shapes.
     */
    public final String root;
    private final Map<String, String> textures = new LinkedHashMap<String, String>();

    private CitModel(String file) {
        String builtin = null;
        String next = file;
        while (next != null) {
            if (next.startsWith("builtin/")) {
                builtin = next;
                break;
            }
            String text = PackAccess.text(PackAccess.at(next));
            if (text == null) {
                // 1.7.10 has none of the game's own item models, which are all flat pictures
                if (chain.isEmpty() || !next.startsWith("models/item/")) {
                    throw new IllegalArgumentException("model " + next + " is missing");
                }
                builtin = FLAT;
                break;
            }
            JsonObject json = new JsonParser().parse(text).getAsJsonObject();
            next = read(json, next);
            chain.add(json);
            if (chain.size() > MOST_PARENTS) {
                throw new IllegalArgumentException("model " + file + " has a loop of parents");
            }
        }
        root = builtin;
    }

    public static CitModel load(String file) {
        return new CitModel(file);
    }

    /**
     * Rewrite the texture names in place.
     *
     * @return The file of the parent.
     */
    private String read(JsonObject json, String file) {
        if (json.has("textures")) {
            JsonObject placed = new JsonObject();
            for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("textures").entrySet()) {
                String name = CitPaths.modelSprite(entry.getValue().getAsString(), file);
                placed.addProperty(entry.getKey(), name);
                if (!textures.containsKey(entry.getKey())) {
                    textures.put(entry.getKey(), name);
                }
            }
            json.add("textures", placed);
        }
        return json.has("parent") ? CitPaths.parent(json.get("parent").getAsString(), file) : null;
    }

    /**
     * Returns the atlas names of the pictures a flat model places on top of each other.
     */
    public List<String> layers() {
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < 5; i++) {
            String name = texture("layer" + i);
            if (name == null) {
                break;
            }
            out.add(name);
        }
        return out;
    }

    private String texture(String key) {
        String name = textures.get(key);
        for (int i = 0; i < MOST_PARENTS && name != null && name.startsWith("#"); i++) {
            name = textures.get(name.substring(1));
        }
        return name;
    }

    public List<String> sprites() {
        List<String> out = new ArrayList<String>();
        for (String name : textures.values()) {
            if (!name.startsWith("#")) {
                out.add(name);
            }
        }
        return out;
    }
}
