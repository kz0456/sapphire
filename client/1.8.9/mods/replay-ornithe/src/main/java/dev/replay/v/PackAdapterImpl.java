package dev.replay.v;

import dev.replay.adapter.PackAdapter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.ResourcePackRepository;
import net.minecraft.client.settings.GameSettings;

public final class PackAdapterImpl implements PackAdapter {
  private static ResourcePackRepository all() {
    return Minecraft.getMinecraft().getResourcePackRepository();
  }

  @Override
  public List<?> entries() {
    return new ArrayList<ResourcePackRepository.Entry>(all().getRepositoryEntriesAll());
  }

  @Override
  public List<?> chosen() {
    return new ArrayList<ResourcePackRepository.Entry>(all().getRepositoryEntries());
  }

  @Override
  @SuppressWarnings("unchecked")
  public void choose(List<?> entries) {
    all().setRepositories((List<ResourcePackRepository.Entry>) entries);
  }

  @Override
  public List<List<String>> saved(GameSettings options) {
    return Arrays.asList(options.resourcePacks, options.incompatibleResourcePacks);
  }

  @Override
  public String name(Object entry) {
    return ((ResourcePackRepository.Entry) entry).getResourcePackName();
  }

  @Override
  public void close(Object entry) {
    ((ResourcePackRepository.Entry) entry).closeResourcePack();
  }
}
