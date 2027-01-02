package yt.ren.astatine

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.frontend.FrontendGpuDevice
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint
import org.lwjgl.sdl.SDLHints.SDL_HINT_VIDEO_DRIVER
import pl.tomgirl.pylon.window.DisplaySdl
import yt.ren.astatine.backend.AstatineDevice
import yt.ren.astatine.window.Headless
import yt.ren.astatine.window.VulkanSurface

class Astatine : PreLaunchEntrypoint {
    override fun onPreLaunch() {
        NativeLoader.replaceSdl()

        // shader packs reach the renderer through this device, which is only created when Iris starts
        RenderSystem.setDeviceFactory { FrontendGpuDevice(AstatineDevice.get()) }


        if (Headless.enabled) DisplaySdl.instance().setWindowHint(SDL_HINT_VIDEO_DRIVER, "offscreen")
        DisplaySdl.instance().setSurface(VulkanSurface())
    }
}
