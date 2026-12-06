package de.neitzel.lib.nativecheck.ff1;

import com.idealista.fpe.config.GenericDomain;
import com.idealista.fpe.config.GenericTransformations;
import de.neitzel.encryption.BaseAlphabet;
import de.neitzel.encryption.FF1Encryption;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/** Exercises the packaged FF1 wrapper with independently specified ciphertext and fresh inputs. */
public final class Ff1Probe {

    /** Decimal plaintext from NIST FF1 examples 1 and 8. */
    private static final String PLAINTEXT = "0123456789";

    /** Prevents instantiation of the command-line probe. */
    private Ff1Probe() {}

    /**
     * Verifies two published FF1 known answers and the public generation APIs.
     *
     * @param args unused command-line arguments
     * @throws NoSuchAlgorithmException if SHA-256 is unavailable for the process comparison
     */
    public static void main(String[] args) throws NoSuchAlgorithmException {
        checkVector("1", "2b7e151628aed2a6abf7158809cf4f3c", "", "2433477484");
        checkVector("8", "2b7e151628aed2a6abf7158809cf4f3cef4359d8d580aa4f7f036d6f04fc6a94",
                "39383736353433323130", "1001623463");
        checkGeneratedValues();
    }

    /**
     * Verifies both directions against an independent known answer.
     *
     * @param sample NIST sample number
     * @param keyHex hexadecimal AES key
     * @param tweakHex hexadecimal tweak
     * @param expectedCiphertext ciphertext from the published sample
     */
    private static void checkVector(String sample, String keyHex, String tweakHex, String expectedCiphertext) {
        HexFormat hex = HexFormat.of();
        FF1Encryption ff1 = decimalFf1(hex.parseHex(keyHex), hex.parseHex(tweakHex));
        require(expectedCiphertext.equals(ff1.encrypt(PLAINTEXT)), "NIST sample " + sample + " encryption");
        require(PLAINTEXT.equals(ff1.decrypt(expectedCiphertext)), "NIST sample " + sample + " decryption");
        System.out.println("NIST sample " + sample + " encryption and decryption passed");
    }

    /**
     * Verifies fresh key and tweak lengths, distinct generated values and usable AES keys.
     *
     * @throws NoSuchAlgorithmException if SHA-256 is unavailable
     */
    private static void checkGeneratedValues() throws NoSuchAlgorithmException {
        byte[] tweak = FF1Encryption.createNewTweak(32);
        byte[] otherTweak = FF1Encryption.createNewTweak(32);
        require(tweak.length == 32 && otherTweak.length == 32, "generated tweak length");
        require(!Arrays.equals(tweak, otherTweak), "repeated tweak");
        for (int bits : new int[]{128, 192, 256}) {
            byte[] key = FF1Encryption.createNewKey(bits);
            byte[] otherKey = FF1Encryption.createNewKey(bits);
            try {
                require(key.length == bits / Byte.SIZE && otherKey.length == key.length,
                        "generated AES-" + bits + " key length");
                require(!Arrays.equals(key, otherKey), "repeated AES-" + bits + " key");
                FF1Encryption ff1 = decimalFf1(key, tweak);
                String ciphertext = ff1.encrypt(PLAINTEXT);
                require(ciphertext.matches("[0-9]{10}"), "generated AES-" + bits + " ciphertext format");
                require(PLAINTEXT.equals(ff1.decrypt(ciphertext)), "generated AES-" + bits + " round trip");
            } finally {
                Arrays.fill(key, (byte) 0);
                Arrays.fill(otherKey, (byte) 0);
            }
        }
        byte[] fingerprint = MessageDigest.getInstance("SHA-256").digest(tweak);
        System.out.println("Generated AES-128/192/256 keys and fresh tweak passed");
        System.out.println("Tweak fingerprint " + HexFormat.of().formatHex(fingerprint));
    }

    /**
     * Builds the decimal FF1 domain used by the NIST examples.
     *
     * @param key AES key
     * @param tweak FF1 tweak
     * @return configured public encryption wrapper
     */
    private static FF1Encryption decimalFf1(byte[] key, byte[] tweak) {
        BaseAlphabet alphabet = new DecimalAlphabet();
        var transformations = new GenericTransformations(alphabet.availableCharacters());
        var domain = new GenericDomain(alphabet, transformations::transform, transformations::transform);
        return new FF1Encryption(key, tweak, false, domain, 6, 32);
    }

    /**
     * Fails the probe when a contract is violated.
     *
     * @param condition outcome of the contract check
     * @param contract short description of the failed contract
     * @throws AssertionError if the contract is violated
     */
    private static void require(boolean condition, String contract) {
        if (!condition) throw new AssertionError(contract);
    }

    /** Alphabet mapping decimal digits to their corresponding FF1 symbols. */
    private static final class DecimalAlphabet implements BaseAlphabet {

        /** Creates the stateless decimal alphabet. */
        private DecimalAlphabet() {}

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
}
