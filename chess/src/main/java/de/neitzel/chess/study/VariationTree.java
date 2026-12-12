package de.neitzel.chess.study;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;

/** An ordered tree of legal continuations from a shared initial position. */
public final class VariationTree {

    /** The identity of the root within a tree. */
    public static final long ROOT = 0;

    /** Current node snapshots indexed by their identities. */
    private final Map<Long, Node> nodes = new LinkedHashMap<>();
    /** Document tags in insertion order. */
    private Map<String, String> tags = Map.of();
    /** Next unused identity. */
    private long nextId = 1;

    /**
     * Starts a tree at the supplied position.
     *
     * @param start starting position
     */
    public VariationTree(Position start) {
        nodes.put(ROOT, new Node(ROOT, OptionalLong.empty(), Optional.empty(), start, List.of(), NodeAnnotations.EMPTY));
    }

    /**
     * Looks up the current snapshot of a node.
     *
     * @param id identity within this tree
     * @return the current snapshot
     * @throws NoSuchElementException if the node is absent
     */
    public Node node(long id) {
        Node node = nodes.get(id);
        if (node == null) {
            throw new NoSuchElementException("Unknown variation node " + id);
        }
        return node;
    }

    /**
     * Appends a legal move, or selects its existing child if already present.
     * The first child of a node continues its main line.
     *
     * @param parentId identity of the position to play from
     * @param move legal continuation
     * @return the child snapshot
     * @throws IllegalArgumentException if the move is illegal at the parent
     * @throws NoSuchElementException if the parent is absent
     */
    public Node append(long parentId, Move move) {
        Objects.requireNonNull(move, "move");
        Node parent = node(parentId);
        for (long childId : parent.children()) {
            Node child = node(childId);
            if (child.move().orElseThrow().equals(move)) {
                return child;
            }
        }
        return link(parent, move, nextId);
    }

    /**
     * Replays one serialized edge while preserving its document identity.
     *
     * @param parentId existing parent
     * @param move legal linked move
     * @param id positive saved identity
     * @throws IllegalArgumentException if the identity or edge is duplicated
     */
    void restoreEdge(long parentId, Move move, long id) {
        Node parent = node(parentId);
        if (id <= ROOT || nodes.containsKey(id)
                || parent.children().stream().map(this::node).anyMatch(child -> child.move().orElseThrow().equals(move))) {
            throw new IllegalArgumentException("Duplicate variation identity or move");
        }
        link(parent, move, id);
    }

    /**
     * Adds one new edge after validating its move at the parent.
     *
     * @param parent existing parent node
     * @param move legal linked move
     * @param id identity to assign
     * @return resulting node
     */
    private Node link(Node parent, Move move, long id) {
        Position position = ChessRules.play(parent.position(), move);
        nextId = Math.max(nextId, Math.incrementExact(id));
        var children = new ArrayList<>(parent.children());
        children.add(id);
        Node child = new Node(id, OptionalLong.of(parent.id()), Optional.of(move), position, List.of(), NodeAnnotations.EMPTY);
        nodes.put(parent.id(), new Node(parent.id(), parent.parent(), parent.move(), parent.position(), children,
                parent.annotations()));
        nodes.put(id, child);
        return child;
    }

    /**
     * Replaces the annotations of one node while preserving its identity and children.
     *
     * @param id node to annotate
     * @param annotations comment and glyph content for that node
     * @throws IllegalArgumentException if the starting node is given a move-only annotation
     * @throws NoSuchElementException if the node is absent
     */
    public void annotate(long id, NodeAnnotations annotations) {
        Node node = node(id);
        if (id == ROOT && (!annotations.beforeMove().isEmpty() || !annotations.nags().isEmpty())) {
            throw new IllegalArgumentException("The starting node supports starting notes only");
        }
        nodes.put(id, new Node(id, node.parent(), node.move(), node.position(), node.children(), annotations));
    }

    /**
     * Returns the document metadata in insertion order.
     *
     * @return immutable tags
     */
    public Map<String, String> tags() {
        return tags;
    }

    /**
     * Replaces the document metadata.
     *
     * @param replacement replacement tag names and values
     */
    public void setTags(Map<String, String> replacement) {
        var copy = new LinkedHashMap<String, String>();
        replacement.forEach((key, value) -> copy.put(Objects.requireNonNull(key), Objects.requireNonNull(value)));
        tags = Collections.unmodifiableMap(copy);
    }

