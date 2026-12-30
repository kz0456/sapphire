package dev.envoy;

public final class SapphireHost {
    private static final String OVERRIDE_PROPERTY = "envoy.sapphire";

    private static Boolean cachedAnswer;

    private SapphireHost() { }

    public static boolean isSapphire() {
        synchronized (SapphireHost.class) {
            if (cachedAnswer != null) return cachedAnswer.booleanValue();
            boolean answer = resolveHost();
            cachedAnswer = Boolean.valueOf(answer);
            Envoy.LOGGER.info(answer
                ? "[Envoy] Sapphire Client detected: running the Sapphire profile (icons, boss bars)"
                : "[Envoy] standalone Ornithe client: running the full profile");
            return answer;
        }
    }

    private static boolean resolveHost() {
        String override = System.getProperty(OVERRIDE_PROPERTY);
        if (override != null) return Boolean.parseBoolean(override);
        return false;
    }
}
