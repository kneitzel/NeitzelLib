package de.neitzel.rdp;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** The RFC 1320 digest used solely by NTOWFv2. */
final class Md4 {
    /** Word rotation schedule per round. */
    private static final int[][] SHIFTS = {{3, 7, 11, 19}, {3, 5, 9, 13}, {3, 9, 11, 15}};
    /** Word order for the third round. */
    private static final int[] ROUND_THREE = {0, 8, 4, 12, 2, 10, 6, 14, 1, 9, 5, 13, 3, 11, 7, 15};
    /** Round constants. */
    private static final int[] CONSTANTS = {0, 0x5a827999, 0x6ed9eba1};

    /** Utility class. */
    private Md4() {
    }

    /**
     * Hashes the supplied bytes with RFC 1320 padding and clears working storage.
     * @param input bytes to hash
     * @return the 16-byte digest
     */
    static byte[] digest(byte[] input) {
        int paddedLength = Math.toIntExact(((input.length + 72L) / 64) * 64);
        var padding = ByteBuffer.allocate(paddedLength).order(ByteOrder.LITTLE_ENDIAN);
        padding.put(input).put((byte) 0x80);
        padding.putLong(paddedLength - 8, 8L * input.length).position(0);
        int[] state = {0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476};
        int[] working = new int[4];
        int[] words = new int[16];
        try {
            while (padding.hasRemaining()) {
                for (int i = 0; i < words.length; i++) {
                    words[i] = padding.getInt();
                }
                System.arraycopy(state, 0, working, 0, state.length);
                for (int round = 0; round < 3; round++) {
                    for (int i = 0; i < 16; i++) {
                        int index = -i & 3;
                        int x = working[(index + 1) & 3];
                        int y = working[(index + 2) & 3];
                        int z = working[(index + 3) & 3];
                        int nonlinear = switch (round) {
                            case 0 -> (x & y) | (~x & z);
                            case 1 -> (x & y) | (x & z) | (y & z);
                            default -> x ^ y ^ z;
                        };
                        int word = switch (round) {
                            case 0 -> i;
                            case 1 -> (i % 4) * 4 + i / 4;
                            default -> ROUND_THREE[i];
                        };
                        working[index] = Integer.rotateLeft(
                                working[index] + nonlinear + words[word] + CONSTANTS[round], SHIFTS[round][i & 3]);
                    }
                }
                for (int i = 0; i < state.length; i++) {
                    state[i] += working[i];
                }
            }
            var output = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
            for (int word : state) {
                output.putInt(word);
            }
            return output.array();
        } finally {
            Arrays.fill(padding.array(), (byte) 0);
            Arrays.fill(words, 0);
            Arrays.fill(working, 0);
            Arrays.fill(state, 0);
        }
    }
}
