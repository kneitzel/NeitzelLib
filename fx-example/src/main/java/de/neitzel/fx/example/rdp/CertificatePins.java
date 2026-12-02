package de.neitzel.fx.example.rdp;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Stores approved RDP leaf fingerprints under keys derived from connection routes. */
final class CertificatePins {
    /** Preferences dedicated to the example's trusted RDP certificates. */
    private final Preferences store;

    /**
     * Binds the pin store to the example's preferences node.
     * @param store preferences node that holds fingerprint entries
     */
    CertificatePins(Preferences store) {
        this.store = store;
    }

    /**
     * Derives a fixed-length key without storing the route fields.
     * @param fields route type, addresses, ports and expected Windows name
     * @return SHA-256 preference key
     */
    static String key(String... fields) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String field : fields) {
                digest.update(Integer.toString(field.length()).getBytes(StandardCharsets.US_ASCII));
                digest.update((byte) ':');
                digest.update(field.getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    /**
     * Checks whether a peer can proceed without a dialog. A saved pin takes precedence
     * so that a replacement is shown even when the new chain has a trusted issuer.
     * @param previous stored fingerprint, or null on first use
     * @param fingerprint fingerprint presented for this session
     * @param trustedByJvm whether the JVM validated the chain
     * @return whether the connection is already trusted
     */
    static boolean isTrusted(String previous, String fingerprint, boolean trustedByJvm) {
        return previous == null ? trustedByJvm : fingerprint.equals(previous);
    }

    /**
     * Reads the current pin for a route.
     * @param key connection key
     * @return approved fingerprint, or null on first use
     */
    synchronized String read(String key) {
        return store.get(key, null);
    }

    /**
     * Persists an approval against the value the user saw.
     * @param key connection key
     * @param previous previously displayed fingerprint, or null on first use
     * @param fingerprint newly approved fingerprint
     * @throws BackingStoreException if the approval cannot be saved
     */
    synchronized void save(String key, String previous, String fingerprint) throws BackingStoreException {
        if (!Objects.equals(previous, read(key))) {
            throw new BackingStoreException("The saved fingerprint changed while awaiting approval");
        }
        store.put(key, fingerprint);
        try {
            store.flush();
        } catch (BackingStoreException | SecurityException failure) {
            if (previous == null) {
                store.remove(key);
            } else {
                store.put(key, previous);
            }
            throw failure;
        }
    }
}
