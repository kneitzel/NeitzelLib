package de.neitzel.grid;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** Exercises grid configuration through its observable behavior and failure cases. */
class GridConfigurationTest {

    /** Creates the GridConfigurationTest fixture. */
    GridConfigurationTest() {}

    /**
     * Provides the setup step used by {@code GridConfigurationTest}.
     *
     * @param width extent in logical pixels
     * @return the setup step used by {@code GridConfigurationTest}
     */
    static GridSetup setup(double width) {
        return new GridSetup(
                2,
                "records",
                1,
                List.of(new GridSetup.ColumnState("type", "text", new ColumnWidth.Explicit(width))),
                List.of(),
                List.of(),
                new PageRequest.Paged(0, 50),
                new GroupingSetup(List.of("type"), List.of()));
    }

    /** Storage key shared by competing fixture views. */
    static final GridSetupStore.Key KEY = new GridSetupStore.Key("records", null);

    /** Supplies the memory store fixture for {@code GridConfigurationTest}. */
    static final class MemoryStore implements GridSetupStore {

        /** Creates the MemoryStore fixture. */
        MemoryStore() {}

        /** Value to read or apply. */
        GridSetup value;
        /** Token compared with the store on the next write. */
        int revision;
        /** Number of writes observed by the in-memory setup store. */
        int writes;
        /** Makes the fixture store reject its next write. */
        boolean fail;

        /**
         * Provides the load step used by {@code GridConfigurationTest}.
         *
         * @param key grid identifier and optional context selecting the stored setup
         * @return the load step used by {@code GridConfigurationTest}
         */
        public synchronized Stored load(Key key) {
            return new Stored(value, Integer.toString(revision));
        }

        /**
         * Reads the revision token assigned by the test store.
         *
         * @param key grid identifier and optional context selecting the stored setup
         * @return the revision token assigned by the test store
         */
        public synchronized String revision(Key key) {
            return Integer.toString(revision);
        }

        /**
         * Stores the fixture setup and records its revision for conflict checks.
         *
         * @param key grid identifier and optional context selecting the stored setup
         * @param expected outcome expected from the exercised behavior
         * @param setup grid configuration to apply or persist
         * @return revision identifying the newly stored setup
         * @throws IOException if the input or output operation cannot be completed
         */
        public synchronized String save(Key key, String expected, GridSetup setup)
                throws IOException {
            if (fail) throw new IOException("disk unavailable");
            if (!expected.equals(Integer.toString(revision))) throw new Conflict();
            value = setup;
            writes++;
            return Integer.toString(++revision);
        }
    }

    /**
     * Creates the configuration object backed by the test store and scheduler.
     *
     * @param store persistent storage responsible for grid setup revisions
     * @return the configuration object backed by the test store and scheduler
     */
    static GridApplicationConfiguration config(MemoryStore store) {
        return new GridApplicationConfiguration(
                "Example",
                store,
                Duration.ofHours(1),
                Executors.newSingleThreadScheduledExecutor(),
                true);
    }

