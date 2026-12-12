package de.neitzel.fx.view;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableBooleanValue;
import javafx.concurrent.Task;
import javafx.concurrent.Worker;
import lombok.Getter;

/**
 * A Command that runs one JavaFX Task at a time on a caller-provided executor.
 * Create and use it, including its Command and state, on the JavaFX application thread.
 * @param <T> element type handled by this operation
 */
public final class AsyncCommand<T> implements AutoCloseable {

    /** The execution phase reported to the View. */
    public enum Phase {
        /** No operation is currently running. */
        IDLE,
        /** Execution has started and a terminal outcome is still pending. */
        RUNNING,
        /** The operation completed successfully. */
        SUCCEEDED,
        /** An operation failed and diagnostic information is available. */
        FAILED,
        /** Execution was canceled before publishing a successful result. */
        CANCELLED,
        /** The owner has released its resources and accepts no more work. */
        CLOSED }

    /**
     * One observation of an execution, published on the FX application thread.
     *
     * @param phase execution phase
     * @param result value from a successful execution
     * @param error failure from task creation, scheduling or execution
     * @param progress progress in the range 0 to 1, or -1 for indeterminate work
     * @param message current task message
     * @param <T> result type
     */
    public record State<T>(Phase phase, T result, Throwable error, double progress, String message) {

        /** Returns whether an execution occupies this Command's worker slot.
         * @return whether an execution occupies this Command's worker slot
         */
        public boolean running() {
            return phase == Phase.RUNNING;
        }

        /**
         * Creates an initial state for the phase with no result or failure and indeterminate progress.
         *
         * @param <T> element type handled by this operation
         * @param phase current stage of the operation
         * @return state with no result or failure, indeterminate progress and an empty message
         */
        private static <T> State<T> of(Phase phase) {
            return new State<>(phase, null, null, -1, "");
        }
    }

    /**
     * The Command shared by controls, FXML bindings and keyboard actions.
     * @return operation invoked by the executor or UI action
     */
    @Getter
    private final Command command;
    /**
     * Returns a read-only property for observing progress and completion together.
     * <p>
     * Current immutable operation status.
     * The public property is read-only and is observed on the JavaFX application thread.
     */
    private final ReadOnlyObjectWrapper<State<T>> state = new ReadOnlyObjectWrapper<>(State.of(Phase.IDLE));
    /** Executor on which work is scheduled. */
    private final Executor executor;
    /** Factory or collection tracking the tasks produced by this asynchronous command. */
    private final Supplier<? extends Task<T>> tasks;
    /** Whether a running command may be canceled. */
    private final boolean cancellable;
    /** State observed before applying the pending change. */
    private Execution current;

    /**
     * Creates a command with no user cancellation.
     *
     * @param available the application's availability rule
     * @param executor the executor that runs tasks outside the FX application thread
     * @param tasks factory invoked on the FX application thread to supply a fresh, ready task
     */
    public AsyncCommand(ObservableBooleanValue available, Executor executor, Supplier<? extends Task<T>> tasks) {
        this(available, executor, tasks, false);
    }

    /**
     * Creates a command with optional cancellation. A cancellable Task must cooperate with
     * interruption and implement any application-specific rollback in its worker.
     *
     * @param available the application's availability rule
     * @param executor the executor that runs tasks outside the FX application thread
     * @param tasks factory invoked on the FX application thread to supply a fresh, ready task
     * @param cancellable whether {@link #cancel()} may cancel a running execution
     */
    public AsyncCommand(ObservableBooleanValue available, Executor executor, Supplier<? extends Task<T>> tasks,
                        boolean cancellable) {
        Objects.requireNonNull(available);
        this.executor = Objects.requireNonNull(executor);
        this.tasks = Objects.requireNonNull(tasks);
        this.cancellable = cancellable;
        var canStart = Bindings.createBooleanBinding(() -> available.get() && !state.get().running()
                && state.get().phase() != Phase.CLOSED, available, state);
        command = new Command(canStart, this::start);
    }

    /** Returns the current observation of the command.
     * @return current immutable operation status
     */
    public State<T> getState() {
        return state.get();
    }

    public ReadOnlyObjectProperty<State<T>> stateProperty() {
        return state.getReadOnlyProperty();
    }

