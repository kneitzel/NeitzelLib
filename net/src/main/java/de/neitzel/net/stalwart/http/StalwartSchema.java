package de.neitzel.net.stalwart.http;

/**
 * Configuration schema served by Stalwart HTTP GET /api/schema/{hash}.
 * Stalwart 1.2.1 hashes the compressed bytes using unpadded base64url SHA-256.
 * The client exposes the validated document as UTF-8 JSON text.
 */
public final class StalwartSchema {
    private final String hash;
    private final String json;

    StalwartSchema(String hash, String json) {
        this.hash = hash;
        this.json = json;
    }

    /**
     * Returns the wire path component {@code hash} of Stalwart HTTP 1.2.1 GET /api/schema/{hash}.
     * @return the revision digest
     */
    public String hash() { return hash; }

    /**
     * Returns the decompressed JSON body of Stalwart HTTP 1.2.1 GET /api/schema/{hash}.
     * @return the validated UTF-8 document
     */
    public String json() { return json; }

    /**
     * Checks the Java adapter's pinned schema revisions for typed writes.
     * Source: <a href="https://github.com/stalwartlabs/stalwart/tree/v1.2.1/resources/schema">1.2.1 schema assets</a>.
     * @return true for the tested 1.2.1 OSS or Community/Enterprise schema revision
     */
    public boolean qualifiedForWrites() {
        return hash.equals("kwT7MmoeiBb3I_igtxtQv6B4rBeqrYXNI0Eb40_edhM")
                || hash.equals("kiBiqUjzs0G3zSbKMveWLbKSQUowtKIsSnk0JuGI0dI");
    }
}
