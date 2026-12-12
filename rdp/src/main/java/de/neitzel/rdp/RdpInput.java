package de.neitzel.rdp;

import java.util.Objects;

/** Toolkit-independent keyboard and pointer input for an active session. */
public sealed interface RdpInput {

    /** Prefix of the physical key's Scan 1 make code. */
    enum KeyPrefix {
        /** No hardware prefix. */
        NONE,
        /** The E0 extended-key prefix. */
        E0,
        /** The E1 extended-key prefix. */
        E1
    }

    /**
     * A physical key transition.
     * @param code one-byte Scan 1 make code
     * @param prefix extended-key prefix
     * @param pressed whether this is a press or repeat
     */
    record Key(int code, KeyPrefix prefix, boolean pressed) implements RdpInput {
        /** Checks the code and prefix.
         * @param code one-byte Scan 1 make code
         * @param prefix extended-key prefix
         * @param pressed whether this is a press or repeat
         */
        public Key {
            if (code < 0 || code > 255) {
                throw new IllegalArgumentException("Invalid scan code");
            }
            Objects.requireNonNull(prefix);
        }
    }

    /**
     * Committed text to encode as Unicode key transitions.
     * @param text committed text
     */
    record Text(String text) implements RdpInput {
        /** Maximum committed text length in UTF-16 code units per queued action. */
        static final int MAX_CODE_UNITS = 512;

        /** Requires text.
         * @param text committed text
         */
        public Text {
            Objects.requireNonNull(text);
            if (text.isEmpty() || text.length() > MAX_CODE_UNITS) {
                throw new IllegalArgumentException("Committed text must contain 1 to 512 UTF-16 code units");
            }
        }

        /**
         * Supplies diagnostics with committed text omitted.
         * @return diagnostics with committed text omitted
         */
        @Override
        public String toString() {
            return "Text[length=" + text.length() + "]";
        }
    }

    /**
     * Keyboard toggle states for synchronization.
     * @param scrollLock whether Scroll Lock is on
     * @param numLock whether Num Lock is on
     * @param capsLock whether Caps Lock is on
     * @param kanaLock whether Kana Lock is on
     */
    record Toggles(boolean scrollLock, boolean numLock, boolean capsLock, boolean kanaLock) implements RdpInput {
    }

    /**
     * Absolute pointer movement.
     * @param x horizontal coordinate in remote pixels
     * @param y vertical coordinate in remote pixels
     */
    record Move(int x, int y) implements RdpInput {
    }

    /** Pointer buttons supported by the first client profile. */
    enum Button {
        /** Left button. */
        PRIMARY,
        /** Right button. */
        SECONDARY,
        /** Middle button. */
        MIDDLE
    }

    /**
     * A button transition at an absolute position.
     * @param x horizontal coordinate in remote pixels
     * @param y vertical coordinate in remote pixels
     * @param button remote button
     * @param pressed whether this is a press
     */
    record Click(int x, int y, Button button, boolean pressed) implements RdpInput {
        /** Requires a button.
         * @param x horizontal coordinate in remote pixels
         * @param y vertical coordinate in remote pixels
         * @param button remote button
         * @param pressed whether this is a press
         */
        public Click {
            Objects.requireNonNull(button);
        }
    }

    /**
     * Vertical wheel rotation in RDP units, where 120 units represent one detent.
     * @param delta signed rotation to encode across one or more events
     */
    record Wheel(int delta) implements RdpInput {
        /** Bounds each local rotation batch to 120 detents.
         * @param delta signed rotation to encode across one or more events
         */
        public Wheel {
            if (delta == 0 || delta < -14400 || delta > 14400) {
                throw new IllegalArgumentException("Invalid wheel rotation");
            }
        }
    }
}
