package de.neitzel.fx.injection;

import de.neitzel.fx.view.ViewDependencies;
import de.neitzel.fx.view.ViewObject;
import de.neitzel.injection.ApplicationContext;
import de.neitzel.injection.MissingComponentException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Connects managed FX Views to an application-owned Neitzel injection context.
 * @param context context in which the operation resolves its inputs
 * @param components component types to expose through dependency resolution
 */
public record NeitzelViewDependencies(ApplicationContext context, Set<Class<?>> components)
        implements ViewDependencies {

    /** Creates an adapter with the concrete classes used as FXML Components and rows.
     * @param context context in which the operation resolves its inputs
     * @param components component types to expose through dependency resolution
     */
    public NeitzelViewDependencies {
        Objects.requireNonNull(context, "Application context");
        components = Set.copyOf(components);
    }

    /** {@inheritDoc} */
    @Override
    public boolean isComponent(Class<?> type) {
        return components.contains(type);
    }

    /** {@inheritDoc} */
    @Override
    public <T> Optional<T> findService(Class<T> type) {
        try {
            return Optional.of(context.getComponent(type));
        } catch (MissingComponentException missing) {
            if (missing.getComponentType() == type) return Optional.empty();
            throw missing;
        }
    }

    /** {@inheritDoc} */
    @Override
    public <T> ViewObject<T> createViewObject(Class<T> type) {
        T instance = context.createComponent(type);
        return new ViewObject<>(instance, () -> release(instance));
    }

    /**
     * Releases a dependency resolved for a JavaFX view through its container.
     *
     * @param instance object supplying the requested member or service
     */
    private static void release(Object instance) {
        if (instance instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (RuntimeException failure) {
                throw failure;
            } catch (Exception failure) {
                throw new IllegalStateException("Could not close " + instance.getClass().getName(), failure);
            }
        }
    }
}
