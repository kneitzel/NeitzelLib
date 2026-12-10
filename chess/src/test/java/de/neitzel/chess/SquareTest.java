package de.neitzel.chess;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Verifies the public coordinate convention with an ordinary Java consumer. */
class SquareTest {

    /** Creates the test instance. */
    SquareTest() {
    }

    /** Checks the notation at both corners of the board. */
    @Test
    void formatsCornerCoordinates() {
        assertEquals("a1", new Square(0, 0).notation());
        assertEquals("h8", new Square(7, 7).notation());
    }

    /** Rejects a coordinate past each edge. */
    @Test
    void rejectsCoordinatesOutsideTheBoard() {
        assertThrows(IllegalArgumentException.class, () -> new Square(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Square(8, 0));
        assertThrows(IllegalArgumentException.class, () -> new Square(0, -1));
        assertThrows(IllegalArgumentException.class, () -> new Square(0, 8));
    }
}
