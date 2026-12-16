package de.neitzel.fx.control;

import java.net.URI;
import java.nio.file.Path;
import java.util.Objects;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.*;
import javafx.concurrent.Task;
import javafx.concurrent.Worker;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.web.WebView;

/** Saved HTML viewer with offline defaults, isolated SVG images and per-document image permission.
 * All instance methods must be called on the FX thread. Constructing the control performs no I/O.
 * Loading a replacement, clearing or closing cancels pending work and revokes permission.
 */
public final class HtmlViewer extends BorderPane implements AutoCloseable {
    /** Embedded WebView presenting the prepared HTML. */
    private final WebView browser = new WebView();

    /**
     * Exposes the embedded page scale. Bind only finite positive values. The default and
     * reset value is 1.0. A change reflows the current page without loading it again.
     * Unidirectional bindings are released when the viewer closes.
     * @return live scale property of this viewer
     */
    public javafx.beans.property.DoubleProperty zoomProperty() { return browser.zoomProperty(); }

    /** Reads the current page scale.
     * @return page scale relative to the original size
     */
    public double getZoom() { return browser.getZoom(); }

    /** Sets the page scale, including images and fixed-width content.
     * @param value finite positive scale, or 1.0 to reset
     * @throws IllegalArgumentException if the value is outside the supported range
     * @throws RuntimeException if the property is bound
     */
    public void setZoom(double value) {
        if (!Double.isFinite(value) || value <= 0) throw new IllegalArgumentException("Invalid zoom");
        browser.setZoom(value);
    }
    /** Worker or task responsible for sanitizing the next presentation. */
    private final ReadOnlyBooleanWrapper preparing = new ReadOnlyBooleanWrapper();
    /**
     * Exposes observable flag tracking preparation and display of the current document for JavaFX observation and binding.
     * The public property is read-only and is observed on the JavaFX application thread. It follows both document preparation and the browser load worker.
     */
    private final ReadOnlyBooleanWrapper loading = new ReadOnlyBooleanWrapper(this, "loading");
    /**
     * Exposes exception explaining the unsuccessful operation for JavaFX observation and binding.
     * The public property is read-only and is observed on the JavaFX application thread.
     */
    private final ReadOnlyObjectWrapper<Throwable> error = new ReadOnlyObjectWrapper<>(this, "error");
    /**
     * Exposes whether the document contains eligible remote images for JavaFX observation and binding.
     * The public property is read-only and is observed on the JavaFX application thread.
     */
    private final ReadOnlyBooleanWrapper externalImagesAvailable = new ReadOnlyBooleanWrapper(this, "externalImagesAvailable");
    /**
     * Exposes whether remote images are allowed in the current presentation for JavaFX observation and binding.
     * The public property is read-only and is observed on the JavaFX application thread.
     */
    private final ReadOnlyBooleanWrapper externalImagesAllowed = new ReadOnlyBooleanWrapper(this, "externalImagesAllowed");
    /**
     * Exposes whether the viewer shows its external-media action for JavaFX observation and binding.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final BooleanProperty mediaButtonVisible = new SimpleBooleanProperty(this, "mediaButtonVisible", true);
    /**
     * Exposes label for loading the document's external images for JavaFX observation and binding.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final StringProperty mediaLoadText = new SimpleStringProperty(this, "mediaLoadText", "Load external media");
    /**
     * Exposes label for reloading external images for JavaFX observation and binding.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final StringProperty mediaReloadText = new SimpleStringProperty(this, "mediaReloadText", "Reload external media");
    /**
     * Exposes tooltip for the external-media action for JavaFX observation and binding.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final StringProperty mediaTooltipText = new SimpleStringProperty(this, "mediaTooltipText", "Loads external images for this viewer only and contacts their servers.");
    /**
     * Exposes message displayed when no external images are available for JavaFX observation and binding.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final StringProperty noExternalMediaText = new SimpleStringProperty(this, "noExternalMediaText", "No resolvable external image addresses found.");
    /**
     * Local source text. Imperative display operations do not publish values to this input.
     * <p>
     * HTML supplied by the application for display.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final StringProperty html = new SimpleStringProperty(this, "html");
    /** Document retained for restoring or presenting its state. */
    private HtmlDocument document;
    /** Operation retained until its decision or result becomes available. */
    private Task<HtmlDocument> pending;
    /** Serial distinguishing the current operation from superseded work. */
    private long generation;
    /** Set after the owner releases its resources. */
    private boolean closed;

