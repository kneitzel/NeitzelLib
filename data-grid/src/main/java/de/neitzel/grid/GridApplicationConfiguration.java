package de.neitzel.grid;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * Application-owned, toolkit-independent save coordination. Accept immutable snapshots on the owner
 * thread; this service serializes blocking store work on its scheduled worker. No I/O runs in
 * construction. A detached view does not own or discard already accepted saves.
 */
public final class GridApplicationConfiguration {
    /** Identifies the current state of setup persistence. */
    public enum Phase {
        /** No operation is currently running. */
        IDLE,
        /** A read is in progress. */
        LOADING,
        /** A local change awaits persistence. */
        PENDING,
        /** The store is writing a pending generation. */
        SAVING,
        /** The current state has been written successfully. */
        SAVED,
        /** An operation failed and diagnostic information is available. */
        ERROR,
        /** The stored revision has advanced since the last read. */
        CONFLICT,
        /** The owner has released its resources and accepts no more work. */
        CLOSED
    }

    /**
     * Observable persistence status for a generation of local changes.
     *
     * @param phase current stage of the operation
     * @param generation serial distinguishing the current operation from superseded work
     * @param dirty whether local changes still need to be saved
     * @param error exception explaining the unsuccessful operation
     */
    public record State(Phase phase, long generation, boolean dirty, Throwable error) {}

    /**
     * Associates the stored revision and format with the key used to load it.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @param stored previously stored state and its revision
     * @param storageVersion format version found in storage
     */
    public record Loaded(
            GridSetupStore.Key key, GridSetupStore.Stored stored, long storageVersion) {}

    /**
     * Captures the setup scheduled for a specific write generation.
     *
     * @param generation serial distinguishing the current operation from superseded work
     * @param setup grid configuration to apply or persist
     * @param overwrite whether to replace conflicting stored state
     */
    private record Pending(long generation, GridSetup setup, boolean overwrite) {}

    /** Holds the pending writes and revision tracking for one storage key. */
    private static final class Slot {

        /** Creates an instance of {@code Slot}. */
        private Slot() {}

        /** Serializes storage operations for this configuration slot. */
        final java.util.concurrent.locks.ReentrantLock io =
                new java.util.concurrent.locks.ReentrantLock();
        /** Token compared with the store on the next write. */
        String revision;
        /** Serial distinguishing the current operation from superseded work. */
        long generation;
        /** Format version found in storage. */
        long storageVersion;
        /** Operation retained until its decision or result becomes available. */
        Pending pending;
        /** Scheduled work that can be canceled when a later change supersedes it. */
        ScheduledFuture<?> delay;
        /** Current immutable operation status. */
        State state = new State(Phase.IDLE, 0, false, null);
        /** Observers subscribed to state changes in this configuration slot. */
        final List<Consumer<State>> listeners = new ArrayList<>();
    }

    /**
     * Application name used by this operation.
     * @return application name used by this operation
     */
    @lombok.Getter
    @lombok.experimental.Accessors(fluent = true)
    private final String applicationName;

    /** Persistent storage responsible for grid setup revisions. */
    private final GridSetupStore store;
    /** Worker used for the background operation. */
    private final ScheduledExecutorService worker;
    /** Determines whether this configuration closes its scheduler. */
    private final boolean ownsWorker;
    /** Quiet interval in milliseconds before pending changes are written. */
    private final long debounceMillis;
    /** Per-configuration storage state indexed by application key. */
    private final Map<GridSetupStore.Key, Slot> slots = new LinkedHashMap<>();
    /** Prevents accepting new work while shutdown drains outstanding operations. */
    private boolean closing;
    /** Set after the owner releases its resources. */
    private boolean closed;

