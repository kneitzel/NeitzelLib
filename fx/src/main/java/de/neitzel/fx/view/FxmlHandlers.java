package de.neitzel.fx.view;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import javafx.beans.property.Property;
import javafx.event.EventHandler;
import javafx.fxml.FXMLLoader;
import javafx.fxml.LoadListener;

/** Removes handler properties assigned by the managed FXML document when its View closes. */
final class FxmlHandlers implements LoadListener {

    /** Scope owning listeners and resources for the view. */
    private final ViewLifetime lifetime;
    /** Handlers shared by {@code readEventHandlerAttribute()} and {@code endElement()}. */
    private final Deque<List<String>> handlers = new ArrayDeque<>();

    /**
     * Creates the fxml handlers with scope owning listeners and resources for the view.
     *
     * @param lifetime scope owning listeners and resources for the view
     */
    private FxmlHandlers(ViewLifetime lifetime) {
        this.lifetime = lifetime;
    }

    /**
     * Observes FXML construction events used to associate handlers with their owners.
     *
     * @param loader loader responsible for resolving this view or type
     * @param lifetime scope owning listeners and resources for the view
     */
    static void observe(FXMLLoader loader, ViewLifetime lifetime) {
        loader.setLoadListener(new FxmlHandlers(lifetime));
    }

    /** {@inheritDoc} */
    @Override
    public void readEventHandlerAttribute(String name, String value) {
        handlers.getLast().add(name);
    }

    /** {@inheritDoc} */
    @Override
    public void endElement(Object value) {
        List<String> attributes = handlers.removeLast();
        if (value == null) return;
        for (String attribute : attributes) {
            Property<?> property = NamedProperties.get(value, attribute);
            if (property != null && property.getValue() instanceof EventHandler<?> handler) {
                lifetime.own(() -> {
                    if (property.getValue() == handler) property.setValue(null);
                });
            }
        }
    }

    /** Tracks the FXML element being constructed by the loader. */
    private void beginElement() {
        handlers.addLast(new ArrayList<>());
    }

    /** {@inheritDoc} */
    @Override public void beginInstanceDeclarationElement(Class<?> type) { beginElement(); }
    /** {@inheritDoc} */
    @Override public void beginUnknownTypeElement(String name) { beginElement(); }
    /** {@inheritDoc} */
    @Override public void beginIncludeElement() { beginElement(); }
    /** {@inheritDoc} */
    @Override public void beginReferenceElement() { beginElement(); }
    /** {@inheritDoc} */
    @Override public void beginCopyElement() { beginElement(); }
    /** {@inheritDoc} */
    @Override public void beginRootElement() { beginElement(); }
    /** {@inheritDoc} */
    @Override public void beginPropertyElement(String name, Class<?> sourceType) { beginElement(); }
    /** {@inheritDoc} */
    @Override public void beginUnknownStaticPropertyElement(String name) { beginElement(); }
    /** {@inheritDoc} */
    @Override public void beginScriptElement() { beginElement(); }
    /** {@inheritDoc} */
    @Override public void beginDefineElement() { beginElement(); }

    /** {@inheritDoc} */
    @Override public void readImportProcessingInstruction(String target) { }
    /** {@inheritDoc} */
    @Override public void readLanguageProcessingInstruction(String language) { }
    /** {@inheritDoc} */
    @Override public void readComment(String comment) { }
    /** {@inheritDoc} */
    @Override public void readInternalAttribute(String name, String value) { }
    /** {@inheritDoc} */
    @Override public void readPropertyAttribute(String name, Class<?> sourceType, String value) { }
    /** {@inheritDoc} */
    @Override public void readUnknownStaticPropertyAttribute(String name, String value) { }
}
