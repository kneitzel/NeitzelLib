package de.neitzel.fx.view;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Owns the ViewModel identity and loaded Views for a window, document or archive session.
 * Use this context on the JavaFX application thread. Closing it closes its remaining Views and
 * releases its Model registrations. Close an individual {@link LoadedView} earlier to detach it
 * while its Model remains available to other Views in this context.
 */
public final class ViewModelContext implements AutoCloseable {

    /** Creates an instance of {@code ViewModelContext}. */
    public ViewModelContext() {}

    /** Context providing the view models used by these views. */
    private final Map<Object, Object> viewModels = new IdentityHashMap<>();
    /** View-scoped lifetimes currently registered with this model context. */
    private final ViewLifetime views = new ViewLifetime(this);
    /** Set after the owner releases its resources. */
    private boolean closed;

    /**
     * Creates a view-scoped lifetime inside this model context.
     *
     * @return a view-scoped lifetime inside this model context
     */
    ViewLifetime openView() {
        checkOpen();
        return views.child();
    }

    /**
     * Exposes model-to-view-model resolution within this context.
     *
     * @return model-to-view-model resolution within this context
     */
    Map<Object, Object> viewModels() {
        checkOpen();
        return viewModels;
    }

    /** Rejects an operation when the view has already been released. */
    private void checkOpen() {
        if (closed) throw new IllegalStateException("ViewModelContext is closed");
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            views.close();
        } finally {
            viewModels.clear();
        }
    }
}
