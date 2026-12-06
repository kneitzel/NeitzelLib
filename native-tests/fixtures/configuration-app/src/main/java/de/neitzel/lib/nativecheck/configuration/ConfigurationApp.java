package de.neitzel.lib.nativecheck.configuration;

import de.neitzel.core.config.Configuration;
import de.neitzel.core.sql.Query;
import de.neitzel.core.util.RegionalizationMessage;
import de.neitzel.log4j.Log4jUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import org.apache.log4j.LogManager;
import org.apache.log4j.Logger;

/** Consumer process for packaged configuration, logging and application resources. */
public final class ConfigurationApp {

    /** This application is launched through its entry point. */
    private ConfigurationApp() {
    }

    /**
     * Runs a fresh configuration, logging or resource lookup.
     * @param args command followed by its file or resource names
     * @throws IOException if a selected application resource cannot be read
     */
    public static void main(String[] args) throws IOException {
        switch (args[0]) {
            case "config" -> readConfiguration(args[1]);
            case "log" -> writeLog(args[1], args[2]);
            case "log-default" -> {
                Log4jUtils.setLog4jConfiguration();
                emit();
            }
            case "resources" -> readResources(args[1], args[2], args[3]);
            default -> throw new IllegalArgumentException("Unknown command: " + args[0]);
        }
    }

    /**
     * Reports the value retained or replaced by the configuration loader.
     * @param filename absolute or working-directory-relative configuration name
     */
    private static void readConfiguration(String filename) {
        var values = new Properties();
        values.setProperty("source", "initial");
        new Configuration(values).load(filename);
        System.out.println("source=" + values.getProperty("source"));
    }

    /**
     * Configures the application-provided file appender and emits a marker.
     * @param filename working-directory-relative or explicit Log4j file
     * @param resource consumer-owned fallback resource name
     */
    private static void writeLog(String filename, String resource) {
        Log4jUtils.setLog4jConfiguration(filename, resource);
        emit();
    }

    /** Writes the marker and closes any configured appenders. */
    private static void emit() {
        Logger.getLogger(ConfigurationApp.class).info("configuration probe");
        LogManager.shutdown();
    }

    /**
     * Loads consumer-named SQL, a translated bundle and a separate plain-text resource.
     * @param sql absolute classpath resource path accepted by Query
     * @param bundle resource bundle base name selected by the application
     * @param note classpath location of the note
     * @throws IOException if the note cannot be read
     */
    private static void readResources(String sql, String bundle, String note) throws IOException {
        new Query<Void>(null).setQueryResource(sql);
        System.out.println("sql=" + text(sql));
        System.out.println("bundle=" + new RegionalizationMessage(bundle, Locale.GERMAN).getMessage("greeting"));
        System.out.println("note=" + text(note));
    }

    /**
     * Reads a small UTF-8 application resource.
     * @param path absolute classpath resource name
     * @return the resource's trimmed contents
     * @throws IOException if the resource cannot be read
     */
    private static String text(String path) throws IOException {
        try (var stream = Objects.requireNonNull(ConfigurationApp.class.getResourceAsStream(path), path)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
    }
}
