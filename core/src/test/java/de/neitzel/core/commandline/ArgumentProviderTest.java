package de.neitzel.core.commandline;

import static org.junit.jupiter.api.Assertions.*;

import java.util.NoSuchElementException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Checks the iterator contract independently of argument parsing. */
final class ArgumentProviderTest {

    /** Both an omitted array and an empty array start exhausted. */
    @Tag("CORE-01")
    @Test
    void rejectsAdvancingEmptyInput() {
        for (String[] arguments : new String[][]{null, {}}) {
            var provider = new ArgumentProvider(arguments);
            assertFalse(provider.hasNext());
            assertNull(provider.peek());
            assertThrows(NoSuchElementException.class, provider::next);
        }
    }

    /** Repeated lookahead preserves position, and a null array element is consumed before the last argument. */
    @Tag("CORE-01")
    @Test
    void consumesElementsUntilExhausted() {
        var provider = new ArgumentProvider(new String[]{null, "last"});
        assertTrue(provider.hasNext());
        assertNull(provider.peek());
        assertNull(provider.peek());
        assertTrue(provider.hasNext());
        assertNull(provider.next());
        assertEquals("last", provider.peek());
        assertEquals("last", provider.peek());
        assertEquals("last", provider.next());
        assertFalse(provider.hasNext());
        assertNull(provider.peek());
        assertThrows(NoSuchElementException.class, provider::next);
        assertThrows(NoSuchElementException.class, provider::next);
    }
}
