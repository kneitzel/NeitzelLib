package de.neitzel.fx.grid.filter;

import de.neitzel.grid.FilterCondition;
import de.neitzel.fx.i18n.Messages;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ChangeListener;
import javafx.event.EventHandler;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.*;

import java.util.*;
import java.util.function.Consumer;

/** One transactional edit session. All methods run on the FX thread; close always rolls back. */
public final class FilterPopup implements AutoCloseable {
    /** Determines how a click outside the filter popup resolves the draft. */
    public enum Outside {
        /** Cancels the pending operation. */
        CANCEL,
        /** Commits a valid draft when the interaction is dismissed. */
        ACCEPT
    }

    /**
     * Configures dismissal behavior and the actions presented by the popup.
     *
     * @param outside policy when the user interacts outside the popup
     * @param showOk whether to present this action in the filter popup
     * @param showCancel whether to present this action in the filter popup
     */
    public record Options(Outside outside, boolean showOk, boolean showCancel) {
        /**
         * Initializes {@code Options} for {@code FilterPopup}.
         *
         * @param outside policy when the user interacts outside the popup
         * @param showOk whether to present this action in the filter popup
         * @param showCancel whether to present this action in the filter popup
         */
        public Options {
            Objects.requireNonNull(outside);
        }

        /**
         * Defines the initial dismissal and action-button policy.
         *
         * @return initial dismissal and action-button configuration
         */
        public static Options defaults() {
            return new Options(Outside.CANCEL, true, true);
        }
    }

    /** Control from which the filter popup was opened. */
    private final Node opener;
    /** Object responsible for the target's lifecycle. */
    private final Window owner;
    /** Editor receiving the draft, action or focus. */
    private final FilterEditor editor;
    /** Checks a proposed filter before it can be committed. */
    private final Consumer<FilterCondition> validate;
    /** Accepts the condition produced by the editor. */
    private final Consumer<FilterCondition> commit;
    /** Options controlling how the operation runs. */
    private final Options options;
    /** Popup owned by the active UI interaction. */
    private final Popup popup = new Popup();
    /** Exception explaining the unsuccessful operation. */
    private final Label error = new Label();
    /**
     * Observable disposal failure exposed to JavaFX bindings.
     * The public property is read-only and is observed on the JavaFX application thread.
     */
    private final ReadOnlyObjectWrapper<RuntimeException> disposalFailure =
            new ReadOnlyObjectWrapper<>();
    /** Root node of the owned presentation or layout subtree. */
    private final VBox root;
    /** Set after the owner releases its resources. */
    private boolean closed;
    /** Guards reopening while moving focus between nested controls. */
    private boolean reopening;
    /** Listener responsible for dismissal when the popup owner is hidden. */
    private final EventHandler<WindowEvent> ownerHidden = e -> close();
    /** Listener observing removal of the owner from its scene. */
    private final ChangeListener<Scene> detached =
            (o, a, b) -> {
                if (a != b) close();
            };

    /**
     * Creates the filter popup for an opener attached to a visible window.
     * @param opener owner of the popup
     * @param editor editor for the column's draft
     * @param options visibility and dismissal policy for popup actions
     * @param validate verifies the proposed condition before committing
     * @param commit applies a validated condition or clears it when null
     */
    public FilterPopup(
            Node opener,
            FilterEditor editor,
            Options options,
            Consumer<FilterCondition> validate,
            Consumer<FilterCondition> commit) {
        this(opener, editor, options, DataGridMessages.forLocale(java.util.Locale.ENGLISH), validate, commit);
    }

