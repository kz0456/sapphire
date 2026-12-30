package yt.ren.astatine.shaderpack;

import com.google.common.base.Throwables;
import net.irisshaders.iris.Iris;
import yt.ren.astatine.config.AstatineConfig;
import yt.ren.astatine.config.AstatineOptions;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;









public final class ShaderpackApi {
	private static final int MAX_MESSAGE = 160;

	private static volatile boolean pending;
	private static volatile String applyError;
	private static volatile String error;

	private ShaderpackApi() {
	}

	/**
	 * Returns the shader pack folder, creating it if it is missing.
	 */
	public static File folder() {
		Path directory = Iris.getShaderpacksDirectory();

		try {
			Files.createDirectories(directory);
		} catch (IOException e) {
			Iris.logger.warn("Failed to create the shaderpacks directory!");
		}

		return directory.toFile();
	}

	/**
	 * Returns the names of the folders and .zip files in {@link #folder()}, sorted, without an "off" entry.
	 */
	public static List<String> packs() {
		File[] files = folder().listFiles();
		List<String> names = new ArrayList<>();

		if (files != null) {
			for (File file : files) {
				String name = file.getName();

				if (file.isDirectory() || (file.isFile() && name.toLowerCase().endsWith(".zip"))) {
					names.add(name);
				}
			}
		}

		names.sort(String.CASE_INSENSITIVE_ORDER);
		return Collections.unmodifiableList(names);
	}

	/**
	 * Returns the selected pack's name, or null when shaders are off.
	 */
	public static String current() {
		String name = AstatineOptions.SHADER_PACK.get();
		return AstatineOptions.SHADERS_ENABLED.getBoolean() && name != null && !name.isEmpty() ? name : null;
	}

	/**
	 * Selects a pack by its name in {@link #folder()}, or none with null.
	 *
	 * <p>Saves the choice and switches at the start of the next frame.
	 *
	 * @return Null on success, or a short message for the player.
	 */





	public static String unsupportedHere() {
		String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
		if (os.contains("linux") && !Boolean.getBoolean("astatine.linuxShaders")) {
			return "Shader packs are not available on Linux yet.";
		}
		return null;
	}

	public static String select(String nameOrNull) {
		String name = nameOrNull == null || nameOrNull.isBlank() ? null : nameOrNull.trim();

		if (name != null && unsupportedHere() != null) {
			return unsupportedHere();
		}

		if (name != null) {
			if (!packs().contains(name)) {
				return "Shader pack not found: " + name;
			}

			try {
				if (!Iris.isValidShaderpack(folder().toPath().resolve(name))) {
					return name + " is not a shader pack (no shaders folder)";
				}
			} catch (InvalidPathException e) {
				return "Invalid shader pack name: " + name;
			}
		}

		AstatineOptions.SHADERS_ENABLED.set(true);
		AstatineOptions.SHADER_PACK.set(name == null ? "" : name);
		AstatineConfig.INSTANCE.save();
		applyError = null;
		error = null;

		if (Shaderpacks.isInitialized()) {
			pending = true;
		}

		return null;
	}


	static void requestReload() {
		applyError = null;
		error = null;

		if (Shaderpacks.isInitialized() && current() != null) {
			pending = true;
		}
	}

	/**
	 * Whether a pack is loaded and its pipeline is drawing the world.
	 *
	 * <p>False until a world is drawn with it.
	 */
	public static boolean active() {
		return Shaderpacks.isActive();
	}

	/**
	 * Returns the last load or compile error of the selected pack in short form, or null.
	 */
	public static String lastError() {
		return error;
	}

	/**
	 * Applies a choice made since the last frame.
	 *
	 * <p>Called by {@link Shaderpacks#beginFrame()}.
	 */
	static void applyPending() {
		if (!pending) {
			return;
		}

		pending = false;
		// forget an error from an earlier pack
		Iris.getStoredError();

		try {
			Iris.reload();
		} catch (Throwable e) {
			Iris.logger.error("Failed to switch shader packs", e);
			applyError = "Could not load the shader pack: " + message(e);
		}

		refreshError();
	}

	/**
	 * Invoked whenever the pack or its pipeline changed (load, reload, dimension change).
	 */
	static void refreshError() {
		String selected = current();

		if (selected == null) {
			error = null;
		} else if (applyError != null) {
			error = applyError;
		} else if (!Shaderpacks.isInitialized() || pending) {
			error = null;
		} else {
			Optional<Exception> stored = Iris.peekStoredError();
			String detail = stored.map(e -> ": " + message(e)).orElse(" (see the game log)");

			if (Iris.getCurrentPack().isEmpty()) {
				error = shorten("Could not load " + selected + detail);
			} else if (Iris.isFallback()) {
				error = shorten("The shader pack failed to compile" + detail);
			} else {
				error = null;
			}
		}
	}

	private static String message(Throwable throwable) {
		Throwable root = Throwables.getRootCause(throwable);
		String text = root.getMessage();

		if (text == null || text.isBlank()) {
			text = root.getClass().getSimpleName();
		}

		int line = text.indexOf('\n');
		return shorten(line >= 0 ? text.substring(0, line) : text);
	}

	private static String shorten(String text) {
		String trimmed = text.trim();
		return trimmed.length() <= MAX_MESSAGE ? trimmed : trimmed.substring(0, MAX_MESSAGE - 3) + "...";
	}
}
