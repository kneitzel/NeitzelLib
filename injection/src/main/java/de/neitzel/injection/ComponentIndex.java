package de.neitzel.injection;

import jakarta.inject.Named;
import jakarta.inject.Singleton;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeMap;

/** Reads the component list contributed by each application module. */
final class ComponentIndex {

    /** Classpath resource shared by all contributing modules. */
    static final String RESOURCE = "META-INF/neitzel-injection/components";

    /** Prevents construction of this resource reader. */
    private ComponentIndex() {}

    /** Reads and merges component indices without scanning packages or initializing components.
     * @param loader loader for both the index contributions and the named classes
     * @return the distinct candidate types
     * @throws IllegalArgumentException if a contributed class cannot be loaded
     * @throws IllegalStateException if the loader has no component index
     * @throws UncheckedIOException if an index cannot be read
     */
    static Set<Class<?>> read(ClassLoader loader) {
        var index = new TreeMap<String, URL>();
        try {
            var resources = loader.getResources(RESOURCE);
            if (!resources.hasMoreElements()) {
                throw new IllegalStateException("No component index found at " + RESOURCE);
            }
            while (resources.hasMoreElements()) {
                URL source = resources.nextElement();
                try (var reader = new BufferedReader(new InputStreamReader(source.openStream(), StandardCharsets.UTF_8))) {
                    for (String line; (line = reader.readLine()) != null; ) {
                        if (!line.isBlank()) index.putIfAbsent(line.strip(), source);
                    }
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read component indices " + RESOURCE, failure);
        }
        Set<Class<?>> candidates = new HashSet<>();
        index.forEach((name, source) -> {
            try {
                Class<?> type = Class.forName(name, false, loader);
                if (!isCandidate(type)) {
                    throw new IllegalArgumentException("Indexed component must be a concrete @Singleton or @Named: "
                            + name + " from " + source);
                }
                candidates.add(type);
            } catch (ClassNotFoundException | LinkageError failure) {
                throw new IllegalArgumentException("Cannot load indexed component " + name + " from " + source, failure);
            }
        });
        return candidates;
    }

    /** Determines whether a type can be recorded in a component index.
     * @param type compiled type considered for indexing
     * @return whether the class is concrete and carries a component marker
     */
    static boolean isCandidate(Class<?> type) {
        return !Modifier.isAbstract(type.getModifiers()) && !type.isEnum()
                && (type.isAnnotationPresent(Singleton.class) || type.isAnnotationPresent(Named.class));
    }
}
