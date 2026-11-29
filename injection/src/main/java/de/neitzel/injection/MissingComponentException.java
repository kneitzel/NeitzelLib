package de.neitzel.injection;

import lombok.Getter;

/** A lookup requested a type with no registration in the ApplicationContext. */
@Getter
public final class MissingComponentException extends IllegalArgumentException {

    /**
     * Requested dependency type for which no component was available.
     * @return requested dependency type for which no component was available
     */
    private final Class<?> componentType;

    /**
     * Creates the missing component exception with requested dependency type for which no component was available.
     *
     * @param componentType requested dependency type for which no component was available
     */
    public MissingComponentException(Class<?> componentType) {
        super("No component found for type: " + componentType.getName());
        this.componentType = componentType;
    }
}
