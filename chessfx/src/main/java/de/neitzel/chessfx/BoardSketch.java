package de.neitzel.chessfx;

import java.util.ArrayList;
import java.util.HashMap;

import de.neitzel.chess.Square;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;

/** Temporary user drawings kept separate from application annotations. */
final class BoardSketch {
    /** Immutable drawing for the current position. */
    private final ReadOnlyObjectWrapper<BoardMarkings> drawing = new ReadOnlyObjectWrapper<>(BoardMarkings.EMPTY);

    /** Starts with an empty overlay. */
    BoardSketch() {
    }

    /**
     * Observes completed gestures only.
     *
     * @return personal rings and arrows in board coordinates
     */
    ReadOnlyObjectProperty<BoardMarkings> property() {
        return drawing.getReadOnlyProperty();
    }

    /** Removes the user's drawings without touching the application layer. */
    void clear() {
        drawing.set(BoardMarkings.EMPTY);
    }

    /**
     * Toggles a ring for one square or a directed arrow for two distinct squares.
     *
     * @param from logical start square
     * @param to logical end square
     */
    void toggle(Square from, Square to) {
        var current = drawing.get();
        var rings = new HashMap<>(current.markedSquares());
        var arrows = new ArrayList<>(current.arrows());
        if (from.equals(to)) {
            if (rings.remove(from) == null) {
                rings.put(from, "personal ring");
            }
        } else {
            var arrow = new BoardMarkings.Arrow(from, to, "personal arrow");
            if (!arrows.remove(arrow)) {
                arrows.add(arrow);
            }
        }
        drawing.set(new BoardMarkings(current.lastMove(), rings, arrows));
    }
}
