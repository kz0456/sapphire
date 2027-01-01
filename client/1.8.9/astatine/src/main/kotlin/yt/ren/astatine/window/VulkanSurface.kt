package yt.ren.astatine.window

import dev.sapphire.desktop.GraphicsDriver
import dev.sapphire.replay.ReplayState
import net.fabricmc.loader.api.FabricLoader
import org.lwjgl.sdl.SDL
import org.lwjgl.sdl.SDLError.SDL_GetError
import org.lwjgl.sdl.SDLHints.*
import org.lwjgl.sdl.SDLProperties.*
import org.lwjgl.sdl.SDLVideo.*
import org.lwjgl.system.Platform
import pl.tomgirl.pylon.window.DisplaySdl
import pl.tomgirl.pylon.window.GpuSurface
import pl.tomgirl.pylon.window.MainThread
import yt.ren.astatine.Native
import yt.ren.astatine.NativeLoader
import yt.ren.astatine.render.GL
import java.nio.file.Files
import java.nio.file.Path

class VulkanSurface : GpuSurface {
    private var window = 0L
    private var ready = false

    override fun createWindow(title: String, width: Int, height: Int, resizable: Boolean): Long {
        check(window == 0L) { "Surface has already been created" }
        NativeLoader.load()
        locateVulkanLibrary()
        val headless = Headless.enabled
        val linux = Platform.get() == Platform.LINUX && !headless
        try {
            MainThread.run { window = createSdlWindow(title, width, height, resizable) }
            initialize(headless)
        } catch (error: Throwable) {
            if (linux) GraphicsDriver.missing.accept(false)
            throw error
        }
        if (linux && GraphicsDriver.software(Native.deviceName())) GraphicsDriver.missing.accept(true)
        GL.attach()
        ready = true
        return window
    }

    private fun initialize(headless: Boolean) {
        if (headless) println("[astatine] headless: SDL video driver ${SDL_GetCurrentVideoDriver()}, no Vulkan surface")
        val sdl = SDL.getLibrary()
        // sapphire.cacheRoot is the player's game folder when the launcher's warm-up runs in a temporary one
        val cacheRoot = System.getProperty("sapphire.cacheRoot")?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
            ?: FabricLoader.getInstance().gameDir
        val cache = cacheRoot.resolve("astatine").resolve("pipelines.bin")

        MainThread.run {
            Native.initialize(
                window,
                if (headless) 0L else sdl.getFunctionAddress("SDL_Vulkan_GetInstanceExtensions"),
                if (headless) 0L else sdl.getFunctionAddress("SDL_Vulkan_CreateSurface"),
                if (headless) 0L else sdl.getFunctionAddress("SDL_Vulkan_DestroySurface"),
                if (headless) 0L else sdl.getFunctionAddress("SDL_Vulkan_GetVkGetInstanceProcAddr"),
                sdl.getFunctionAddress("SDL_GetWindowSizeInPixels"),
                if (headless) 0L else SDL_GetPointerProperty(SDL_GetWindowProperties(window), SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0L),
                java.lang.Boolean.getBoolean("astatine.validation"),
                cache.toAbsolutePath().toString(),
            )
        }
    }

    override fun makeCurrent() {}

    override fun releaseCurrent() {}


    private var recording = false
    private var offline = false

    override fun swapBuffers() {
        // "Steady presentation" in the mod menu
        val now = System.getProperty("sapphire.recording") == "true"
        if (now != recording) {
            recording = now
            Native.setRecording(now)
        }
        if (ReplayState.exporting != offline) {
            offline = !offline
            Native.setOffline(offline)
        }
        Native.present()
    }

    override fun setVSyncEnabled(enabled: Boolean) {
        if (ready) Native.setVsync(enabled)
    }

    override fun destroy() {
        if (ready) Native.shutdown()
        ready = false
        if (window != 0L) {
            val handle = window
            MainThread.run { SDL_DestroyWindow(handle) }
            window = 0L
        }
    }

    private fun locateVulkanLibrary() {
        if (!System.getProperty("os.name").startsWith("Mac")) return
        if (SDL_GetHint(SDL_HINT_VULKAN_LIBRARY) != null) return
        val library = sequenceOf("/opt/homebrew/lib", "/usr/local/lib")
            .map { Path.of(it, "libvulkan.1.dylib") }
            .firstOrNull { Files.exists(it) } ?: return
        SDL_SetHint(SDL_HINT_VULKAN_LIBRARY, library.toString())
    }

    private fun createSdlWindow(title: String, width: Int, height: Int, resizable: Boolean): Long {
        val properties = SDL_CreateProperties()
        try {
            SDL_SetNumberProperty(properties, SDL_PROP_WINDOW_CREATE_X_NUMBER, SDL_WINDOWPOS_CENTERED.toLong())
            SDL_SetNumberProperty(properties, SDL_PROP_WINDOW_CREATE_Y_NUMBER, SDL_WINDOWPOS_CENTERED.toLong())
            SDL_SetNumberProperty(properties, SDL_PROP_WINDOW_CREATE_WIDTH_NUMBER, width.toLong())
            SDL_SetNumberProperty(properties, SDL_PROP_WINDOW_CREATE_HEIGHT_NUMBER, height.toLong())
            SDL_SetStringProperty(properties, SDL_PROP_WINDOW_CREATE_TITLE_STRING, title)
            SDL_SetBooleanProperty(properties, SDL_PROP_WINDOW_CREATE_VULKAN_BOOLEAN, !Headless.enabled)
            SDL_SetBooleanProperty(properties, SDL_PROP_WINDOW_CREATE_HIDDEN_BOOLEAN, true)
            SDL_SetBooleanProperty(properties, SDL_PROP_WINDOW_CREATE_RESIZABLE_BOOLEAN, resizable)
            SDL_SetBooleanProperty(
                properties,
                SDL_PROP_WINDOW_CREATE_HIGH_PIXEL_DENSITY_BOOLEAN,
                // a scaled Wayland desktop stretches the picture otherwise
                Platform.get() == Platform.LINUX || DisplaySdl.instance().isHighPixelDensity
            )
            val handle = SDL_CreateWindowWithProperties(properties)
            check(handle != 0L) { "Unable to create the window: ${SDL_GetError()}" }
            return handle
        } finally {
            SDL_DestroyProperties(properties)
        }
    }
}
