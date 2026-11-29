package de.neitzel.fx.view;

import java.util.LinkedHashSet;
import java.util.SequencedSet;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;

/** Tracks the resources installed by one View or one of its dynamic children. */
final class ViewLifetime implements AutoCloseable {

    /** Context providing the view models used by these views. */
    private final ViewModelContext models;
    /** Callback that releases the prepared content. */
    private final SequencedSet<Runnable> cleanup = new LinkedHashSet<>();
    /** Set after the owner releases its resources. */
    private boolean closed;

    /**
     * Creates the view lifetime with context providing the view models for this view.
     *
     * @param models context providing the view models for this view
     */
    ViewLifetime(ViewModelContext models) {
        this.models = models;
    }

    /**
     * Exposes context providing the view models for this view.
     *
     * @return context providing the view models for this view
     */
    ViewModelContext models() {
        return models;
    }

    /**
     * Registers work or a resource for release with the view.
     *
     * @param removal callback releasing resources owned by this view
     */
    void own(Runnable removal) {
        if (closed) {
            removal.run();
        } else {
            cleanup.addLast(removal);
        }
    }

    /**
     * Installs a listener and couples its removal to the view lifetime.
     *
     * @param <T> element type handled by this operation
     * @param observable value whose changes the listener should observe
     * @param listener observer notified when the value changes
     */
    <T> void listen(ObservableValue<T> observable, ChangeListener<? super T> listener) {
        observable.addListener(listener);
        own(() -> observable.removeListener(listener));
    }

    /**
     * Installs a listener and couples its removal to the view lifetime.
     *
     * @param <T> element type handled by this operation
     * @param observable value whose changes the listener should observe
     * @param listener observer notified when the value changes
     */
    <T> void listen(ObservableList<T> observable, ListChangeListener<? super T> listener) {
        observable.addListener(listener);
        own(() -> observable.removeListener(listener));
    }

    /**
     * Opens a child lifetime released along with its parent.
     *
     * @return child scope registered for cleanup by the enclosing view
     */
    ViewLifetime child() {
        ViewLifetime child = new ViewLifetime(models);
        Runnable closeChild = child::close;
        own(closeChild);
        child.own(() -> cleanup.remove(closeChild));
        return child;
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        Throwable failure = null;
        while (!cleanup.isEmpty()) {
            try {
                cleanup.removeLast().run();
            } catch (RuntimeException | Error next) {
                if (failure == null) {
                    failure = next;
                } else if (failure != next) {
                    failure.addSuppressed(next);
                }
            }
        }
        if (failure instanceof RuntimeException runtime) throw runtime;
        if (failure instanceof Error error) throw error;
    }

    /** Cleans up an incomplete load while preserving its original failure.
     * @param failure exception explaining the unsuccessful operation
     */
    void rollback(Throwable failure) {
        try {
            close();
        } catch (RuntimeException | Error cleanupFailure) {
            if (failure != cleanupFailure) failure.addSuppressed(cleanupFailure);
        }
    }
}
