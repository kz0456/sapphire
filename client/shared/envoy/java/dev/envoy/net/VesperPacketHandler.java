package dev.envoy.net;

import com.google.protobuf.Any;

/**
 * Receives a decoded message of Apollo.
 */
@FunctionalInterface
public interface VesperPacketHandler {
    void handle(Any envelope) throws Exception;
}