    /**
     * Reorders the complete child list of one node.
     *
     * @param id parent node identity
     * @param children a permutation of the current children
     * @throws IllegalArgumentException if the list is not a permutation
     * @throws NoSuchElementException if the parent is absent
     */
    public void reorder(long id, List<Long> children) {
        Node node = node(id);
        if (node.children().size() != children.size()
                || !new HashSet<>(node.children()).equals(new HashSet<>(children))) {
            throw new IllegalArgumentException("Expected a permutation of the existing children");
        }
        nodes.put(id, new Node(id, node.parent(), node.move(), node.position(), children, node.annotations()));
    }

    /**
     * Removes a subtree and detaches its edge from the parent.
     *
     * @param id subtree root
     * @throws IllegalArgumentException if the tree root is specified
     * @throws NoSuchElementException if the subtree is absent
     */
    public void remove(long id) {
        Node selected = node(id);
        long parentId = selected.parent().orElseThrow(() -> new IllegalArgumentException("Cannot remove the tree root"));
        Node parent = node(parentId);
        var siblings = new ArrayList<>(parent.children());
        siblings.remove(Long.valueOf(id));
        nodes.put(parentId, new Node(parentId, parent.parent(), parent.move(), parent.position(), siblings,
                parent.annotations()));
        var pending = new ArrayDeque<Long>();
        pending.push(id);
        while (!pending.isEmpty()) {
            pending.addAll(nodes.remove(pending.pop()).children());
        }
    }

    /**
     * Copies the tree with the same node identities.
     *
     * @return independently editable document
     */
    public VariationTree copy() {
        var copy = new VariationTree(node(ROOT).position());
        copy.restore(state());
        copy.nextId = nextId;
        return copy;
    }

    /**
     * Captures the tree content for edit history.
     *
     * @return a snapshot that shares immutable node values
     */
    State state() {
        return new State(Map.copyOf(nodes), tags);
    }

    /**
     * Restores tree content without ever reusing a previously allocated identity.
     *
     * @param state a snapshot from this tree or its copy
     */
    void restore(State state) {
        nodes.clear();
        nodes.putAll(state.nodes());
        tags = state.tags();
    }

    /**
     * Tree content at an editing boundary.
     *
     * @param nodes immutable node snapshots indexed by identity
     * @param tags immutable metadata
     */
    record State(Map<Long, Node> nodes, Map<String, String> tags) {
    }

    /**
     * Returns the path from the root to the selected node.
     *
     * @param id selected node
     * @return immutable root-first path
     * @throws NoSuchElementException if the node is absent
     */
    public List<Node> pathTo(long id) {
        var path = new ArrayList<Node>();
        Node current = node(id);
        path.add(current);
        while (current.parent().isPresent()) {
            current = node(current.parent().getAsLong());
            path.add(current);
        }
        Collections.reverse(path);
        return List.copyOf(path);
    }

    /**
     * Returns the history for adjudicating the selected path.
     *
     * @param id selected node
     * @return its root-first position history
     * @throws NoSuchElementException if the node is absent
     */
    public List<Position> positionHistory(long id) {
        return pathTo(id).stream().map(Node::position).toList();
    }

    /**
     * The immutable state of a tree node at the time it was read.
     *
     * @param id stable identity within the tree
     * @param parent parent identity, empty at the root
     * @param move move from the parent, empty at the root
     * @param position resulting position
     * @param children child identities in order, main continuation first
     * @param annotations path-specific comments and glyphs
     */
    public record Node(long id, OptionalLong parent, Optional<Move> move, Position position,
                       List<Long> children, NodeAnnotations annotations) {

        /**
         * Captures a node with an immutable child list.
         *
         * @param id stable identity within the tree
         * @param parent parent identity, empty at the root
         * @param move move from the parent, empty at the root
         * @param position resulting position
         * @param children child identities in order, main continuation first
         * @param annotations path-specific comments and glyphs
         * @throws NullPointerException if a component or child identity is null
         */
        public Node {
            Objects.requireNonNull(parent, "parent");
            Objects.requireNonNull(move, "move");
            Objects.requireNonNull(position, "position");
            children = List.copyOf(children);
            Objects.requireNonNull(annotations, "annotations");
        }
    }
}
