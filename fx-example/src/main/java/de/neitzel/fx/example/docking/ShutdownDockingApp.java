package de.neitzel.fx.example.docking;

import de.neitzel.fx.docking.*;
import javafx.application.Application;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** A visible save/retry workflow owns storage decisions while the manager owns close ordering. */
public final class ShutdownDockingApp extends Application {

    /** Creates an instance of {@code ShutdownDockingApp}. */
    public ShutdownDockingApp() {}

    /** Completion used to resolve the outstanding example shutdown decision. */
    private final SimpleObjectProperty<CompletableFuture<ShutdownDecision>> pendingSave = new SimpleObjectProperty<>();
    /** Completion used to resolve the outstanding example shutdown decision. */
    private final SimpleObjectProperty<CompletableFuture<CloseConsent>> pendingConsent = new SimpleObjectProperty<>();
    /** Records that shutdown was requested for the current workspace. */
    private final SimpleBooleanProperty shutdownRequested = new SimpleBooleanProperty();
    /** Marks a workspace whose close lifecycle has completed. */
    private final SimpleBooleanProperty ended = new SimpleBooleanProperty();
    /** Observable outcome displayed for this operation. */
    private final Label status = new Label();
    /** Records example operations and decisions for display. */
    private final TextArea history = new TextArea();
    /** Example option that holds a floating-window close decision. */
    private final CheckBox delayFloating = new CheckBox("Delay Preview window consent");
    /** Example option that declines a pending close after an asynchronous delay. */
    private final CheckBox lateVeto = new CheckBox("Preview vetoes last");
    /** Example option simulating failure of the next save. */
    private final CheckBox saveFails = new CheckBox("Simulate save failure");
    /** Example option simulating an exception in the shutdown callback. */
    private final CheckBox throwShutdown = new CheckBox("Throw before saving");
    /** Identifies the example workspace that owns a pending decision. */
    private final ComboBox<MainWindowCloseMode> nextOwnership = new ComboBox<>();
    /** Starts the example's guarded application close. */
    private final Button quit = new Button("Quit workspace");
    /** Action replacing the current example workspace. */
    private final Button replace = new Button("Replace workspace");
    /** Starts the example's guarded application close. */
    private final Button applicationClose = new Button("Close application window");
    /** Manager that owns the target workspace. */
    private DockingManager manager;
    /** JavaFX container responsible for the controls. */
    private DockPane pane;
    /** JavaFX stage hosting the interaction. */
    private Stage stage;
    /** Identifies the example workspace that owns a pending decision. */
    private MainWindowCloseMode ownership;
    /** Workspace layout retained while the example requests permission to save. */
    private LayoutSnapshot pendingSnapshot;
    /** Last workspace layout accepted by the example save. */
    private LayoutSnapshot savedSnapshot;
    /** Serial distinguishing the current operation from superseded work. */
    private int generation;
    /** Tracks repeated attempts to save during the shutdown scenario. */
    private int retries;

    /** {@inheritDoc} */
    @Override public void start(Stage stage) throws IOException {
        this.stage = stage;
        pane = FXMLLoader.load(ShutdownDockingApp.class.getResource("ShutdownDocking.fxml"));
        status.setId("shutdown-status"); history.setId("shutdown-history");
        history.setEditable(false); history.setPrefRowCount(9);
        lateVeto.setId("late-veto"); saveFails.setId("save-fails"); throwShutdown.setId("throw-shutdown");
        saveFails.setSelected(true);
        delayFloating.setId("delay-floating-consent"); delayFloating.setSelected(true);
        nextOwnership.setId("next-ownership");
        nextOwnership.getItems().setAll(MainWindowCloseMode.values());
        nextOwnership.setValue(MainWindowCloseMode.AUTOMATIC);
        nextOwnership.setConverter(new StringConverter<>() {
            /** {@inheritDoc} */
            @Override public String toString(MainWindowCloseMode value) {
                return value == MainWindowCloseMode.AUTOMATIC ? "Library closes main" : "Application closes main";
            }
            /** {@inheritDoc} */
            @Override public MainWindowCloseMode fromString(String text) { throw new UnsupportedOperationException("Selection only"); }
        });
        quit.setId("quit-workspace"); replace.setId("replace-workspace"); applicationClose.setId("close-application-window");
        applicationClose.setDisable(true);
        quit.setOnAction(event -> requestClose(false));
        replace.setOnAction(event -> requestClose(true));
        applicationClose.setOnAction(event -> stage.hide());
        Button retry = saveButton("Retry save", "retry-save", () -> attemptSave(false));
        Button proceed = saveButton("Save successfully", "proceed-save", () -> attemptSave(true));
        Button cancel = saveButton("Cancel shutdown", "cancel-save", () -> finishSave(ShutdownDecision.CANCEL, null));
        Button fail = saveButton("Fail asynchronously", "fail-save", () -> finishSave(null,
                new IllegalStateException("Simulated asynchronous storage failure")));
        Button closePreview = new Button("Close Preview window"); closePreview.setId("close-preview-window");
        closePreview.disableProperty().bind(pendingConsent.isNotNull().or(shutdownRequested).or(ended));
        closePreview.setOnAction(event -> requestPreviewClose());
        Button allowPreview = consentButton("Allow Preview", "allow-preview", CloseConsent.ALLOW);
        Button vetoPreview = consentButton("Veto Preview", "veto-preview", CloseConsent.VETO);
        BorderPane shell = new BorderPane(pane);
        shell.setTop(new VBox(new ToolBar(quit, replace, applicationClose),
                new ToolBar(lateVeto, saveFails, throwShutdown),
                new ToolBar(delayFloating, closePreview, allowPreview, vetoPreview),
                new ToolBar(new Label("Next workspace:"), nextOwnership, retry, proceed, cancel, fail), status));
        shell.setBottom(history);
        stage.setScene(new Scene(shell, 1100, 640));
        stage.setTitle("NeitzelLib — Quit, save and replace");
        stage.setOnCloseRequest(event -> {
            if (ownership == MainWindowCloseMode.APPLICATION_COORDINATED && !ended.get()) {
                event.consume(); requestClose(false);
            }
        });
        attachWorkspace();
        stage.show();
    }

