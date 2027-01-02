package de.neitzel.chessfx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.neitzel.chess.Square;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Checks the layout and hit mapping without starting the JavaFX toolkit. */
final class BoardGeometryTest {

    /** Creates the test suite. */
    BoardGeometryTest() {
    }

    /** Tests all cell centers in both orientations for horizontal and vertical padding. */
    @Test
    void mapsEveryCellIndependentOfShape() {
        for (BoardGeometry layout : new BoardGeometry[] {
            BoardGeometry.fit(3, 5, 720, 400), BoardGeometry.fit(3, 5, 400, 720)
        }) {
            assertEquals(50, layout.cell());
            for (BoardOrientation orientation : BoardOrientation.values()) {
                for (int row = 0; row < 8; row++) {
                    for (int column = 0; column < 8; column++) {
                        assertEquals(orientation.squareAt(column, row),
                                layout.hit(layout.x(column) + 25, layout.y(row) + 25, orientation).orElseThrow());
                    }
                }
            }
        }
    }

    /** Checks insets, orientation and exclusion of the far edges and empty layout. */
    @Tag("BOARD-01")
    @Test
    void clipsTheHitAreaToTheBoard() {
        var layout = BoardGeometry.fit(10, 20, 600, 400);
        assertEquals(Square.parse("a8"), layout.hit(110, 20, BoardOrientation.WHITE).orElseThrow());
        assertEquals(Square.parse("h1"), layout.hit(110, 20, BoardOrientation.BLACK).orElseThrow());
        assertTrue(layout.hit(109, 20, BoardOrientation.WHITE).isEmpty());
        assertTrue(layout.hit(510, 20, BoardOrientation.WHITE).isEmpty());
        assertTrue(layout.hit(110, 420, BoardOrientation.WHITE).isEmpty());
        assertTrue(BoardGeometry.fit(0, 0, 0, 0).hit(0, 0, BoardOrientation.WHITE).isEmpty());
    }

    /** Checks the coordinate anchors and both round trips for each orientation. */
    @Tag("BOARD-05")
    @Test
    void reversesTheDisplayedAndModelCoordinates() {
        assertEquals(new Square(0, 7), BoardOrientation.WHITE.squareAt(0, 0));
        assertEquals(new Square(7, 0), BoardOrientation.BLACK.squareAt(0, 0));
        for (BoardOrientation orientation : BoardOrientation.values()) {
            for (int row = 0; row < 8; row++) {
                for (int column = 0; column < 8; column++) {
                    Square displayed = orientation.squareAt(column, row);
                    assertEquals(column, orientation.columnOf(displayed));
                    assertEquals(row, orientation.rowOf(displayed));

                    Square model = new Square(column, row);
                    assertEquals(model,
                            orientation.squareAt(orientation.columnOf(model), orientation.rowOf(model)));
                }
            }
        }
    }
}
