package dev.hcfopt;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Makes removing the particles that died in a tick faster.
 *
 * <p>The game hands {@code List.removeAll} a list of the dead ones, which is searched once for every particle in the
 * layer. A set needs one lookup per particle.
 *
 * <p>Has no game classes, so that it can be tested by itself.
 */
public final class DeadParticles {
    /**
     * The number of dead particles from which building a set is faster than searching the list.
     */
    public static final int SET_FROM = 17;

    /**
     * How many times a set was built, for tests.
     *
     * <p>Only written on the client thread.
     */
    public static volatile long setsBuilt;

    private DeadParticles() { }

    /**
     * Returns the same particles, in a set when there are enough of them.
     *
     * <p>Compares by identity.
     */
    public static <T> Collection<T> lookup(Collection<T> dead) {
        if (dead == null || dead.size() < SET_FROM) return dead;
        Set<T> set = Collections.newSetFromMap(new IdentityHashMap<T, Boolean>(dead.size()));
        set.addAll(dead);
        setsBuilt++;
        return set;
    }
}
