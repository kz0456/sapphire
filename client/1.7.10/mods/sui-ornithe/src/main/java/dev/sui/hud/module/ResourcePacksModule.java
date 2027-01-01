package dev.sui.hud.module;

import dev.sapphire.text.T;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.ResourcePackRepository;
import net.minecraft.util.ResourceLocation;

/**
 * Shows the resource pack with the highest priority, and more of them when asked to.
 */
public final class ResourcePacksModule extends AbstractHudModule {
  private final Setting.Toggle icon = grouped("Display", add(new Setting.Toggle("Show icon", true, "Show the pack thumbnail")));
  private final Setting.Toggle extension = grouped("Display", adv(new Setting.Toggle("Show file extension", false, "Keep .zip in pack names")));
  private final Setting.Slider maxLines = grouped("Display", add(new Setting.Slider("Max packs", 1, 1, 12, 1, "How many active packs to list")));
  private final Setting.Slider maxWidth = grouped("Display", adv(new Setting.Slider("Max width", 160, 60, 300, 10, "Maximum width of each pack name")));
  private final Setting.Slider boxHeight = grouped("Background", adv(new Setting.Slider("Box height", 24, 12, 64, 1)));

  private static final ResourceLocation UNKNOWN = new ResourceLocation("textures/misc/unknown_pack.png");
  private final List<String> names = new ArrayList<>();
  private final List<net.minecraft.client.resources.ResourcePackRepository$Entry> entries = new ArrayList<>();
  private IResourcePack specialPack;
  private ResourceLocation thumbnail;
  private int countdown, limit, nameWidth, nameHeight;
  private boolean showIcon, showExtension;
  private int row;

  @Override protected boolean pixelArt() { return true; }

  public ResourcePacksModule() { super("Resource packs", false, Anchor.TOP_RIGHT, 0, 0, 80, 28); }

  @Override public void tick() {
    if (countdown-- > 0 && limit == maxLines.get().intValue() && nameWidth == maxWidth.get().intValue()
        && nameHeight == boxHeight.get().intValue() && showIcon == icon.get() && showExtension == extension.get()) return;
    countdown = 39;
    limit = maxLines.get().intValue();
    nameWidth = maxWidth.get().intValue();
    nameHeight = boxHeight.get().intValue();
    showIcon = icon.get();
    showExtension = extension.get();
    names.clear();
    entries.clear();
    ResourcePackRepository repo = mc.getResourcePackRepository();
    IResourcePack server = repo.getResourcePackInstance();
    if (server != null) addPack(server.getPackName(), null);
    List<?> selected = repo.getRepositoryEntries();
    for (int i = selected.size() - 1; i >= 0 && names.size() < limit; i--) {
      net.minecraft.client.resources.ResourcePackRepository$Entry entry = (net.minecraft.client.resources.ResourcePackRepository$Entry) selected.get(i);
      addPack(entry.getResourcePackName(), entry);
    }
    if (names.isEmpty()) addPack(T.in("pack", "Default"), null);
    updateThumbnail(showIcon && entries.get(0) == null ? (server != null ? server : repo.rprDefaultResourcePack) : null);
    row = Math.max(nameHeight, lineHeight()) + 4;
    int width = 0;
    for (String name : names) width = Math.max(width, textWidth(name));
    size(width + (showIcon ? row : 0) + 8, row * names.size());
  }

  @Override protected boolean padded() { return false; }

  private void addPack(String name, net.minecraft.client.resources.ResourcePackRepository$Entry entry) {
    if (!showExtension && name.endsWith(".zip")) name = name.substring(0, name.length() - 4);
    if (textWidth(name) > nameWidth) {
      while (name.length() > 1 && textWidth(name + "...") > nameWidth) name = name.substring(0, name.length() - 1);
      name += "...";
    }
    names.add(name);
    entries.add(entry);
  }

  private void updateThumbnail(IResourcePack pack) {
    if (pack == specialPack) return;
    if (thumbnail != null) mc.getTextureManager().deleteTexture(thumbnail);
    thumbnail = null;
    specialPack = pack;
    if (pack == null) return;
    try {
      BufferedImage image = pack.getPackImage();
      if (image != null) thumbnail = mc.getTextureManager().getDynamicTextureLocation("sapphire_hud_pack", new DynamicTexture(image));
    } catch (Exception unavailable) {
      // packs can leave out pack.png, for which the game has a fallback
    }
  }

  @Override public void enabled(boolean value) {
    super.enabled(value);
    if (!value && specialPack != null) updateThumbnail(null);
    countdown = 0;
  }

  @Override protected void draw(float partialTicks, boolean editor) {
    if (names.isEmpty()) tick();
    for (int i = 0; i < names.size(); i++) {
      int y = i * row;
      if (showIcon) {
        net.minecraft.client.resources.ResourcePackRepository$Entry entry = entries.get(i);
        if (entry != null) entry.bindTexturePackIcon(mc.getTextureManager());
        else mc.getTextureManager().bindTexture(thumbnail == null ? UNKNOWN : thumbnail);
        Gui.drawModalRectWithCustomSizedTexture(0, y, 0, 0, row, row, row, row);
      }
      text(names.get(i), 4 + (showIcon ? row : 0), y + middleRow(row), textColor.get());
    }
  }
}
