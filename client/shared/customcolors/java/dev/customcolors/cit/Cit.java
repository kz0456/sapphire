package dev.customcolors.cit;

import dev.customcolors.CustomColorsMod;
import dev.customcolors.Switches;
import dev.customcolors.pack.OwnTextures;
import dev.customcolors.pack.PackAccess;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.SortedSet;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

/**
 * Gives items and worn armor another look by name, enchantment, damage or other data, using the {@code cit/} rules of
 * the selected packs.
 *
 * <p>The rules are read again whenever the item atlas is created. Must be used from the render thread.
 */
public final class Cit {
    /**
     * The client ticks so far and how often the rules were read, which show whether an answer is outdated.
     */
    public static int ticks;
    static int loads;

    /**
     * The rules by item with the best first, or null if no selected pack has any.
     */
    private static Map<Item, CitLook[]> items;
    private static Map<Item, CitLook[]> worn;
    private static int ruleCount;

    private Cit() {
    }

    public static int count() {
        return ruleCount;
    }

    /**
     * Read every rule.
     *
     * @return The names of the sprites they need in the item atlas.
     */
    public static Set<String> load() {
        loads++;
        items = null;
        worn = null;
        ruleCount = 0;
        Set<String> sprites = new LinkedHashSet<String>();
        try {
            if (Switches.customItems()) {
                read(sprites);
            }
        } catch (Throwable t) {
            items = null;
            worn = null;
            CustomColorsMod.reportOnce("custom items", t);
        }
        return sprites;
    }

    private static void read(Set<String> sprites) {
        SortedSet<String> files = PackAccess.listSelected("cit");
        List<CitRule> rules = new ArrayList<CitRule>();
        int broken = 0;
        String example = null;
        for (String path : files) {
            if (!path.endsWith(".properties") || CitPaths.name(path).startsWith("._")) {
                continue;
            }
            Properties p = PackAccess.properties(PackAccess.at(path));
            if (p == null) {
                continue;
            }
            try {
                CitRule rule = CitRule.parse(p, path);
                if (rule != null) {
                    rules.add(rule);
                }
            } catch (IllegalArgumentException e) {
                broken++;
                example = path + ": " + e.getMessage();
            }
        }
        if (rules.isEmpty() && broken == 0) {
            return;
        }
        Collections.sort(rules);
        Map<Item, List<CitLook>> byItem = new IdentityHashMap<Item, List<CitLook>>();
        Map<Item, List<CitLook>> byWorn = new IdentityHashMap<Item, List<CitLook>>();
        for (CitRule rule : rules) {
            CitLook look = new CitLook(rule);
            String fault = fill(look, files, sprites);
            if (fault != null) {
                broken++;
                example = rule.path + ": " + fault;
            }
            if (look.isEmpty()) {
                continue;
            }
            boolean used = false;
            for (String name : rule.items) {
                Item item = item(name);
                if (item == null) {
                    continue;
                }
                Map<Item, List<CitLook>> target = rule.armor ? byWorn : byItem;
                List<CitLook> list = target.get(item);
                if (list == null) {
                    target.put(item, list = new ArrayList<CitLook>());
                }
                list.add(look);
                used = true;
            }
            if (used) {
                ruleCount++;
            }
        }
        items = arrays(byItem);
        worn = arrays(byWorn);
        CustomColorsMod.LOG.info("customcolors: {} custom item rules, {} pictures", ruleCount, sprites.size());
        if (broken > 0) {
            CustomColorsMod.LOG.warn("customcolors: {} custom item rules have faults, e.g. {}", broken, example);
        }
    }

    /**
     * Find the files a rule names.
     *
     * @return What is wrong with it, or null.
     */
    private static String fill(CitLook look, Set<String> files, Set<String> sprites) {
        CitRule rule = look.rule;
        String fault = null;
        if (rule.texture != null) {
            if (!exists(rule.texture, files)) {
                fault = rule.texture + " is missing";
            } else if (rule.armor) {
                look.worn = armorTexture(rule.texture);
            } else {
                look.sprite = CitPaths.sprite(rule.texture);
                sprites.add(look.sprite);
            }
        }
        for (Map.Entry<String, String> one : rule.textures.entrySet()) {
            if (!exists(one.getValue(), files)) {
                fault = one.getValue() + " is missing";
            } else if (rule.armor) {
                look.wornBy.put(one.getKey(), armorTexture(one.getValue()));
            } else {
                String sprite = CitPaths.sprite(one.getValue());
                look.sprites.put(one.getKey(), sprite);
                sprites.add(sprite);
            }
        }
        if (!rule.armor) {
            try {
                if (rule.model != null) {
                    look.model = CitModel.load(rule.model);
                    sprites.addAll(look.model.sprites());
                }
                for (Map.Entry<String, String> one : rule.models.entrySet()) {
                    CitModel model = CitModel.load(one.getValue());
                    look.models.put(one.getKey(), model);
                    sprites.addAll(model.sprites());
                }
            } catch (RuntimeException e) {
                fault = e.getMessage();
            }
        }
        return fault;
    }

    private static boolean exists(String file, Set<String> files) {
        return files.contains(file) || PackAccess.exists(PackAccess.at(file));
    }

    private static ResourceLocation armorTexture(String file) {
        ResourceLocation loc = PackAccess.at(file);
        OwnTextures.note(loc);
        return loc;
    }

    private static Item item(String name) {
        try {
            return Item.getItemById(Integer.parseInt(name));
        } catch (NumberFormatException e) {
            return CitGame.item(name.startsWith("minecraft:") ? name : "minecraft:" + name);
        }
    }

    private static Map<Item, CitLook[]> arrays(Map<Item, List<CitLook>> lists) {
        if (lists.isEmpty()) {
            return null;
        }
        Map<Item, CitLook[]> out = new IdentityHashMap<Item, CitLook[]>();
        for (Map.Entry<Item, List<CitLook>> entry : lists.entrySet()) {
            out.put(entry.getKey(), entry.getValue().toArray(new CitLook[0]));
        }
        return out;
    }

    /**
     * Returns the look of the item itself, or null for the game's own.
     */
    public static CitLook item(ItemStack stack) {
        if (items == null || stack == null || !items.containsKey(stack.getItem())) {
            return null;
        }
        return match(stack).item;
    }

    /**
     * Returns the texture to wear instead of {@code vanilla}.
     */
    public static ResourceLocation worn(ItemStack stack, ResourceLocation vanilla) {
        if (worn == null || stack == null || vanilla == null || !worn.containsKey(stack.getItem())) {
            return vanilla;
        }
        try {
            CitLook look = match(stack).worn;
            return look == null ? vanilla : look.wornFor(vanilla);
        } catch (Throwable t) {
            CustomColorsMod.reportOnce("custom armour", t);
            return vanilla;
        }
    }

    private static CitMatch match(ItemStack stack) {
        CitMemo memo = (CitMemo) (Object) stack;
        CitMatch match = memo.customcolors$match();
        if (match == null) {
            memo.customcolors$match(match = new CitMatch());
        } else if (match.stillFits(stack)) {
            return match;
        }
        CitStack facts = new CitStack(stack);
        match.item = best(items, stack, facts);
        match.worn = best(worn, stack, facts);
        match.remember(stack);
        return match;
    }

    private static CitLook best(Map<Item, CitLook[]> rules, ItemStack stack, CitFacts facts) {
        CitLook[] looks = rules == null ? null : rules.get(stack.getItem());
        if (looks != null) {
            for (CitLook look : looks) {
                if (look.rule.matches(facts)) {
                    return look;
                }
            }
        }
        return null;
    }
}
