package de.neitzel.fx.view;

import de.neitzel.grid.*;

import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import java.util.*;
import java.util.concurrent.*;

/** One FX view's opt-in storage adapter. Closing it never discards accepted application saves.
 * @param <K> type of the stable lookup key
 * @param <T> element type handled by this operation
 */
public final class GridPersistenceAttachment<K, T> implements AutoCloseable {
    /** Grid whose query or presentation is being exercised. */
    private final DataGrid<K, T> grid;
    /** Application associated with the operation. */
    private final GridApplicationConfiguration application;
    /** Stable key identifying the entry. */
    private final GridSetupStore.Key key;
    /** Observable outcome displayed for this operation. */
    private final Label status = new Label("Grid settings not loaded");
    /** Recovery action exposed after a setup load or save problem. */
    private final Button retry = new Button("Retry settings");
    /** Recovery action exposed after a setup load or save problem. */
    private final Button reload = new Button("Reload saved setup");
    /** Recovery action exposed after a setup load or save problem. */
    private final Button reset = new Button("Reset setup");
    /** Whether to replace conflicting stored state. */
    private final Button overwrite = new Button("Overwrite saved setup");
    /** Node presenting persistence status and recovery actions. */
    private final VBox feedback = new VBox(4);
    /** Container displaying persistence conflict and failure actions. */
    private final HBox recovery = new HBox(8);
    /** Menu presenting the target actions. */
    private final List<MenuItem> menu;
    /** Subscription observing layout revisions for asynchronous saving. */
    private final ChangeListener<Number> commits;
    /** Subscription to the persistence slot's latest state. */
    private final AutoCloseable observation;
    /** Completion signal for ready. */
    private final CompletableFuture<Void> ready = new CompletableFuture<>();
    /** Whether the initial setup load has completed. */
    private boolean initialized;
    /** Set after the owner releases its resources. */
    private boolean closed;
    /** Records failure of the last attempted restoration. */
    private boolean restoreFailed;
    /** Serial distinguishing the current operation from superseded work. */
    private long generation;
    /** Generation assigned to the most recent write from this attachment. */
    private long ownSave = -1;
    /** Serial used to ignore completion of superseded setup operations. */
    private long operationGeneration = -1;
    /** Failure retained for the most recent restore attempt. */
    private Throwable restoreError;

    /**
     * Creates the grid persistence attachment with grid whose query or presentation is being exercised, application associated with the operation.
     *
     * @param grid grid whose query or presentation is being exercised
     * @param application application associated with the operation
     * @param key grid identifier and optional context selecting the stored setup
     */
    GridPersistenceAttachment(
            DataGrid<K, T> grid, GridApplicationConfiguration application, GridSetupStore.Key key) {
        this.grid = grid;
        this.application = application;
        this.key = key;
        status.setWrapText(true);
        status.getStyleClass().add("grid-persistence-status");
        status.setAccessibleText("Grid settings status");
        recovery.getChildren().addAll(retry, reload, reset, overwrite);
        recovery.setVisible(false);
        recovery.setManaged(false);
        feedback.getChildren().addAll(status, recovery);
        MenuItem reloadItem = new MenuItem("Reload saved setup"),
                resetItem = new MenuItem("Reset setup");
        reloadItem.setOnAction(e -> loadAsync());
        resetItem.setOnAction(e -> resetAsync());
        menu = List.of(reloadItem, resetItem);
        grid.addPersistenceControls(feedback, menu);
        retry.setOnAction(e -> {
            if (!initialized || restoreFailed) loadAsync();
            else application.retryAsync(key);
        });
        reload.setOnAction(e -> loadAsync());
        reset.setOnAction(e -> resetAsync());
        overwrite.setOnAction(e -> overwriteAsync());
        commits =
                (o, b, a) -> {
                    if (initialized && !closed) {
                        try {
                            ownSave = application.accept(key, grid.snapshotSetup(), this);
                        } catch (RuntimeException failure) {
                            fail(new CompletableFuture<>(), failure);
                        }
                    }
                };
        grid.committedRevisionProperty().addListener(commits);
        observation =
                application.observe(
                        key,
                        state ->
                                Platform.runLater(() -> {
                                    if (!closed) show(state);
                                }));
    }

    /**
     * Waits for the product grid to publish its ready result.
     *
     * @return ready
     */
    public CompletionStage<Void> ready() {
        return ready;
    }

