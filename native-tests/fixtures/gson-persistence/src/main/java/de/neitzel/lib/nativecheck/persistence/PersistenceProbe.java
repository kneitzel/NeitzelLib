package de.neitzel.lib.nativecheck.persistence;

import com.google.gson.Gson;
import de.neitzel.gson.adapter.ExcludeFieldsAdapter;
import de.neitzel.gson.config.JsonConfiguration;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;

/** Performs one configuration or grid persistence operation per process. */
public final class PersistenceProbe {
    /** Prevents construction of the command-line entry point. */
    private PersistenceProbe() {}

    /**
     * Runs the selected operation against an explicit data directory.
     *
     * @param args operation, data directory and any operation-specific arguments
     * @throws IOException if a store cannot be read or written
     */
    public static void main(String[] args) throws IOException {
        var home = Path.of(args[1]).toAbsolutePath();
        switch (args[0]) {
            case "config-write" -> writeConfiguration(home);
            case "config-read" -> readConfiguration(home);
            default -> GridPersistence.run(home, args);
        }
    }

    /**
     * Configures the application's reflective settings adapter.
     *
     * @param home explicit parent directory for the application's configuration
     * @return configuration with the preferences adapter registered
     */
    private static JsonConfiguration configuration(Path home) {
        return new JsonConfiguration.JsonConfigurationBuilder()
                .appName("qualifier")
                .homeDir(home.toString())
                .addGsonAdapter(
                        Preferences.class,
                        new ExcludeFieldsAdapter<>(Preferences.class, Set.of("session"), new Gson()))
                .build();
    }

    /**
     * Writes preferences with a non-default session value.
     *
     * @param home explicit parent directory for the application's configuration
     * @throws IOException if the configuration cannot be written
     */
    private static void writeConfiguration(Path home) throws IOException {
        var config = configuration(home);
        var preferences = new Preferences();
        preferences.locale = "de-DE";
        preferences.density = 7;
        preferences.session = "volatile-session";
        config.set("preferences", preferences);
        config.save();
        System.out.println("config-written");
    }

    /**
     * Verifies persisted values and the default for the omitted field.
     *
     * @param home explicit parent directory for the application's configuration
     * @throws IOException if the configuration cannot be read
     */
    private static void readConfiguration(Path home) throws IOException {
        var config = configuration(home);
        config.load();
        var preferences = config.get("preferences", Preferences.class);
        if (preferences == null
                || !"de-DE".equals(preferences.locale)
                || preferences.density != 7
                || !"fresh-session".equals(preferences.session)) {
            throw new IllegalStateException("Configuration values did not survive the round trip");
        }
        System.out.println("config-read");
    }

    /** Settings shared with other preference types in the application. */
    static class BasePreferences {
        /** Locale persisted through the declaring superclass. */
        String locale = "en-GB";

        /** Creates the shared preferences with the default locale. */
        BasePreferences() {}
    }

    /** Application-specific persisted preferences and one transient setting. */
    static final class Preferences extends BasePreferences {
        /** Display density persisted with the inherited locale. */
        private int density = 1;
        /** Session label removed by the exclusion adapter when saving. */
        private String session = "fresh-session";

        /** Creates preferences with the default values restored by Gson. */
        Preferences() {}
    }
}
