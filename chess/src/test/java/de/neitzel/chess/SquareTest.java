package de.neitzel.chess;

import org.junit.jupiter.api.Tag;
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
    @Tag("CHESS-12")
    @Test
    void rejectsCoordinatesOutsideTheBoard() {
        assertThrows(IllegalArgumentException.class, () -> new Square(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Square(8, 0));
        assertThrows(IllegalArgumentException.class, () -> new Square(0, -1));
        assertThrows(IllegalArgumentException.class, () -> new Square(0, 8));
    }

    /** Parses both corners and an asymmetric square using the file-first convention. */
    @Tag("CHESS-12")
    @Test
    void parsesLowercaseBoardCoordinates() {
        assertEquals(new Square(0, 0), Square.parse("a1"));
        assertEquals(new Square(7, 7), Square.parse("h8"));
        assertEquals(new Square(1, 5), Square.parse("b6"));
    }

    /** Rejects a file, rank or length outside the notation convention. */
    @Tag("CHESS-12")
    @Test
    void rejectsInvalidNotation() {
        assertThrows(IllegalArgumentException.class, () -> Square.parse("A1"));
        assertThrows(IllegalArgumentException.class, () -> Square.parse("i1"));
        assertThrows(IllegalArgumentException.class, () -> Square.parse("h9"));
        assertThrows(IllegalArgumentException.class, () -> Square.parse("a"));
    }
}
