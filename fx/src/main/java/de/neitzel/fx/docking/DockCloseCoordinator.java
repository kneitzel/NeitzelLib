package de.neitzel.fx.docking;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Collects every consent before removing content, then releases application resources. */
final class DockCloseCoordinator {
    /** Supplies host operations used to prepare, commit and clean up close requests. */
    interface Host {
        /**
         * Looks up a managed dockable by its identity for a close check.
         *
         * @param id identifier used to look up this entry
         * @return requested dockable when it remains registered
         */
        Optional<Dockable> find(DockableId id);
        /**
         * Collects dockables covered by a manager-wide close request.
         *
         * @return dockables covered by a manager-wide close request
         */
        List<DockableId> allDockables();
        /**
         * Collects dockables owned by a floating window.
         *
         * @param id identifier used to look up this entry
         * @return dockables owned by a floating window
         */
        Optional<List<DockableId>> floatingDockables(DockWindowId id);
        /**
         * Locates the window owning the targeted dockable.
         *
         * @param id identifier used to look up this entry
         * @return the window owning the targeted dockable
         */
        Window owner(DockableId id);
        /**
         * Removes contents after their close checks have succeeded.
         *
         * @param ids stable identifiers in their requested order
         */
        void remove(List<DockableId> ids);
        /**
         * Runs the application shutdown decision before committing closure.
         *
         * @param kind discriminator selecting the applicable representation
         * @return completion of the requested operation, including a failure if it cannot finish
         */
        CompletionStage<ShutdownDecision> beforeShutdown(CloseScope.Kind kind);
        /**
         * Releases manager resources after a committed shutdown.
         *
         * @param kind discriminator selecting the applicable representation
         */
        void endManager(CloseScope.Kind kind);
    }

    /** Owner providing the parent surface or close operations. */
    private final Host host;
    /** Extent of the data covered by this request. */
    private final ReadOnlyObjectWrapper<CloseScope> scope = new ReadOnlyObjectWrapper<>(this, "closingScope");
    /** Close requests waiting behind the currently active scope. */
    private final LinkedHashMap<RequestKey, Pending> queued = new LinkedHashMap<>();
    /** State associated with the currently executing operation. */
    private Running running;
    /** Marks a workspace whose close lifecycle has completed. */
    private boolean ended;

    /**
     * Creates the dock close coordinator with owner providing the parent surface or close operations.
     *
     * @param host owner providing the parent surface or close operations
     */
    DockCloseCoordinator(Host host) { this.host = host; }

    /**
     * Exposes closing scope for JavaFX observation and binding.
     *
     * @return observable closing scope
     */
    ReadOnlyObjectProperty<CloseScope> closingScopeProperty() { return scope.getReadOnlyProperty(); }
    /**
     * Determines the scope protected by the running close request.
     *
     * @return the scope protected by the running close request
     */
    CloseScope scope() { return scope.get(); }
    /**
     * Tests whether the active close request includes the given window.
     *
     * @param id identifier used to look up this entry
     * @return whether the active close request includes the given window
     */
    boolean coversWindow(DockWindowId id) {
        return running != null && (global(running.pending.key) || id != null && id.equals(running.pending.key.windowId));
    }

    /**
     * Starts the close protocol for one dockable.
     *
     * @param id identifier used to look up this entry
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    CompletionStage<CloseResult> requestTabClose(DockableId id) {
        return request(new RequestKey(Objects.requireNonNull(id, "id"), null, CloseScope.Kind.TAB));
    }

    /**
     * Starts the close protocol for the contents of one floating window.
     *
     * @param id identifier used to look up this entry
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    CompletionStage<CloseResult> requestFloatingWindowClose(DockWindowId id) {
        return request(new RequestKey(null, Objects.requireNonNull(id, "id"), CloseScope.Kind.FLOATING_WINDOW));
    }

    /**
     * Requests a guarded close of the managed workspace.
     *
     * @param kind discriminator selecting the applicable representation
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    CompletionStage<CloseResult> requestShutdown(CloseScope.Kind kind) {
        if (kind != CloseScope.Kind.MAIN_WINDOW && kind != CloseScope.Kind.MANAGER_ONLY) {
            throw new IllegalArgumentException("Shutdown requires a manager-wide scope");
        }
        return request(new RequestKey(null, null, kind));
    }

    /**
     * Tests whether the request covers the entire manager.
     *
     * @param key scope and target of the pending close request
     * @return whether the request covers the entire manager
     */
    private static boolean global(RequestKey key) {
        return key.kind == CloseScope.Kind.MAIN_WINDOW || key.kind == CloseScope.Kind.MANAGER_ONLY;
    }

