package de.neitzel.fx.tray;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.event.EventHandler;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

import java.awt.EventQueue;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/** Close-to-tray lifecycle for one primary JavaFX window, with an accessible fallback. */
public final class TraySupport implements AutoCloseable {
    /** Installed native icon. Removal must be safe from any thread. */
    @FunctionalInterface public interface Registration extends AutoCloseable {
        /** {@inheritDoc} */
        @Override void close();
    }

    /** Native integration port. Return null when unsupported; callbacks may run on any thread. */
    @FunctionalInterface public interface Backend {
        /**
         * Connects the tray menu and quit handler to the desktop integration.
         *
         * @param icon graphic representing the action or content
         * @param label display text corresponding to the stored value
         * @param open callback for reopening the application's primary window
         * @param quit callback requesting application shutdown
         * @return completion of the requested operation, including a failure if it cannot finish
         */
        CompletableFuture<Registration> install(Image icon, String label, Runnable open, Runnable quit);
    }

    /** JavaFX stage hosting the interaction. */
    private final Stage stage;
    /** Decision checked before the tray requests shutdown. */
    private final BooleanSupplier mayQuit;
    /** Starts the example's guarded application close. */
    private final Runnable quit;
    /** JavaFX implicit-exit setting to restore after removing tray integration. */
    private final boolean previousImplicitExit;
    /**
     * Exposes whether the requested observation is supported for JavaFX observation and binding.
     * The public property is read-only and is observed on the JavaFX application thread. Closing tray support resets it to false.
     */
    private final ReadOnlyBooleanWrapper available = new ReadOnlyBooleanWrapper(false);
    /** Event handler coordinating closure of this detached window. */
    private final EventHandler<WindowEvent> closeHandler;
    /** Set after the owner releases its resources. */
    private volatile boolean closed;
    /** Guards the asynchronous application quit sequence. */
    private boolean quitting;
    /** Mapping between editor identity, factory and evaluated conditions. */
    private Registration registration;
    /** Uninstalls the operating-system quit hook. */
    private final Runnable removeNativeQuit;
    /** Coordinates setup and cleanup of the native tray registration. */
    private final Object lifecycleLock = new Object();

    /** Attaches asynchronously to the platform tray. Call on the JavaFX application thread.
     * @param stage JavaFX stage hosting the interaction
     * @param icon graphic representing the action or content
     * @param label display text corresponding to the stored value
     * @param mayQuit decision checked before the tray requests shutdown
     * @param quit callback requesting application shutdown
     * @return desktop tray registration owning the installed actions
     */
    public static TraySupport attach(Stage stage, Image icon, String label, BooleanSupplier mayQuit, Runnable quit) {
        return attach(stage, icon, label, mayQuit, quit, TraySupport::installAwt);
    }

    /** Attaches using an alternate native backend; useful where AWT tray integration is unavailable.
     * @param stage JavaFX stage hosting the interaction
     * @param icon graphic representing the action or content
     * @param label display text corresponding to the stored value
     * @param mayQuit decision checked before the tray requests shutdown
     * @param quit callback requesting application shutdown
     * @param backend platform adapter providing native desktop operations
     * @return desktop tray registration owning the installed actions
     */
    public static TraySupport attach(Stage stage, Image icon, String label, BooleanSupplier mayQuit, Runnable quit, Backend backend) {
        if (!Platform.isFxApplicationThread()) throw new IllegalStateException("Attach tray support on the JavaFX thread");
        return new TraySupport(stage, icon, label, mayQuit, quit, backend);
    }

