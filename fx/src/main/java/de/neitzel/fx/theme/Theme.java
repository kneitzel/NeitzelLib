package de.neitzel.fx.theme;

import java.util.*;

/** A named CSS bundle. Themes contain presentation only; applications own preference storage.
 * @param id identifier used to look up this entry
 * @param stylesheets stylesheet URLs applied to a themed surface
 */
public record Theme(String id, List<String> stylesheets) {
    /**
     * Creates the theme with identifier used to look up this entry, stylesheet URLs applied to a themed surface.
     *
     * @param id identifier used to look up this entry
     * @param stylesheets stylesheet URLs applied to a themed surface
     */
    public Theme {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Missing theme ID");
        stylesheets = List.copyOf(stylesheets);
        if (stylesheets.isEmpty()) throw new IllegalArgumentException("Missing theme stylesheets");
    }

    /**
     * Loads the bundled light theme descriptor.
     *
     * @return the bundled light theme descriptor
     */
    public static Theme light() {
        return bundled("light");
    }

    /**
     * Loads the bundled dark theme descriptor.
     *
     * @return the bundled dark theme descriptor
     */
    public static Theme dark() {
        return bundled("dark");
    }

    /**
     * Loads the bundled high-contrast theme descriptor.
     *
     * @return the bundled high-contrast theme descriptor
     */
    public static Theme highContrast() {
        return bundled("high-contrast");
    }

    /**
     * Creates a theme descriptor for a packaged stylesheet.
     *
     * @param id identifier used to look up this entry
     * @return a theme descriptor for a packaged stylesheet
     */
    private static Theme bundled(String id) {
        return new Theme(id, List.of(resource("theme-base.css"), resource(id + ".css")));
    }

    /**
     * Resolves a bundled theme stylesheet from the classpath.
     *
     * @param name name of the bundled theme resource
     * @return a bundled theme stylesheet from the classpath
     */
    private static String resource(String name) {
        String path = "/de/neitzel/fx/theme/" + name;
        return Objects.requireNonNull(
                        Theme.class.getResource(path), "Missing bundled theme: " + path)
                .toExternalForm();
    }
}
