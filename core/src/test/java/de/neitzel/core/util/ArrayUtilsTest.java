package de.neitzel.core.util;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers primitive array membership in the regular Maven build. */
final class ArrayUtilsTest {

    /** The search includes the first and last positions and preserves the input contents. */
    @Tag("CORE-15")
    @Test
    void searchesEveryPositionWithoutChangingTheArray() {
        int[] values = {Integer.MIN_VALUE, 7, 7, Integer.MAX_VALUE};
        assertTrue(ArrayUtils.contains(values, Integer.MIN_VALUE));
        assertTrue(ArrayUtils.contains(values, 7));
        assertTrue(ArrayUtils.contains(values, Integer.MAX_VALUE));
        assertTrue(ArrayUtils.contains(new int[]{3}, 3));
        assertFalse(ArrayUtils.contains(values, 0));
        assertFalse(ArrayUtils.contains(new int[0], 7));
        assertArrayEquals(new int[]{Integer.MIN_VALUE, 7, 7, Integer.MAX_VALUE}, values);
    }

    /** The character search includes the last element and handles empty arrays. */
    @Tag("CORE-15")
    @Test
    void searchesCharactersThroughTheLastElement() {
        char[] values = {'a', Character.MAX_VALUE};
        assertTrue(ArrayUtils.contains(values, Character.MAX_VALUE));
        assertFalse(ArrayUtils.contains(new char[0], 'a'));
        assertArrayEquals(new char[]{'a', Character.MAX_VALUE}, values);
    }

    /** The long search includes the last element and handles empty arrays. */
    @Tag("CORE-15")
    @Test
    void searchesLongsThroughTheLastElement() {
        long[] values = {0, Long.MAX_VALUE};
        assertTrue(ArrayUtils.contains(values, Long.MAX_VALUE));
        assertFalse(ArrayUtils.contains(new long[0], 0L));
        assertArrayEquals(new long[]{0, Long.MAX_VALUE}, values);
    }
}
