package de.neitzel.fx.tray;

import com.sun.glass.ui.Application;

import java.util.Map;

/** Isolates the JavaFX native Quit hook, which has no public JavaFX equivalent. */
final class MacApplicationQuit {
    /** Initializes the mac application quit. */
    private MacApplicationQuit() {}

    /**
     * Registers the supplied close policy for macOS application quit requests.
     *
     * @param quit callback requesting application shutdown
     * @return callback removing the installed native quit handler
     */
    static Runnable install(Runnable quit) {
        if (!System.getProperty("os.name", "").startsWith("Mac")) return () -> {};
        Application app = Application.GetApplication();
        Application.EventHandler previous = app.getEventHandler();
        Application.EventHandler handler = new Application.EventHandler() {
            /** {@inheritDoc} */
            @Override public void handleQuitAction(Application a, long time) { quit.run(); }
            /** {@inheritDoc} */
            @Override public void handleWillFinishLaunchingAction(Application a, long t) { if (previous != null) previous.handleWillFinishLaunchingAction(a,t); }
            /** {@inheritDoc} */
            @Override public void handleDidFinishLaunchingAction(Application a, long t) { if (previous != null) previous.handleDidFinishLaunchingAction(a,t); }
            /** {@inheritDoc} */
            @Override public void handleWillBecomeActiveAction(Application a, long t) { if (previous != null) previous.handleWillBecomeActiveAction(a,t); }
            /** {@inheritDoc} */
            @Override public void handleDidBecomeActiveAction(Application a, long t) { if (previous != null) previous.handleDidBecomeActiveAction(a,t); }
            /** {@inheritDoc} */
            @Override public void handleWillResignActiveAction(Application a, long t) { if (previous != null) previous.handleWillResignActiveAction(a,t); }
            /** {@inheritDoc} */
            @Override public void handleDidResignActiveAction(Application a, long t) { if (previous != null) previous.handleDidResignActiveAction(a,t); }
            /** {@inheritDoc} */
            @Override public void handleDidReceiveMemoryWarning(Application a, long t) { if (previous != null) previous.handleDidReceiveMemoryWarning(a,t); }
            /** {@inheritDoc} */
            @Override public void handleWillHideAction(Application a, long t) { if (previous != null) previous.handleWillHideAction(a,t); }
            /** {@inheritDoc} */
            @Override public void handleDidHideAction(Application a, long t) { if (previous != null) previous.handleDidHideAction(a,t); }
            /** {@inheritDoc} */
            @Override public void handleWillUnhideAction(Application a, long t) { if (previous != null) previous.handleWillUnhideAction(a,t); }
            /** {@inheritDoc} */
            @Override public void handleDidUnhideAction(Application a, long t) { if (previous != null) previous.handleDidUnhideAction(a,t); }
            /** {@inheritDoc} */
            @Override public void handleOpenFilesAction(Application a, long t, String[] files) { if (previous != null) previous.handleOpenFilesAction(a,t,files); }
            /** {@inheritDoc} */
            @Override
            public void handlePreferencesChanged(Map<String, Object> preferences) {
                if (previous != null) {
                    previous.handlePreferencesChanged(preferences);
                }
            }
        };
        app.setEventHandler(handler);
        return () -> {
            if (app.getEventHandler() == handler) app.setEventHandler(previous);
        };
    }
}
