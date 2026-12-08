package de.neitzel.fx.rdp;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;

import de.neitzel.rdp.RdpInput;
import de.neitzel.rdp.RdpOptions;
import javafx.scene.input.KeyCode;

/** Maps complete characters to direct Scan 1 strokes in the Windows US and German layouts. */
final class TargetTextMapping {
    /** Direct strokes in the Windows US layout. */
    private static final Map<Integer, Stroke> US = us();
    /** Direct strokes in the Windows German layout. */
    private static final Map<Integer, Stroke> GERMAN = german();

    /** Utility class. */
    private TargetTextMapping() {
    }

    /**
     * Resolves the scan code and modifier that will produce the desired character.
     * @param codePoint desired character
     * @param layout active Windows layout
     * @param capsLock effective Caps Lock toggle
     * @return a direct stroke, or null if the active layout cannot produce it directly
     */
    static Stroke stroke(int codePoint, RdpOptions.Layout layout, boolean capsLock) {
        var mappings = layout == RdpOptions.Layout.GERMAN ? GERMAN : US;
        var stroke = mappings.get(codePoint);
        if (stroke == null || !capsLock || !stroke.capsSensitive()) {
            return stroke;
        }
        return new Stroke(stroke.key(), stroke.modifier() == KeyCode.SHIFT ? null : KeyCode.SHIFT, true);
    }

    /**
     * Describes the physical strokes for a preview using the key legends of the chosen layout.
     * @param text committed input
     * @param layout selected Windows layout
     * @return comma-separated strokes, or empty if the layout lacks a direct stroke
     */
    static Optional<String> describe(String text, RdpOptions.Layout layout) {
        var mappings = layout == RdpOptions.Layout.GERMAN ? GERMAN : US;
        var result = new StringJoiner(", ");
        for (int codePoint : text.codePoints().toArray()) {
            var stroke = mappings.get(codePoint);
            if (stroke == null) {
                return Optional.empty();
            }
            String key = mappings.entrySet().stream()
                    .filter(entry -> entry.getValue().key().equals(stroke.key())
                            && entry.getValue().modifier() == null)
                    .map(entry -> Character.toString(entry.getKey()).toUpperCase(Locale.ROOT))
                    .findFirst()
                    .orElseGet(() -> Character.toString(codePoint));
            if (key.equals(" ")) {
                key = "Space";
            }
            result.add(switch (stroke.modifier()) {
                case null -> key;
                case ALT_GRAPH -> "AltGr+" + key;
                default -> stroke.modifier().getName() + "+" + key;
            });
        }
        return Optional.of(result.toString());
    }

    /**
     * Builds the US keyboard map from its physical rows.
     * @return direct US strokes
     */
    private static Map<Integer, Stroke> us() {
        var map = new HashMap<Integer, Stroke>();
        row(map, 0x02, "1234567890-=", "!@#$%^&*()_+", false);
        row(map, 0x10, "qwertyuiop[]", "QWERTYUIOP{}", false);
        row(map, 0x1e, "asdfghjkl;'`", "ASDFGHJKL:\"~", false);
        row(map, 0x2b, "\\zxcvbnm,./", "|ZXCVBNM<>?", false);
        add(map, ' ', 0x39, null, false);
        return Map.copyOf(map);
    }

    /**
     * Builds the German keyboard map. Stroke positions match KBDGR.DLL, including
     * the ISO key next to left Shift and the distinct right-Alt modifier.
     * @return direct German strokes
     */
    private static Map<Integer, Stroke> german() {
        var map = new HashMap<Integer, Stroke>();
        row(map, 0x02, "1234567890ß", "!\"§$%&/()=?", true);
        row(map, 0x10, "qwertzuiopü+", "QWERTZUIOPÜ*", true);
        row(map, 0x1e, "asdfghjklöä", "ASDFGHJKLÖÄ", true);
        row(map, 0x2b, "#yxcvbnm,.-", "'YXCVBNM;:_", true);
        row(map, 0x56, "<", ">", false);
        add(map, '°', 0x29, KeyCode.SHIFT, false);
        add(map, ' ', 0x39, null, false);
        add(map, '@', 0x10, KeyCode.ALT_GRAPH, false);
        add(map, '€', 0x12, KeyCode.ALT_GRAPH, false);
        add(map, '²', 0x03, KeyCode.ALT_GRAPH, false);
        add(map, '³', 0x04, KeyCode.ALT_GRAPH, false);
        add(map, '{', 0x08, KeyCode.ALT_GRAPH, false);
        add(map, '[', 0x09, KeyCode.ALT_GRAPH, false);
        add(map, ']', 0x0a, KeyCode.ALT_GRAPH, false);
        add(map, '}', 0x0b, KeyCode.ALT_GRAPH, false);
        add(map, '\\', 0x0c, KeyCode.ALT_GRAPH, false);
        add(map, '~', 0x1b, KeyCode.ALT_GRAPH, false);
        add(map, 'µ', 0x32, KeyCode.ALT_GRAPH, false);
        add(map, '|', 0x56, KeyCode.ALT_GRAPH, false);
        return Map.copyOf(map);
    }

    /**
     * Adds the unshifted and shifted characters on consecutive physical keys.
     * @param map destination lookup
     * @param start starting Scan 1 position
     * @param plain characters on the base layer
     * @param shifted characters on the Shift layer
     * @param shiftLock whether Caps Lock inverts Shift on this row's punctuation and digits
     */
    private static void row(Map<Integer, Stroke> map, int start, String plain, String shifted, boolean shiftLock) {
        for (int i = 0; i < plain.length(); i++) {
            char base = plain.charAt(i);
            boolean capsSensitive = shiftLock || Character.isLetter(base);
            add(map, base, start + i, null, capsSensitive);
            add(map, shifted.charAt(i), start + i, KeyCode.SHIFT, capsSensitive);
        }
    }

    /**
     * Adds one direct character stroke.
     * @param map destination lookup
     * @param character character produced by the stroke
     * @param scan physical Scan 1 position
     * @param modifier required modifier, or null for an unmodified key
     * @param capsSensitive whether the Caps Lock toggle inverts Shift for the key
     */
    private static void add(Map<Integer, Stroke> map, char character, int scan, KeyCode modifier,
                            boolean capsSensitive) {
        map.put((int) character, new Stroke(new RdpInput.Key(scan, RdpInput.KeyPrefix.NONE, true),
                modifier, capsSensitive));
    }

    /**
     * A Scan 1 key and the modifier needed to produce one character.
     * @param key Scan 1 make transition
     * @param modifier target modifier, or null for an unmodified key
     * @param capsSensitive whether Caps Lock inverts Shift for the key
     */
    record Stroke(RdpInput.Key key, KeyCode modifier, boolean capsSensitive) {
    }
}
