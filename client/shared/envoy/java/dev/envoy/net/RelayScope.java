package dev.envoy.net;

public final class RelayScope {
    /**
     * The server tags from Sapphire's service.
     *
     * <p>The game only receives hashes and never the names.
     */
    private static final String RELAY_HOST = "e";
    private static final String TEMPO_ONLY_HOST = "c";
    private static final int MAX_HOST_LENGTH = 253;
    private static final int MAX_PORT = 65535;

    private RelayScope() { }

    /**
     * Whether the original address from the server list matches, before it is looked up by DNS or SRV.
     */
    public static boolean matches(String address) {
        return matches(address, RELAY_HOST);
    }

    public static boolean isTempoOnly(String address) {
        return matches(address, TEMPO_ONLY_HOST);
    }

    private static boolean matches(String address, String tag) {
        if (address == null || address.isEmpty()) return false;

        int portSeparator = address.indexOf(':');
        int hostEnd = portSeparator == -1 ? address.length() : portSeparator;
        if (hostEnd > 0 && address.charAt(hostEnd - 1) == '.') hostEnd--;
        if (hostEnd > MAX_HOST_LENGTH || !isValidHost(address, hostEnd)) return false;
        if (!Remote.tagged(address.substring(0, hostEnd), tag)) return false;

        return portSeparator == -1 || isValidPort(address, portSeparator + 1);
    }

    /**
     * Whether this is a plain DNS name, which only has ASCII letters, digits and inner hyphens in labels that are not
     * empty.
     */
    private static boolean isValidHost(String address, int end) {
        int labelStart = 0;
        for (int index = 0; index <= end; index++) {
            char c = index == end ? '.' : address.charAt(index);
            if (c == '.') {
                if (index == labelStart || index - labelStart > 63) return false;
                if (address.charAt(labelStart) == '-' || address.charAt(index - 1) == '-') return false;
                labelStart = index + 1;
            } else if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '-')) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidPort(String address, int start) {
        int port = 0;
        for (int index = start; index < address.length(); index++) {
            char digit = address.charAt(index);
            if (digit < '0' || digit > '9') return false;
            port = port * 10 + (digit - '0');
            if (port > MAX_PORT) return false;
        }
        return port > 0;
    }
}
