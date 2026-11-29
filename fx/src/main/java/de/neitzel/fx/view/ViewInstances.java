package de.neitzel.fx.view;

import de.neitzel.fx.i18n.Localizer;

import java.util.Objects;
import java.util.Optional;

/** Instance selection shared by the FXML factories and the binding appliers.
 * @param dependencies service provider for loading the view and its controllers
 */
record ViewInstances(ViewDependencies dependencies) {

    /**
     * Creates the view instances with service provider for loading the view and its controllers.
     *
     * @param dependencies service provider for loading the view and its controllers
     */
    ViewInstances {
        Objects.requireNonNull(dependencies, "View dependencies");
    }

    /**
     * Resolves the instance selected for use by the current FXML view.
     *
     * @param type kind of value expected by the caller
     * @param lifetime scope owning listeners and resources for the view
     * @return the instance selected for use by the current FXML view
     */
    Object controller(Class<?> type, ViewLifetime lifetime) {
        return create(type, lifetime);
    }

    /**
     * Reports component.
     *
     * @param type kind of value expected by the caller
     * @return {@code true} when {@code dependencies.isComponent(type)} evaluates to true
     */
    boolean isComponent(Class<?> type) {
        return dependencies.isComponent(type);
    }

    /**
     * Resolves the instance selected for use by the current FXML view.
     *
     * @param type kind of value expected by the caller
     * @param lifetime scope owning listeners and resources for the view
     * @return the instance selected for use by the current FXML view
     */
    Object component(Class<?> type, ViewLifetime lifetime) {
        if (!dependencies.isComponent(type)) {
            throw new IllegalArgumentException("No Component registered for " + type.getName());
        }
        return createComponent(type, lifetime);
    }

    /**
     * Constructs an FXML component using the view's dependency scope.
     *
     * @param type kind of value expected by the caller
     * @param lifetime scope owning listeners and resources for the view
     * @return an FXML component using the view's dependency scope
     */
    Object createComponent(Class<?> type, ViewLifetime lifetime) {
        Object instance = create(type, lifetime);
        if (instance.getClass() != type) {
            throw new IllegalArgumentException("Expected exact Component type " + type.getName()
                    + ", got " + instance.getClass().getName());
        }
        return instance;
    }

    /**
     * Constructs a view dependency in the active scope.
     *
     * @param type kind of value expected by the caller
     * @param lifetime scope owning listeners and resources for the view
     * @return a view dependency in the active scope
     */
    private Object create(Class<?> type, ViewLifetime lifetime) {
        try {
            ViewObject<?> view = dependencies.createViewObject(type);
            // Each instance owns a distinct cleanup entry even if actions are shared.
            lifetime.own(() -> view.release().run());
            return type.cast(view.instance());
        } catch (RuntimeException failure) {
            throw new IllegalStateException("Could not create View object " + type.getName(), failure);
        }
    }

    /**
     * Resolves a required dependency and reports an unavailable service.
     *
     * @param type kind of value expected by the caller
     * @return a required dependency and reports an unavailable service
     */
    Object requiredService(Class<?> type) {
        return service(type)
                .orElseThrow(() -> new IllegalArgumentException("No View service for " + type.getName()));
    }

    /**
     * Resolves the message context for the loaded view.
     *
     * @return the message context for the loaded view
     */
    Localizer localizer() {
        return service(Localizer.class).orElse(null);
    }

    /**
     * Obtains an optional application service from the view dependencies.
     *
     * @param <T> element type handled by this operation
     * @param type kind of value expected by the caller
     * @return an optional application service from the view dependencies
     */
    private <T> Optional<T> service(Class<T> type) {
        try {
            return dependencies.findService(type);
        } catch (RuntimeException failure) {
            throw new IllegalStateException("Could not resolve View service " + type.getName(), failure);
        }
    }
}