    /**
     * Builds a button completing the example's pending shutdown decision.
     *
     * @param text characters read or displayed by the operation
     * @param id identifier used to look up this entry
     * @param action operation to execute when the caller is ready
     * @return a button completing the example's pending shutdown decision
     */
    private Button saveButton(String text, String id, Runnable action) {
        Button button = new Button(text); button.setId(id);
        button.disableProperty().bind(pendingSave.isNull());
        button.setOnAction(event -> action.run()); return button;
    }

    /**
     * Builds a button completing the example's pending shutdown decision.
     *
     * @param text characters read or displayed by the operation
     * @param id identifier used to look up this entry
     * @param answer completion carrying the pending close decision
     * @return a button completing the example's pending shutdown decision
     */
    private Button consentButton(String text, String id, CloseConsent answer) {
        Button button = new Button(text); button.setId(id);
        button.disableProperty().bind(pendingConsent.isNull());
        button.setOnAction(event -> {
            CompletableFuture<CloseConsent> pending = pendingConsent.get();
            if (pending == null) return;
            pendingConsent.set(null); pending.complete(answer);
        });
        return button;
    }

    /** Starts a close request for the example preview. */
    private void requestPreviewClose() {
        var window = manager.layout().windows().stream().filter(candidate -> !candidate.main())
                .filter(candidate -> candidate.areas().stream().flatMap(area -> area.groups().stream())
                        .anyMatch(group -> group.dockableIds().contains(new DockableId("preview")))).findFirst();
        if (window.isEmpty()) { status.setText("Preview is not in a floating window."); return; }
        manager.requestFloatingWindowClose(window.get().id()).thenAccept(result -> {
            log("Preview window: " + result);
            if (!shutdownRequested.get()) status.setText("Preview window: " + result);
        });
    }

    /** Creates or reattaches the workspace used to demonstrate shutdown. */
    private void attachWorkspace() {
        ownership = nextOwnership.getValue();
        DockingOptions options = new DockingOptions();
        options.setMainWindowCloseMode(ownership);
        options.setBeforeShutdown(this::beforeShutdown);
        options.setFloatingWindowCustomizer(configuration -> configuration.setTitle("Preview — included in Quit and Replace"));
        manager = DockingManager.attach(stage, pane, options);
        ended.set(false); shutdownRequested.set(false);
        quit.disableProperty().unbind(); replace.disableProperty().unbind();
        var scope = manager.closingScopeProperty();
        var globalBusy = javafx.beans.binding.Bindings.createBooleanBinding(() -> scope.get() != null
                && (scope.get().kind() == CloseScope.Kind.MAIN_WINDOW || scope.get().kind() == CloseScope.Kind.MANAGER_ONLY), scope);
        quit.disableProperty().bind(globalBusy.or(shutdownRequested).or(ended));
        replace.disableProperty().bind(globalBusy.or(shutdownRequested).or(ended));
        applicationClose.setDisable(true);
        generation++;
        manager.open(editor("notes", "Notes"), DockTarget.area("editors"));
        manager.open(editor("project", "Project"), DockTarget.area("tools"));
        manager.setGroupCollapsed(new DockGroupId("tools"), true);
        manager.open(editor("preview", "Preview"), DockTarget.floating());
        status.setText("Workspace " + generation + " attached; Project is collapsed, Preview is floating.");
        log("Attached workspace " + generation + " with " + ownership);
    }