    /**
     * Creates the filter popup for an opener attached to a visible window.
     * @param opener owner of the popup
     * @param editor editor for the column's draft
     * @param options visibility and dismissal policy for popup actions
     * @param validate verifies the proposed condition before committing
     * @param commit applies a validated condition or clears it when null
     * @param messages language of the popup actions
     */
    public FilterPopup(
            Node opener,
            FilterEditor editor,
            Options options,
            Messages messages,
            Consumer<FilterCondition> validate,
            Consumer<FilterCondition> commit) {
        requireFx();
        this.opener = Objects.requireNonNull(opener);
        this.editor = Objects.requireNonNull(editor);
        this.options = Objects.requireNonNull(options);
        this.validate = Objects.requireNonNull(validate);
        this.commit = Objects.requireNonNull(commit);
        if (opener.getScene() == null
                || opener.getScene().getWindow() == null
                || !opener.getScene().getWindow().isShowing())
            throw new IllegalArgumentException("Filter opener needs a visible owner window");
        owner = opener.getScene().getWindow();
        Button ok = new Button(messages.text("ok")),
                cancel = new Button(messages.text("cancel")),
                clear = new Button(messages.text("clearFilter"));
        ok.setId("filter-ok");
        cancel.setId("filter-cancel");
        clear.setId("filter-clear");
        ok.setOnAction(e -> accept());
        cancel.setOnAction(e -> cancel());
        clear.setOnAction(e -> finish(true, true, true));
        ok.setVisible(options.showOk());
        ok.setManaged(options.showOk());
        cancel.setVisible(options.showCancel());
        cancel.setManaged(options.showCancel());
        HBox actions = new HBox(8, ok, cancel, clear);
        actions.getStyleClass().add("filter-actions");
        error.setWrapText(true);
        error.getStyleClass().add("filter-validation");
        root = new VBox(8, editor.view(), error, actions);
        root.getStyleClass().addAll("root", "filter-popup");
        root.setFocusTraversable(true);
        var stylesheet = "/de/neitzel/fx/grid/filter/filters.css";
        root.getStylesheets().add(Objects.requireNonNull(FilterPopup.class.getResource(stylesheet),
                "Missing filter popup stylesheet: " + stylesheet).toExternalForm());
        root.getStylesheets()
                .addAll(de.neitzel.fx.theme.ThemeManager.applicationStyles(opener.getScene()));
        popup.getContent().add(root);
        popup.setAutoHide(true);
        popup.setHideOnEscape(false);
        popup.setConsumeAutoHidingEvents(false);
        popup.setOnAutoHide(e -> outside());
        popup.setOnHidden(
                e ->
                        Platform.runLater(
                                () -> {
                                    if (!closed && !reopening && !popup.isShowing()) close();
                                }));
        root.addEventFilter(
                KeyEvent.KEY_PRESSED,
                e -> {
                    if (e.getCode() != KeyCode.ENTER && e.getCode() != KeyCode.ESCAPE) return;
                    if (nested()) {
                        if (e.getCode() == KeyCode.ESCAPE) {
                            hideNested();
                            e.consume();
                        }
                        return;
                    }
                    e.consume();
                    if (e.getCode() == KeyCode.ENTER) accept();
                    else cancel();
                });
        owner.addEventHandler(WindowEvent.WINDOW_HIDING, ownerHidden);
        opener.sceneProperty().addListener(detached);
    }

    /** Opens a draft editor for the selected column. */
    public void show() {
        requireFx();
        if (closed) throw new IllegalStateException("Filter session closed");
        var bounds = opener.localToScreen(opener.getBoundsInLocal());
        if (bounds == null || !owner.isShowing()) {
            close();
            return;
        }
        popup.show(opener, bounds.getMinX(), bounds.getMaxY());
        Platform.runLater(
                () -> {
                    if (!closed && popup.isShowing()) {
                        Node field = editor.view().lookup(".text-field");
                        (field == null || !visible(field) ? root : field).requestFocus();
                    }
                });
    }

    /**
     * Reports callback for reopening the application's primary window.
     *
     * @return {@code true} when {@code !closed} evaluates to true
     */
    public boolean isOpen() {
        return !closed;
    }

    /**
     * Reports showing.
     *
     * @return {@code true} when {@code popup.isShowing()} evaluates to true
     */
    public boolean isShowing() {
        return popup.isShowing();
    }

