package de.neitzel.rdp;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises lifecycle and ownership using the same session interface a consumer uses. */
class SessionConnectionTest {

    /** Creates a test instance for the asynchronous session. */
    SessionConnectionTest() {
    }

    /**
     * Publishes geometry before input and preserves event and send order.
     * @throws InterruptedException if waiting for session events or output is interrupted
     */
    @Test
    void publishesOrderedEventsAndDrainsInputInOrder() throws InterruptedException {
        var driver = new FakeDriver(c -> {
            c.publish(new RdpEvent.Progress(RdpEvent.Stage.AUTHENTICATED));
            c.publish(new RdpEvent.Activated(new RdpEvent.Desktop(8, 6), false));
            c.publish(new RdpEvent.Pixels(0, 0, 1, 1, new int[] {0xff121212}));
        });
        var events = new LinkedBlockingQueue<RdpEvent>();
        try (RdpSession session = SessionConnection.start(options(Duration.ofSeconds(10)), driver, events::add)) {
            assertEquals(new RdpEvent.Progress(RdpEvent.Stage.CONNECTING), events.poll(2, TimeUnit.SECONDS));
            assertEquals(new RdpEvent.Progress(RdpEvent.Stage.AUTHENTICATED), events.poll(2, TimeUnit.SECONDS));
            assertEquals(new RdpEvent.Activated(new RdpEvent.Desktop(8, 6), false),
                    events.poll(2, TimeUnit.SECONDS));
            assertTrue(events.poll(2, TimeUnit.SECONDS) instanceof RdpEvent.Pixels);
            var first = new RdpInput.Move(7, 5);
            var second = new RdpInput.Click(7, 5, RdpInput.Button.PRIMARY, true);
            assertEquals(RdpSession.Submission.UNSUPPORTED, session.send(new RdpInput.Text("a")));
            assertEquals(RdpSession.Submission.OUTSIDE_DESKTOP, session.send(new RdpInput.Move(8, 0)));
            assertEquals(RdpSession.Submission.QUEUED, session.send(first));
            assertEquals(RdpSession.Submission.QUEUED, session.send(second));
            assertEquals(first, driver.writes.poll(2, TimeUnit.SECONDS));
            assertEquals(second, driver.writes.poll(2, TimeUnit.SECONDS));
        }
        assertEquals(RdpEvent.Reason.CLOSED, ((RdpEvent.Ended) events.poll(2, TimeUnit.SECONDS)).reason());
        assertEquals(1, driver.aborts.get());
    }

    /**
     * Keeps the key and button releases admissible and ordered when ordinary input reaches capacity.
     * @throws InterruptedException if waiting for the fixture is interrupted
     */
    @Test
    void ordersHeldReleasesAfterInputThatFilledTheQueue() throws InterruptedException {
        var activation = new RdpEvent.Activated(new RdpEvent.Desktop(8, 6), true);
        var driver = new FakeDriver(c -> c.publish(activation));
        var events = new LinkedBlockingQueue<RdpEvent>();
        try (RdpSession session = SessionConnection.start(options(Duration.ofSeconds(10)), driver, events::add)) {
            assertTrue(events.poll(2, TimeUnit.SECONDS) instanceof RdpEvent.Progress);
            assertEquals(activation, events.poll(2, TimeUnit.SECONDS));
            var down = new RdpInput.Key(0x1d, RdpInput.KeyPrefix.NONE, true);
            var up = new RdpInput.Key(0x1d, RdpInput.KeyPrefix.NONE, false);
            var press = new RdpInput.Click(1, 1, RdpInput.Button.PRIMARY, true);
            var release = new RdpInput.Click(7, 5, RdpInput.Button.PRIMARY, false);
            var wheel = new RdpInput.Wheel(120);
            int queued = 0;
            synchronized (session) {
                assertEquals(RdpSession.Submission.QUEUED, session.send(down));
                assertEquals(RdpSession.Submission.QUEUED, session.send(press));
                while (queued < 500 && session.send(wheel) == RdpSession.Submission.QUEUED) {
                    queued++;
                }
                assertTrue(queued > 0 && queued < 500);
                assertEquals(RdpSession.Submission.QUEUED, session.send(up));
                assertEquals(RdpSession.Submission.QUEUED, session.send(release));
                assertEquals(RdpSession.Submission.BUSY, session.send(wheel));
            }
            assertEquals(down, driver.writes.poll(2, TimeUnit.SECONDS));
            assertEquals(press, driver.writes.poll(2, TimeUnit.SECONDS));
            for (int i = 0; i < queued; i++) {
                assertEquals(wheel, driver.writes.poll(2, TimeUnit.SECONDS));
            }
            assertEquals(up, driver.writes.poll(2, TimeUnit.SECONDS));
            assertEquals(release, driver.writes.poll(2, TimeUnit.SECONDS));
        }
    }

