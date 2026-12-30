package dev.replay.adapter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class PlayerIdentity {
  public String name = "";
  public UUID uuid;

  /**
   * The properties by name, each with its value and its signature or null.
   */
  public Map<String, String[]> skin = new LinkedHashMap<>();
}
