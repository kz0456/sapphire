package yt.ren.astatine

import net.fabricmc.loader.api.FabricLoader
import org.lwjgl.system.Configuration
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

object NativeLoader {
    private val platform = "${os()}-${arch()}"

    @Volatile
    private var loaded = false

    @JvmStatic
    @Synchronized
    fun load() {
        if (loaded) return
        val library = extract("astatine") ?: throw UnsatisfiedLinkError("Astatine has no native renderer for $platform")
        System.load(library.toString())
        loaded = true
    }

    /**
     * Makes Pylon use our SDL instead of its own, where we have one. Only works before the first use of SDL.
     */
    fun replaceSdl() {
        extract("SDL3")?.let { Configuration.SDL_LIBRARY_NAME.set(it.toString()) }
    }

    private fun extract(library: String): Path? {
        val name = System.mapLibraryName(library)
        val bytes = NativeLoader::class.java.getResourceAsStream("/natives/$platform/$name")?.use { it.readBytes() } ?: return null
        val directory = FabricLoader.getInstance().gameDir.resolve("astatine").resolve("natives")
        Files.createDirectories(directory)
        val target = directory.resolve(name)
        if (!Files.exists(target) || !Files.readAllBytes(target).contentEquals(bytes)) {
            val temporary = Files.createTempFile(directory, library, ".tmp")
            Files.write(temporary, bytes)
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
        return target.toAbsolutePath()
    }

    private fun os(): String {
        val name = System.getProperty("os.name").lowercase()
        return when {
            name.startsWith("windows") -> "windows"
            name.startsWith("mac") || name.contains("darwin") -> "macos"
            else -> "linux"
        }
    }

    private fun arch(): String = when (System.getProperty("os.arch").lowercase()) {
        "aarch64", "arm64" -> "arm64"
        else -> "x64"
    }
}
