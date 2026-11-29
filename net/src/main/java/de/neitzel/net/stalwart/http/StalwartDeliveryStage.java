package de.neitzel.net.stalwart.http;

/**
 * A stage of the Stalwart 1.2.1 HTTP server-side direct MX diagnostic
 * ({@code GET /api/live/delivery/{target}}, permission {@code liveDeliveryTest}).
 * The server probes its own direct network path. For an address, a positive
 * RCPT TO result confirms SMTP acceptance at that stage. No message is sent.
 * @param target the diagnostic domain or recipient supplied by the caller
 * @param type the Stalwart wire stage identifier, including unknown future values
 * @param observedAt the client timestamp when the server event arrived
 * @param elapsedMillis the optional server-reported step duration in milliseconds
 * @param reason the optional server diagnostic reason
 * @param hostname the optional selected mail exchanger hostname
 * @param remoteIp the optional selected exchanger IP address
 */
public record StalwartDeliveryStage(String target,
                                    String type,
                                    java.time.Instant observedAt,
                                    Long elapsedMillis,
                                    String reason,
                                    String hostname,
                                    String remoteIp) {
    /**
     * Returns the diagnostic domain or recipient supplied by the caller for Stalwart HTTP 1.2.1 GET /api/live/delivery/{target}.
     * @return the diagnostic domain or recipient supplied by the caller
     */
    public String target() { return target; }

    /**
     * Returns the Stalwart wire stage identifier, including unknown future values for Stalwart HTTP 1.2.1 GET /api/live/delivery/{target}.
     * @return the Stalwart wire stage identifier, including unknown future values
     */
    public String type() { return type; }

    /**
     * Returns the client timestamp when the server event arrived for Stalwart HTTP 1.2.1 GET /api/live/delivery/{target}.
     * @return the client timestamp when the server event arrived
     */
    public java.time.Instant observedAt() { return observedAt; }

    /**
     * Returns the optional server-reported step duration in milliseconds for Stalwart HTTP 1.2.1 GET /api/live/delivery/{target}.
     * @return the optional server-reported step duration in milliseconds
     */
    public Long elapsedMillis() { return elapsedMillis; }

    /**
     * Returns the optional server diagnostic reason for Stalwart HTTP 1.2.1 GET /api/live/delivery/{target}.
     * @return the optional server diagnostic reason
     */
    public String reason() { return reason; }

    /**
     * Returns the optional selected mail exchanger hostname for Stalwart HTTP 1.2.1 GET /api/live/delivery/{target}.
     * @return the optional selected mail exchanger hostname
     */
    public String hostname() { return hostname; }

    /**
     * Returns the optional selected exchanger IP address for Stalwart HTTP 1.2.1 GET /api/live/delivery/{target}.
     * @return the optional selected exchanger IP address
     */
    public String remoteIp() { return remoteIp; }

}