    /**
     * Creates the grid application configuration with application name used by this operation, persistent storage responsible for grid setup revisions.
     *
     * @param applicationName application name used by this operation
     * @param store persistent storage responsible for grid setup revisions
     */
    public GridApplicationConfiguration(String applicationName, GridSetupStore store) {
        this(
                applicationName,
                store,
                Duration.ofMillis(500),
                Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread thread = new Thread(r, "grid-setup-storage");
                    thread.setDaemon(true);
                    return thread;
                }),
                true);
    }

    /**
     * Creates the grid application configuration with application name used by this operation, persistent storage responsible for grid setup revisions.
     *
     * @param applicationName application name used by this operation
     * @param store persistent storage responsible for grid setup revisions
     * @param debounce quiet period before a pending save is submitted
     * @param worker worker used for the background operation
     * @param ownsWorker whether closing the configuration also closes its scheduler
     */
    public GridApplicationConfiguration(
            String applicationName,
            GridSetupStore store,
            Duration debounce,
            ScheduledExecutorService worker,
            boolean ownsWorker) {
        if (applicationName == null
                || applicationName.isBlank()
                || applicationName.equals(".")
                || applicationName.equals("..")
                || applicationName.contains("/")
                || applicationName.contains("\\")
                || applicationName.indexOf(0) >= 0)
            throw new IllegalArgumentException("Application name must be a directory name");
        this.applicationName = applicationName;
        this.store = Objects.requireNonNull(store);
        debounceMillis = Objects.requireNonNull(debounce).toMillis();
        if (debounceMillis < 0) throw new IllegalArgumentException("Negative debounce");
        this.worker = Objects.requireNonNull(worker);
        this.ownsWorker = ownsWorker;
    }

    /**
     * Obtains the per-key configuration state used to serialize saves and track revisions.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @return the per-key configuration state used to serialize saves and track revisions
     */
    private Slot slot(GridSetupStore.Key key) {
        return slots.computeIfAbsent(key, k -> new Slot());
    }

    /** Rejects access after the owner has been closed. */
    private void requireOpen() {
        if (closed || closing) throw new IllegalStateException("Configuration is closing/closed");
    }

    /**
     * Reads the current persistence status for the specified slot.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @return the current persistence status for the specified slot
     */
    public synchronized State state(GridSetupStore.Key key) {
        return slot(key).state;
    }

    /** Listener callbacks may run on the storage thread; an FX adapter must dispatch them.
     * @param key grid identifier and optional context selecting the stored setup
     * @param listener observer notified when the value changes
     * @return handle removing the state observer when closed
     */
    public synchronized AutoCloseable observe(GridSetupStore.Key key, Consumer<State> listener) {
        requireOpen();
        var s = slot(key);
        s.listeners.add(listener);
        listener.accept(s.state);
        return () -> {
            synchronized (this) {
                s.listeners.remove(listener);
            }
        };
    }

    /**
     * Publishes the persistence state to its observer.
     *
     * @param slot state associated with one storage key
     * @param phase current stage of the operation
     * @param error exception explaining the unsuccessful operation
     */
    private void emit(Slot slot, Phase phase, Throwable error) {
        slot.state = new State(phase, slot.generation, slot.pending != null, error);
        for (var listener : List.copyOf(slot.listeners)) listener.accept(slot.state);
    }

    /**
     * Begins loading saved state and exposes completion to the caller.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Loaded> loadAsync(GridSetupStore.Key key) {
        synchronized (this) {
            requireOpen();
            emit(slot(key), Phase.LOADING, null);
        }
        return submit(() -> {
            Slot target;
            synchronized (this) {
                target = slot(key);
            }
            target.io.lock();
            try {
                GridSetupStore.Stored loaded = store.load(key);
                synchronized (this) {
                    return new Loaded(key, loaded, target.storageVersion);
                }
            } catch (Exception failure) {
                synchronized (this) {
                    emit(target, Phase.ERROR, failure);
                }
                throw failure;
            } finally {
                target.io.unlock();
            }
        });
    }

    /** Called only after the grid has successfully validated/published this loaded setup.
     * @param loaded setup and revision obtained by the preceding read
     * @param discardedOwnGeneration generation of local changes discarded by this reload
     */
    public synchronized void adopt(Loaded loaded, long discardedOwnGeneration) {
        requireOpen();
        Slot s = slot(loaded.key());
        if (s.storageVersion == loaded.storageVersion()) s.revision = loaded.stored().revision();
        if (s.pending != null && s.pending.generation() == discardedOwnGeneration) {
            s.pending = null;
            if (s.delay != null) s.delay.cancel(false);
        }
        emit(s, s.pending == null ? Phase.SAVED : Phase.PENDING, null);
    }

    /**
     * Records a configuration change for persistence in its storage slot.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @param setup grid configuration to apply or persist
     * @param owner object responsible for the target's lifecycle
     * @return generation assigned to the accepted setup change
     */
    public synchronized long accept(GridSetupStore.Key key, GridSetup setup, Object owner) {
        return accept(key, setup, owner, false);
    }

    /**
     * Accepts the current setup for an explicit overwrite after a storage conflict.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @param setup grid configuration to apply or persist
     * @param owner object responsible for the target's lifecycle
     * @return generation assigned to the accepted setup change
     */
    public synchronized long acceptOverwrite(
            GridSetupStore.Key key, GridSetup setup, Object owner) {
        return accept(key, setup, owner, true);
    }

    /**
     * Records a configuration change for persistence in its storage slot.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @param setup grid configuration to apply or persist
     * @param owner object responsible for the target's lifecycle
     * @param overwrite whether to replace conflicting stored state
     * @return generation assigned to the accepted setup change
     */
    private long accept(GridSetupStore.Key key, GridSetup setup, Object owner, boolean overwrite) {
        requireOpen();
        Slot s = slot(key);
        // Owner is an attribution token, never retained: it may be a closed UI view.
        Objects.requireNonNull(owner);
        s.pending = new Pending(++s.generation, Objects.requireNonNull(setup), overwrite);
        if (s.delay != null) s.delay.cancel(false);
        emit(s, Phase.PENDING, null);
        long acceptedGeneration = s.generation;
        s.delay =
                worker.schedule(
                        () -> {
                            try {
                                write(key, acceptedGeneration);
                            } catch (Exception ignored) {
                                /* retained and exposed through state */
                            }
                        },
                        debounceMillis,
                        TimeUnit.MILLISECONDS);
        return s.generation;
    }

    /** Explicit user recovery: still performs a conditional write against a fresh revision.
     * @param key grid identifier and optional context selecting the stored setup
     * @param setup grid configuration to apply or persist
     * @param owner object responsible for the target's lifecycle
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Void> overwriteAsync(
            GridSetupStore.Key key, GridSetup setup, Object owner) {
        synchronized (this) {
            accept(key, setup, owner, true);
        }
        return retryAsync(key);
    }

    /**
     * Resubmits the failed persistence operation and exposes its completion.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Void> retryAsync(GridSetupStore.Key key) {
        synchronized (this) {
            requireOpen();
            Slot s = slot(key);
            if (s.delay != null) s.delay.cancel(false);
        }
        return submit(() -> {
            write(key);
            return null;
        });
    }

    /**
     * Dispatches a pending configuration write and tracks the resulting revision.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @throws Exception if the underlying operation fails
     */
    private void write(GridSetupStore.Key key) throws Exception {
        write(key, -1);
    }

    /**
     * Dispatches a pending configuration write and tracks the resulting revision.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @param scheduledGeneration generation captured when this write was scheduled
     * @throws Exception if the underlying operation fails
     */
    private void write(GridSetupStore.Key key, long scheduledGeneration) throws Exception {
        Slot target;
        synchronized (this) {
            target = slot(key);
        }
        target.io.lock();
        try {
            writeLocked(key, scheduledGeneration);
        } finally {
            target.io.unlock();
        }
    }

    /**
     * Writes one pending generation while coordinating access to its storage slot.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @param scheduledGeneration generation captured when this write was scheduled
     * @throws Exception if the underlying operation fails
     */
    private void writeLocked(GridSetupStore.Key key, long scheduledGeneration) throws Exception {
        Pending pending;
        String expected;
        synchronized (this) {
            Slot s = slot(key);
            pending = s.pending;
            if (pending == null
                    || closed
                    || (scheduledGeneration >= 0 && pending.generation() != scheduledGeneration))
                return;
            expected = s.revision;
            emit(s, Phase.SAVING, null);
        }
        try {
            if (pending.overwrite()) expected = store.revision(key);
            if (expected == null)
                throw new IllegalStateException(
                        "Load or explicitly reset the saved setup before writing");
            String revision = store.save(key, expected, pending.setup());
            synchronized (this) {
                Slot s = slot(key);
                s.revision = revision;
                s.storageVersion++;
                if (s.pending != null && s.pending.generation() == pending.generation())
                    s.pending = null;
                emit(s, s.pending == null ? Phase.SAVED : Phase.PENDING, null);
            }
        } catch (Exception failure) {
            synchronized (this) {
                emit(
                        slot(key),
                        failure instanceof GridSetupStore.Conflict ? Phase.CONFLICT : Phase.ERROR,
                        failure);
            }
            throw failure;
        }
    }

    /**
     * Waits for pending persistence work to finish asynchronously.
     *
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Void> flushAsync() {
        synchronized (this) {
            if (closed) return CompletableFuture.completedFuture(null);
            cancelDelays();
        }
        return submit(() -> {
            flush();
            return null;
        });
    }

    /** Cancels scheduled debounce timers for pending writes. */
    private void cancelDelays() {
        slots.values()
                .forEach(s -> {
                    if (s.delay != null) s.delay.cancel(false);
                });
    }

    /**
     * Completes outstanding configuration writes.
     *
     * @throws Exception if the underlying operation fails
     */
    private void flush() throws Exception {
        while (true) {
            List<GridSetupStore.Key> pending;
            synchronized (this) {
                pending =
                        slots.entrySet().stream()
                                .filter(e -> e.getValue().pending != null)
                                .map(Map.Entry::getKey)
                                .toList();
            }
            if (pending.isEmpty()) return;
            for (var key : pending) write(key);
        }
    }

    /**
     * Begins closing persistence and returns its completion to the caller.
     *
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Void> closeAsync() {
        synchronized (this) {
            if (closed) return CompletableFuture.completedFuture(null);
            if (closing) throw new IllegalStateException("Close already pending");
            closing = true;
            cancelDelays();
        }
        return submit(() -> {
            try {
                flush();
                finishClose();
                return null;
            } catch (Exception failure) {
                synchronized (this) {
                    closing = false;
                }
                throw failure;
            }
        });
    }

    /** Explicit quit-without-saving path. It cannot undo a write already committed.
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Void> discardAndCloseAsync() {
        synchronized (this) {
            if (closed) return CompletableFuture.completedFuture(null);
            closing = true;
            cancelDelays();
            slots.values().forEach(s -> s.pending = null);
        }
        return submit(() -> {
            finishClose();
            return null;
        });
    }

    /** Completes pending writes and releases the persistence lifecycle. */
    private void finishClose() {
        // A supplied scheduler may have multiple workers. Drain all in-flight slot I/O
        // before publishing CLOSED, including an already-committing discarded write.
        List<Slot> targets;
        synchronized (this) {
            targets = List.copyOf(slots.values());
        }
        targets.forEach(s -> s.io.lock());
        try {
            finishCloseLocked();
        } finally {
            for (int index = targets.size() - 1; index >= 0; index--)
                targets.get(index).io.unlock();
        }
    }

    /** Completes shutdown while holding the configuration lifecycle lock. */
    private void finishCloseLocked() {
        synchronized (this) {
            closed = true;
            closing = false;
            slots.values()
                    .forEach(s -> {
                        emit(s, Phase.CLOSED, null);
                        s.listeners.clear();
                    });
        }
        if (ownsWorker) worker.shutdown();
    }

    /**
     * Schedules the requested persistence operation on its worker.
     *
     * @param <V> type of the associated value
     * @param action operation to execute when the caller is ready
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    private <V> CompletionStage<V> submit(Callable<V> action) {
        CompletableFuture<V> future = new CompletableFuture<>();
        try {
            worker.execute(() -> {
                try {
                    future.complete(action.call());
                } catch (Exception failure) {
                    future.completeExceptionally(failure);
                }
            });
        } catch (RejectedExecutionException failure) {
            future.completeExceptionally(failure);
        }
        return future;
    }
}
