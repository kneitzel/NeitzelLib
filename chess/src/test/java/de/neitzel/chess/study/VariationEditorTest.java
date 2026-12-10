package de.neitzel.chess.study;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Square;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies tree editing as a sequence of reversible operations. */
class VariationEditorTest {

    /** White's king pawn two-square advance. */
    private static final Move E4 = new Move(new Square(4, 1), new Square(4, 3));
    /** Black's king pawn response. */
    private static final Move E5 = new Move(new Square(4, 6), new Square(4, 4));
    /** Black's c-pawn response. */
    private static final Move C5 = new Move(new Square(2, 6), new Square(2, 4));

    /** Creates the test instance. */
    VariationEditorTest() {
    }

    /** Restores the full nested branch with its identity, order and comments. */
    @Test
    void deletionAndUndoPreserveTheSubtree() {
        var editor = new VariationEditor(new VariationTree(Position.initial()));
        long e4 = editor.append(VariationTree.ROOT, E4);
        long e5 = editor.append(e4, E5);
        long c5 = editor.append(e4, C5);
        long nf3 = editor.append(c5, new Move(new Square(6, 0), new Square(5, 2)));
        long c3 = editor.append(c5, new Move(new Square(2, 1), new Square(2, 2)));

        editor.annotate(VariationTree.ROOT, new NodeAnnotations(List.of(), List.of("Starting note"), List.of()));
        editor.annotate(nf3, new NodeAnnotations(List.of("Before"), List.of("After"), List.of(1, 14)));
        editor.setTags(Map.of("White", "Player"));
        editor.promote(c5);

        var snapshot = editor.document();
        assertEquals(List.of(c5, e5), snapshot.node(e4).children());
        editor.remove(c5);
        assertThrows(NoSuchElementException.class, () -> editor.node(nf3));

        assertTrue(editor.undo());
        assertEquals(snapshot.node(nf3), editor.node(nf3));
        assertEquals(List.of(nf3, c3), editor.node(c5).children());
        assertEquals(snapshot.node(VariationTree.ROOT).annotations(), editor.node(VariationTree.ROOT).annotations());
        assertEquals(snapshot.tags(), editor.document().tags());
        assertEquals(List.of(c5, e5), editor.node(e4).children());

        assertTrue(editor.redo());
        assertEquals(List.of(e5), editor.node(e4).children());
    }

    /** Checks duplicate selection and redo invalidation after editing a new branch. */
    @Test
    void selectsExistingChildrenAndClearsObsoleteRedo() {
        var editor = new VariationEditor(new VariationTree(Position.initial()));
        long e4 = editor.append(VariationTree.ROOT, E4);
        assertEquals(e4, editor.append(VariationTree.ROOT, E4));
        assertTrue(editor.undo());
        assertTrue(editor.redo());
        long oldChild = editor.append(e4, E5);
        assertTrue(editor.undo());
        long newChild = editor.append(e4, C5);
        assertTrue(newChild > oldChild);
        assertFalse(editor.redo());
    }

    /** Adds a nested branch as one operation and rolls back an illegal graft. */
    @Test
    void insertsSubtreeAsOneEdit() {
        var source = new VariationTree(Position.initial());
        var e4 = source.append(VariationTree.ROOT, E4);
        var c5 = source.append(e4.id(), C5);
        source.annotate(c5.id(), new NodeAnnotations(List.of(), List.of("Sicilian"), List.of(5)));

        var editor = new VariationEditor(new VariationTree(Position.initial()));
        long inserted = editor.insertSubtree(VariationTree.ROOT, source, e4.id());
        long child = editor.node(inserted).children().getFirst();
        assertEquals(List.of("Sicilian"), editor.node(child).annotations().afterMove());
        assertThrows(IllegalArgumentException.class, () -> editor.insertSubtree(inserted, source, e4.id()));
        assertEquals(List.of(child), editor.node(inserted).children());
        assertTrue(editor.undo());
        assertEquals(List.of(), editor.node(VariationTree.ROOT).children());
    }
}