    public ReadOnlyObjectProperty<RuntimeException> disposalFailureProperty() {
        return disposalFailure.getReadOnlyProperty();
    }

    /**
     * Chooses the message to display after a filter operation fails.
     *
     * @return the message to display after a filter operation fails
     */
    public String errorMessage() {
        return error.getText();
    }

    /** Validates the edited draft and commits an accepted condition. */
    public void accept() {
        finish(true, true, false);
    }

    /** Closes the editor and discards its uncommitted changes. */
    public void cancel() {
        finish(false, true, false);
    }

    /** Used for outside dismissal and an opener re-click; leaves focus with the clicked target. */
    public void outside() {
        finish(options.outside() == Outside.ACCEPT, false, false);
    }

    /**
     * Releases editor resources and completes the popup interaction.
     *
     * @param accept whether closing the popup commits its current draft
     * @param focus node or focus policy used for activation
     * @param clear clear action or flag selected by the caller
     */
    private void finish(boolean accept, boolean focus, boolean clear) {
        requireFx();
        if (closed) return;
        if (accept) {
            try {
                FilterCondition condition = clear ? null : editor.draft();
                validate.accept(condition);
                commit.accept(condition);
            } catch (RuntimeException invalid) {
                error.setText(
                        Objects.toString(invalid.getMessage(), invalid.getClass().getSimpleName()));
                if (!popup.isShowing() && owner.isShowing()) {
                    reopening = true;
                    Platform.runLater(
                            () -> {
                                if (!closed) show();
                                reopening = false;
                            });
                }
                return;
            }
        }
        close();
        if (focus && owner.isShowing() && opener.getScene() != null) opener.requestFocus();
    }

    /**
     * Checks whether the relevant popup control is visible.
     *
     * @param node scene-graph node participating in the operation
     * @return whether the relevant popup control is visible
     */
    private static boolean visible(Node node) {
        for (Node current = node; current != null; current = current.getParent())
            if (!current.isVisible() || current.isDisabled()) return false;
        return true;
    }

    /**
     * Collects chooser controls associated with the active editor.
     *
     * @return chooser controls associated with the active editor
     */
    private List<ComboBoxBase<?>> choosers() {
        List<ComboBoxBase<?>> found = new ArrayList<>();
        collect(editor.view(), found);
        return found;
    }

    /**
     * Traverses child nodes to identify nested popup controls.
     *
     * @param node scene-graph node participating in the operation
     * @param found collects nested chooser controls discovered in the subtree
     */
    private static void collect(Node node, List<ComboBoxBase<?>> found) {
        if (node instanceof ComboBoxBase<?> chooser) found.add(chooser);
        if (node instanceof Parent parent)
            for (Node child : parent.getChildrenUnmodifiable()) collect(child, found);
    }

    /**
     * Detects whether a nested editor popup owns the interaction.
     *
     * @return whether a nested editor popup owns the interaction
     */
    private boolean nested() {
        return editor.nestedPopupShowing() || choosers().stream().anyMatch(ComboBoxBase::isShowing);
    }

    /** Hides nested menus and popups owned by the filter editor. */
    private void hideNested() {
        editor.closeNestedPopup();
        choosers().forEach(ComboBoxBase::hide);
    }

    /** Releases the resources owned by {@code FilterPopup}. */
    public void close() {
        requireFx();
        if (closed) return;
        closed = true;
        owner.removeEventHandler(WindowEvent.WINDOW_HIDING, ownerHidden);
        opener.sceneProperty().removeListener(detached);
        popup.setOnAutoHide(null);
        popup.setOnHidden(null);
        popup.hide();
        try {
            editor.close();
        } catch (RuntimeException failure) {
            disposalFailure.set(failure);
        } finally {
            popup.getContent().clear();
        }
    }

    /** Rejects calls from outside the JavaFX application thread. */
    private static void requireFx() {
        if (!Platform.isFxApplicationThread())
            throw new IllegalStateException("Use the FX application thread");
    }
}
