package de.neitzel.fx.example.rdp;

import java.util.UUID;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks persistence and isolation between RDP connection routes. */
class CertificatePinsTest {
    /** Creates the pin-store test fixture. */
    CertificatePinsTest() {
    }

    /** Trusted chains need no pin, while an existing pin detects a replacement even with a trusted chain. */
    @Test
    void acceptsTrustedChainsAndSavedPinsButPromptsForReplacements() {
        assertTrue(CertificatePins.isTrusted(null, "01", true));
        assertFalse(CertificatePins.isTrusted(null, "01", false));
        assertTrue(CertificatePins.isTrusted("01", "01", false));
        assertFalse(CertificatePins.isTrusted("01", "02", true));
        assertFalse(CertificatePins.isTrusted("01", "02", false));
    }

    /**
     * A saved approval survives a new store instance and a replacement applies only to its route.
     * @throws BackingStoreException if the isolated preferences node cannot be written
     */
    @Test
    void persistsApprovalsAndRejectsReplacingAnUnseenPin() throws BackingStoreException {
        var storage = Preferences.userRoot().node("neitzel-rdp-test-" + UUID.randomUUID());
        try {
            String first = CertificatePins.key("tcp", "windows", "127.0.0.1", "47300");
            String other = CertificatePins.key("tcp", "windows", "127.0.0.1", "47301");
            var pins = new CertificatePins(storage);
            assertNull(pins.read(first));
            pins.save(first, null, "01");
            pins = new CertificatePins(storage);
            assertEquals("01", pins.read(first));
            assertNull(pins.read(other));
            var reopened = pins;
            assertThrows(BackingStoreException.class, () -> reopened.save(first, null, "02"));
            pins.save(first, "01", "02");
            assertEquals("02", pins.read(first));
            assertNull(pins.read(other));
        } finally {
            storage.removeNode();
            Preferences.userRoot().flush();
        }
    }
}
