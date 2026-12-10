package de.neitzel.chess;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

import de.neitzel.chess.ChessRules.LegalMoves;

/**
 * Request-local, reversible traversal of legal positions for search algorithms.
 * The traversal reuses generated moves while visiting siblings and belongs to one thread.
 */
public final class BoardTraversal {

    /** Reversible board and incremental position key. */
    private final PositionCursor cursor;
    /** Generated move sets for the ancestors of the current position. */
    private final Deque<LegalMoves> ancestors = new ArrayDeque<>();
    /** Snapshot matching the cursor at the current node. */
    private Position position;
    /** Cached legal moves at the current node, populated on demand. */
    private LegalMoves legal;

    /**
     * Creates a traversal at the root position.
     *
     * @param position starting snapshot
     */
    public BoardTraversal(Position position) {
        this.position = Objects.requireNonNull(position, "position");
        cursor = new PositionCursor(position);
    }

    /**
     * Returns the snapshot at the current node.
     *
     * @return immutable position
     */
    public Position position() {
        return position;
    }

    /**
     * Returns the incremental Zobrist key for the current node.
     *
     * @return the position key, excluding the move counters
     */
    public long key() {
        return cursor.key();
    }

    /**
     * Generates the current legal moves on first use and reuses them until the position changes.
     *
     * @return the current position and its legal moves
     */
    public LegalMoves legalMoves() {
        if (legal == null) {
            legal = new LegalMoves(position, ChessRules.legalMoves(position, cursor));
        }
        return legal;
    }

    /**
     * Applies a legal move and retains the parent for undo.
     *
     * @param move legal move at the current position
     * @throws IllegalArgumentException if the move is illegal at the current position
     * @throws ArithmeticException if the move exceeds the supported counter range
     * @throws NullPointerException if the move is null
     */
    public void play(Move move) {
        Objects.requireNonNull(move, "move");
        LegalMoves parent = legalMoves();
        if (!parent.moves().contains(move)) {
            throw new IllegalArgumentException("Expected a legal move at the current position");
        }
        cursor.make(move);
        ancestors.push(parent);
        position = cursor.snapshot();
        legal = null;
    }

    /**
     * Restores the parent snapshot, key and generated move list.
     *
     * @throws java.util.NoSuchElementException if the current position is the root
     */
    public void undo() {
        LegalMoves parent = ancestors.element();
        cursor.unmake();
        ancestors.pop();
        position = parent.position();
        legal = parent;
    }
}
