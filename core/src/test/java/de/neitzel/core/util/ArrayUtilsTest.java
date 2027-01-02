package de.neitzel.core.util;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers the integer search in the regular Maven build. */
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
}
