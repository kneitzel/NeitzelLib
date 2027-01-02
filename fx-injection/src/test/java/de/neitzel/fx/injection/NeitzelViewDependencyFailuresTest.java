package de.neitzel.fx.injection;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.injection.ApplicationContext;
import de.neitzel.injection.MissingComponentException;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Checks adapter errors through the actual injection container. */
final class NeitzelViewDependencyFailuresTest {

    /** Creates the test suite. */
    NeitzelViewDependencyFailuresTest() {
    }

    /** Differentiates an absent service from one whose required dependency is absent. */
    @Test
    void preservesAnUnresolvedNestedDependency() {
        var unresolved = new MissingComponentException(Missing.class);
        var context = new ApplicationContext(NeitzelViewDependencyFailuresTest.class) {
            /** {@inheritDoc} */
            @Override
            public <T> T getComponent(Class<? extends T> type) {
                if (type == Service.class) throw unresolved;
                return super.getComponent(type);
            }
        };
        var dependencies = new NeitzelViewDependencies(context, Set.of());
        assertTrue(dependencies.findService(Missing.class).isEmpty());
        assertSame(unresolved, assertThrows(MissingComponentException.class, () -> dependencies.findService(Service.class)));
    }

    /** Preserves failures from closing a managed view. */
    @Tag("BRIDGE-02")
    @Test
    void reportsCheckedAndUncheckedCloseFailures() {
        var context = new ApplicationContext(NeitzelViewDependencyFailuresTest.class);
        var dependencies = new NeitzelViewDependencies(context, Set.of(ClosingView.class));
        var view = dependencies.createViewObject(ClosingView.class);
        var checked = new IOException("checked close failed");
        view.instance().failure = checked;
        assertSame(checked, assertThrows(IllegalStateException.class, view.release()::run).getCause());

        var unchecked = new IllegalArgumentException("unchecked close failed");
        var second = dependencies.createViewObject(ClosingView.class);
        second.instance().failure = unchecked;
        assertSame(unchecked, assertThrows(IllegalArgumentException.class, second.release()::run));
    }

    /** Type supplied by no registered component. */
    interface Missing {
    }

    /** Service whose provider reports a nested lookup failure. */
    interface Service {
    }

    /** View object whose resource release can fail. */
    @Singleton
    public static final class ClosingView implements AutoCloseable {

        /** Failure emitted by the fixture when closed. */
        private Exception failure;

        /** Creates a view fixture. */
        public ClosingView() {
        }

        /** {@inheritDoc} */
        @Override
        public void close() throws Exception {
            throw failure;
        }
    }

    /** Distinguishes absence from a constructor dependency failure using the real container. */
    @Tag("BRIDGE-03")
    @Test
    void propagatesAMissingDependencyFromTheContainer() {
        var context = new ApplicationContext(NeitzelViewDependencyFailuresTest.class);
        var dependencies = new NeitzelViewDependencies(context, Set.of());

        assertTrue(dependencies.findService(Missing.class).isEmpty());
        var failure = assertThrows(RuntimeException.class, () -> dependencies.findService(NeedsMissing.class));
        var constructor = assertInstanceOf(InvocationTargetException.class, failure.getCause());
        var cause = assertInstanceOf(MissingComponentException.class, constructor.getCause());
        assertSame(Missing.class, cause.getComponentType());
    }

    /** Registered service that requires an unregistered component. */
    @Singleton
    public static final class NeedsMissing {

        /** Looks up a required component dynamically from the constructor. */
        public NeedsMissing() {
            new ApplicationContext(NeitzelViewDependencyFailuresTest.class).getComponent(Missing.class);
        }
    }
}
