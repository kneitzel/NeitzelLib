package de.neitzel.core.commandline;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * Iterates over command-line arguments with one element of lookahead.
 * <p>
 * Use {@link #hasNext()} to distinguish a null element from exhaustion.
 * Check the element itself before dereferencing it.
 */
@NullMarked
public class ArgumentProvider implements Iterator<@Nullable String> {

    /** The caller's array, or an empty array when none was supplied. */
    private final @Nullable String[] arguments;

    /**
     * Tracks the current position within an array of arguments.
     * This variable is used to index into the arguments array, enabling sequential access
     * to command-line tokens. Only {@link #next()} advances this position.
     */
    private int current = 0;

    /**
     * Traverses the supplied array without copying it.
     *
     * @param arguments arguments in iteration order, possibly containing null elements,
     *                  or null for an empty sequence
     */
    public ArgumentProvider(final @Nullable String @Nullable [] arguments) {
        if (arguments == null) {
            this.arguments = new String[]{};
        } else {
            this.arguments = arguments;
        }
    }

    /**
     * Determines if the specified number of additional arguments are available in the collection.
     *
     * @param count the number of additional arguments to check for availability
     * @return true if there are at least the specified number of arguments available, otherwise false
     */
    public boolean hasNext(final int count) {
        return current + count <= arguments.length;
    }

    /**
     * Returns the next argument in the sequence without advancing the iterator.
     * If there are no more arguments available, this method returns null.
     *
     * @return the next element, possibly {@code null}, or {@code null} if exhausted
     * @see #hasNext()
     */
    public @Nullable String peek() {
        if (!hasNext()) return null;
        return arguments[current];
    }

    /**
     * Checks if there are more arguments available to iterate over.
     *
     * @return true if there are additional arguments available; false otherwise.
     */
    @Override
    public boolean hasNext() {
        return current < arguments.length;
    }

    /**
     * Consumes and returns the next argument. Use {@link #hasNext()} to test for exhaustion.
     *
     * @return the next array element, which may be {@code null}
     * @throws NoSuchElementException if there are no arguments left
     */
    @Override
    public @Nullable String next() {
        if (!hasNext()) throw new NoSuchElementException("No arguments remaining");
        return arguments[current++];
    }
}