    /**
     * Creates the editor content used by this example.
     *
     * @param id identifier used to look up this entry
     * @param title human-readable label displayed for the content
     * @return the editor content used by this example
     */
    private Dockable editor(String id, String title) {
        TextArea content = new TextArea(title + " in workspace " + generation); content.setId(id + "-content");
        Dockable dockable = new Dockable(new DockableId(id), content); dockable.setTitle(title);
        dockable.setCloseCheck(request -> {
            log("Checked " + id + " in " + request.scope().kind() + "; all contents remain open.");
            if (id.equals("preview") && delayFloating.isSelected() && request.scope().kind() == CloseScope.Kind.FLOATING_WINDOW) {
                CompletableFuture<CloseConsent> answer = new CompletableFuture<>(); pendingConsent.set(answer);
                status.setText("Preview consent pending; Quit can wait for this window.");
                return answer;
            }
            boolean veto = id.equals("preview") && lateVeto.isSelected();
            if (veto) status.setText("Late veto from Preview; no content was closed.");
            return CompletableFuture.completedFuture(veto ? CloseConsent.VETO : CloseConsent.ALLOW);
        });
        dockable.setOnClosed(() -> log("Released " + id));
        return dockable;
    }

    /**
     * Runs the application shutdown decision before committing closure.
     *
     * @param request request describing the desired operation
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    private CompletionStage<ShutdownDecision> beforeShutdown(ShutdownRequest request) {
        if (throwShutdown.isSelected()) throw new IllegalStateException("Simulated synchronous save setup failure");
        pendingSnapshot = request.snapshot(); retries = 0;
        log("Snapshot " + request.reason() + ": " + pendingSnapshot.windows().size() + " windows before any content closes.");
        status.setText("Save pending: " + request.reason() + ". Retry, save successfully, cancel or fail.");
        CompletableFuture<ShutdownDecision> decision = new CompletableFuture<>(); pendingSave.set(decision);
        return decision;
    }

    /**
     * Runs the example save operation before consenting to close.
     *
     * @param forceSuccess whether the next save bypasses the simulated failure
     */
    private void attemptSave(boolean forceSuccess) {
        if (pendingSave.get() == null) return;
        if (!forceSuccess && saveFails.isSelected()) {
            retries++; status.setText("Retry failed (" + retries + "); the same shutdown remains pending.");
            log("Retry " + retries + " failed; every window and editor stays open."); return;
        }
        savedSnapshot = pendingSnapshot;
        log("Saved " + savedSnapshot.windows().size() + " windows in application-owned memory.");
        finishSave(ShutdownDecision.PROCEED, null);
    }

    /**
     * Completes the running save and resumes the shutdown protocol.
     *
     * @param decision response used to continue or veto the pending action
     * @param failure exception explaining the unsuccessful operation
     */
    private void finishSave(ShutdownDecision decision, RuntimeException failure) {
        CompletableFuture<ShutdownDecision> pending = pendingSave.get();
        if (pending == null) return;
        pendingSave.set(null); pendingSnapshot = null;
        status.setText(failure == null ? "Save decision: " + decision : "Save failed: " + failure.getMessage());
        if (failure == null) pending.complete(decision); else pending.completeExceptionally(failure);
    }

    /**
     * Initiates the guarded close procedure for the example workspace.
     *
     * @param replaceWorkspace whether to open a replacement workspace after the close commits
     */
    private void requestClose(boolean replaceWorkspace) {
        CloseScope scope = manager.closingScopeProperty().get();
        if (scope != null && scope.kind() == CloseScope.Kind.FLOATING_WINDOW) {
            status.setText((replaceWorkspace ? "Replacement" : "Quit") + " waiting for Preview consent.");
        }
        shutdownRequested.set(true);
        CompletionStage<CloseResult> request = replaceWorkspace ? manager.requestManagerClose() : manager.requestMainWindowClose();
        request.thenAccept(result -> {
            shutdownRequested.set(false);
            status.setText(result.toString()); log(result.toString());
            if (result instanceof CloseResult.Closed) {
                ended.set(true);
                if (replaceWorkspace) attachWorkspace();
                else if (ownership == MainWindowCloseMode.APPLICATION_COORDINATED) applicationClose.setDisable(false);
            }
        });
    }

    /**
     * Adds a diagnostic message to the example's visible activity log.
     *
     * @param message diagnostic text to present to the caller
     */
    private void log(String message) { history.appendText(message + "\n"); }
}
