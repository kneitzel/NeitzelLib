package de.neitzel.net.jmap.stalwart.directory;

import de.neitzel.net.jmap.core.JmapQuery;
import de.neitzel.net.jmap.core.JmapReader;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Query and projected Get for one type in the Stalwart 1.2.1 registry,
 * under {@code urn:stalwart:jmap}. Object-specific permission prefixes are
 * documented on {@link StalwartDirectory}'s factory methods.
 * @param <T> typed projection for the selected registry type
 */
public final class DirectoryCollection<T> {
    /** Core reader bound to this account and type. */
    private final JmapReader reader;
    /** Ordered wire properties requested from the server. */
    private final List<String> projection;
    /** Conversion from a projected wire row to a directory object. */
    private final Function<Map<String, Object>, T> decoder;

    /**
     * Binds a typed registry decoder and its property projection to one reader.
     * @param reader Core reader bound to the registry type
     * @param projection wire properties requested for each record
     * @param decoder converter for a projected registry row
     */
    DirectoryCollection(JmapReader reader, List<String> projection, Function<Map<String, Object>, T> decoder) {
        this.reader = reader;
        this.projection = List.copyOf(projection);
        this.decoder = decoder;
    }

    /**
     * Runs the selected Stalwart 1.2.1 {@code x:Type/query} with {@code urn:stalwart:jmap}
     * using Standard JMAP Core pagination (RFC 8620 §5.5).
     * @param query starting position or anchor, filter, ordering and page size
     * @return cancellable ID scan retaining confirmed IDs, state, completion status and the method error identifier
     * @throws NullPointerException for a null query
     */
    public DirectoryRead<String> query(JmapQuery query) {
        return new DirectoryRead<>(reader.query(query), page -> new DirectoryResult<>(page, Map.of()));
    }

    /**
     * Runs the selected Stalwart 1.2.1 {@code x:Type/get} with {@code urn:stalwart:jmap}
     * using Standard JMAP Core projection and limits (RFC 8620 §5.1).
     * @param ids registry IDs to read in this account
     * @return cancellable read of allowlisted fields with typed records and missing IDs
     * @throws NullPointerException for a null list or ID
     * @throws IllegalArgumentException for an invalid Session limit
     */
    public DirectoryRead<T> get(List<String> ids) {
        return new DirectoryRead<>(reader.get(ids, projection), page -> DirectoryResult.projectObjects(page, decoder));
    }
}
