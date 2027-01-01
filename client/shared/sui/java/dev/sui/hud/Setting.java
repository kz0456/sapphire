package dev.sui.hud;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import dev.sui.server.ServerRulesBridge;

/**
 * A typed value that can be reset, shared by the HUD, config and menu.
 */
public abstract class Setting<T> {
    private final String name;
    protected String tooltipText;
    private T defaultValue;
    private T value;
    private Supplier<T> serverOverride;
    private long overrideVersion = Long.MIN_VALUE;
    private T overrideValue;
    private boolean advanced;
    private String group = "";
    private BooleanSupplier shownWhen;
    private Supplier<String> label;

    protected Setting(String name, T value, String tooltip) {
        this.name = name;
        this.value = value;
        this.defaultValue = value;
        this.tooltipText = tooltip == null ? "" : tooltip;
    }

    public final String name() { return name; }
    public final String tooltip() { return tooltipText; }
    public final T get() {
        if (serverOverride == null) return value;
        long version = ServerRulesBridge.cachedVersion();
        if (overrideVersion != version) {
            overrideValue = serverOverride.get();
            overrideVersion = version;
        }
        return overrideValue == null ? value : overrideValue;
    }

    public final T userValue() { return value; }

    public final void bindServerOverride(Supplier<T> override) {
        serverOverride = override;
        overrideVersion = Long.MIN_VALUE;
    }

    public void set(T value) {
        this.value = value;
        overrideVersion = Long.MIN_VALUE;
    }
    public final void reset() { set(defaultValue); }

    /**
     * Set the value and make it the one a reset returns to.
     *
     * <p>Used for the default profile before saved settings load.
     */
    public final void makeDefault(T value) { set(value); defaultValue = this.value; }

    /**
     * Whether this is a cosmetic detail, which is hidden behind "More options" in the menu.
     */
    public final boolean isAdvanced() { return advanced; }
    public final T defaultValue() { return defaultValue; }
    public final void markAdvanced() { advanced = true; }

    /**
     * Returns the heading the menu draws above neighboring settings with the same group.
     */
    public final String group() { return group; }
    public final void setGroup(String group) { this.group = group == null ? "" : group; }

    /**
     * Only list the setting while {@code condition} is met.
     *
     * <p>The setting has no effect otherwise, but its value is kept.
     */
    public final void shownWhen(BooleanSupplier condition) { shownWhen = condition; }
    public final boolean shown() { return shownWhen == null || shownWhen.getAsBoolean(); }

    /**
     * Set what the menu calls the setting, if this depends on other settings.
     *
     * <p>It is still saved under its name.
     */
    public final void label(Supplier<String> label) { this.label = label; }
    public final String label() { return label == null ? name : label.get(); }

    /**
     * A key which can be changed from the card of a mod.
     *
     * <p>One that is bound to something, such as a key the game saves in options.txt, is not stored in Sapphire's config.
     */
    public static final class Key extends Setting<Integer> {
        public interface Binding {
            int get();
            void set(int key);
        }
        private Binding binding;

        /**
         * The same key in the game's own list, or null. The two do not conflict.
         */
        public net.minecraft.client.settings.KeyBinding twin;
        public Key(String name, int value, String tooltip) { super(name, value, tooltip); }

        /**
         * Whether the key is only used on a screen, where the right mouse button is free and the game's keys do nothing.
         */
        public boolean onScreen;
        public boolean bound() { return binding != null; }
        public void bind(Binding binding) { this.binding = binding; super.set(binding.get()); }
        public int code() { return binding == null ? get() : binding.get(); }
        @Override public void set(Integer key) { super.set(key); if (binding != null) binding.set(key); }
    }

    /**
     * A button on the card of a mod. Its value has no meaning.
     */
    public static final class Action extends Setting<Boolean> {
        private final String button;
        private final Runnable action;
        public Action(String name, String button, String tooltip, Runnable action) {
            super(name, false, tooltip); this.button = button; this.action = action;
        }
        public String button() { return button; }
        public void run() { action.run(); }
    }

    public static final class Toggle extends Setting<Boolean> {
        public Toggle(String name, boolean value) { this(name, value, ""); }
        public Toggle(String name, boolean value, String tooltip) { super(name, value, tooltip); }
    }

    public static class Text extends Setting<String> {
        public Text(String name, String value) { this(name, value, ""); }
        public Text(String name, String value, String tooltip) { super(name, value, tooltip); }
        @Override public void set(String value) { super.set(value == null ? "" : value); }
    }

    /**
   * A folder, which the player chooses in a window of the system. Empty uses the default.
   */
  public static final class Folder extends Text {
    private final Supplier<String> shown;
    private final Runnable choose;
    public Folder(String name, String tooltip, Supplier<String> shown, Runnable choose) {
      super(name, "", tooltip); this.shown = shown; this.choose = choose;
    }

    /**
     * Returns the end of the path that is used now.
     */
    public String shownPath() { return shown.get(); }
    public void choose() { choose.run(); }
  }

  public static final class Slider extends Setting<Float> {
        private final float min, max, step;
        public Slider(String name, float value, float min, float max, float step) { this(name, value, min, max, step, ""); }
        public Slider(String name, float value, float min, float max, float step, String tooltip) {
            super(name, value, tooltip); this.min = min; this.max = max; this.step = step; set(value);
        }
        public float min() { return min; }
        public float max() { return max; }
        public float step() { return step; }
        @Override public void set(Float value) { float v=Math.max(min,Math.min(max,value)); super.set(Math.round(v/step)*step); }
    }

    public static final class Color extends Setting<Integer> {
        public Color(String name, int value) { this(name, value, ""); }
        public Color(String name, int value, String tooltip) { super(name, value, tooltip); }
    }

    public static final class Choice extends Setting<String> {
        private final List<String> choices;
        public Choice(String name, String value, String... choices) {
            super(name, value, ""); this.choices=Collections.unmodifiableList(Arrays.asList(choices));
            if(!this.choices.contains(value))throw new IllegalArgumentException("Unknown default choice: "+value);
        }
        public List<String> choices(){return choices;}
        public void next(){int i=choices.indexOf(get());set(choices.get((i+1)%choices.size()));}
        @Override public void set(String value){if(choices.contains(value))super.set(value);}    }

    /**
     * Add a tooltip to a choice, as its constructor has no parameter for it.
     */
    public static Choice tip(Choice choice, String tooltip) { choice.tooltipText = tooltip; return choice; }
}