    /** Creates the html viewer with its initial state. */
    public HtmlViewer() {
        getStyleClass().add("html-viewer");
        html.addListener((observable, before, value) -> {
            if (closed) return;
            if (value == null || value.isBlank()) clear();
            else loadHtml(value);
        });
        browser.setContextMenuEnabled(false);
        browser.getEngine().setJavaScriptEnabled(false);
        loading.bind(preparing.or(browser.getEngine().getLoadWorker().runningProperty()));
        browser.getEngine().getLoadWorker().stateProperty().addListener((property, old, state) -> {
            if (state == Worker.State.FAILED && !preparing.get() && !closed) {
                error.set(browser.getEngine().getLoadWorker().getException());
            }
        });
        var media = new Button();
        media.getStyleClass().add("html-viewer-media-load");
        media.textProperty().bind(Bindings.when(externalImagesAllowed).then(mediaReloadText).otherwise(mediaLoadText));
        media.disableProperty().bind(loading.or(externalImagesAvailable.not()));
        var tooltip = new Tooltip();
        tooltip.textProperty().bind(Bindings.when(externalImagesAvailable).then(mediaTooltipText).otherwise(noExternalMediaText));
        media.setTooltip(tooltip);
        media.setOnAction(event -> loadExternalImages());
        var toolbar = new HBox(media);
        toolbar.setPadding(new Insets(8, 10, 5, 10));
        toolbar.visibleProperty().bind(mediaButtonVisible);
        toolbar.managedProperty().bind(mediaButtonVisible);
        setTop(toolbar);
        var progress = new ProgressIndicator();
        progress.setMaxSize(36, 36);
        progress.visibleProperty().bind(loading);
        progress.managedProperty().bind(loading);
        var failure = new Label();
        failure.setWrapText(true);
        failure.textProperty().bind(error.map(problem -> Objects.toString(problem.getMessage(), problem.getClass().getSimpleName())));
        failure.visibleProperty().bind(error.isNotNull());
        failure.managedProperty().bind(failure.visibleProperty());
        setCenter(new StackPane(browser, progress, failure));
    }

    /** Prepare a file on an owned virtual thread, then display it offline.
     * @param file filesystem location read or written by this operation
     */
    public void load(Path file) {
        Objects.requireNonNull(file, "file");
        prepare(() -> HtmlDocument.read(file));
    }

    /**
     * Submits new source HTML for presentation in the viewer.
     *
     * @param html source markup supplied for presentation
     */
    public void loadHtml(String html) { loadHtml(html, null); }

    /** Prepare HTML off the FX thread; source is an optional HTTP(S) base, never a URL to fetch.
     * @param html source markup supplied for presentation
     * @param source base URI for resolving relative references
     */
    public void loadHtml(String html, URI source) {
        Objects.requireNonNull(html, "html");
        prepare(() -> HtmlDocument.parse(html, source));
    }

    /** Display an immutable document already prepared by the caller. Permission starts revoked.
     * @param value parsed HTML document to display
     */
    public void display(HtmlDocument value) {
        requireOpen();
        Objects.requireNonNull(value, "document");
        clear();
        show(value);
    }

    /**
     * Displays the prepared document in the viewer.
     *
     * @param value parsed HTML document to display
     */
    private void show(HtmlDocument value) {
        document = value;
        externalImagesAvailable.set(value.hasExternalImages());
        browser.getEngine().loadContent(value.offlineHtml());
    }

    /** Supplies the off-thread transformation from source HTML to a displayable document. */
    @FunctionalInterface private interface Preparation {
        /**
         * Runs the preparation task for the current request.
         *
         * @return preparation result for the selected document generation
         * @throws Exception if the underlying operation fails
         */
        HtmlDocument run() throws Exception; }

    /**
     * Prepares HTML for presentation without blocking the JavaFX thread.
     *
     * @param work operation to execute when the caller is ready
     */
    private void prepare(Preparation work) {
        requireOpen();
        clear();
        long request = generation;
        preparing.set(true);
        var task = new Task<HtmlDocument>() {
            /** {@inheritDoc} */
            @Override protected HtmlDocument call() throws Exception { return work.run(); }
        };
        pending = task;
        task.setOnSucceeded(event -> {
            if (closed || request != generation) return;
            pending = null;
            show(task.getValue());
            preparing.set(false);
        });
        task.setOnFailed(event -> {
            if (closed || request != generation) return;
            pending = null;
            error.set(task.getException());
            preparing.set(false);
        });
        Thread.ofVirtual().name("html-viewer-prepare").start(task);
    }

    /** Explicitly grants HTTP(S) image requests for the currently displayed document only. */
    public void loadExternalImages() {
        requireOpen();
        if (document == null || !externalImagesAvailable.get()) return;
        error.set(null);
        externalImagesAllowed.set(true);
        browser.getEngine().loadContent(document.externalImagesHtml());
    }

