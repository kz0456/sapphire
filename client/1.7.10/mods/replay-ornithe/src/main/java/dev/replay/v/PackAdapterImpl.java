package dev.replay.v;

import dev.replay.adapter.PackAdapter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.ResourcePackRepository;
import net.minecraft.client.resources.ResourcePackRepository$Entry;
import net.minecraft.client.settings.GameSettings;

public final class PackAdapterImpl implements PackAdapter {
  private static ResourcePackRepository all() {
    return Minecraft.getMinecraft().getResourcePackRepository();
  }

  @Override
  public List<?> entries() {
    return new ArrayList<Object>(all().getRepositoryEntriesAll());
  }

  @Override
  public List<?> chosen() {
    return new ArrayList<Object>(all().getRepositoryEntries());
  }

  @Override
  @SuppressWarnings("unchecked")
  public void choose(List<?> entries) {
    all().m_59621098((List<?>) entries);
  }

  @Override
  @SuppressWarnings("unchecked")
  public List<List<String>> saved(GameSettings options) {
    return Collections.singletonList((List<String>) options.resourcePacks);
  }

  @Override
  public String name(Object entry) {
    return ((ResourcePackRepository$Entry) entry).getResourcePackName();
  }

  @Override
  public void close(Object entry) {
    ((ResourcePackRepository$Entry) entry).closeResourcePack();
  }
}