    /**
     * Requests cancellation if this Command allows it. The worker slot stays occupied until
     * the Task's worker has left, including when it needs time to handle interruption.
     *
     * @return whether a cancellation request was accepted
     */
    public boolean cancel() {
        var execution = current;
        if (!cancellable || execution == null) return false;
        if (execution.task != null) return execution.task.cancel();
        finish(execution, State.of(Phase.CANCELLED));
        return true;
    }

    /**
     * Ends observation and disables the Command. A running task retains its own lifetime.
     * If a View owns cancellable work, call {@link #cancel()} explicitly before closing.
     */
    @Override
    public void close() {
        if (getState().phase() == Phase.CLOSED) return;
        var execution = current;
        current = null;
        if (execution != null) execution.detach();
        state.set(State.of(Phase.CLOSED));
    }

    /** Starts a fresh command execution and publishes its active state. */
    private void start() {
        if (current != null || getState().phase() == Phase.CLOSED) return;
        var execution = new Execution();
        current = execution;
        state.set(State.of(Phase.RUNNING));
        if (current != execution) return;
        try {
            var task = Objects.requireNonNull(tasks.get(), "Task factory returned null");
            if (current != execution) return;
            if (task.getState() != Worker.State.READY) {
                throw new IllegalArgumentException("Task factory must return a fresh Task");
            }
            execution.attach(task);
            executor.execute(execution::run);
        } catch (RuntimeException failure) {
            finish(execution, new State<>(Phase.FAILED, null, failure, -1, ""));
        }
    }

    /**
     * Completes the current execution and publishes its terminal state.
     *
     * @param execution handle retaining the current work and its cancellation state
     * @param terminal state to publish when this command execution completes
     */
    private void finish(Execution execution, State<T> terminal) {
        if (current != execution) return;
        current = null;
        execution.detach();
        state.set(terminal);
    }

    /** Identifies one execution, with FX-thread observations and a worker-thread completion flag. */
    private final class Execution {

        /** Creates an instance of {@code Execution}. */
        private Execution() {}

        /** Operation to execute when the caller is ready. */
        private Task<T> task;
        /** Exposes whether an asynchronous command execution is active. */
        private final AtomicBoolean working = new AtomicBoolean();
        /** Control displaying the demonstration's progress. */
        private final InvalidationListener progress = ignored -> {
            if (current == this) state.set(observation(Phase.RUNNING, null, null));
        };
        /** Current stage of the operation. */
        private final ChangeListener<Worker.State> phase = (observable, before, after) -> {
            if (current != this) return;
            switch (after) {
                case SUCCEEDED -> finish(this, observation(Phase.SUCCEEDED, task.getValue(), null));
                case FAILED -> finish(this, observation(Phase.FAILED, null, task.getException()));
                case CANCELLED -> finishCancellation();
                default -> { }
            }
        };

        /**
         * Attaches the running task to the current command execution.
         *
         * @param started JavaFX task started for this command invocation
         */
        private void attach(Task<T> started) {
            task = started;
            started.progressProperty().addListener(progress);
            started.messageProperty().addListener(progress);
            started.stateProperty().addListener(phase);
        }

        /** Invokes the supplied command operation for the current execution. */
        private void run() {
            working.set(true);
            try {
                task.run();
            } finally {
                working.set(false);
                if (task.isCancelled()) Platform.runLater(this::finishCancellation);
            }
        }

        /** Publishes completion of the command's cancellation path. */
        private void finishCancellation() {
            if (current == this && !working.get()) {
                finish(this, observation(Phase.CANCELLED, null, null));
            }
        }

        /**
         * Captures the command phase and result together with the current task's progress and message.
         *
         * @param phase current stage of the operation
         * @param result outcome produced by the operation
         * @param error exception explaining the unsuccessful operation
         * @return immutable state including task progress and message
         */
        private State<T> observation(Phase phase, T result, Throwable error) {
            return new State<>(phase, result, error, task.getProgress(), task.getMessage());
        }

        /** Releases the view's observation of the running command. */
        private void detach() {
            if (task != null) {
                task.progressProperty().removeListener(progress);
                task.messageProperty().removeListener(progress);
                task.stateProperty().removeListener(phase);
            }
        }
    }
}