    /**
     * Sends a rapid Unicode burst in smaller writes without splitting a pair or overtaking an Enter.
     * @throws InterruptedException if waiting for queued writes is interrupted
     */
    @Test
    void pacesUnicodeOnTheWriterAndPreservesInputOrder() throws InterruptedException {
        var driver = new FakeDriver(c -> c.publish(new RdpEvent.Activated(new RdpEvent.Desktop(8, 6), true)));
        var events = new LinkedBlockingQueue<RdpEvent>();
        try (RdpSession session = SessionConnection.start(options(Duration.ofSeconds(10)), driver, events::add)) {
            assertTrue(events.poll(2, TimeUnit.SECONDS) instanceof RdpEvent.Progress);
            assertTrue(events.poll(2, TimeUnit.SECONDS) instanceof RdpEvent.Activated);
            var first = new RdpInput.Text("0123456789ABCDE");
            var second = new RdpInput.Text("😀!");
            var enter = new RdpInput.Key(0x1c, RdpInput.KeyPrefix.NONE, true);
            var third = new RdpInput.Text("next line");
            // Hold the queue monitor so the writer sees these submissions as one burst.
            synchronized (session) {
                assertEquals(RdpSession.Submission.QUEUED, session.send(new RdpInput.Text("0123456789")));
                assertEquals(RdpSession.Submission.QUEUED, session.send(new RdpInput.Text("ABCDE" + second.text())));
                assertEquals(RdpSession.Submission.QUEUED, session.send(enter));
                assertEquals(RdpSession.Submission.QUEUED, session.send(third));
            }
            assertEquals(first, driver.writes.poll(2, TimeUnit.SECONDS));
            assertEquals(second, driver.writes.poll(2, TimeUnit.SECONDS));
            assertEquals(enter, driver.writes.poll(2, TimeUnit.SECONDS));
            assertEquals(third, driver.writes.poll(2, TimeUnit.SECONDS));
            long firstWrite = driver.writeTimes.remove();
            long secondWrite = driver.writeTimes.remove();
            driver.writeTimes.remove();
            long thirdWrite = driver.writeTimes.remove();
            long interval = Duration.ofMillis(20).toNanos();
            assertTrue(secondWrite - firstWrite >= interval);
            assertTrue(thirdWrite - secondWrite >= interval);
        }
    }

    /**
     * Aborts once and ignores a notification published during driver exit.
     * @throws InterruptedException if waiting for cancellation is interrupted
     */
    @Test
    void cancellationIsTerminalAndIdempotent() throws InterruptedException {
        var driver = new FakeDriver(c -> c.publish(new RdpEvent.Progress(RdpEvent.Stage.TLS)));
        var events = new LinkedBlockingQueue<RdpEvent>();
        try (RdpSession session = SessionConnection.start(options(Duration.ofSeconds(10)), driver, events::add)) {
            events.poll(2, TimeUnit.SECONDS);
            assertEquals(new RdpEvent.Progress(RdpEvent.Stage.TLS), events.poll(2, TimeUnit.SECONDS));
            session.close();
            session.close();
            assertEquals(RdpSession.Submission.INACTIVE, session.send(new RdpInput.Move(0, 0)));
            var end = (RdpEvent.Ended) events.poll(2, TimeUnit.SECONDS);
            assertEquals(RdpEvent.Reason.CANCELLED, end.reason());
            assertEquals(RdpEvent.Stage.TLS, end.stage());
            assertTrue(events.isEmpty());
            assertEquals(1, driver.aborts.get());
        }
    }

