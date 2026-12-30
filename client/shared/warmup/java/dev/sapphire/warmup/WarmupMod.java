package dev.sapphire.warmup;

import java.io.File;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

public final class WarmupMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        final File gameDir = FabricLoader.getInstance().getGameDir().toFile();
        // every session adds the classes it loaded, so the next start can load them before they are needed
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            @Override
            public void run() {
                if (!Warmup.ON) ClassRecorder.record(gameDir);
            }
        }, "Sapphire class list"));
        if (Warmup.ON) Warmup.start();
    }
}