    /**
     * Provides the load step used by {@code GridConfigurationTest}.
     *
     * @param config settings applied to the target operation
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    static void load(GridApplicationConfiguration config) throws Exception {
        config.adopt(config.loadAsync(KEY).toCompletableFuture().get(5, TimeUnit.SECONDS), -1);
    }

    /**
     * Verifies that the implementation coalesces whole snapshots and does not save unchanged loads or close.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void coalescesWholeSnapshotsAndDoesNotSaveUnchangedLoadsOrClose() throws Exception {
        var store = new MemoryStore();
        var config = config(store);
        load(config);
        assertEquals(0, store.writes);
        config.accept(KEY, setup(100), new Object());
        config.accept(KEY, setup(200), new Object());
        config.flushAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
        assertEquals(setup(200), store.value);
        assertEquals(1, store.writes);
        config.closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
        assertEquals(1, store.writes);
    }

    /**
     * Checks that failed close retains latest unsaved state and can retry.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void failedCloseRetainsLatestUnsavedStateAndCanRetry() throws Exception {
        var store = new MemoryStore();
        var config = config(store);
        load(config);
        config.accept(KEY, setup(100), this);
        config.flushAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
        store.fail = true;
        config.accept(KEY, setup(200), this);
        assertThrows(
                ExecutionException.class,
                () -> config.closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS));
        assertEquals(setup(100), store.value);
        assertTrue(config.state(KEY).dirty());
        store.fail = false;
        config.retryAsync(KEY).toCompletableFuture().get(5, TimeUnit.SECONDS);
        assertEquals(setup(200), store.value);
        config.closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
    }

    /**
     * Checks that reload cannot discard another views newer generation.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void reloadCannotDiscardAnotherViewsNewerGeneration() throws Exception {
        var store = new MemoryStore();
        var config = config(store);
        load(config);
        long old = config.accept(KEY, setup(100), this);
        var read = config.loadAsync(KEY).toCompletableFuture().get(5, TimeUnit.SECONDS);
        config.accept(KEY, setup(200), new Object());
        config.adopt(read, old);
        assertTrue(config.state(KEY).dirty());
        config.flushAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
        assertEquals(setup(200), store.value);
        config.closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
    }

    /**
     * Verifies that the implementation cross instance conflict requires explicit overwrite and discard close does not write.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void crossInstanceConflictRequiresExplicitOverwriteAndDiscardCloseDoesNotWrite()
            throws Exception {
        var store = new MemoryStore();
        var first = config(store);
        var second = config(store);
        load(first);
        load(second);
        first.accept(KEY, setup(100), first);
        first.flushAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
        second.accept(KEY, setup(200), second);
        assertThrows(
                ExecutionException.class,
                () -> second.flushAsync().toCompletableFuture().get(5, TimeUnit.SECONDS));
        assertEquals(GridApplicationConfiguration.Phase.CONFLICT, second.state(KEY).phase());
        second.overwriteAsync(KEY, setup(200), second)
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        assertEquals(setup(200), store.value);
        second.accept(KEY, setup(300), second);
        second.discardAndCloseAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
        assertEquals(setup(200), store.value);
        first.closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
    }

    /**
     * Checks that debounce waits for quiet period rather than saving every change.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void debounceWaitsForQuietPeriodRatherThanSavingEveryChange() throws Exception {
        var store = new MemoryStore();
        var clock = new Clock();
        var config =
                new GridApplicationConfiguration(
                        "Example", store, Duration.ofMillis(500), clock, false);
        load(config);
        config.accept(KEY, setup(100), this);
        clock.advance(499);
        assertEquals(0, store.writes);
        config.accept(KEY, setup(200), this);
        clock.advance(1);
        assertEquals(0, store.writes);
        clock.advance(499);
        assertEquals(1, store.writes);
        assertEquals(setup(200), store.value);
        config.closeAsync().toCompletableFuture().get();
    }

    /**
     * Checks that discard close waits for an already committing write on a parallel scheduler.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void discardCloseWaitsForAnAlreadyCommittingWriteOnAParallelScheduler() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var closed = new CountDownLatch(1);
        var backing = new MemoryStore();
        GridSetupStore store =
                new GridSetupStore() {
                    /** {@inheritDoc} */
                    public Stored load(Key key) {
                        return backing.load(key);
                    }

                    /** {@inheritDoc} */
                    public String revision(Key key) {
                        return backing.revision(key);
                    }

