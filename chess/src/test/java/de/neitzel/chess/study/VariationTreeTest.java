package de.neitzel.chess.study;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Square;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Verifies tree order, independent path identities and legal continuations. */
class VariationTreeTest {

    /** Creates the test instance. */
    VariationTreeTest() {
    }

    /** Keeps two alternatives at each of two depths. */
    @Test
    void addsOrderedAlternativesAtDifferentDepths() {
        var tree = new VariationTree(Position.initial());
        var e4 = tree.append(VariationTree.ROOT, new Move(new Square(4, 1), new Square(4, 3)));
        var d4 = tree.append(VariationTree.ROOT, new Move(new Square(3, 1), new Square(3, 3)));
        var e5 = tree.append(e4.id(), new Move(new Square(4, 6), new Square(4, 4)));
        var c5 = tree.append(e4.id(), new Move(new Square(2, 6), new Square(2, 4)));

        assertEquals(List.of(e4.id(), d4.id()), tree.node(VariationTree.ROOT).children());
        assertEquals(List.of(e5.id(), c5.id()), tree.node(e4.id()).children());
        assertEquals(List.of(Position.initial(), e4.position(), c5.position()), tree.positionHistory(c5.id()));
        assertEquals(c5.id(), tree.append(e4.id(), c5.move().orElseThrow()).id());
        assertThrows(IllegalArgumentException.class, () -> tree.append(c5.id(), e4.move().orElseThrow()));
        assertEquals(List.of(), tree.node(c5.id()).children());
    }

    /** Does not merge two nodes that reach the same position in a different move order. */
    @Tag("CHESS-07")
    @Test
    void preservesSeparatePathsThroughATransposition() {
        var tree = new VariationTree(Position.initial());
        Move nf3 = new Move(new Square(6, 0), new Square(5, 2));
        Move nf6 = new Move(new Square(6, 7), new Square(5, 5));
        Move nc3 = new Move(new Square(1, 0), new Square(2, 2));
        Move nc6 = new Move(new Square(1, 7), new Square(2, 5));

        long first = appendLine(tree, nf3, nf6, nc3, nc6);
        long second = appendLine(tree, nc3, nc6, nf3, nf6);

        assertEquals(tree.node(first).position(), tree.node(second).position());
        assertNotEquals(first, second);
        assertNotEquals(tree.node(first).parent(), tree.node(second).parent());
        assertNotEquals(tree.positionHistory(first), tree.positionHistory(second));
        tree.annotate(first, new NodeAnnotations(List.of(), List.of("First knight order"), List.of()));
        tree.annotate(second, new NodeAnnotations(List.of(), List.of("Second knight order"), List.of()));
        assertEquals(List.of("First knight order"), tree.node(first).annotations().afterMove());
        assertEquals(List.of("Second knight order"), tree.node(second).annotations().afterMove());
    }

    /**
     * Appends a line from the tree root.
     *
     * @param tree tree to extend
     * @param moves half-moves in play order
     * @return identity at the end of the line
     */
    private static long appendLine(VariationTree tree, Move... moves) {
        long id = VariationTree.ROOT;
        for (Move move : moves) {
            id = tree.append(id, move).id();
        }
        return id;
    }
}