    /**
     * Creates the tray support with JavaFX stage hosting the interaction, graphic representing the action or content.
     *
     * @param stage JavaFX stage hosting the interaction
     * @param icon graphic representing the action or content
     * @param label display text corresponding to the stored value
     * @param mayQuit decision checked before the tray requests shutdown
     * @param quit callback requesting application shutdown
     * @param backend platform adapter providing native desktop operations
     */
    private TraySupport(Stage stage, Image icon, String label, BooleanSupplier mayQuit, Runnable quit, Backend backend) {
        this.stage = Objects.requireNonNull(stage);
        this.mayQuit = Objects.requireNonNull(mayQuit);
        this.quit = Objects.requireNonNull(quit);
        previousImplicitExit = Platform.isImplicitExit();
        removeNativeQuit = MacApplicationQuit.install(() -> onFx(this::requestQuit));
        closeHandler = event -> {
            event.consume();
            if (available.get()) stage.hide(); else open();
        };
        stage.addEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, closeHandler);
        CompletableFuture<Registration> installing;
        try { installing = backend.install(Objects.requireNonNull(icon), Objects.requireNonNull(label), () -> onFx(this::open), () -> onFx(this::requestQuit)); }
        catch (RuntimeException unsupported) { installing = CompletableFuture.completedFuture(null); }
        installing.whenComplete((installed, failure) -> {
            synchronized (lifecycleLock) {
                if (closed) { if (installed != null) installed.close(); return; }
                registration = installed;
            }
            onFx(() -> {
                if (closed) return;
                boolean supported = installed != null && failure == null;
                if (supported) Platform.setImplicitExit(false);
                available.set(supported);
            });
        });
    }

    /** Whether a native icon has actually been installed; false while initialization is pending.
     * @return whether a native icon has actually been installed; false while initialization is pending
     */
    public boolean isAvailable() { return available.get(); }
    public ReadOnlyBooleanProperty availableProperty() { return available.getReadOnlyProperty(); }

    /** Restores and focuses the window. Call on the JavaFX thread. */
    public void open() {
        if (closed) return;
        stage.show(); stage.setIconified(false); stage.toFront(); stage.requestFocus();
    }

    /** Requests an explicit quit. A false callback leaves the window and icon available. */
    public void requestQuit() {
        if (closed || quitting) return;
        quitting = true;
        open();
        boolean accepted = false;
        try {
            if (mayQuit.getAsBoolean()) { accepted = true; close(); quit.run(); }
        } finally { if (!accepted) quitting = false; }
    }

    /** Removes integration and restores the prior implicit-exit setting. Call on the FX thread. */
    @Override public void close() {
        synchronized (lifecycleLock) {
            if (closed) return;
            closed = true;
            if (registration != null) registration.close();
        }
        removeNativeQuit.run();
        stage.removeEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, closeHandler);
        available.set(false);
        Platform.setImplicitExit(previousImplicitExit);
    }

    /**
     * Dispatches work to the JavaFX application thread.
     *
     * @param task operation to execute when the caller is ready
     */
    private static void onFx(Runnable task) {
        if (Platform.isFxApplicationThread()) task.run(); else Platform.runLater(task);
    }

    /**
     * Creates the AWT tray integration on its owning thread.
     *
     * @param image icon presented by the native tray backend
     * @param label display text corresponding to the stored value
     * @param open callback for reopening the application's primary window
     * @param quit callback requesting application shutdown
     * @return the AWT tray integration on its owning thread
     */
    private static CompletableFuture<Registration> installAwt(Image image, String label, Runnable open, Runnable quit) {
        CompletableFuture<Registration> result = new CompletableFuture<>();
        EventQueue.invokeLater(() -> {
            try {
                if (!SystemTray.isSupported()) { result.complete(null); return; }
                PopupMenu menu = new PopupMenu();
                MenuItem restore = new MenuItem("Open"), exit = new MenuItem("Quit");
                restore.addActionListener(event -> open.run()); exit.addActionListener(event -> quit.run());
                menu.add(restore); menu.addSeparator(); menu.add(exit);
                TrayIcon icon = new TrayIcon(image, label, menu); icon.setImageAutoSize(true);
                icon.addActionListener(event -> open.run());
                SystemTray tray = SystemTray.getSystemTray(); tray.add(icon);
                result.complete(() -> EventQueue.invokeLater(() -> tray.remove(icon)));
            } catch (Exception unsupported) { result.completeExceptionally(unsupported); }
        });
        return result;
    }
}