    /**
     * Begins loading saved state and exposes completion to the caller.
     *
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Void> loadAsync() {
        requireFx();
        check();
        long token = ++generation;
        long discarded = ownSave;
        restoreFailed = false;
        restoreError = null;
        CompletableFuture<Void> answer = new CompletableFuture<>();
        CompletionStage<GridApplicationConfiguration.Loaded> loading;
        try {
            loading = application.loadAsync(key);
        } catch (RuntimeException failure) {
            fail(answer, failure);
            return answer;
        }
        loading.whenComplete((loaded, error) ->
                Platform.runLater(() -> {
                    if (!live(token)) {
                        answer.completeExceptionally(
                                new CancellationException("Attachment closed or superseded"));
                        return;
                    }
                    if (error != null) {
                        fail(answer, error);
                        return;
                    }
                    GridSetup setup =
                            loaded.stored().setup() == null
                                    ? grid.developerDefaults()
                                    : loaded.stored().setup();
                    CompletionStage<Void> restore = grid.restoreSetupAsync(setup);
                    operationGeneration = grid.stateProperty().get().generation();
                    restore.whenComplete((ok, failure) ->
                            Platform.runLater(() -> {
                                if (!live(token)) {
                                    answer.completeExceptionally(
                                            new CancellationException(
                                                    "Attachment closed or superseded"));
                                    return;
                                }
                                if (failure != null) {
                                    fail(answer, failure);
                                    return;
                                }
                                try {
                                    application.adopt(loaded, discarded);
                                } catch (RuntimeException adoptionFailure) {
                                    fail(answer, adoptionFailure);
                                    return;
                                }
                                initialized = true;
                                restoreFailed = false;
                                restoreError = null;
                                show(application.state(key));
                                ready.complete(null);
                                answer.complete(null);
                            }));
                }));
        return answer;
    }

    /**
     * Restores developer defaults and tracks the corresponding persistence operation.
     *
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Void> resetAsync() {
        requireFx();
        check();
        long token = ++generation;
        boolean recover = !initialized || restoreFailed;
        CompletableFuture<Void> answer = new CompletableFuture<>();
        CompletionStage<Void> restore = grid.restoreSetupAsync(grid.developerDefaults());
        operationGeneration = grid.stateProperty().get().generation();
        restore.whenComplete((ok, error) ->
                Platform.runLater(() -> {
                    if (!live(token)) {
                        answer.completeExceptionally(
                                new CancellationException("Attachment closed or superseded"));
                        return;
                    }
                    if (error != null) {
                        fail(answer, error);
                        return;
                    }
                    initialized = true;
                    restoreFailed = false;
                    restoreError = null;
                    try {
                        ownSave =
                                recover
                                        ? application.acceptOverwrite(
                                                key, grid.snapshotSetup(), this)
                                        : application.accept(key, grid.snapshotSetup(), this);
                    } catch (RuntimeException failure) {
                        fail(answer, failure);
                        return;
                    }
                    ready.complete(null);
                    answer.complete(null);
                }));
        return answer;
    }

    /**
     * Requests an explicit overwrite after a storage conflict.
     *
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Void> overwriteAsync() {
        requireFx();
        check();
        if (!initialized)
            throw new IllegalStateException("Initialize or reset the view before saving");
        ownSave = application.acceptOverwrite(key, grid.snapshotSetup(), this);
        return application.retryAsync(key);
    }

    /**
     * Publishes a persistence failure to the grid controls.
     *
     * @param future completion signal associated with the outstanding persistence operation
     * @param failure exception explaining the unsuccessful operation
     */
    private void fail(CompletableFuture<Void> future, Throwable failure) {
        restoreFailed = true;
        restoreError = unwrap(failure);
        status.setText("Grid settings unavailable: " + restoreError.getMessage());
        recovery.setVisible(true);
        recovery.setManaged(true);
        overwrite.setDisable(!initialized);
        future.completeExceptionally(restoreError);
    }

    /**
     * Updates visible persistence feedback for the current state.
     *
     * @param state current immutable operation status
     */
    private void show(GridApplicationConfiguration.State state) {
        if (restoreFailed) {
            status.setText("Grid settings unavailable: " + restoreError.getMessage());
            return;
        }
        status.setText(
                switch (state.phase()) {
                    case IDLE -> "Grid settings not loaded";
                    case LOADING -> "Loading grid settings…";
                    case PENDING -> "Grid settings have unsaved changes";
                    case SAVING -> "Saving grid settings…";
                    case SAVED -> "Grid settings saved";
                    case CLOSED -> "Grid settings closed";
                    case ERROR, CONFLICT -> "Grid settings: " + state.error().getMessage();
                });
        boolean failed =
                state.phase() == GridApplicationConfiguration.Phase.ERROR
                        || state.phase() == GridApplicationConfiguration.Phase.CONFLICT;
        recovery.setVisible(failed);
        recovery.setManaged(failed);
        overwrite.setDisable(!initialized);
    }

    /**
     * Tests whether a completion still belongs to the active attachment.
     *
     * @param token identity used to recognize the pending operation
     * @return whether a completion still belongs to the active attachment
     */
    private boolean live(long token) {
        return !closed && generation == token;
    }

    /** Checks the attachment lifecycle before accepting work. */
    private void check() {
        if (closed) throw new IllegalStateException("Attachment is closed");
    }

    /** Rejects calls from outside the JavaFX application thread. */
    private static void requireFx() {
        if (!Platform.isFxApplicationThread()) throw new IllegalStateException("Use FX thread");
    }

    /**
     * Retrieves the underlying failure from a completion wrapper.
     *
     * @param failure exception explaining the unsuccessful operation
     * @return underlying cause of the asynchronous failure
     */
    private static Throwable unwrap(Throwable failure) {
        while ((failure instanceof CompletionException || failure instanceof ExecutionException)
                && failure.getCause() != null) failure = failure.getCause();
        return failure;
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        requireFx();
        if (closed) return;
        closed = true;
        generation++;
        grid.committedRevisionProperty().removeListener(commits);
        try {
            observation.close();
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
        grid.cancelOwnedRestore(operationGeneration);
        grid.removePersistenceControls(feedback, menu);
        grid.detached(this);
        if (!ready.isDone())
            ready.completeExceptionally(new CancellationException("Attachment closed"));
    }
}
