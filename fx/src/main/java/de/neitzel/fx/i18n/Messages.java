package de.neitzel.fx.i18n;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.Set;

/** A live ResourceBundle for FXML, controller injection and immediate Java lookups. */
public final class Messages extends ResourceBundle {
    /** Localization rules used to resolve message formatting or lookup. */
    private static final Control RULES = Control.getControl(Control.FORMAT_PROPERTIES);
    /** Context tracking the active locale and its resources. */
    private final Localizer localizer;
    /** Ordered resource families consulted for message lookup. */
    private final List<Localizer.Family> families;
    /** Setup and revision obtained by the preceding read. */
    private Locale loaded;
    /** Resolved message text indexed by resource key. */
    private Map<String,String> entries;

    /**
     * Creates the messages with context tracking the active locale and its resources, ordered resource families consulted for message lookup.
     *
     * @param localizer context tracking the active locale and its resources
     * @param families ordered resource families consulted for message lookup
     */
    Messages(Localizer localizer, List<Localizer.Family> families) {
        this.localizer = localizer;
        this.families = families;
    }

    /** Opt-in live label for JavaFX property binding.
     * @param key message key in the applicable localization catalog
     * @return binding reevaluated when the active locale changes
     */
    public javafx.beans.value.ObservableValue<String> observable(String key) {
        return localizer.localeProperty().map(locale -> text(key));
    }

    /**
     * Resolves the localized text associated with a message key.
     *
     * @param key message key in the applicable localization catalog
     * @param arguments values interpolated into the message format
     * @return the localized text associated with a message key
     */
    public String text(String key, Object... arguments) {
        String pattern = getString(key);
        return arguments.length == 0 ? pattern : new MessageFormat(pattern, getLocale()).format(arguments);
    }

    /**
     * Exposes context tracking the active locale and its resources.
     *
     * @return context tracking the active locale and its resources
     */
    public Localizer localizer() { return localizer; }
    /** {@inheritDoc} */
    @Override public Locale getLocale() { return localizer.getLocale(); }

    /** {@inheritDoc} */
    @Override protected Object handleGetObject(String key) {
        String value = values().get(Objects.requireNonNull(key));
        if (value != null) return value;
        localizer.reportMissing(families, getLocale(), key);
        return "⟦" + key + "⟧";
    }

    /**
     * Accepts every non-null key so FXMLLoader can display the visible fallback for a missing message.
     * @param key message key requested by the loader
     * @return true, including for keys absent from the current locale
     * @throws NullPointerException if the key is null
     */
    @Override public boolean containsKey(String key) { Objects.requireNonNull(key); return true; }
    /**
     * Checks whether the catalog contains the requested key.
     *
     * @param key message key in the applicable localization catalog
     * @return whether the catalog contains the requested key
     */
    public boolean defines(String key) { return values().containsKey(key); }
    /** {@inheritDoc} */
    @Override public Enumeration<String> getKeys() { return Collections.enumeration(values().keySet()); }
    /** {@inheritDoc} */
    @Override protected Set<String> handleKeySet() { return values().keySet(); }

    /**
     * Reads the message values available for the requested locale.
     *
     * @return the message values available for the requested locale
     */
    private synchronized Map<String,String> values() {
        Locale current = getLocale();
        if (current.equals(loaded)) return entries;
        var languages = new LinkedHashSet<>(RULES.getCandidateLocales("", current));
        languages.addAll(RULES.getCandidateLocales("", localizer.fallback));
        languages.remove(Locale.ROOT);
        languages.add(Locale.ROOT);
        var result = new HashMap<String,String>();
        for (Locale language : languages) {
            for (var family : families) read(family, language, result);
        }
        entries = Map.copyOf(result);
        loaded = current;
        return entries;
    }

    /**
     * Loads catalog values from the resource identified by the caller.
     *
     * @param family resource family from which locale variants are loaded
     * @param locale language and region used for message lookup
     * @param result outcome produced by the operation
     */
    private static void read(Localizer.Family family, Locale locale, Map<String,String> result) {
        String file = RULES.toBundleName(family.path(), locale) + ".properties";
        try {
            var url = family.siblingOf() == null ? family.anchor().getResource(file)
                    : new java.net.URL(family.siblingOf(), file);
            if (url == null) return;
            try (var reader = new InputStreamReader(url.openStream(), StandardCharsets.UTF_8)) {
                var properties = new Properties();
                properties.load(reader);
                for (var key : properties.stringPropertyNames()) result.putIfAbsent(key, properties.getProperty(key));
            }
        } catch (FileNotFoundException missingSibling) {
            // A locale or layer may have no properties file.
        } catch (IOException problem) {
            throw new UncheckedIOException("Cannot read catalog " + file, problem);
        }
    }
}
