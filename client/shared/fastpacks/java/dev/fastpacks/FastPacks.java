package dev.fastpacks;

import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.api.ClientModInitializer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class FastPacks implements ClientModInitializer {
    public static final Logger LOG = LogManager.getLogger("FastPacks");
    private static final AtomicBoolean REPORTED = new AtomicBoolean();

    @Override public void onInitializeClient() { LOG.info("FastPacks initialized"); }

    public static void reportOnce(String where, Throwable error) {
        if (REPORTED.compareAndSet(false, true)) LOG.error("FastPacks failed in {}; falling back safely", where, error);
    }
}
