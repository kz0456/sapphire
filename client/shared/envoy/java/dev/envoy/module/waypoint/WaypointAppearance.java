package dev.envoy.module.waypoint;

/**
 * The optional display options of a marker.
 *
 * <p>Without them, it follows the settings of the module.
 */
public final class WaypointAppearance {
    public boolean beam = true;
    public boolean name = true;
    public boolean distance = true;
    public boolean icon = true;
    String exchangeIcon;
    Integer colorArgb;

    public WaypointAppearance copy() {
        WaypointAppearance copy = new WaypointAppearance();
        copy.beam = beam;
        copy.name = name;
        copy.distance = distance;
        copy.icon = icon;
        copy.exchangeIcon = exchangeIcon;
        copy.colorArgb = colorArgb;
        return copy;
    }

    WaypointState.Style labelStyle(boolean textShadow) {
        return new WaypointState.Style(name, distance, false, icon, true, textShadow, 0, 0, 0);
    }
}
