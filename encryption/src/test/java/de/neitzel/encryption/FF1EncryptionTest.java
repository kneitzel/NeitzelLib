package de.neitzel.encryption;

import static org.junit.jupiter.api.Assertions.*;

import com.idealista.fpe.config.GenericDomain;
import com.idealista.fpe.config.GenericTransformations;
import java.util.HexFormat;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Checks the JVM wrapper with a known-answer vector and its length policy. */
final class FF1EncryptionTest {

    /** AES-128 key from NIST FF1 sample 1. */
    private static final byte[] KEY = HexFormat.of().parseHex("2B7E151628AED2A6ABF7158809CF4F3C");

    /** Creates the test suite. */
    FF1EncryptionTest() {
    }

    /**
     * Checks both directions of NIST's radix-10, empty-tweak FF1 sample.
     *
     * @see <a href="https://csrc.nist.gov/csrc/media/projects/cryptographic-standards-and-guidelines/documents/examples/ff1samples.pdf">NIST FF1 samples</a>
     */
    @Test
    void matchesThePublishedRadixTenVector() {
        var cipher = cipher(false);
        assertEquals("2433477484", cipher.encrypt("0123456789"));
        assertEquals("0123456789", cipher.decrypt("2433477484"));
    }

    /** Checks unsupported characters and short, maximum and excessive lengths. */
    @Tag("FORMAT-01")
    @Test
    void enforcesDomainAndLengthUnlessShortValuesAreIgnored() {
        var strict = cipher(false);
        var lenient = cipher(true);
        assertEquals("123", lenient.encrypt("123"));
        assertEquals("123", lenient.decrypt("123"));
        assertEquals("12x", lenient.encrypt("12x"));
        assertEquals("12x", lenient.decrypt("12x"));
        assertThrows(IllegalArgumentException.class, () -> strict.encrypt("123"));
        assertThrows(IllegalArgumentException.class, () -> strict.decrypt("123"));
        assertThrows(IllegalArgumentException.class, () -> lenient.encrypt("01234567890"));
        assertEquals("123456", strict.decrypt(strict.encrypt("123456")));
    }

    /** Rejects a nonalphabet character in both directions without echoing the input. */
    @Tag("FORMAT-02")
    @Test
    void rejectsCharactersOutsideTheConfiguredAlphabet() {
        var cipher = cipher(false);
        var input = "01234x6789";
        var forEncryption = assertThrowsExactly(IllegalArgumentException.class, () -> cipher.encrypt(input));
        var forDecryption = assertThrowsExactly(IllegalArgumentException.class, () -> cipher.decrypt(input));
        assertEquals("Character outside the FF1 alphabet at index 5", forEncryption.getMessage());
        assertEquals(forEncryption.getMessage(), forDecryption.getMessage());
    }

    /** Preserves null inputs in both directions. */
    @Tag("FORMAT-03")
    @Test
    void preservesAbsentInputs() {
        var cipher = cipher(false);
        assertNull(cipher.encrypt(null));
        assertNull(cipher.decrypt(null));
    }

    /**
     * Uses an explicit decimal domain and a six-to-ten character range.
     *
     * @param ignoreShort whether short inputs pass through unchanged
     * @return configured test cipher
     */
    private static FF1Encryption cipher(boolean ignoreShort) {
        return cipher(ignoreShort, new byte[0]);
    }

    /** Creates a decimal cipher with caller-owned tweak bytes.
     * @param ignoreShort whether short inputs pass through
     * @param tweak bytes to capture
     * @return configured cipher
     */
    private static FF1Encryption cipher(boolean ignoreShort, byte[] tweak) {
        var alphabet = new DecimalAlphabet();
        var transformations = new GenericTransformations(alphabet.availableCharacters());
        var domain = new GenericDomain(alphabet, transformations::transform, transformations::transform);
        return new FF1Encryption(KEY, tweak, ignoreShort, domain, 6, 10);
    }

    /** Decimal symbols in the order required by the NIST vector. */
    private static final class DecimalAlphabet implements BaseAlphabet {

        /** Creates the test alphabet. */
        private DecimalAlphabet() {
        }

        /** {@inheritDoc} */
        @Override
        public char[] availableCharacters() {
            return "0123456789".toCharArray();
        }

        /** {@inheritDoc} */
        @Override
        public Integer radix() {
            return 10;
        }
    }
    /** Mutating a caller-owned tweak after encryption preserves the cipher's mapping in both directions. */
    @Test
    void snapshotsTweak() {
        byte[] tweak = {1, 2, 3};
        var cipher = cipher(false, tweak);
        String encrypted = cipher.encrypt("0123456789");
        tweak[0] = 4;
        assertEquals(encrypted, cipher.encrypt("0123456789"));
        assertEquals("0123456789", cipher.decrypt(encrypted));
    }

}
