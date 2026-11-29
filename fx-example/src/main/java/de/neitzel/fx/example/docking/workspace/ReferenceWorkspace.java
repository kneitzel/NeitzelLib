package de.neitzel.fx.example.docking.workspace;

import de.neitzel.fx.control.StatusBar;
import de.neitzel.fx.docking.*;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Side;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Application-owned persistence, editor resources and save decisions around an independent docking manager. */
public final class ReferenceWorkspace implements AutoCloseable {
    /** JavaFX stage hosting the interaction. */
    private final Stage stage;
    /** Persistent storage responsible for grid setup revisions. */
    private final WorkspaceStore store;
    /** View-model integration used by the reference workspace. */
    private final boolean mvvm;
    /** JavaFX container responsible for the controls. */
    private final DockPane pane;
    /** Location or control associated with saved workspace state. */
    private final ExecutorService storage = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("workspace-storage").factory());
    /** Editors currently associated with open documents. */
    private final Map<DockableId, WorkspaceEditor> editors = new LinkedHashMap<>();
    /** Observable outcome displayed for this operation. */
    private final Label status = identified(new Label(), "workspaceStatus");
    /** Currently active editor used for action routing. */
    private final Label active = identified(new Label(), "activeLabel");
    /** Activity history displayed by the reference workspace. */
    private final TextArea events = identified(new TextArea(), "workspaceEvents");
    /** Example control that declines a close request. */
    private final CheckBox veto = check("Readme vetoes close", "vetoReadme");
    /** Example control that makes the application's save callback fail. */
    private final CheckBox saveFailure = check("Simulate save failure", "saveFailure");
    /** Example option simulating a missing saved document. */
    private final CheckBox skipReadme = check("Readme missing on reload", "skipReadme");
    /** Example option restricting content to the main workspace. */
    private final CheckBox mainOnly = check("Project main window only", "projectMainOnly");
    /** Example option disallowing the saved project placement. */
    private final CheckBox blockProject = check("Project cannot use original group", "blockProject");
    /** Value used when the preferred choice is unavailable. */
    private final CheckBox fallback = check("Allow designated editor fallback", "allowFallback");
    /** Operation retained until its decision or result becomes available. */
    private final SimpleObjectProperty<CompletableFuture<ShutdownDecision>> pending = new SimpleObjectProperty<>();
    /** Manager that owns the target workspace. */
    private DockingManager manager;
    /** Layout held while a workspace operation awaits completion. */
    private LayoutSnapshot pendingLayout;
    /** Last workspace snapshot written successfully. */
    private StoredWorkspace lastSaved;
    /** Indicates an outstanding save decision or write. */
    private boolean saving;
    /** Remembers an outstanding request to close the workspace. */
    private boolean closeRequested;
    /** Set after the owner releases its resources. */
    private boolean closed;

    /**
     * Creates the reference workspace with JavaFX stage hosting the interaction, resource describing the view to load.
     *
     * @param stage JavaFX stage hosting the interaction
     * @param fxml resource describing the view to load
     * @param mvvm whether to construct the editor using the view-model example
     * @param store persistent storage responsible for grid setup revisions
     * @param saved previously captured configuration used for restore
     * @throws IOException if the input or output operation cannot be completed
     */
    public ReferenceWorkspace(Stage stage, boolean fxml, boolean mvvm, WorkspaceStore store,
                              Optional<StoredWorkspace> saved) throws IOException {
        this.stage = stage; this.store = store; this.mvvm = mvvm; pane = WorkspaceView.create(fxml);
        fallback.setSelected(true);
        ToolBar tools = identified(new ToolBar(
                button("Save workspace", "saveWorkspace", () -> save(null)),
                button("Reload saved", "reloadWorkspace", this::reload),
                button("Reset layout", "resetLayout", () -> report(manager.resetLayout())),
                button("Replace workspace", "replaceWorkspace", () -> requestClose(true)),
                button("Quit", "quitWorkspace", () -> requestClose(false))), "globalTools");
        ToolBar placement = new ToolBar(
                button("Float active", "floatActive", () -> moveActive(DockTarget.floating())),
                button("Return active", "returnActive", () -> moveActive(DockTarget.returnToMain())),
                button("Split active right", "splitActive", this::splitActive),
                button("Project", "showProject", () -> report(manager.activate(new DockableId("project")))),
                button("Changed files", "showChanges", () -> report(manager.activate(new DockableId("changes")))),
                button("Clear active editor", "clearActive", this::clearActive));
        Button retry = button("Save / Retry", "retrySave", () -> save(pending.get()));
        Button cancel = button("Cancel close", "cancelSave", this::cancelSave);
        retry.disableProperty().bind(pending.isNull()); cancel.disableProperty().bind(pending.isNull());
        TitledPane scenarios = new TitledPane("Restore and close scenarios", new VBox(
                new ToolBar(skipReadme, mainOnly, blockProject), new ToolBar(fallback, veto, saveFailure)));
        scenarios.setExpanded(false); scenarios.setId("workspaceScenarios");
        events.setEditable(false); events.setPrefRowCount(4);
        StatusBar globalStatus = identified(new StatusBar(), "globalStatus");
        globalStatus.getLeftItems().add(status); globalStatus.getRightItems().add(active);
        BorderPane shell = new BorderPane(pane);
        shell.setTop(new VBox(tools, placement, scenarios, new ToolBar(retry, cancel)));
        shell.setBottom(new VBox(events, globalStatus));
        stage.setTitle("NeitzelLib — Reference workspace" + (mvvm ? " (MVVM Notes)" : " (plain JavaFX)"));
        stage.setScene(new Scene(shell, 1180, 780));
        attach(saved); stage.show();
    }

    /**
     * Connects the example workspace to the docking manager.
     *
     * @param saved previously captured configuration used for restore
     */
    private void attach(Optional<StoredWorkspace> saved) {
        DockingOptions options = new DockingOptions();
        options.setBeforeShutdown(this::beforeShutdown);
        options.setFallbackTarget(fallback.isSelected() ? DockTarget.area("editors") : null);
        options.setFloatingWindowCustomizer(configuration -> configuration.setTitle("Reference workspace — floating"));
        options.setPlacementRule((dockable, target) -> blockProject.isSelected() && dockable.getId().value().equals("project")
                && target instanceof ResolvedDockTarget.Insertion insertion && insertion.groupId().value().equals("project")
                ? Optional.of(new DockFailure(DockFailure.Code.PLACEMENT_REJECTED, dockable.getId(), "Project group disabled by application", null))
                : Optional.empty());
        manager = DockingManager.attach(stage, pane, options);
        active.textProperty().unbind();
        active.textProperty().bind(javafx.beans.binding.Bindings.createStringBinding(() -> {
            Dockable selected = manager.activeDockableProperty().get();
            return "Active: " + (selected == null ? "none" : selected.getId().value());
        }, manager.activeDockableProperty()));
        if (saved.isPresent()) {
            lastSaved = saved.get();
            RestoreResult result = manager.restore(lastSaved.layout(), id -> resolve(id, lastSaved));
            report(result);
            if (result instanceof RestoreResult.Applied) { log("Restored workspace before showing new windows"); return; }
            log("Restore rejected atomically; opening initial layout");
            defaults();
            status.setText("Restore rejected: " + ((RestoreResult.Rejected) result).failure().code()
                    + "; opened initial workspace. See events for details.");
            return;
        }
        defaults();
    }

    /** Creates the initial workspace configuration. */
    private void defaults() {
        manager.open(editor("readme", new StoredWorkspace.Document("Readme", "Drag a tab, resize groups, or open its keyboard menu with Shift+F10.")), DockTarget.area("editors"));
        manager.open(editor("notes", new StoredWorkspace.Document("Notes", "Write notes here. Unsaved text survives move, float and reset.")), DockTarget.area("editors"));
        manager.open(tool("project"), DockTarget.area("project"));
        manager.open(tool("changes"), DockTarget.area("changes"));
        manager.activate(new DockableId("notes"));
        status.setText("Workspace ready; " + store.getFile());
    }

    /**
     * Reconstructs saved workspace content by its stable identifier.
     *
     * @param id identifier used to look up this entry
     * @param saved previously captured configuration used for restore
     * @return resolution outcome for the requested saved content
     */
    private DockableResolution resolve(DockableId id, StoredWorkspace saved) {
        if (id.value().equals("readme") && skipReadme.isSelected()) return new DockableResolution.Missing();
        if (id.value().equals("project") || id.value().equals("changes")) return new DockableResolution.Available(tool(id.value()));
        StoredWorkspace.Document document = saved.documents().get(id);
        return document == null ? new DockableResolution.Missing() : new DockableResolution.Available(editor(id.value(), document));
    }

    /**
     * Creates the editor content used by this example.
     *
     * @param id identifier used to look up this entry
     * @param document document state supplied for presentation or persistence
     * @return the editor content used by this example
     */
    private Dockable editor(String id, StoredWorkspace.Document document) {
        WorkspaceEditor editor = new WorkspaceEditor(id, document, mvvm && id.equals("notes"));
        editors.put(editor.getDockable().getId(), editor);
        lifecycle(editor.getDockable(), () -> { editors.remove(editor.getDockable().getId(), editor); editor.close(); });
        return editor.getDockable();
    }

    /**
     * Creates a tool view for the reference workspace.
     *
     * @param id identifier used to look up this entry
     * @return a tool view for the reference workspace
     */
    private Dockable tool(String id) {
        ListView<String> content = new ListView<>(); content.setId(id + "Content");
        content.getItems().addAll(id.equals("project") ? new String[]{"Notes", "Readme", "Workspace layout"}
                : new String[]{"Application owns document state", "Save workspace stores current text"});
        Dockable dockable = new Dockable(new DockableId(id), content);
        dockable.setIcon(new Label(id.equals("project") ? "P" : "Δ"));
        dockable.setAccessibleName(id.equals("project") ? "Project" : "Changed files");
        dockable.setFocusTarget(() -> content); dockable.setMainWindowOnly(id.equals("project") && mainOnly.isSelected());
        lifecycle(dockable, () -> { }); return dockable;
    }

    /**
     * Supplies close and cleanup behavior for example content.
     *
     * @param dockable content registered with the docking workspace
     * @param cleanup callback that releases the prepared content
     */
    private void lifecycle(Dockable dockable, Runnable cleanup) {
        dockable.setCloseCheck(request -> {
            log("Checked " + dockable.getId().value() + " — " + request.scope().kind());
            return CompletableFuture.completedFuture(dockable.getId().value().equals("readme") && veto.isSelected()
                    ? CloseConsent.VETO : CloseConsent.ALLOW);
        });
        dockable.setOnClosed(() -> { cleanup.run(); log("Closed " + dockable.getId().value()); });
        dockable.setOnDiscarded(() -> { cleanup.run(); log("Discarded " + dockable.getId().value()); });
    }

    /**
     * Runs the application shutdown decision before committing closure.
     *
     * @param request request describing the desired operation
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    private CompletionStage<ShutdownDecision> beforeShutdown(ShutdownRequest request) {
        pendingLayout = request.snapshot();
        CompletableFuture<ShutdownDecision> decision = new CompletableFuture<>(); pending.set(decision);
        status.setText("Save pending — Save / Retry or Cancel close"); log("All consent obtained; save pending " + request.reason());
        return decision;
    }

    /**
     * Collects editor documents and the current docking snapshot for persistence.
     *
     * @param layout workspace arrangement used for this operation
     * @return editor documents and the current docking snapshot for persistence
     */
    private StoredWorkspace capture(LayoutSnapshot layout) {
        Map<DockableId, StoredWorkspace.Document> documents = new LinkedHashMap<>();
        editors.forEach((id, editor) -> documents.put(id, editor.document()));
        return new StoredWorkspace(StoredWorkspace.CURRENT_VERSION, layout, documents);
    }

    /**
     * Writes the current documents and layout to the workspace store.
     *
     * @param decision response used to continue or veto the pending action
     */
    private void save(CompletableFuture<ShutdownDecision> decision) {
        if (saving || closed) return;
        if (decision == null && pending.get() != null) { status.setText("Use Save / Retry for the pending close"); return; }
        StoredWorkspace snapshot = capture(decision == null ? manager.snapshot() : pendingLayout);
        if (saveFailure.isSelected()) { status.setText("Save failed (simulated); retry or cancel keeps every editor open"); return; }
        saving = true; status.setText("Saving workspace…");
        CompletableFuture.runAsync(() -> {
            try { store.save(snapshot); } catch (IOException failure) { throw new java.util.concurrent.CompletionException(failure); }
        }, storage).whenComplete((unused, failure) -> Platform.runLater(() -> {
            saving = false;
            if (closed || decision != null && pending.get() != decision) return;
            if (failure != null) { status.setText("Save failed: " + failure.getCause().getMessage() + "; retry or cancel"); return; }
            lastSaved = snapshot;
            if (!capture(snapshot.layout()).documents().equals(snapshot.documents())) {
                status.setText("Text changed while saving; save again before closing"); return;
            }
            editors.values().forEach(WorkspaceEditor::checkpoint);
            status.setText("Saved workspace to " + store.getFile()); log("Saved " + snapshot.layout().windows().size() + " windows");
            if (decision != null) { pending.set(null); pendingLayout = null; decision.complete(ShutdownDecision.PROCEED); }
        }));
    }

    /** Cancels the outstanding save decision in the example. */
    private void cancelSave() {
        CompletableFuture<ShutdownDecision> decision = pending.get();
        if (decision == null) return;
        pending.set(null); pendingLayout = null; decision.complete(ShutdownDecision.CANCEL);
    }

    /**
     * Initiates the guarded close procedure for the example workspace.
     *
     * @param replace whether to open a replacement workspace after the close commits
     */
    private void requestClose(boolean replace) {
        if (closeRequested) return;
        closeRequested = true;
        CompletionStage<CloseResult> result = replace ? manager.requestManagerClose() : manager.requestMainWindowClose();
        result.thenAccept(answer -> {
            closeRequested = false;
            report(answer);
            if (answer instanceof CloseResult.Closed) {
                active.textProperty().unbind();
                if (replace) { attach(Optional.ofNullable(lastSaved)); log("Reattached workspace to the same Stage and DockPane"); }
                else close();
            }
        });
    }

    /** Reloads the stored workspace and reports restore diagnostics. */
    private void reload() {
        if (lastSaved == null) { status.setText("Save a workspace first; Reload uses that immutable saved state"); return; }
        // The same consent and save protocol protects existing content before replacement.
        requestClose(true);
    }
    /**
     * Moves the active editor to the requested group.
     *
     * @param target requested destination for the operation
     */
    private void moveActive(DockTarget target) {
        Dockable selected = manager.activeDockableProperty().get();
        if (selected != null) report(manager.move(selected.getId(), target));
    }
    /** Requests a split placement for the active editor. */
    private void splitActive() {
        Dockable selected = manager.activeDockableProperty().get(); if (selected == null) return;
        manager.layout().windows().stream().flatMap(window -> window.areas().stream()).flatMap(area -> area.groups().stream())
                .filter(group -> group.dockableIds().contains(selected.getId())).findFirst()
                .ifPresent(group -> report(manager.move(selected.getId(), DockTarget.split(group.id(), Side.RIGHT))));
    }
    /** Clears the example's active editor selection. */
    private void clearActive() {
        Dockable selected = manager.activeDockableProperty().get();
        if (selected != null && editors.containsKey(selected.getId())) editors.get(selected.getId()).getInput().clear();
    }
    /**
     * Displays the outcome of the example's latest docking action.
     *
     * @param result outcome produced by the operation
     */
    private void report(Object result) { status.setText(result.toString()); log(result.toString()); }
    /**
     * Adds a diagnostic message to the example's visible activity log.
     *
     * @param text characters read or displayed by the operation
     */
    private void log(String text) { events.appendText(text + "\n"); }
    /**
     * Builds a control bound to the requested workspace action.
     *
     * @param title human-readable label displayed for the content
     * @param id identifier used to look up this entry
     * @param action operation to execute when the caller is ready
     * @return a control bound to the requested workspace action
     */
    private static Button button(String title, String id, Runnable action) {
        Button button = identified(new Button(title), id); button.setOnAction(event -> action.run()); return button;
    }
    /**
     * Builds a control bound to the requested workspace action.
     *
     * @param title human-readable label displayed for the content
     * @param id identifier used to look up this entry
     * @return a control bound to the requested workspace action
     */
    private static CheckBox check(String title, String id) { return identified(new CheckBox(title), id); }
    /**
     * Associates the example node with its lookup identifier.
     *
     * @param <T> element type handled by this operation
     * @param node scene-graph node participating in the operation
     * @param id identifier used to look up this entry
     * @return the example node with its lookup identifier
     */
    private static <T extends javafx.scene.Node> T identified(T node, String id) { node.setId(id); return node; }
    /** Stops application I/O and bindings; it does not bypass the manager's consent protocol. */
    @Override public void close() {
        if (closed) return; closed = true; storage.shutdown();
        active.textProperty().unbind(); editors.values().forEach(WorkspaceEditor::close);
    }
}
