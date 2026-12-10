package de.neitzel.chess.study;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import de.neitzel.chess.Move;

/** Owns a variation document and records reversible editing commands. */
public final class VariationEditor {

    /** Private working tree. */
    private final VariationTree tree;
    /** Snapshots restoring earlier edits. */
    private final Deque<VariationTree.State> undo = new ArrayDeque<>();
    /** Snapshots restoring edits that were undone. */
    private final Deque<VariationTree.State> redo = new ArrayDeque<>();

    /**
     * Starts editing an independent copy of a document.
     *
     * @param document source document
     */
    public VariationEditor(VariationTree document) {
        tree = document.copy();
    }

    /**
     * Returns a node snapshot for inspection.
     *
     * @param id node identity in the working tree
     * @return the selected node
     */
    public VariationTree.Node node(long id) {
        return tree.node(id);
    }

    /**
     * Returns a snapshot of the current document for export or saving.
     *
     * @return independently editable copy
     */
    public VariationTree document() {
        return tree.copy();
    }

    /**
     * Appends a move, or selects its existing child without creating an edit.
     *
     * @param parentId node to extend
     * @param move legal continuation
     * @return selected child identity
     */
    public long append(long parentId, Move move) {
        return edit(() -> tree.append(parentId, move).id());
    }

    /**
     * Inserts a subtree rooted at a move in another document.
     * Common continuations reuse their identities and keep existing annotations.
     *
     * @param parentId destination parent identity
     * @param source document containing the subtree
     * @param sourceId source subtree root, which must have an incoming move
     * @return identity at the start of the inserted variation
     * @throws IllegalArgumentException if a copied move is illegal in the destination
     */
    public long insertSubtree(long parentId, VariationTree source, long sourceId) {
        return edit(() -> {
            var pending = new ArrayDeque<Transfer>();
            pending.add(new Transfer(parentId, sourceId));
            long first = -1;
            while (!pending.isEmpty()) {
                Transfer transfer = pending.remove();
                VariationTree.Node from = source.node(transfer.sourceId());
                Move move = from.move().orElseThrow(() -> new IllegalArgumentException("Expected a subtree with a move"));
                VariationTree.Node to = tree.append(transfer.parentId(), move);
                if (to.annotations().equals(NodeAnnotations.EMPTY)) {
                    tree.annotate(to.id(), from.annotations());
                }
                if (first < 0) {
                    first = to.id();
                }
                for (long id : from.children()) {
                    pending.add(new Transfer(to.id(), id));
                }
            }
            return first;
        });
    }

    /**
     * Updates the node's comments and glyphs.
     *
     * @param id node to annotate
     * @param annotations replacement annotations
     */
    public void annotate(long id, NodeAnnotations annotations) {
        edit(() -> {
            tree.annotate(id, annotations);
            return null;
        });
    }

    /**
     * Replaces the document tags as one edit.
     *
     * @param tags replacement metadata
     */
    public void setTags(Map<String, String> tags) {
        edit(() -> {
            tree.setTags(tags);
            return null;
        });
    }

    /**
     * Reorders the children of a node without changing identities.
     *
     * @param parentId parent of the reordered moves
     * @param children full permutation in the desired order
     */
    public void reorder(long parentId, List<Long> children) {
        edit(() -> {
            tree.reorder(parentId, children);
            return null;
        });
    }

    /**
     * Makes a node the first continuation of its parent.
     *
     * @param id child to promote
     * @throws IllegalArgumentException if the root is selected
     */
    public void promote(long id) {
        long parentId = tree.node(id).parent().orElseThrow(() -> new IllegalArgumentException("Cannot promote the root"));
        var children = new ArrayList<>(tree.node(parentId).children());
        children.remove(Long.valueOf(id));
        children.addFirst(id);
        reorder(parentId, children);
    }

    /**
     * Removes one node and every continuation below it as one edit.
     *
     * @param id root of the subtree to remove
     */
    public void remove(long id) {
        edit(() -> {
            tree.remove(id);
            return null;
        });
    }

    /**
     * Steps back one edit, if available.
     *
     * @return whether the document changed
     */
    public boolean undo() {
        return restore(undo, redo);
    }

    /**
     * Repeats an undone edit, if available.
     *
     * @return whether the document changed
     */
    public boolean redo() {
        return restore(redo, undo);
    }

    /**
     * Records the original document only if an operation changed it.
     *
     * @param operation edit to perform
     * @param <T> return type of the edit operation
     * @return the operation result
     */
    private <T> T edit(Supplier<T> operation) {
        VariationTree.State previous = tree.state();
        T value;
        try {
            value = operation.get();
        } catch (RuntimeException failure) {
            tree.restore(previous);
            throw failure;
        }
        if (!previous.equals(tree.state())) {
            undo.push(previous);
            redo.clear();
        }
        return value;
    }

    /**
     * Moves from one snapshot stack to the other.
     *
     * @param source stack to pop from
     * @param destination stack to save the current state to
     * @return whether a snapshot was restored
     */
    private boolean restore(Deque<VariationTree.State> source, Deque<VariationTree.State> destination) {
        if (source.isEmpty()) {
            return false;
        }
        destination.push(tree.state());
        tree.restore(source.pop());
        return true;
    }

    /**
     * One pending source node and its destination parent.
     *
     * @param parentId destination parent identity
     * @param sourceId source node identity
     */
    private record Transfer(long parentId, long sourceId) {
    }
}
