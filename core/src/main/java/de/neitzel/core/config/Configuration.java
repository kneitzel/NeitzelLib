package de.neitzel.core.config;

import org.jspecify.annotations.Nullable;

import de.neitzel.core.io.FileUtils;
import de.neitzel.core.util.Strings;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.nio.charset.Charset;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Properties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Provides a utility class for managing configuration properties in an
 * application. This class allows loading properties from files, accessing
 * values with various types including environment variable substitution,
 * and updating properties.
 */
@RequiredArgsConstructor
@Slf4j
public class Configuration {

    /**
     * A {@link Properties} object that stores a set of key-value pairs.
     * This variable can be used to manage configuration settings or other
     * collections of properties within the application.
     * <p>
     * It provides methods to load, retrieve, and modify properties
     * as necessary for the application's requirements.
     */
    private final Properties properties;

    /**
     * Constructs a new Configuration instance with default properties.
     * This constructor initializes the Configuration object using an
     * empty set of {@code Properties}.
     */
    public Configuration() {
        this(new Properties());
    }

    /**
     * Retrieves a boolean property value associated with the specified key. If the key does not exist in the properties,
     * the provided default value is returned. The method also supports interpreting specific string values as true.
     *
     * @param key          the key used to retrieve the boolean property
     * @param defaultValue the default value returned if the key is not found in the properties
     * @return the boolean value associated with the key, or the defaultValue if the key does not exist
     */
    protected boolean getBooleanProperty(final String key, final boolean defaultValue) {
        if (!properties.containsKey(key)) return defaultValue;
        return "ja".equalsIgnoreCase(getStringProperty(key, defaultValue ? "ja" : "nein")) || properties.getProperty(key).equalsIgnoreCase("true");
    }

    /**
     * Retrieves the value of the specified property as a trimmed string.
     * If the property is not found, the default value is returned.
     *
     * @param key          the key of the property to retrieve
     * @param defaultValue the default value to return if the property is not found
     * @return the trimmed string value of the property, or the default value if the property is not found
     */
    protected @Nullable String getStringProperty(final String key, final @Nullable String defaultValue) {
        if (!properties.containsKey(key)) return defaultValue;
        return properties.getProperty(key).trim();
    }

    /**
     * Retrieves a string property value associated with the specified key, applies
     * environment variable expansion on the value, and returns the processed result.
     *
     * @param key          the key identifying the property to retrieve.
     * @param defaultValue the default value to use if the property is not found.
     * @return the processed property value with expanded environment variables, or
     * the defaultValue if the property is not found.
     */
    protected @Nullable String getStringPropertyWithEnv(final String key, final @Nullable String defaultValue) {
        String result = getStringProperty(key, defaultValue);
        return Strings.expandEnvironmentVariables(result);
    }

    /**
     * Retrieves the string value of a configuration property identified by the given key,
     * removes surrounding quotes if present, and expands any environment variables found
     * within the string. If the property is not found, a default value is used.
     *
     * @param key          the key identifying the configuration property
     * @param defaultValue the default value to use if the property is not found
     * @return the processed string property with quotes removed and environment variables expanded
     */
    protected String getStringPropertyWithoutQuotesWithEnv(final String key, final String defaultValue) {
        String result = getStringPropertyWithoutQuotes(key, defaultValue);
        return java.util.Objects.requireNonNull(Strings.expandEnvironmentVariables(result));
    }

    /**
     * Retrieves the value of a string property associated with the specified key,
     * removes any surrounding quotes from the value, and returns the resultant string.
     *
     * @param key          the key associated with the desired property
     * @param defaultValue the default value to return if the property is not found or is null
     * @return the string property without surrounding quotes, or the defaultValue if the property is not found
     */
    protected String getStringPropertyWithoutQuotes(final String key, final String defaultValue) {
        return Strings.removeQuotes(java.util.Objects.requireNonNull(getStringProperty(key, defaultValue)));
    }

    /**
     * Parses a stored integer. An empty value, including one written by
     * {@link #setIntegerProperty(String, Integer)}, represents {@code null}.
     *
     * @param key property to read
     * @param defaultValue value returned when the key is absent
     * @return the parsed integer, {@code null} for an empty value, or the default for an absent key
     * @throws NumberFormatException if a nonempty value cannot be parsed as an integer
     */
    protected @Nullable Integer getIntegerProperty(final String key, final @Nullable Integer defaultValue) {
        if (!properties.containsKey(key)) return defaultValue;
        String value = properties.getProperty(key);
        return Strings.isNullOrEmpty(value) ? null : Integer.parseInt(value);
    }

    /**
     * Sets an integer property in the properties object. If the provided value is null,
     * an empty string will be stored as the property's value.
     *
     * @param key   the key under which the property will be stored
     * @param value the integer value to be stored; if null, an empty string will be used
     */
    protected void setIntegerProperty(final String key, final @Nullable Integer value) {
        if (value == null) {
            properties.setProperty(key, "");
        } else {
            properties.setProperty(key, "" + value);
        }
    }

