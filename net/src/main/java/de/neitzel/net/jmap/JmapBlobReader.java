package de.neitzel.net.jmap;

import java.io.IOException;
import java.io.InputStream;

/** Consumes the binary HTTP body of a Standard JMAP Core download (RFC 8620 §6.2).
 * @param <T> application-defined result of consuming the stream */
@FunctionalInterface
public interface JmapBlobReader<T> {
    /** Reads available bytes while the connection is owned by the JMAP client.
     * @param body input stream valid only during this callback; closed by the client afterwards
     * @return the consumer's result
     * @throws IOException if the stream or local consumer fails */
    T read(InputStream body) throws IOException;
}
