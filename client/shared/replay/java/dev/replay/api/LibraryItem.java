package dev.replay.api;

import java.util.Map;

public final class LibraryItem extends Value {
  public enum Kind { RECORDING, CLIP }

  public enum Health { GOOD, DAMAGED, WRONG_VERSION, NEWER_FORMAT, UNREADABLE }

  public final SourceId id;
  public final Kind kind;
  public final Health health;

  /**
   * The name given by the user, otherwise empty.
   */
  public final String name;
  public final long createdMillis;
  public final long bytes;

  /**
   * The start of the playable range, which does not include its end.
   */
  public final int startTick;
  public final int endTick;
  public final String gameVersion;

  /**
   * The address of the server. Empty in single-player.
   */
  public final String server;
  public final String player;
  public final boolean favourite;

  /**
   * The amount of highlights of each kind.
   */
  public final Map<HighlightKind, Integer> highlights;
  public final int thumbnailTick;

  public LibraryItem(SourceId id, Kind kind, Health health, String name, long createdMillis, long bytes,
      int startTick, int endTick, String gameVersion, String server, String player, boolean favourite,
      Map<HighlightKind, Integer> highlights, int thumbnailTick) {
    this.id = id;
    this.kind = kind;
    this.health = health;
    this.name = Limits.text(name, 64);
    this.createdMillis = createdMillis;
    this.bytes = bytes;
    this.startTick = startTick;
    this.endTick = endTick;
    this.gameVersion = gameVersion;
    this.server = server;
    this.player = player;
    this.favourite = favourite;
    this.highlights = Limits.map(HighlightKind.class, highlights);
    this.thumbnailTick = thumbnailTick;
  }

  public LibraryItem withName(String name) {
    return new LibraryItem(id, kind, health, name, createdMillis, bytes, startTick, endTick, gameVersion, server,
        player, favourite, highlights, thumbnailTick);
  }

  public LibraryItem withFavourite(boolean favourite) {
    return new LibraryItem(id, kind, health, name, createdMillis, bytes, startTick, endTick, gameVersion, server,
        player, favourite, highlights, thumbnailTick);
  }

  /**
   * Whether this can be opened and put on a timeline.
   */
  public boolean playable() {
    return (health == Health.GOOD || health == Health.DAMAGED) && endTick > startTick;
  }

  @Override
  Object[] values() {
    return new Object[] {id, kind, health, name, createdMillis, bytes, startTick, endTick, gameVersion, server,
        player, favourite, highlights, thumbnailTick};
  }
}