                    /** {@inheritDoc} */
                    public String save(Key key, String revision, GridSetup setup)
                            throws IOException {
                        entered.countDown();
                        try {
                            if (!release.await(5, TimeUnit.SECONDS))
                                throw new IOException("Timed out");
                        } catch (InterruptedException failure) {
                            Thread.currentThread().interrupt();
                            throw new IOException(failure);
                        }
                        return backing.save(key, revision, setup);
                    }
                };
        var worker = Executors.newScheduledThreadPool(2);
        var config =
                new GridApplicationConfiguration(
                        "Example", store, Duration.ofHours(1), worker, true);
        load(config);
        config.observe(
                KEY,
                state -> {
                    if (state.phase() == GridApplicationConfiguration.Phase.CLOSED)
                        closed.countDown();
                });
        config.accept(KEY, setup(100), this);
        var write = config.retryAsync(KEY);
        assertTrue(entered.await(5, TimeUnit.SECONDS));
        var close = config.discardAndCloseAsync();
        try {
            assertFalse(closed.await(100, TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
        }
        close.toCompletableFuture().get(5, TimeUnit.SECONDS);
        write.toCompletableFuture().get(5, TimeUnit.SECONDS);
        assertEquals(GridApplicationConfiguration.Phase.CLOSED, config.state(KEY).phase());
        assertFalse(config.state(KEY).dirty());
    }

    /** Deterministic scheduled worker: no wall-clock sleeps in debounce assertions. */
    static final class Clock extends java.util.concurrent.AbstractExecutorService
            implements java.util.concurrent.ScheduledExecutorService {

        /** Creates the Clock fixture. */
        Clock() {}

        /** Current timestamp on the deterministic scheduler. */
        long now;
        /** Whether the test scheduler has stopped accepting work. */
        boolean shutdown;
        /** Pending tasks awaiting the simulated clock. */
        final List<Job> jobs = new ArrayList<>();

        /** Supplies the job fixture for {@code GridConfigurationTest}. */
        static final class Job extends java.util.concurrent.FutureTask<Void>
                implements java.util.concurrent.ScheduledFuture<Void> {
            /** Deadline on the deterministic test clock. */
            final long due;

            /**
             * Initializes the job fixture for {@code GridConfigurationTest}.
             *
             * @param action operation to execute when the caller is ready
             * @param due deadline on the deterministic test clock
             */
            Job(Runnable action, long due) {
                super(action, null);
                this.due = due;
            }

            /**
             * Reads duration before the callback runs.
             *
             * @param unit time unit used for the supplied duration
             * @return duration before the callback runs
             */
            public long getDelay(java.util.concurrent.TimeUnit unit) {
                return unit.convert(due, java.util.concurrent.TimeUnit.MILLISECONDS);
            }

            /**
             * Orders scheduled tasks by their fixture execution time.
             *
             * @param other second value used in the comparison
             * @return negative, zero or positive comparison result in the requested ordering
             */
            public int compareTo(java.util.concurrent.Delayed other) {
                return Long.compare(due, ((Job) other).due);
            }
        }

        /**
         * Advances the fixture clock to execute scheduled persistence work.
         *
         * @param millis duration in milliseconds
         */
        void advance(long millis) {
            now += millis;
            var ready = jobs.stream().filter(job -> job.due <= now).toList();
            jobs.removeAll(ready);
            ready.forEach(Job::run);
        }

        /**
         * Registers a delayed operation with the test scheduler.
         *
         * @param action operation to execute when the caller is ready
         * @param delay duration before the callback runs
         * @param unit time unit used for the supplied duration
         * @return handle representing the scheduled fixture operation
         */
        public java.util.concurrent.ScheduledFuture<?> schedule(
                Runnable action, long delay, java.util.concurrent.TimeUnit unit) {
            var job = new Job(action, now + unit.toMillis(delay));
            jobs.add(job);
            return job;
        }

        /**
         * Registers a delayed operation with the test scheduler.
         *
         * @param <V> type of the associated value
         * @param action operation to execute when the caller is ready
         * @param delay duration before the callback runs
         * @param unit time unit used for the supplied duration
         * @return handle representing the scheduled fixture operation
         */
        public <V> java.util.concurrent.ScheduledFuture<V> schedule(
                java.util.concurrent.Callable<V> action,
                long delay,
                java.util.concurrent.TimeUnit unit) {
            throw new UnsupportedOperationException();
        }

        /**
         * Implements the scheduler fixture's contract for repeated operations.
         *
         * @param r operation submitted to the fixture executor
         * @param a numeric argument supplied to the operation
         * @param b numeric argument supplied to the operation
         * @param u time unit used for the supplied duration
         * @return handle representing the scheduled fixture operation
         */
        public java.util.concurrent.ScheduledFuture<?> scheduleAtFixedRate(
                Runnable r, long a, long b, java.util.concurrent.TimeUnit u) {
            throw new UnsupportedOperationException();
        }

        /**
         * Implements the scheduler fixture's contract for repeated operations.
         *
         * @param r operation submitted to the fixture executor
         * @param a numeric argument supplied to the operation
         * @param b numeric argument supplied to the operation
         * @param u time unit used for the supplied duration
         * @return handle representing the scheduled fixture operation
         */
        public java.util.concurrent.ScheduledFuture<?> scheduleWithFixedDelay(
                Runnable r, long a, long b, java.util.concurrent.TimeUnit u) {
            throw new UnsupportedOperationException();
        }

        /**
         * Runs work under control of the test executor.
         *
         * @param command operation invoked by the executor or UI action
         */
        public void execute(Runnable command) {
            command.run();
        }

        /** Ends the test executor's lifecycle. */
        public void shutdown() {
            shutdown = true;
        }

        /**
         * Ends the test executor's lifecycle.
         *
         * @return tasks that were queued when the fixture executor was stopped
         */
        public List<Runnable> shutdownNow() {
            shutdown = true;
            return List.of();
        }

        /**
         * Reports whether the test scheduler has stopped accepting work.
         *
         * @return whether the test scheduler has stopped accepting work
         */
        public boolean isShutdown() {
            return shutdown;
        }

        /**
         * Reports terminated.
         *
         * @return {@code true} when {@code shutdown} evaluates to true
         */
        public boolean isTerminated() {
            return shutdown;
        }

        /**
         * Exposes whether the test scheduler has stopped accepting work.
         *
         * @param timeout maximum wait before abandoning the operation
         * @param unit time unit used for the supplied duration
         * @return whether the test scheduler has stopped accepting work
         */
        public boolean awaitTermination(long timeout, java.util.concurrent.TimeUnit unit) {
            return shutdown;
        }
    }
}
