package de.neitzel.injection;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Covers the local instance slot independently of component discovery. */
final class ComponentDataTest {

    /** Creates the test suite. */
    ComponentDataTest() {
    }

    /** A null input leaves the slot empty. A stored reference cannot be replaced or cleared. */
    @Tag("INJECT-03")
    @Test
    void occupiesTheSingletonSlotWithTheFirstNonNullValue() {
        ComponentData data = new ComponentData(Object.class, Scope.SINGLETON);
        data.setInstance(null);
        assertNull(data.getInstance());

        Object value = new Object();
        data.setInstance(value);
        assertSame(value, data.getInstance());

        assertThrows(IllegalStateException.class, () -> data.setInstance(new Object()));
        assertThrows(IllegalStateException.class, () -> data.setInstance(null));
        assertSame(value, data.getInstance());
    }

    /** Prototype metadata ignores input values. */
    @Tag("INJECT-03")
    @Test
    void leavesPrototypeStorageEmpty() {
        ComponentData data = new ComponentData(Object.class, Scope.PROTOTYPE);
        data.setInstance(new Object());
        assertNull(data.getInstance());
    }
}