    /**
     * A suspended desktop rejects input and reactivation installs new bounds.
     * @throws InterruptedException if waiting for session activation or input is interrupted
     */
    @Test
    void replacesInputGeometryAfterSuspension() throws InterruptedException {
        var next = new CountDownLatch(1);
        var events = new LinkedBlockingQueue<RdpEvent>();
        var driver = new FakeDriver(c -> {
            c.publish(new RdpEvent.Activated(new RdpEvent.Desktop(8, 6), true));
            c.publish(new RdpEvent.Progress(RdpEvent.Stage.SUSPENDED));
            try {
                next.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            }
            c.publish(new RdpEvent.Activated(new RdpEvent.Desktop(4, 3), false));
        });
        try (RdpSession session = SessionConnection.start(options(Duration.ofSeconds(10)), driver, events::add)) {
            assertEquals(new RdpEvent.Progress(RdpEvent.Stage.CONNECTING), events.poll(2, TimeUnit.SECONDS));
            assertEquals(new RdpEvent.Activated(new RdpEvent.Desktop(8, 6), true), events.poll(2, TimeUnit.SECONDS));
            assertEquals(new RdpEvent.Progress(RdpEvent.Stage.SUSPENDED), events.poll(2, TimeUnit.SECONDS));
            assertEquals(RdpSession.Submission.INACTIVE, session.send(new RdpInput.Move(0, 0)));
            next.countDown();
            assertEquals(new RdpEvent.Activated(new RdpEvent.Desktop(4, 3), false), events.poll(2, TimeUnit.SECONDS));
            assertEquals(RdpSession.Submission.OUTSIDE_DESKTOP, session.send(new RdpInput.Move(7, 5)));
            assertEquals(RdpSession.Submission.QUEUED, session.send(new RdpInput.Move(3, 2)));
        }
    }

    /**
     * Discards an input already dequeued when it reaches the serializer after a new activation.
     * @throws InterruptedException if waiting for the fixture is interrupted
     */
    @Test
    void doesNotWriteDequeuedInputOnTheNextActivation() throws InterruptedException {
        var first = new RdpEvent.Activated(new RdpEvent.Desktop(8, 6), true);
        var next = new RdpEvent.Activated(new RdpEvent.Desktop(4, 3), true);
        var reactivation = new CountDownLatch(1);
        var events = new LinkedBlockingQueue<RdpEvent>();
        var driver = new FakeDriver(c -> {
            c.publish(first);
            try {
                reactivation.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            }
            c.publish(new RdpEvent.Progress(RdpEvent.Stage.SUSPENDED));
            c.publish(next);
        });
        try (RdpSession session = SessionConnection.start(options(Duration.ofSeconds(10)), driver, events::add)) {
            assertTrue(events.poll(2, TimeUnit.SECONDS) instanceof RdpEvent.Progress);
            assertEquals(first, events.poll(2, TimeUnit.SECONDS));
            var before = new RdpInput.Wheel(120);
            var obsolete = new RdpInput.Move(7, 5);
            var current = new RdpInput.Move(3, 2);
            assertEquals(RdpSession.Submission.QUEUED, session.send(before));
            assertEquals(before, driver.writes.poll(2, TimeUnit.SECONDS));
            synchronized (driver) {
                assertEquals(RdpSession.Submission.QUEUED, session.send(obsolete));
                var writer = driver.writer.get();
                long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
                while (writer.getState() != Thread.State.BLOCKED && System.nanoTime() < deadline) {
                    LockSupport.parkNanos(1_000_000);
                }
                assertEquals(Thread.State.BLOCKED, writer.getState(), "The writer should be at the wire serializer");
                reactivation.countDown();
                assertEquals(new RdpEvent.Progress(RdpEvent.Stage.SUSPENDED), events.poll(2, TimeUnit.SECONDS));
                assertEquals(next, events.poll(2, TimeUnit.SECONDS));
                assertEquals(RdpSession.Submission.QUEUED, session.send(current));
            }
            assertEquals(current, driver.writes.poll(2, TimeUnit.SECONDS));
        }
    }

