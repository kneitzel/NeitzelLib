package de.neitzel.net.jmap.stalwart.directory;

import de.neitzel.net.jmap.core.JmapRead;
import de.neitzel.net.jmap.core.JmapReadResult;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Cancellable Java read of Stalwart registry objects, backed by Standard JMAP Core Query or Get.
 * @param <T> typed directory record for Get or String for a Query scan
 */
@Accessors(fluent = true)
public final class DirectoryRead<T> {
    /** Underlying cancellable JMAP read. */
    private final JmapRead read;
    /**
     * Observes the Java result of this directory read. Invalid wire data and transport
     * failures complete it exceptionally.
     * @return completion stage containing confirmed IDs, any projected objects and the completion status
     */
    @Getter
    private final CompletionStage<DirectoryResult<T>> result;

    /**
     * Links the registry projection to the cancellable wire read.
     * @param read cancellation handle for the current read
     * @param project projection to apply to the read result
     */
    DirectoryRead(JmapRead read, Function<JmapReadResult, DirectoryResult<T>> project) {
        this.read = read;
        result = read.result().thenApply(project);
    }

    /** Stops the current Java read while preserving previously confirmed objects in the result. */
    public void cancel() { read.cancel(); }
}
