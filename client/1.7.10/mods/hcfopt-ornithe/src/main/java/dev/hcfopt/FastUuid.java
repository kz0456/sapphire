package dev.hcfopt;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Creates random (version 4) UUIDs without SecureRandom.
 *
 * <p>{@code UUID.randomUUID()} takes a global lock for every call, and 1.7.10 calls it for every particle and every sound.
 * Neither id is ever stored or compared outside the session.
 */
public final class FastUuid {
    private FastUuid() {
    }

    public static UUID random() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        long most = random.nextLong();
        long least = random.nextLong();
        most = (most & ~0xF000L) | 0x4000L;
        least = (least & 0x3FFFFFFFFFFFFFFFL) | 0x8000000000000000L;
        return new UUID(most, least);
    }
}
