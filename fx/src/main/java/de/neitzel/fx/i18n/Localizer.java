package de.neitzel.fx.i18n;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;

import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Application-wide language selection and ordered property catalog sources. */
public final class Localizer {
    /**
     * Locates a message catalog relative to its anchor class and package root.
     *
     * @param anchor reference point used for lookup or placement
     * @param name base name of the message catalog
     * @param packageRoot root package used to locate related message catalogs
     */
    public record Catalog(Class<?> anchor, String name, String packageRoot) {
        /**
         * Initializes {@code Catalog} for {@code Localizer}.
         *
         * @param anchor reference point used for lookup or placement
         * @param name base name of the message catalog
         * @param packageRoot root package used to locate related message catalogs
         */
        public Catalog {
            Objects.requireNonNull(anchor);
            Objects.requireNonNull(packageRoot);
            if (!name.matches("[\\w.-]+")) throw new IllegalArgumentException("Invalid catalog name: " + name);
        }

        /**
         * Initializes {@code Catalog} for {@code Localizer}.
         *
         * @param anchor reference point used for lookup or placement
         * @param name base name of the message catalog
         */
        public Catalog(Class<?> anchor, String name) {
            this(anchor, name, anchor.getPackageName());
        }
    }

    /**
     * Identifies related resource catalogs used during message lookup.
     *
     * @param anchor reference point used for lookup or placement
     * @param path location or hierarchy used to identify the target
     * @param siblingOf resource URL used to find sibling language catalogs
     */
    record Family(Class<?> anchor, String path, URL siblingOf) {}
    /**
     * Identifies a missing message by view context, locale and key.
     *
     * @param context context in which the operation resolves its inputs
     * @param locale language and region used for message lookup
     * @param key message key absent from the active catalogs
     */
    private record Missing(List<Family> context, Locale locale, String key) {}
    /** Whether the condition matches absent column values. */
    private final Set<Missing> missing = ConcurrentHashMap.newKeySet();
    /**
     * Exposes language and region used for message lookup for JavaFX observation and binding.
     * The read-only property notifies listeners on the thread calling {@link #setLocale}; use the JavaFX thread when controls observe it.
     */
    private final ReadOnlyObjectWrapper<Locale> locale;
    /** Value used when the preferred choice is unavailable. */
    final Locale fallback;
    /** Message catalogs registered for lookup by the localizer. */
    private final List<Catalog> catalogs;

    /**
     * Creates the localizer with starting value before interaction or restore, value used when the preferred choice is unavailable.
     *
     * @param initial starting value before interaction or restore
     * @param fallback value used when the preferred choice is unavailable
     * @param application application associated with the operation
     * @param libraries additional catalogs to include in the fallback chain
     */
    public Localizer(Locale initial, Locale fallback, Catalog application, Catalog... libraries) {
        this.locale = new ReadOnlyObjectWrapper<>(initial == null ? Locale.getDefault(Locale.Category.DISPLAY) : initial);
        this.fallback = Objects.requireNonNull(fallback);
        var sources = new ArrayList<Catalog>();
        sources.add(Objects.requireNonNull(application));
        sources.addAll(List.of(libraries));
        this.catalogs = List.copyOf(sources);
    }

    /**
     * Reads language and region used for message lookup.
     *
     * @return language and region used for message lookup
     */
    public Locale getLocale() { return locale.get(); }
    public ReadOnlyObjectProperty<Locale> localeProperty() { return locale.getReadOnlyProperty(); }

    /** Set on the JavaFX thread when controls observe this property.
     * @param value locale to use for subsequent message lookups
     */
    public void setLocale(Locale value) {
        if (!getLocale().equals(Objects.requireNonNull(value))) locale.set(value);
    }

    /**
     * Resolves message catalogs relative to the defining class.
     *
     * @param type kind of value expected by the caller
     * @return message catalogs relative to the defining class
     */
    public Messages forClass(Class<?> type) { return forView(null, type); }

    /**
     * Resolves message catalogs for a view and its package hierarchy.
     *
     * @param fxml resource describing the view to load
     * @param controller controller receiving the interaction or owning the target surface
     * @return message catalogs for a view and its package hierarchy
     */
    public Messages forView(URL fxml, Class<?> controller) {
        var families = new LinkedHashSet<Family>();
        Class<?> anchor = controller == null ? catalogs.getFirst().anchor() : controller;
        if (fxml != null) {
            String path = fxml.getPath();
            String file = path.substring(path.lastIndexOf('/') + 1);
            families.add(new Family(anchor, file.replaceFirst("\\.fxml$", ""), fxml));
        }
        if (controller != null) families.add(new Family(controller, controller.getSimpleName(), null));
        String pkg = anchor.getPackageName();
        String root = catalogs.stream().map(Catalog::packageRoot)
                .filter(p -> pkg.equals(p) || pkg.startsWith(p + "."))
                .max(java.util.Comparator.comparingInt(String::length)).orElse(pkg);
        if (fxml != null) {
            String directory = fxml.getPath().substring(0, fxml.getPath().lastIndexOf('/') + 1);
            catalogs.stream().filter(c -> !c.packageRoot().isEmpty()
                            && directory.contains("/" + c.packageRoot().replace('.', '/') + "/"))
                    .max(java.util.Comparator.comparingInt(c -> c.packageRoot().length()))
                    .ifPresent(source -> {
                        String prefix = "/" + source.packageRoot().replace('.', '/') + "/";
                        String path = directory.substring(directory.lastIndexOf(prefix), directory.length() - 1);
                        addPackages(families, source.anchor(), path, source.packageRoot());
                    });
        }
        addPackages(families, anchor, "/" + pkg.replace('.', '/'), root);
        for (Catalog catalog : catalogs) families.add(new Family(catalog.anchor(), "/" + catalog.name(), null));
        return new Messages(this, List.copyOf(families));
    }

    /**
     * Registers further package catalogs for message lookup.
     *
     * @param result outcome produced by the operation
     * @param anchor reference point used for lookup or placement
     * @param path location or hierarchy used to identify the target
     * @param root top-level object from which traversal begins
     */
    private static void addPackages(Set<Family> result, Class<?> anchor, String path, String root) {
        String boundary = "/" + root.replace('.', '/');
        while (path.length() > 1) {
            result.add(new Family(anchor, path + "/Messages", null));
            if (path.equals(boundary)) break;
            path = path.substring(0, path.lastIndexOf('/'));
        }
    }

    /**
     * Reports a missing translation in its view and locale context.
     *
     * @param context context in which the operation resolves its inputs
     * @param language locale or language metadata used for resource lookup
     * @param key message key absent from the active catalogs
     */
    void reportMissing(List<Family> context, Locale language, String key) {
        if (missing.add(new Missing(context, language, key))) {
            System.getLogger(Localizer.class.getName()).log(System.Logger.Level.WARNING,
                    "Missing translation {0} for {1} in {2}", key, language, context);
        }
    }
}