    /**
     * Enqueues or shares the close request for the selected target.
     *
     * @param key scope and target of the pending close request
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    private CompletionStage<CloseResult> request(RequestKey key) {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("Docking operations require the JavaFX Application Thread");
        }
        if (running != null && (running.pending.key.equals(key)
                || key.tabId != null && scope.get().dockableIds().contains(key.tabId))) {
            return running.pending.outcome;
        }
        if (running != null || !queued.isEmpty()) {
            Pending pending = queued.computeIfAbsent(key, Pending::new);
            if (running == null) Platform.runLater(this::nextQueued);
            return pending.outcome;
        }
        Pending pending = new Pending(key);
        begin(pending);
        return pending.outcome;
    }

    /** Advances the close coordinator to the next waiting request. */
    private void nextQueued() {
        if (running != null || queued.isEmpty()) return;
        begin(queued.pollFirstEntry().getValue());
    }

    /**
     * Begins checking the queued request against the targeted contents.
     *
     * @param pending work awaiting completion
     */
    private void begin(Pending pending) {
        if (ended) {
            completeNoChange(pending);
            return;
        }
        RequestKey key = pending.key;
        List<DockableId> ids = switch (key.kind) {
            case TAB -> host.find(key.tabId).map(ignored -> List.of(key.tabId)).orElse(List.of());
            case FLOATING_WINDOW -> host.floatingDockables(key.windowId).orElse(List.of());
            case MAIN_WINDOW, MANAGER_ONLY -> host.allDockables();
        };
        if (ids.isEmpty() && !global(key)) {
            completeNoChange(pending);
            return;
        }
        Running request = new Running(pending, ids.stream().map(id -> host.find(id).orElseThrow()).toList());
        running = request;
        scope.set(new CloseScope(key.kind, ids));
        askNext(request);
    }

    /**
     * Completes a close request whose target no longer requires action.
     *
     * @param pending work awaiting completion
     */
    private void completeNoChange(Pending pending) {
        pending.completion.complete(new CloseResult.NoChange());
        if (!queued.isEmpty()) Platform.runLater(this::nextQueued);
    }

    /** Synchronous answers drain iteratively; asynchronous answers resume on the FX thread.
     * @param request request describing the desired operation
     */
    private void askNext(Running request) {
        request.checking = true;
        try {
            while (!request.awaiting && request.index < request.dockables.size()) {
                Dockable dockable = request.dockables.get(request.index);
                request.awaiting = true;
                try {
                    CompletionStage<CloseConsent> answer = dockable.getCloseCheck() == null
                            ? CompletableFuture.completedFuture(CloseConsent.ALLOW)
                            : Objects.requireNonNull(dockable.getCloseCheck().check(
                                    new CloseRequest(scope.get(), host.owner(dockable.getId()))), "Close check returned no stage");
                    answer.whenComplete((consent, failure) -> onFx(() -> answered(request, dockable, consent, failure)));
                } catch (RuntimeException failure) {
                    answered(request, dockable, null, failure);
                }
            }
        } finally {
            request.checking = false;
        }
        if (!request.awaiting && request.index == request.dockables.size()) commit(request);
    }

    /**
     * Continues the close protocol after receiving a decision.
     *
     * @param request request describing the desired operation
     * @param dockable content registered with the docking workspace
     * @param consent response used to continue or veto the pending action
     * @param failure exception explaining the unsuccessful operation
     */
    private void answered(Running request, Dockable dockable, CloseConsent consent, Throwable failure) {
        if (running != request || !request.awaiting) return;
        if (failure != null || consent == null) {
            Throwable cause = failure == null ? new IllegalStateException("Close check returned no consent") : failure;
            request.failures.add(new DockFailure(DockFailure.Code.CLOSE_CHECK_FAILED,
                    dockable.getId(), "Close consent check failed", cause));
            request.vetoes.add(dockable.getId());
        } else if (consent == CloseConsent.VETO) {
            request.vetoes.add(dockable.getId());
        }
        request.index++;
        request.awaiting = false;
        if (!request.checking) askNext(request);
    }

    /**
     * Commits a close after the required decisions have permitted it.
     *
     * @param request request describing the desired operation
     */
    private void commit(Running request) {
        if (!request.vetoes.isEmpty()) {
            finish(request, new CloseResult.Vetoed(request.vetoes, request.failures));
            return;
        }
        if (global(request.pending.key)) {
            request.saving = true;
            try {
                CompletionStage<ShutdownDecision> save = Objects.requireNonNull(
                        host.beforeShutdown(request.pending.key.kind), "Shutdown callback returned no stage");
                save.whenComplete((decision, failure) -> onFx(() -> saved(request, decision, failure)));
            } catch (RuntimeException failure) {
                saved(request, null, failure);
            }
        } else closeContents(request);
    }

