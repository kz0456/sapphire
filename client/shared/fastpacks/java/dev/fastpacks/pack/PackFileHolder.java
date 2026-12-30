package dev.fastpacks.pack;

import java.io.File;

/**
 * Added to Minecraft's resource pack entries to give access to the zip or folder on disk.
 */
public interface PackFileHolder {
    File fastpacks$packFile();
}
