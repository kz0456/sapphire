package dev.customcolors.cit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * A custom item file, with the stacks it applies to and the pictures it gives them.
 */
public final class CitRule implements Comparable<CitRule> {
    /**
     * The names of enchantments a rule can use instead of the numbers of this version.
     */
    private static final String[] ENCHANTMENTS = {
        "0:protection", "1:fire_protection", "2:feather_falling", "3:blast_protection", "4:projectile_protection",
        "5:respiration", "6:aqua_affinity", "7:thorns", "8:depth_strider", "16:sharpness", "17:smite",
        "18:bane_of_arthropods", "19:knockback", "20:fire_aspect", "21:looting", "32:efficiency", "33:silk_touch",
        "34:unbreaking", "35:fortune", "48:power", "49:punch", "50:flame", "51:infinity", "61:luck_of_the_sea", "62:lure"};

    public final String path;

    /**
     * Whether this is for worn armor rather than the item itself.
     */
    public final boolean armor;

    /**
     * The names or numbers of the items, as written.
     */
    public final String[] items;
    public final int weight;

    /**
     * The image file for everything that is not in {@link #textures}, or null.
     */
    public final String texture;

    /**
     * The image files by the name of the picture they replace, such as {@code bow_pulling_0}.
     */
    public final Map<String, String> textures = new LinkedHashMap<String, String>();
    public final String model;
    public final Map<String, String> models = new LinkedHashMap<String, String>();

    private final CitRanges damage;
    private final boolean damagePercent;
    private final int damageMask;
    private final CitRanges stackSize;
    private final CitRanges enchantments;
    private final CitRanges levels;
    private final List<String[]> nbtPaths = new ArrayList<String[]>();
    private final List<CitValue> nbtValues = new ArrayList<CitValue>();

    private CitRule(Properties p, String path, boolean armor) {
        this.path = path;
        this.armor = armor;
        String names = first(p, "items", "matchItems");
        this.items = (names == null ? CitPaths.name(path) : names.trim()).split("[\\s,]+");
        this.weight = integer(p, "weight", 0);
        String wear = p.getProperty("damage");
        this.damagePercent = wear != null && wear.indexOf('%') >= 0;
        this.damage = CitRanges.parse(wear == null ? null : wear.replace("%", ""));
        this.damageMask = integer(p, "damageMask", -1);
        this.stackSize = CitRanges.parse(p.getProperty("stackSize"));
        this.enchantments = CitRanges.parse(numbers(first(p, "enchantmentIDs", "enchantments")));
        this.levels = CitRanges.parse(p.getProperty("enchantmentLevels"));
        String mainTexture = first(p, "texture", "tile", "source");
        this.model = p.getProperty("model") == null ? null : CitPaths.model(p.getProperty("model"), path);
        for (String key : p.stringPropertyNames()) {
            String value = p.getProperty(key);
            if (key.startsWith("texture.")) {
                textures.put(CitPaths.name(key.substring(8)), CitPaths.texture(value, path));
            } else if (key.startsWith("model.")) {
                models.put(CitPaths.name(key.substring(6)), CitPaths.model(value, path));
            } else if (key.startsWith("nbt.")) {
                nbtPaths.add(key.substring(4).split("\\."));
                nbtValues.add(CitValue.parse(value));
            }
        }
        if (mainTexture == null && textures.isEmpty() && model == null && models.isEmpty()) {
            mainTexture = CitPaths.name(path);
        }
        this.texture = mainTexture == null ? null : CitPaths.texture(mainTexture, path);
    }

    /**
     * Read a rule.
     *
     * <p>Returns null if the file is not for items or armor, as packs also keep enchantment glints and texture animations
     * in this folder. Throws an {@link IllegalArgumentException} if a value makes no sense.
     */
    public static CitRule parse(Properties p, String path) {
        String type = p.getProperty("type", "item").trim();
        if (!("item".equals(type) || "armor".equals(type)) || p.getProperty("from") != null && p.getProperty("to") != null) {
            return null;
        }
        return new CitRule(p, path, "armor".equals(type));
    }

    public boolean matches(CitFacts stack) {
        if (stackSize != null && !stackSize.has(stack.stackSize())) {
            return false;
        }
        if (damage != null) {
            int worn = stack.damage() & damageMask;
            if (damagePercent) {
                int max = stack.maxDamage();
                if (max <= 0) {
                    return false;
                }
                worn = (int) (worn * 100L / max);
            }
            if (!damage.has(worn)) {
                return false;
            }
        }
        if ((enchantments != null || levels != null) && !enchanted(stack.enchantments())) {
            return false;
        }
        for (int i = 0; i < nbtPaths.size(); i++) {
            if (!nbtValues.get(i).matches(stack.nbt(nbtPaths.get(i)))) {
                return false;
            }
        }
        return true;
    }

    private boolean enchanted(int[][] on) {
        for (int[] one : on) {
            if ((enchantments == null || enchantments.has(one[0])) && (levels == null || levels.has(one[1]))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sorts rules by weight with the heaviest first, and then by file name.
     */
    @Override
    public int compareTo(CitRule other) {
        if (weight != other.weight) {
            return weight > other.weight ? -1 : 1;
        }
        return path.compareTo(other.path);
    }

    private static String first(Properties p, String... keys) {
        for (String key : keys) {
            String value = p.getProperty(key);
            if (value != null && !value.trim().isEmpty()) {
                return value;
            }
        }
        return null;
    }

    private static int integer(Properties p, String key, int otherwise) {
        String value = p.getProperty(key);
        try {
            return value == null ? otherwise : Integer.decode(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " is not a number: " + value);
        }
    }

    private static String numbers(String enchantments) {
        if (enchantments == null) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        for (String part : enchantments.trim().split("[\\s,]+")) {
            String name = part.startsWith("minecraft:") ? part.substring(10) : part;
            for (String known : ENCHANTMENTS) {
                if (known.endsWith(":" + name)) {
                    name = known.substring(0, known.indexOf(':'));
                }
            }
            out.append(name).append(' ');
        }
        return out.toString();
    }
}
