package de.neitzel.chess.study;

import java.util.List;

/**
 * Annotations attached to one variation node.
 *
 * @param beforeMove comments preceding the incoming move
 * @param afterMove comments following the incoming move, or the starting notes at the root
 * @param nags numeric annotation glyphs in document order
 */
public record NodeAnnotations(List<String> beforeMove, List<String> afterMove, List<Integer> nags) {

    /** The default annotation value for a fresh node. */
    public static final NodeAnnotations EMPTY = new NodeAnnotations(List.of(), List.of(), List.of());

    /**
     * Copies the supplied annotations into immutable lists.
     *
     * @param beforeMove comments preceding the incoming move
     * @param afterMove comments following the incoming move, or the starting notes at the root
     * @param nags numeric annotation glyphs in document order
     * @throws NullPointerException if a list or element is null
     * @throws IllegalArgumentException if a glyph is outside the PGN byte range
     */
    public NodeAnnotations {
        beforeMove = List.copyOf(beforeMove);
        afterMove = List.copyOf(afterMove);
        nags = List.copyOf(nags);
        if (nags.stream().anyMatch(value -> value < 0 || value > 255)) {
            throw new IllegalArgumentException("Expected numeric annotation glyphs from 0 to 255");
        }
    }
}
