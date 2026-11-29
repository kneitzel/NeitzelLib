package de.neitzel.grid;

/** Shared validation for stable identifiers used by grid contracts. */
final class Checks {
    /** Initializes the checks. */
    private Checks() {}

    /**
     * Validates an identifier before it is persisted or used as a lookup key.
     *
     * @param value value to read or apply
     * @return validated identifier for subsequent lookup or query construction
     */
    static String id(String value) {
        if (value == null || value.isBlank())
            throw new IllegalArgumentException("Identifier must not be blank");
        return value;
    }
}