    /** Drops the current presentation and its pending load state. */
    public void clear() {
        requireOpen();
        generation++;
        if (pending != null) { pending.cancel(true); pending = null; }
        preparing.set(false);
        document = null;
        externalImagesAvailable.set(false);
        externalImagesAllowed.set(false);
        error.set(null);
        browser.getEngine().getLoadWorker().cancel();
        browser.getEngine().load(null);
    }

    /** {@inheritDoc} */
    @Override public void close() {
        zoomProperty().unbind();
        requireFxThread();
        if (closed) return;
        html.unbind();
        clear();
        closed = true;
    }

    /** Rejects access after the owner has been closed. */
    private void requireOpen() {
        requireFxThread();
        if (closed) throw new IllegalStateException("HtmlViewer is closed.");
    }

    /** Rejects calls from outside the JavaFX application thread. */
    private static void requireFxThread() {
        if (!Platform.isFxApplicationThread()) throw new IllegalStateException("HtmlViewer requires the JavaFX application thread.");
    }

    public StringProperty htmlProperty() { return html; }
    /**
     * Reads source markup supplied for presentation.
     *
     * @return source markup supplied for presentation
     */
    public String getHtml() { return html.get(); }
    /**
     * Updates source markup supplied for presentation.
     *
     * @param value HTML markup to display
     */
    public void setHtml(String value) { requireOpen(); html.set(value); }

    public ReadOnlyBooleanProperty loadingProperty() { return loading.getReadOnlyProperty(); }
    /**
     * Reports observable flag tracking preparation and display of the current document.
     *
     * @return {@code true} when {@code loading.get()} evaluates to true
     */
    public boolean isLoading() { return loading.get(); }
    public ReadOnlyObjectProperty<Throwable> errorProperty() { return error.getReadOnlyProperty(); }
    /**
     * Reads exception explaining the unsuccessful operation.
     *
     * @return exception explaining the unsuccessful operation
     */
    public Throwable getError() { return error.get(); }
    public ReadOnlyBooleanProperty externalImagesAvailableProperty() { return externalImagesAvailable.getReadOnlyProperty(); }
    /**
     * Reports whether the document contains eligible remote images.
     *
     * @return whether the document contains eligible remote images
     */
    public boolean isExternalImagesAvailable() { return externalImagesAvailable.get(); }
    public ReadOnlyBooleanProperty externalImagesAllowedProperty() { return externalImagesAllowed.getReadOnlyProperty(); }
    /**
     * Reports whether remote images are allowed in the current presentation.
     *
     * @return whether remote images are allowed in the current presentation
     */
    public boolean isExternalImagesAllowed() { return externalImagesAllowed.get(); }
    public BooleanProperty mediaButtonVisibleProperty() { return mediaButtonVisible; }
    /**
     * Reports whether the viewer shows its external-media action.
     *
     * @return whether the viewer shows its external-media action
     */
    public boolean isMediaButtonVisible() { return mediaButtonVisible.get(); }
    /**
     * Updates whether the viewer shows its external-media action.
     *
     * @param value whether to show the media action button
     */
    public void setMediaButtonVisible(boolean value) { mediaButtonVisible.set(value); }
    public StringProperty mediaLoadTextProperty() { return mediaLoadText; }
    /**
     * Reads label for loading the document's external images.
     *
     * @return label for loading the document's external images
     */
    public String getMediaLoadText() { return mediaLoadText.get(); }
    /**
     * Updates label for loading the document's external images.
     *
     * @param value button label offered before external media are loaded
     */
    public void setMediaLoadText(String value) { mediaLoadText.set(value); }
    public StringProperty mediaReloadTextProperty() { return mediaReloadText; }
    /**
     * Reads label for reloading external images.
     *
     * @return label for reloading external images
     */
    public String getMediaReloadText() { return mediaReloadText.get(); }
    /**
     * Updates label for reloading external images.
     *
     * @param value button label offered when media can be reloaded
     */
    public void setMediaReloadText(String value) { mediaReloadText.set(value); }
    public StringProperty mediaTooltipTextProperty() { return mediaTooltipText; }
    /**
     * Reads tooltip for the external-media action.
     *
     * @return tooltip for the external-media action
     */
    public String getMediaTooltipText() { return mediaTooltipText.get(); }
    /**
     * Updates tooltip for the external-media action.
     *
     * @param value tooltip text for the media action
     */
    public void setMediaTooltipText(String value) { mediaTooltipText.set(value); }
    public StringProperty noExternalMediaTextProperty() { return noExternalMediaText; }
    /**
     * Reads message displayed when no external images are available.
     *
     * @return message displayed when no external images are available
     */
    public String getNoExternalMediaText() { return noExternalMediaText.get(); }
    /**
     * Updates message displayed when no external images are available.
     *
     * @param value message shown when the document has no external media
     */
    public void setNoExternalMediaText(String value) { noExternalMediaText.set(value); }
}
