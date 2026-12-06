package de.neitzel.fx.rdp;

import de.neitzel.rdp.RdpOptions;
import javafx.scene.input.KeyCode;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Qualifies the target-layout lookup independently of the local input source. */
class TargetTextMappingTest {
    /** Creates a test instance for the mapping fixture. */
    TargetTextMappingTest() {
    }

    /** Verifies all directly representable special characters in the input fixture on German Windows. */
    @Test
    void mapsGermanTextToGermanPhysicalPositions() {
        var layout = RdpOptions.Layout.GERMAN;
        assertStrokes(layout, "@€[]{}|\\~", KeyCode.ALT_GRAPH,
                0x10, 0x12, 0x09, 0x0a, 0x08, 0x0b, 0x56, 0x0c, 0x1b);
        assertStrokes(layout, "äöüßyz", null, 0x28, 0x27, 0x1a, 0x0c, 0x2c, 0x15);
        assertStrokes(layout, "ÄÖÜYZ", KeyCode.SHIFT, 0x28, 0x27, 0x1a, 0x2c, 0x15);
        assertNull(TargetTextMapping.stroke('é', layout, false));
    }

    /** Verifies the different physical positions and unsupported characters on US Windows. */
    @Test
    void mapsUsTextToUsPhysicalPositions() {
        var layout = RdpOptions.Layout.US;
        assertStrokes(layout, "@{}|~", KeyCode.SHIFT, 0x03, 0x1a, 0x1b, 0x2b, 0x29);
        assertStrokes(layout, "[]\\yz", null, 0x1a, 0x1b, 0x2b, 0x15, 0x2c);
        "€äöüßé".codePoints().forEach(character -> assertNull(TargetTextMapping.stroke(character, layout, false)));
    }

    /**
     * Checks each character's main scan code and modifier, in fixture order.
     * @param layout target keyboard layout
     * @param text characters to look up
     * @param modifier shared modifier required by this group
     * @param scans expected scan codes
     */
    private static void assertStrokes(RdpOptions.Layout layout, String text, KeyCode modifier, int... scans) {
        assertEquals(text.length(), scans.length);
        for (int i = 0; i < scans.length; i++) {
            var stroke = TargetTextMapping.stroke(text.charAt(i), layout, false);
            assertEquals(scans[i], stroke.key().code(), String.valueOf(text.charAt(i)));
            assertEquals(modifier, stroke.modifier(), String.valueOf(text.charAt(i)));
        }
    }
}
