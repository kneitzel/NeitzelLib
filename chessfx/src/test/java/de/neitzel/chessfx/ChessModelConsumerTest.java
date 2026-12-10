package de.neitzel.chessfx;

import de.neitzel.chess.Square;
import javafx.beans.property.SimpleObjectProperty;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies that a JavaFX selection can use the shared chess coordinates directly. */
class ChessModelConsumerTest {

    /** Creates the test instance. */
    ChessModelConsumerTest() {
    }

    /** Updates a selected square through the JavaFX property API. */
    @Test
    void observesTheSharedSquareType() {
        var selection = new SimpleObjectProperty<>(BoardOrientation.WHITE.squareAt(0, 0));
        var selectedNotation = selection.map(Square::notation);

        assertEquals("a8", selectedNotation.getValue());
        selection.set(BoardOrientation.BLACK.squareAt(3, 3));
        assertEquals("e4", selectedNotation.getValue());
    }
}
