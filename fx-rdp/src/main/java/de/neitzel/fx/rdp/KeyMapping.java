package de.neitzel.fx.rdp;

import java.util.EnumMap;
import java.util.Map;

import de.neitzel.rdp.RdpInput;
import de.neitzel.rdp.RdpOptions;
import javafx.scene.input.KeyCode;

/** Maps JavaFX virtual key codes to physical Scan 1 positions. */
final class KeyMapping {
    /** Common US virtual-key map with extended keys encoded above 255. */
    private static final Map<KeyCode, Integer> US = us();

    /** Utility class. */
    private KeyMapping() {
    }

    /**
     * Maps a JavaFX key press to a scan code for the remote keyboard layout.
     * @param code JavaFX virtual key
     * @param layout selected Windows layout
     * @return physical make transition, or null for an unmapped key
     */
    static RdpInput.Key press(KeyCode code, RdpOptions.Layout layout) {
        Integer mapped = layout == RdpOptions.Layout.GERMAN ? german(code) : US.get(code);
        if (mapped == null) {
            return null;
        }
        var extension = mapped >= 256 ? RdpInput.KeyPrefix.E0 : RdpInput.KeyPrefix.NONE;
        return new RdpInput.Key(mapped & 255, extension, true);
    }

    /**
     * Looks up the scan code for a key whose position differs on the German layout.
     * @param key JavaFX virtual key
     * @return German physical position
     */
    private static Integer german(KeyCode key) {
        return switch (key) {
            case Y -> 0x2c;
            case Z -> 0x15;
            case MINUS -> 0x35;
            case PLUS, ADD -> key == KeyCode.ADD ? 0x4e : 0x1b;
            default -> US.get(key);
        };
    }

    /**
     * Builds the default US keyboard scan-code table.
     * @return common Scan 1 positions
     */
    private static Map<KeyCode, Integer> us() {
        var codes = new EnumMap<KeyCode, Integer>(KeyCode.class);
        row(codes, 0x02, KeyCode.DIGIT1, KeyCode.DIGIT2, KeyCode.DIGIT3, KeyCode.DIGIT4, KeyCode.DIGIT5,
                KeyCode.DIGIT6, KeyCode.DIGIT7, KeyCode.DIGIT8, KeyCode.DIGIT9, KeyCode.DIGIT0, KeyCode.MINUS,
                KeyCode.EQUALS, KeyCode.BACK_SPACE, KeyCode.TAB);
        row(codes, 0x10, KeyCode.Q, KeyCode.W, KeyCode.E, KeyCode.R, KeyCode.T, KeyCode.Y, KeyCode.U, KeyCode.I,
                KeyCode.O, KeyCode.P, KeyCode.OPEN_BRACKET, KeyCode.CLOSE_BRACKET, KeyCode.ENTER, KeyCode.CONTROL);
        row(codes, 0x1e, KeyCode.A, KeyCode.S, KeyCode.D, KeyCode.F, KeyCode.G, KeyCode.H, KeyCode.J, KeyCode.K,
                KeyCode.L, KeyCode.SEMICOLON, KeyCode.QUOTE, KeyCode.BACK_QUOTE, KeyCode.SHIFT, KeyCode.BACK_SLASH);
        row(codes, 0x2c, KeyCode.Z, KeyCode.X, KeyCode.C, KeyCode.V, KeyCode.B, KeyCode.N, KeyCode.M,
                KeyCode.COMMA, KeyCode.PERIOD, KeyCode.SLASH);
        row(codes, 0x37, KeyCode.MULTIPLY, KeyCode.ALT, KeyCode.SPACE, KeyCode.CAPS, KeyCode.F1, KeyCode.F2,
                KeyCode.F3, KeyCode.F4, KeyCode.F5, KeyCode.F6, KeyCode.F7, KeyCode.F8, KeyCode.F9, KeyCode.F10,
                KeyCode.NUM_LOCK, KeyCode.SCROLL_LOCK);
        row(codes, 0x47, KeyCode.NUMPAD7, KeyCode.NUMPAD8, KeyCode.NUMPAD9, KeyCode.SUBTRACT, KeyCode.NUMPAD4,
                KeyCode.NUMPAD5, KeyCode.NUMPAD6, KeyCode.ADD, KeyCode.NUMPAD1, KeyCode.NUMPAD2, KeyCode.NUMPAD3,
                KeyCode.NUMPAD0, KeyCode.DECIMAL);
        row(codes, 0x57, KeyCode.F11, KeyCode.F12);
        codes.put(KeyCode.ESCAPE, 1);
        codes.put(KeyCode.HOME, 0x147);
        codes.put(KeyCode.UP, 0x148);
        codes.put(KeyCode.PAGE_UP, 0x149);
        codes.put(KeyCode.LEFT, 0x14b);
        codes.put(KeyCode.RIGHT, 0x14d);
        codes.put(KeyCode.END, 0x14f);
        codes.put(KeyCode.DOWN, 0x150);
        codes.put(KeyCode.PAGE_DOWN, 0x151);
        codes.put(KeyCode.INSERT, 0x152);
        codes.put(KeyCode.DELETE, 0x153);
        codes.put(KeyCode.WINDOWS, 0x15b);
        codes.put(KeyCode.META, 0x15b);
        codes.put(KeyCode.ALT_GRAPH, 0x138);
        codes.put(KeyCode.DIVIDE, 0x135);
        return codes;
    }

    /**
     * Adds consecutive physical scan codes.
     * @param map destination lookup
     * @param first starting Scan 1 position
     * @param keys physical row in scan code order
     */
    private static void row(Map<KeyCode, Integer> map, int first, KeyCode... keys) {
        for (int i = 0; i < keys.length; i++) {
            map.put(keys[i], first + i);
        }
    }
}
