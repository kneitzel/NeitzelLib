package de.neitzel.net.jmap.stalwart.directory;

import de.neitzel.net.jmap.core.JmapRead;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;

/**
 * Cancellable Java read of Stalwart registry objects, backed by Standard JMAP Core Get.
 * @param <T> typed directory record returned by Stalwart JMAP
 */
public final class DirectoryRead<T> {
    private final JmapRead read;
    private final CompletionStage<DirectoryResult<T>> result;

    DirectoryRead(JmapRead read, Function<Map<String, Object>, T> decode) {
        this.read = read;
        result = read.result().thenApply(raw -> new DirectoryResult<>(raw, decode));
    }

    /** Stops the current Java read while preserving previously confirmed objects in the result. */
    public void cancel() { read.cancel(); }

    /**
     * Observes the Java result of this directory read. Invalid wire data and transport
     * failures complete it exceptionally.
     * @return completion stage containing typed objects and their completion status
     */
    public CompletionStage<DirectoryResult<T>> result() { return result; }
}
