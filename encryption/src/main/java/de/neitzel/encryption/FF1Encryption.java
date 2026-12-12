package de.neitzel.encryption;

import com.idealista.fpe.FormatPreservingEncryption;
import com.idealista.fpe.builder.FormatPreservingEncryptionBuilder;
import com.idealista.fpe.config.Domain;
import com.idealista.fpe.config.LengthRange;

import javax.crypto.KeyGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.BitSet;

/**
 * Helper class to deal with FF1Encryption using com.idealista:format-preserving-encryption:1.0.0.
 */
@SuppressWarnings("unused")
public class FF1Encryption {

    /**
     * Random source used when creating a new tweak.
     * {@link #createNewTweak(int)} fills the tweak from this generator.
     */
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Should too small strings be ignored?
     * If this is set to true, small strings (less than {@code minLength} characters)
     * will not be encrypted or decrypted and will be returned unchanged.
     */
    private final boolean ignoreToShortStrings;

    /**
     * Private copy of the tweak used for encryption and decryption.
     */
    private final byte[] tweak;

    /**
     * Format preserving encryption implementation to use.
     */
    private final FormatPreservingEncryption encryption;

    /** UTF-16 code units advertised by the configured FF1 alphabet. */
    private final BitSet alphabet = new BitSet();

    /**
     * Minimum length of a string for which encryption/decryption will be applied.
     */
    private final int minLength;

    /**
     * Creates a new instance of FF1Encryption
     *
     * @param key                  AES key bytes, copied during construction.
     * @param tweak                tweak bytes copied for subsequent encryption and decryption
     * @param ignoreToShortStrings Ignore strings that are to short.
     */
    public FF1Encryption(byte[] key, byte[] tweak, boolean ignoreToShortStrings) {
        this(key, tweak, ignoreToShortStrings, new MainDomain(), 2, 1024);
    }

    /**
     * Creates a new instance of FF1Encryption
     *
     * @param key                  AES key bytes, copied during construction.
     * @param tweak                tweak bytes copied for subsequent encryption and decryption
     * @param ignoreToShortStrings Ignore strings that are to short.
     * @param domain               Domain to use for encryption
     * @param minLength            Minimum length of string.
     * @param maxLength            Maximum length of string.
     */
    public FF1Encryption(byte[] key, byte[] tweak, boolean ignoreToShortStrings, Domain domain, int minLength, int maxLength) {
        this.tweak = tweak.clone();
        this.ignoreToShortStrings = ignoreToShortStrings;
        this.minLength = minLength;
        for (char character : domain.alphabet().availableCharacters()) {
            alphabet.set(character);
        }

        this.encryption = FormatPreservingEncryptionBuilder
                .ff1Implementation()
                .withDomain(domain)
                .withDefaultPseudoRandomFunction(key.clone())
                .withLengthRange(new LengthRange(minLength, maxLength))
                .build();
    }

    /**
     * Creates a new AES key woth the given length.
     *
     * @param length Length of the key in bits. Must be 128, 192 or 256 bits
     * @return Byte array of the new key.
     */
    public static byte[] createNewKey(int length) {
        try {
            KeyGenerator keyGen = KeyGenerator.getInstance("AES");
            keyGen.init(length); // for example
            return keyGen.generateKey().getEncoded();
        } catch (NoSuchAlgorithmException ex) {
            throw new RuntimeException(ex);
        }
    }

    /**
     * Creates a new tweak of the given length.
     *
     * @param length Number of bytes the new teeak should have.
     * @return byte array with the new tweak.
     */
    public static byte[] createNewTweak(int length) {
        byte[] key = new byte[length];
        RANDOM.nextBytes(key);
        return key;
    }

    /**
     * Encrypts a given text.
     *
     * @param plainText Unencrypted text.
     * @return encrypted text, {@code null} for a null input, or the input when short values pass through
     * @throws IllegalArgumentException if an input to encrypt contains a character outside the alphabet
     *                                  or its length is outside the configured range
     */
    public String encrypt(String plainText) {
        // Handle null
        if (plainText == null) return null;

        // Handle short strings
        if (plainText.length() < minLength && ignoreToShortStrings) return plainText;

        validateCharacters(plainText);
        return encryption.encrypt(plainText, tweak);
    }

    /**
     * Decrypt a given text.
     *
     * @param cipherText Encrypted text.
     * @return decrypted text, {@code null} for a null input, or the input when short values pass through
     * @throws IllegalArgumentException if an input to decrypt contains a character outside the alphabet
     *                                  or its length is outside the configured range
     */
    public String decrypt(String cipherText) {
        // Handle null
        if (cipherText == null) return null;

        // Handle short strings
        if (cipherText.length() < minLength && ignoreToShortStrings) return cipherText;

        validateCharacters(cipherText);
        return encryption.decrypt(cipherText, tweak);
    }

    /**
     * Identifies invalid characters without including plaintext or ciphertext in the exception.
     *
     * @param text input that will be passed to FF1
     * @throws IllegalArgumentException if a character is absent from the domain
     */
    private void validateCharacters(String text) {
        for (int index = 0; index < text.length(); index++) {
            if (!alphabet.get(text.charAt(index))) {
                throw new IllegalArgumentException("Character outside the FF1 alphabet at index " + index);
            }
        }
    }
}
