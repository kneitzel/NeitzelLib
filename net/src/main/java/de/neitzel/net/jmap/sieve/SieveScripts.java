package de.neitzel.net.jmap.sieve;

import java.util.*;

/**
 * Complete Standard JMAP SieveScript/get readback (RFC 9661 §2.3).
 *
 * @param state opaque SieveScript/get state
 * @param scripts immutable ordered list of all visible scripts
 */
public record SieveScripts(String state, List<SieveScript> scripts) {

    /**
     * Builds a complete snapshot from a single account.
     *
     * @param state opaque SieveScript/get state
     * @param scripts immutable ordered list of all visible scripts
     * @throws IllegalArgumentException for more than one active script
     * @throws NullPointerException for missing state, script list or list elements
     */
    public SieveScripts {
        Objects.requireNonNull(state);
        scripts = List.copyOf(scripts);
        if (scripts.stream().filter(SieveScript::isActive).count() > 1)
            throw new IllegalArgumentException("Multiple active Sieve scripts");
    }

    /**
     * Finds the active script in this verified Standard SieveScript/get readback (RFC 9661 §§2.1,
     * 2.3).
     *
     * @return the active script, or empty when the server reports all scripts inactive
     */
    public Optional<SieveScript> active() {
        return scripts.stream().filter(SieveScript::isActive).findFirst();
    }

    /**
     * Reads the state component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return opaque SieveScript/get state
     */
    @Override
    public String state() {
        return state;
    }

    /**
     * Reads the scripts component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return immutable ordered list of all visible scripts
     */
    @Override
    public List<SieveScript> scripts() {
        return scripts;
    }
}