    /**
     * Continues shutdown when the application save decision completes.
     *
     * @param request request describing the desired operation
     * @param decision response used to continue or veto the pending action
     * @param failure exception explaining the unsuccessful operation
     */
    private void saved(Running request, ShutdownDecision decision, Throwable failure) {
        if (running != request || !request.saving) return;
        request.saving = false;
        if (failure != null || decision == null) {
            Throwable cause = failure == null ? new IllegalStateException("Shutdown callback returned no decision") : failure;
            finish(request, new CloseResult.Rejected(new DockFailure(DockFailure.Code.SHUTDOWN_CALLBACK_FAILED,
                    null, "Before-shutdown callback failed", cause)));
        } else if (decision == ShutdownDecision.CANCEL) finish(request, new CloseResult.Canceled());
        else closeContents(request);
    }

    /**
     * Removes the approved dockables and runs their cleanup callbacks.
     *
     * @param request request describing the desired operation
     */
    private void closeContents(Running request) {
        host.remove(request.dockables.stream().map(Dockable::getId).toList());
        List<DockFailure> cleanupFailures = new ArrayList<>();
        for (Dockable dockable : request.dockables) {
            if (dockable.getOnClosed() == null) continue;
            try {
                dockable.getOnClosed().run();
            } catch (RuntimeException cleanup) {
                cleanupFailures.add(new DockFailure(DockFailure.Code.CLEANUP_FAILED,
                        dockable.getId(), "Closed Dockable resource release failed", cleanup));
            }
        }
        if (global(request.pending.key)) {
            try {
                host.endManager(request.pending.key.kind);
            } catch (RuntimeException cleanup) {
                cleanupFailures.add(new DockFailure(DockFailure.Code.CLEANUP_FAILED, null,
                        "Docking manager resource release failed", cleanup));
            }
            ended = true;
        }
        finish(request, new CloseResult.Closed(cleanupFailures));
    }

    /**
     * Completes the close result and advances waiting work.
     *
     * @param request request describing the desired operation
     * @param result outcome produced by the operation
     */
    private void finish(Running request, CloseResult result) {
        List<Pending> canceledShutdowns = new ArrayList<>();
        if (!(result instanceof CloseResult.Closed) && !(result instanceof CloseResult.NoChange)) {
            var iterator = queued.entrySet().iterator();
            while (iterator.hasNext()) {
                Pending pending = iterator.next().getValue();
                if (global(pending.key)) {
                    canceledShutdowns.add(pending);
                    iterator.remove();
                }
            }
        }
        running = null;
        scope.set(null);
        request.pending.completion.complete(result);
        // A waiting global request adopts the refusal; independent windows still advance in FIFO order.
        canceledShutdowns.forEach(pending -> pending.completion.complete(result));
        if (!queued.isEmpty()) Platform.runLater(this::nextQueued);
    }

    /**
     * Dispatches work to the JavaFX application thread.
     *
     * @param action operation to execute when the caller is ready
     */
    private static void onFx(Runnable action) {
        if (Platform.isFxApplicationThread()) action.run();
        else Platform.runLater(action);
    }

    /**
     * Identifies the target and scope used to coalesce close requests.
     *
     * @param tabId stable dockable identity targeted by the close request
     * @param windowId stable identifier of the managed window
     * @param kind discriminator selecting the applicable representation
     */
    private record RequestKey(DockableId tabId, DockWindowId windowId, CloseScope.Kind kind) { }
    /** Retains a close request until it becomes eligible for processing. */
    private static final class Pending {
        /** Stable key identifying the entry. */
        final RequestKey key;
        /** Completion signal for Signal delivered to callers that requested the operation. */
        final CompletableFuture<CloseResult> completion = new CompletableFuture<>();
        /** Completion signal for Terminal decision accumulated for the running request. */
        final CompletionStage<CloseResult> outcome = completion.minimalCompletionStage();
        /**
         * Initializes {@code Pending} for {@code DockCloseCoordinator}.
         *
         * @param key scope and target of the pending close request
         */
        Pending(RequestKey key) { this.key = key; }
    }
    /** Tracks checks, decisions and completions for the active close request. */
    private static final class Running {
        /** Operation retained until its decision or result becomes available. */
        final Pending pending;
        /** Contents participating in the guarded close. */
        final List<Dockable> dockables;
        /** Dockable identifiers that refused the requested close. */
        final List<DockableId> vetoes = new ArrayList<>();
        /** Diagnostics collected while processing callbacks. */
        final List<DockFailure> failures = new ArrayList<>();
        /** Zero-based position within the ordered items. */
        int index;
        /** Decision whose asynchronous completion permits further close processing. */
        boolean awaiting;
        /** Whether close checks are being evaluated. */
        boolean checking;
        /** Indicates an outstanding save decision or write. */
        boolean saving;
        /**
         * Initializes {@code Running} for {@code DockCloseCoordinator}.
         *
         * @param pending work awaiting completion
         * @param dockables contents participating in the guarded close
         */
        Running(Pending pending, List<Dockable> dockables) {
            this.pending = pending;
            this.dockables = dockables;
        }
    }
}
