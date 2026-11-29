package de.neitzel.fx.view;

import java.util.Optional;

/** Supplies a View's objects from the application's dependency injection configuration. */
public interface ViewDependencies {

    /** Checks whether the exact FXML type is a Component, without creating an instance.
     * @param type kind of value expected by the caller
     * @return whether the exact FXML type is a Component, without creating an instance
     */
    boolean isComponent(Class<?> type);

    /**
     * Looks up an application-owned service such as a Converter or Localizer.
     * Report lookup and creation failures as exceptions. An empty result means the service is absent.
     * @param <T> element type handled by this operation
     * @param type kind of value expected by the caller
     * @return required service when the resolver supplies an instance
     */
    <T> Optional<T> findService(Class<T> type);

    /**
     * Creates a fresh Controller or Component and supplies its release action.
     * The adapter owns any partial allocations until it returns the object.
     * @param <T> element type handled by this operation
     * @param type kind of value expected by the caller
     * @return a fresh Controller or Component and supplies its release action. The adapter owns any partial allocations until it returns the object
     */
    <T> ViewObject<T> createViewObject(Class<T> type);
}