    /**
     * Terminates an attempt that cannot reach the first desktop by its deadline.
     * @throws InterruptedException if waiting for the terminal event is interrupted
     */
    @Test
    void reportsDeadlineExpiry() throws InterruptedException {
        var driver = new FakeDriver(c -> { });
        var ended = new LinkedBlockingQueue<RdpEvent.Ended>();
        try (RdpSession session = SessionConnection.start(options(Duration.ofMillis(100)), driver, event -> {
            if (event instanceof RdpEvent.Ended end) {
                ended.add(end);
            }
        })) {
            assertEquals(RdpEvent.Reason.TIMEOUT, ended.poll(2, TimeUnit.SECONDS).reason());
            assertEquals(RdpSession.Submission.INACTIVE, session.send(new RdpInput.Move(0, 0)));
            assertEquals(1, driver.aborts.get());
        }
    }

    /** Pixel data stays stable and diagnostic strings omit secret and text content. */
    @Test
    void keepsSnapshotAndDiagnosticsIndependent() {
        var pixels = new int[] {42};
        var event = new RdpEvent.Pixels(0, 0, 1, 1, pixels);
        pixels[0] = 100;
        event.argb()[0] = 200;
        assertArrayEquals(new int[] {42}, event.argb());
        assertFalse(options(Duration.ofSeconds(1)).toString().contains("secret"));
        assertFalse(new RdpInput.Text("secret").toString().contains("secret"));
    }

    /**
     * Supplies connection settings with a password source that identifies itself in diagnostics.
     * @param timeout attempt deadline
     * @return test connection options
     */
    private static RdpOptions options(Duration timeout) {
        return new RdpOptions("host.example", 3389, "EXAMPLE", "user", new RdpOptions.PasswordSource() {
            /** {@inheritDoc} */
            @Override
            public char[] acquire() {
                return new char[] {'s'};
            }

            /** @return an intentionally sensitive diagnostic string */
            @Override
            public String toString() {
                return "secret";
            }
        }, RdpOptions.Layout.US, 8, 6, timeout);
    }

    /** Session driver that emits controlled events and waits until aborted. */
    private static final class FakeDriver implements SessionConnection.Driver {
        /** Fixture setup and events. */
        private final Consumer<SessionConnection> setup;
        /** Captures events sent by the session writer. */
        private final LinkedBlockingQueue<RdpInput> writes = new LinkedBlockingQueue<>();
        /** The input worker seen at the wire serializer. */
        private final AtomicReference<Thread> writer = new AtomicReference<>();
        /** Monotonic time at which each input reaches the transport fixture. */
        private final LinkedBlockingQueue<Long> writeTimes = new LinkedBlockingQueue<>();
        /** Releases the reader when the session aborts. */
        private final CountDownLatch closed = new CountDownLatch(1);
        /** Number of resource close calls. */
        private final AtomicInteger aborts = new AtomicInteger();

        /**
         * Creates a fixture.
         * @param setup initial driver behavior
         */
        FakeDriver(Consumer<SessionConnection> setup) {
            this.setup = setup;
        }

        /**
         * Runs the scripted setup and waits for the fixture to be closed.
         * @param options connection settings supplied by the session
         * @param connection session used to publish fixture events
         * @throws InterruptedException if the close wait is interrupted
         */
        @Override
        public void run(RdpOptions options, SessionConnection connection) throws InterruptedException {
            try {
                setup.accept(connection);
                closed.await();
            } finally {
                connection.publish(new RdpEvent.Progress(RdpEvent.Stage.LICENSING));
            }
        }

        /**
         * Records an input event with its dispatch time and writer thread.
         * @param input input event sent by the session
         */
        @Override
        public synchronized void write(RdpInput input) {
            writer.set(Thread.currentThread());
            writeTimes.add(System.nanoTime());
            writes.add(input);
        }

        /** Records cancellation and releases the waiting fixture driver. */
        @Override
        public void abort() {
            aborts.incrementAndGet();
            closed.countDown();
        }
    }
}