    /**
     * Parses a stored date using the pattern's default resolver behavior.
     * An empty value, including one written by {@link #setLocalDateProperty(String, LocalDate, String)},
     * represents {@code null}.
     *
     * @param key property to read
     * @param defaultValue value returned when the key is absent
     * @param formatString pattern used to parse nonempty values
     * @return the parsed date, {@code null} for an empty value, or the default for an absent key
     * @throws DateTimeParseException if a nonempty value cannot be resolved to a date
     * @throws IllegalArgumentException if the format pattern used for parsing is invalid
     */
    protected @Nullable LocalDate getLocalDateProperty(final String key, final @Nullable LocalDate defaultValue, final String formatString) {
        if (!properties.containsKey(key)) return defaultValue;

        String value = properties.getProperty(key);
        if (value == null || value.isEmpty()) return null;
        return LocalDate.parse(value, DateTimeFormatter.ofPattern(formatString));
    }

    /**
     * Sets a property with the given key and a formatted LocalDate value.
     * If the provided value is null, the property will be set to an empty string.
     *
     * @param key          the key of the property to set
     * @param value        the LocalDate value to format and set as the property value
     * @param formatString the pattern string used to format the LocalDate value
     */
    protected void setLocalDateProperty(final String key, final @Nullable LocalDate value, final String formatString) {
        if (value == null) {
            setProperty(key, "");
        } else {
            setProperty(key, value.format(DateTimeFormatter.ofPattern(formatString)));
        }
    }

    /**
     * Sets a property with the specified key to the given value. If the value is null,
     * it defaults to an empty string. Logs the operation and updates the property.
     *
     * @param key   the key of the property to be set
     * @param value the value to be associated with the specified key; defaults to an empty string if null
     */
    public void setProperty(final String key, final @Nullable String value) {
        String newValue = value == null ? "" : value;
        log.info("Setting a new value for '" + key + "': '" + newValue + "'");
        properties.setProperty(key, newValue);
    }

    /**
     * Loads a properties file with UTF-8 detection and the JVM's default charset as a fallback.
     *
     * @param fileName the name of the file to be loaded
     */
    public void load(final String fileName) {
        load(fileName, Charset.defaultCharset().name(), true);
    }

    /**
     * Loads the configuration from the supplied path, resolving relative paths from the working
     * directory first. If a relative path is missing, tries it beside this library's artifact
     * when the class loader provides a local file location.
     * Uses the charset selection rules of
     * {@link FileUtils#createUniversalFileReader(File, String, boolean)}.
     * Logs I/O failures, including malformed input after a UTF-8 byte order mark when detection is enabled.
     *
     * @param fileName   the name of the configuration file to be loaded
     * @param encoding charset used when UTF-8 detection is disabled or falls back
     * @param acceptUTF8 whether to detect UTF-8 before choosing a charset
     */
    public void load(final String fileName, final String encoding, final boolean acceptUTF8) {
        log.info("Reading Config: " + fileName + " with encoding: " + encoding + "accepting UTF-8: " + acceptUTF8);
        File configFile = new File(fileName);

        if (!configFile.isAbsolute() && !configFile.exists()) {
            File artifactDirectory = artifactDirectory();
            if (artifactDirectory != null) {
                configFile = new File(artifactDirectory, fileName);
            }
        }

        // Read the configuration file if it exists.
        if (configFile.exists()) {
            log.info("Reading Configuration file. " + configFile.getAbsolutePath());
            try (InputStreamReader reader = FileUtils.createUniversalFileReader(configFile, encoding, acceptUTF8)) {
                log.info("Reading the configuration with encoding: " + reader.getEncoding());
                properties.load(reader);
            } catch (FileNotFoundException fnfe) {
                log.error("Configuration file: " + fileName + " not found!", fnfe);
            } catch (IOException ioe) {
                log.error("Cannot read config file.", ioe);
            }
        } else {
            log.error("Unable to load config file! Last try: " + configFile.getAbsolutePath());
        }
    }

    /**
     * Resolves the parent of the location from which this library class was loaded.
     *
     * @return the local artifact's parent directory, or null without a usable file location
     */
    private static @Nullable File artifactDirectory() {
        var source = Configuration.class.getProtectionDomain().getCodeSource();
        if (source == null || source.getLocation() == null) return null;
        try {
            return new File(source.getLocation().toURI()).getParentFile();
        } catch (URISyntaxException | IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * Merges the properties from the provided configuration into the current configuration.
     *
     * @param config the Configuration object whose properties will be merged into this instance
     */
    public void merge(final Configuration config) {
        for (Map.Entry<Object, Object> entry : config.properties.entrySet()) {
            properties.put(entry.getKey(), entry.getValue());
        }
    }

    /**
     * Removes the specified key-value pair from the properties map if the key exists.
     *
     * @param key the key to be removed from the properties map
     */
    public void remove(final String key) {
        if (properties.containsKey(key)) properties.remove(key);
    }
}

