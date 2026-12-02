package de.neitzel.rdp;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashSet;
import java.util.Set;

/** Encodes slow-path Input Event PDU bodies for the current desktop. */
final class InputEvents {

    /** Creates an instance with no input state. */
    InputEvents() {
    }

    /** Physical keys whose press has already been sent in this activation. */
    private final Set<Integer> held = new HashSet<>();

    /**
     * Encodes one local input action as a bounded batch of wire events.
     * @param event accepted application input
     * @return input body with its event count
     */
    byte[] encode(RdpInput event) {
        return switch (event) {
            case RdpInput.Key key -> key(key);
            case RdpInput.Text text -> text(text.text());
            case RdpInput.Toggles flags -> {
                int bits = (flags.scrollLock() ? 1 : 0) | (flags.numLock() ? 2 : 0)
                        | (flags.capsLock() ? 4 : 0) | (flags.kanaLock() ? 8 : 0);
                yield events(1).putInt(0).putShort((short) 0).putShort((short) 0).putInt(bits).array();
            }
            case RdpInput.Move move -> pointer(0x0800, move.x(), move.y());
            case RdpInput.Click click -> {
                int button = switch (click.button()) {
                    case PRIMARY -> 0x1000;
                    case SECONDARY -> 0x2000;
                    case MIDDLE -> 0x4000;
                };
                yield pointer(button | (click.pressed() ? 0x8000 : 0), click.x(), click.y());
            }
            case RdpInput.Wheel wheel -> wheel(wheel.delta());
        };
    }

    /**
     * Encodes a physical key transition, including the previous-key-down flag.
     * @param key Scan 1 transition
     * @return scan-code input batch
     */
    private byte[] key(RdpInput.Key key) {
        int extension = switch (key.prefix()) {
            case NONE -> 0;
            case E0 -> 0x0100;
            case E1 -> 0x0200;
        };
        int id = key.code() | extension;
        int flags = extension;
        if (key.pressed()) {
            if (!held.add(id)) {
                flags |= 0x4000;
            }
        } else {
            held.remove(id);
            flags |= 0x8000;
        }
        return keyboard(events(1), 4, flags, key.code()).array();
    }

    /**
     * Encodes the committed text as Unicode key-down and key-up events.
     * @param committed text to send as UTF-16 code units
     * @return Unicode make/break input batch
     */
    private static byte[] text(String committed) {
        var result = events(committed.length() * 2);
        for (int i = 0; i < committed.length(); i++) {
            int value = committed.charAt(i);
            keyboard(result, 5, 0, value);
            keyboard(result, 5, 0x8000, value);
        }
        return result.array();
    }

    /**
     * Encodes a wheel movement within the signed range of each wire event.
     * @param amount signed wheel rotation, bounded by the public input contract
     * @return one or more wire wheel events
     */
    private static byte[] wheel(int amount) {
        int limit = amount > 0 ? 255 : 256;
        var result = events((Math.abs(amount) + limit - 1) / limit);
        while (amount != 0) {
            int delta = Math.clamp(amount, -256, 255);
            putPointer(result, 0x0200 | (delta & 0x01ff), 0, 0);
            amount -= delta;
        }
        return result.array();
    }

    /**
     * Encodes a single pointer event with its flags and coordinates.
     * @param flags mouse action flags
     * @param x absolute remote x
     * @param y absolute remote y
     * @return single mouse event batch
     */
    private static byte[] pointer(int flags, int x, int y) {
        var result = events(1);
        putPointer(result, flags, x, y);
        return result.array();
    }

    /**
     * Appends an ordinary pointer event.
     * @param target batch buffer
     * @param flags mouse action flags
     * @param x absolute remote x
     * @param y absolute remote y
     */
    private static void putPointer(ByteBuffer target, int flags, int x, int y) {
        target.putInt(0).putShort((short) 0x8001).putShort((short) flags).putShort((short) x).putShort((short) y);
    }

    /**
     * Appends a keyboard event.
     * @param target batch buffer
     * @param kind scancode or Unicode message type
     * @param flags keyboard flags
     * @param value scan code or UTF-16 code unit
     * @return target buffer
     */
    private static ByteBuffer keyboard(ByteBuffer target, int kind, int flags, int value) {
        return target.putInt(0).putShort((short) kind).putShort((short) flags)
                .putShort((short) value).putShort((short) 0);
    }

    /**
     * Allocates an event buffer and writes its slow-path event header.
     * @param count number of fixed-size events
     * @return buffer positioned after the input batch header
     */
    private static ByteBuffer events(int count) {
        return ByteBuffer.allocate(4 + 12 * count).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) count).putShort((short) 0);
    }
}
