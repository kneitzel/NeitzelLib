package de.neitzel.log4j;

import org.apache.log4j.Logger;
import org.apache.log4j.PropertyConfigurator;
import org.apache.log4j.helpers.LogLog;

import java.io.File;
import java.net.URISyntaxException;

/**
 * Utility class for managing Log4j configurations. Provides methods to set up
 * Log4j configurations from default files, resources, or command line arguments.
 */
@SuppressWarnings("unused")
public class Log4jUtils {

    /** Log4j configuration diagnostics. */
    private static final Logger log = Logger.getLogger(Log4jUtils.class);


    /**
     * The default path to the Log4j configuration file.
     * This variable is used to specify the local file path for the Log4j configuration
     * when no custom configuration is provided.
     */
    public static final String DEFAULT_LOG4J_LOGFILE = "./log4j.properties";

    /**
     * The default fallback resource supplied by the consuming application on its classpath.
     */
    public static final String DEFAULT_LOG4J_RESOURCE = "/log4j.default.properties";

    /**
     * Default constructor only
     */
    public Log4jUtils() {
        // default constructor only
    }

    /**
     * Configures Log4j using default configuration settings.
     * This method leverages a default configuration file path and a default resource path
     * to set up Log4j logging if a configuration file is not already specified via
     * a system property. If a valid configuration file or resource is found, it will be applied.
     * <p>
     * Delegates to the overloaded {@code setLog4jConfiguration(String log4jConfigFile, String defaultResource)}
     * method using predefined defaults.
     */
    public static void setLog4jConfiguration() {
        setLog4jConfiguration(DEFAULT_LOG4J_LOGFILE, DEFAULT_LOG4J_RESOURCE);
    }

    /**
     * Leaves Log4j to handle an explicitly set {@code log4j.configuration} system property.
     * Otherwise tries the supplied path, a relative file beside this library, and finally the
     * consumer resource. If all are unavailable, logs a warning and leaves the configuration alone.
     *
     * @param log4jConfigFile the path to the Log4j configuration file to be used.
     * @param defaultResource the fallback resource to be used as the configuration if the file
     *                        is not found.
     */
    public static void setLog4jConfiguration(final String log4jConfigFile, final String defaultResource) {
        if (isLog4jConfigFileSet()) return;

        var configFile = new File(log4jConfigFile);
        if (configFile.exists()) {
            PropertyConfigurator.configure(log4jConfigFile);
            return;
        }

        String fileAtJar = configFile.isAbsolute() ? null : getLog4jLogfileAtJar(log4jConfigFile);
        if (fileAtJar != null && new File(fileAtJar).exists()) {
            log.info("Using Log4j configuration beside its library: " + fileAtJar);
            PropertyConfigurator.configure(fileAtJar);
            return;
        }

        var resource = Log4jUtils.class.getResource(defaultResource);
        if (resource == null) {
            LogLog.warn("Log4j configuration not found: " + log4jConfigFile
                    + "; consumer fallback resource not found: " + defaultResource);
            return;
        }
        PropertyConfigurator.configure(resource);
    }

    /**
     * Checks if the system property "log4j.configuration" is set.
     *
     * @return true if the "log4j.configuration" property is defined, false otherwise.
     */
    public static boolean isLog4jConfigFileSet() {
        return System.getProperty("log4j.configuration") != null;
    }

    /**
     * Constructs the absolute path to the specified Log4j configuration file located
     * beside the artifact from which this library class was loaded.
     *
     * @param log4jConfigFile The name of the Log4j configuration file.
     * @return The neighboring path, or null without a usable local file location.
     */
    public static String getLog4jLogfileAtJar(final String log4jConfigFile) {
        var source = Log4jUtils.class.getProtectionDomain().getCodeSource();
        if (source == null || source.getLocation() == null) return null;
        try {
            File artifactDirectory = new File(source.getLocation().toURI()).getParentFile();
            return artifactDirectory == null ? null : new File(artifactDirectory, log4jConfigFile).getPath();
        } catch (URISyntaxException | IllegalArgumentException ex) {
            return null;
        }
    }
}
