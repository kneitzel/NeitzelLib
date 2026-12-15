package de.neitzel.chess.game;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

import de.neitzel.chess.Side;

/** Two-player chess clock driven by an injectable monotonic nanosecond source. */
public final class GameClock {

    /** Time control throughout the game. */
    private final Settings settings;
    /** Source of elapsed-time readings. */
    private final LongSupplier nanos;
    /** White time at the last transition, in nanoseconds. */
    private long white;
    /** Black time at the last transition, in nanoseconds. */
    private long black;
    /** Whose clock can tick. */
    private Side active;
    /** Whether time is currently being charged. */
    private boolean running;
    /** Monotonic time at the last transition. */
    private long started;

    /**
     * Starts the time control with the same allowance for both players.
     *
     * @param settings initial allowance and optional Fischer increment
     * @param active side to move
     * @param nanos injectable monotonic clock
     */
    public GameClock(Settings settings, Side active, LongSupplier nanos) {
        this(new Snapshot(settings, active, settings.initial(), settings.initial(), settings.timed(), false), nanos);
    }

    /**
     * Restores both remaining times without charging any time spent outside the session.
     *
     * @param snapshot saved clock state
     * @param nanos new monotonic clock for the active session
     */
    public GameClock(Snapshot snapshot, LongSupplier nanos) {
        this.settings = snapshot.settings();
        this.nanos = Objects.requireNonNull(nanos, "nanos");
        white = snapshot.white().toNanos();
        black = snapshot.black().toNanos();
        active = snapshot.active();
        running = snapshot.running();
        started = nanos.getAsLong();
    }

    /**
     * Takes a snapshot at a single reading of the monotonic clock.
     *
     * @return remaining times, active side and running state
     */
    public Snapshot snapshot() {
        return snapshot(nanos.getAsLong());
    }

    /**
     * Reads the stored balances without debiting elapsed time. Capture this immediately
     * after construction or a successful move to remember the exact start of a turn.
     * Pausing, resuming or restoring establishes a new reference point.
     *
     * @return both balances and clock state at the last transition
     */
    public Snapshot transitionSnapshot() {
        return snapshot(started);
    }

    /**
     * Evaluates both balances at the same time.
     *
     * @param now monotonic time in nanoseconds
     * @return relative clock state at that instant
     */
    private Snapshot snapshot(long now) {
        long left = remaining(now);
        return new Snapshot(settings, active, Duration.ofNanos(active == Side.WHITE ? left : white),
                Duration.ofNanos(active == Side.BLACK ? left : black), running && left > 0,
                settings.timed() && left == 0);
    }

    /**
     * Reports a flag at the current clock reading without changing the state.
     *
     * @return side that ran out of time
     */
    public Optional<Side> expired() {
        return settings.timed() && remaining(nanos.getAsLong()) == 0 ? Optional.of(active) : Optional.empty();
    }

    /**
     * Checks whether a move can be completed in the current mode.
     *
     * @return whether the clock is disabled or running with time remaining
     */
    public boolean permitsMove() {
        return !settings.timed() || running && expired().isEmpty();
    }

    /** Stops charging time after debiting elapsed time to the active player. */
    public void pause() {
        if (running) {
            store(active, remaining(nanos.getAsLong()));
            running = false;
        }
    }

    /** Resumes a paused timed session from its stored remaining time. */
    public void resume() {
        if (settings.timed() && !running && expired().isEmpty()) {
            started = nanos.getAsLong();
            running = true;
        }
    }

    /**
     * Commits a validated legal move at a single clock reading.
     * The supplied action plays the move and returns whether the game continues.
     * It is never invoked when a timed game is paused or the flag has already fallen.
     *
     * @param mover side completing the legal move
     * @param play action that plays it and checks for game termination
     * @return whether the legal move was committed before the flag
     * @throws IllegalArgumentException if the mover differs from the active side
     */
    public boolean completeMove(Side mover, BooleanSupplier play) {
        if (mover != active) {
            throw new IllegalArgumentException("Only the active side can complete a move");
        }
        long now = nanos.getAsLong();
        long left = remaining(now);
        if (settings.timed() && (!running || left == 0)) {
            return false;
        }
        boolean continues = play.getAsBoolean();
        long increment = settings.increment().toNanos();
        store(active, left + Math.min(increment, Long.MAX_VALUE - left));
        active = active.opposite();
        started = now;
        running = settings.timed() && continues;
        return true;
    }

