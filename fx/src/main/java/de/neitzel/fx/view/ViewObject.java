package de.neitzel.fx.view;

import java.util.Objects;

/**
 * An instance and the action its View invokes once on release. Use an empty action when the
 * instance has no cleanup. The action is responsible for any container-specific destruction.
 * @param <T> element type handled by this operation
 * @param instance object supplying the requested member or service
 * @param release callback releasing resources owned by this view
 */
public record ViewObject<T>(T instance, Runnable release) {

    /**
     * Creates the view object with object supplying the requested member or service, callback releasing resources owned by this view.
     *
     * @param instance object supplying the requested member or service
     * @param release callback releasing resources owned by this view
     */
    public ViewObject {
        Objects.requireNonNull(instance, "View object");
        Objects.requireNonNull(release, "View object release action");
    }
}
