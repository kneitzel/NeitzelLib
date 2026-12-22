package de.neitzel.chess.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import de.neitzel.chess.Side;

/** Checks deterministic clock transitions without sleeping or reading wall time. */
final class GameClockTest {

    /** Creates the test suite. */
    GameClockTest() {
    }

    /** Awards one increment, switches once and leaves both times stable while paused. */
    @Test
    void switchesAndAwardsAnIncrementOnce() {
        var time = new AtomicLong();
        var clock = new GameClock(new GameClock.Settings(Duration.ofSeconds(10), Duration.ofSeconds(2)),
                Side.WHITE, time::get);
        time.set(Duration.ofSeconds(3).toNanos());
        assertTrue(clock.completeMove(Side.WHITE, () -> true));
        assertEquals(Duration.ofSeconds(9), clock.snapshot().white());
        assertEquals(Side.BLACK, clock.snapshot().active());
        assertThrows(IllegalArgumentException.class, () -> clock.completeMove(Side.WHITE, () -> true));
        time.addAndGet(Duration.ofSeconds(2).toNanos());
        clock.pause();
        time.addAndGet(Duration.ofHours(1).toNanos());
        assertEquals(Duration.ofSeconds(8), clock.snapshot().black());
        assertFalse(clock.completeMove(Side.BLACK, () -> {
            throw new AssertionError("A paused clock committed a move");
        }));
        clock.resume();
        time.addAndGet(Duration.ofSeconds(1).toNanos());
        assertEquals(Duration.ofSeconds(7), clock.snapshot().black());
    }

    /** Records exactly one increment even when reading the next turn much later. */
    @Test
    void transitionExcludesTheNextPlayersThinkingTime() {
        var time = new AtomicLong();
        var clock = new GameClock(new GameClock.Settings(Duration.ofMinutes(5), Duration.ofSeconds(2)),
                Side.WHITE, time::get);
        time.set(Duration.ofSeconds(12).toNanos());
        assertTrue(clock.completeMove(Side.WHITE, () -> true));
        time.addAndGet(Duration.ofSeconds(7).toNanos());
        assertEquals(Duration.ofSeconds(290), clock.transitionSnapshot().white());
        assertEquals(Duration.ofSeconds(300), clock.transitionSnapshot().black());
        assertEquals(Duration.ofSeconds(293), clock.snapshot().black());
    }

    /** Restores saved relative times using a different monotonic origin. */
    @Tag("CHESS-03")
    @Test
    void restoresBothTimeBalancesAndRejectsMovesAfterFlag() {
        var settings = new GameClock.Settings(Duration.ofSeconds(10), Duration.ZERO);
        var snapshot = new GameClock.Snapshot(settings, Side.BLACK, Duration.ofSeconds(8),
                Duration.ofSeconds(2), true, false);
        var time = new AtomicLong(1000);
        var clock = new GameClock(snapshot, time::get);
        assertEquals(snapshot, clock.snapshot());
        time.addAndGet(Duration.ofSeconds(2).toNanos());
        assertEquals(Side.BLACK, clock.expired().orElseThrow());
        assertFalse(clock.completeMove(Side.BLACK, () -> {
            throw new AssertionError("A flagged side committed a move");
        }));
        assertEquals(Duration.ofSeconds(8), clock.snapshot().white());
        assertEquals(Duration.ZERO, clock.snapshot().black());
    }

    /** Stops at a terminal move and keeps the opponent's time intact. */
    @Test
    void freezesTheClockWhenTheMoveEndsTheGame() {
        var time = new AtomicLong();
        var clock = new GameClock(new GameClock.Settings(Duration.ofSeconds(10), Duration.ZERO),
                Side.WHITE, time::get);
        time.set(Duration.ofSeconds(3).toNanos());
        assertTrue(clock.completeMove(Side.WHITE, () -> false));
        time.set(Duration.ofSeconds(40).toNanos());
        assertFalse(clock.snapshot().running());
        assertEquals(Duration.ofSeconds(7), clock.snapshot().white());
        assertEquals(Duration.ofSeconds(10), clock.snapshot().black());
    }
}