    /**
     * Returns the active player's time remaining at the given clock reading.
     *
     * @param now monotonic clock reading
     * @return nonnegative nanoseconds remaining
     */
    private long remaining(long now) {
        long stored = active == Side.WHITE ? white : black;
        long elapsed = running ? Math.max(0, now - started) : 0;
        return Math.max(0, stored - elapsed);
    }

    /**
     * Records the time of one side after a transition.
     *
     * @param side side whose time is stored
     * @param remaining nanoseconds remaining
     */
    private void store(Side side, long remaining) {
        if (side == Side.WHITE) {
            white = remaining;
        } else {
            black = remaining;
        }
    }

    /**
     * Settings for disabled time, fixed time, or Fischer increment.
     *
     * @param initial initial allowance per player, zero to disable the clock
     * @param increment time awarded for each completed move, zero for fixed time
     */
    public record Settings(Duration initial, Duration increment) {

        /** Untimed games never charge time or grant an increment. */
        public static final Settings UNTIMED = new Settings(Duration.ZERO, Duration.ZERO);

        /**
         * Validates nonnegative settings and the nanosecond representation.
         *
         * @param initial initial allowance per player, zero to disable the clock
         * @param increment time awarded for each completed move, zero for fixed time
         * @throws IllegalArgumentException if the durations do not form a supported time control
         */
        public Settings {
            Objects.requireNonNull(initial, "initial");
            Objects.requireNonNull(increment, "increment");
            if (initial.isNegative() || increment.isNegative() || initial.isZero() && !increment.isZero()) {
                throw new IllegalArgumentException("Expected a nonnegative time control");
            }
            initial.toNanos();
            increment.toNanos();
        }

        /**
         * Checks whether the clock charges time.
         *
         * @return whether the game starts with a time allowance
         */
        public boolean timed() {
            return !initial.isZero();
        }
    }

    /**
     * Portable time state independent of a process or monotonic time origin.
     *
     * @param settings configured time control
     * @param active side in the current turn
     * @param white White remaining time
     * @param black Black remaining time
     * @param running whether the current turn was ticking
     * @param expired whether the active player has flagged
     */
    public record Snapshot(Settings settings, Side active, Duration white, Duration black, boolean running,
                           boolean expired) {

        /**
         * Validates the stored clock values and active player's flag status.
         *
         * @param settings configured time control
         * @param active side in the current turn
         * @param white White remaining time
         * @param black Black remaining time
         * @param running whether the current turn was ticking
         * @param expired whether the active player has flagged
         * @throws IllegalArgumentException if the time and mode data disagree
         */
        public Snapshot {
            Objects.requireNonNull(settings, "settings");
            Objects.requireNonNull(active, "active");
            Objects.requireNonNull(white, "white");
            Objects.requireNonNull(black, "black");
            white.toNanos();
            black.toNanos();
            boolean activeHasTime = !(active == Side.WHITE ? white : black).isZero();
            if (white.isNegative() || black.isNegative()
                    || running && (!settings.timed() || !activeHasTime)
                    || expired != (settings.timed() && !activeHasTime)
                    || !settings.timed() && (!white.isZero() || !black.isZero())) {
                throw new IllegalArgumentException("Inconsistent clock snapshot");
            }
        }

        /**
         * Gets the time remaining for one player.
         *
         * @param side side whose clock is requested
         * @return time remaining at snapshot time
         */
        public Duration remaining(Side side) {
            return side == Side.WHITE ? white : black;
        }

        /**
         * Returns a stopped copy for an explicitly paused restore.
         *
         * @return snapshot with both times frozen
         */
        public Snapshot paused() {
            return new Snapshot(settings, active, white, black, false, expired);
        }
    }
}
