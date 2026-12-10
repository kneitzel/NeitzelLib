package de.neitzel.chess;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Recomputes both numerical handbook examples without training data or network code. */
final class LearningExamplesTest {

    /** Creates the test suite. */
    LearningExamplesTest() {
    }

    /** Updates two accumulator coordinates and matches a full rebuild across every component. */
    @Test
    void sameAccumulatorByEitherRoute() {
        int[] bias = {4, -2};
        int[] pawnE2 = {3, 5};
        int[] pawnE4 = {6, 1};
        int[] knightC6 = {-4, 2};
        int[] incremental = sum(bias, pawnE2, knightC6);
        for (int index = 0; index < incremental.length; index++) {
            incremental[index] += pawnE4[index] - pawnE2[index];
        }
        assertArrayEquals(new int[] {6, 1}, incremental);
        assertArrayEquals(sum(bias, pawnE4, knightC6), incremental);
    }

    /** Selects by policy bonus and backs up the expansion from the correct perspective. */
    @Test
    void puctSelectionAndPerspectiveBackup() {
        double a = 0.20 + 0.65 * Math.sqrt(5) / (1 + 3);
        double b = 0.32 + 0.35 * Math.sqrt(5) / (1 + 2);
        assertEquals(0.563361, a, 0.000001);
        assertEquals(0.580875, b, 0.000001);
        assertTrue(b > a);
        double valueForLeafSide = 0.60;
        double updatedSum = 0.32 * 2 - valueForLeafSide;
        assertEquals(0.04, updatedSum, 0.000001);
        assertEquals(0.013333, updatedSum / 3, 0.000001);
    }

    /**
     * Adds equal-length columns component by component.
     *
     * @param bias starting vector
     * @param columns active feature weights
     * @return recomputed accumulator
     */
    private static int[] sum(int[] bias, int[]... columns) {
        int[] result = bias.clone();
        for (int[] column : columns) {
            for (int index = 0; index < result.length; index++) {
                result[index] += column[index];
            }
        }
        return result;
    }
}
