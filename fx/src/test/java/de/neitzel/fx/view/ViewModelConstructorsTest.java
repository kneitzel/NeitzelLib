package de.neitzel.fx.view;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Checks the reflective constructor choice and context propagation through normal ViewModel creation. */
final class ViewModelConstructorsTest {

    /** Base type accepted by several fixture constructors. */
    private static class Parent {}

    /** Model that requires the Object-typed fallback constructor. */
    private static final class FallbackModel {}

    /** One independently applicable model interface. */
    private interface Left {}

    /** Another independently applicable model interface. */
    private interface Right {}

    /** More specific alternative to the left interface. */
    private interface Narrow extends Left {}

    /** Model that satisfies the base class and two independent interfaces. */
    private static final class Model extends Parent implements Narrow, Right {}

    /** Supplies constructors for the exact, parent and Object cases. */
    private static final class SpecificViewModel extends ViewModel {
        /** Parameter type of the constructor used to create this object. */
        final Class<?> chosen;

        /**
         * Handles any model as a fallback.
         * @param model application model being wrapped
         */
        SpecificViewModel(Object model) { super(model); chosen = Object.class; }

        /**
         * Handles models derived from the base class.
         * @param model application model being wrapped
         */
        SpecificViewModel(Parent model) { super(model); chosen = Parent.class; }

        /**
         * Handles the concrete model type.
         * @param model application model being wrapped
         */
        SpecificViewModel(Model model) { super(model); chosen = Model.class; }
    }

    /** Supplies a more specific subinterface and its parent. */
    private static final class InterfaceViewModel extends ViewModel {
        /** Parameter type of the constructor used to create this object. */
        final Class<?> chosen;

        /**
         * Handles models implementing the parent interface.
         * @param model application model being wrapped
         */
        InterfaceViewModel(Left model) { super(model); chosen = Left.class; }

        /**
         * Handles models implementing the narrower interface.
         * @param model application model being wrapped
         */
        InterfaceViewModel(Narrow model) { super(model); chosen = Narrow.class; }
    }

    /** Declares two incomparable constructors in left-to-right order. */
    private static final class Ambiguous extends ViewModel {
        /**
         * Accepts the first interface.
         * @param model application model being wrapped
         */
        Ambiguous(Left model) { super(model); }

        /**
         * Accepts the other interface.
         * @param model application model being wrapped
         */
        Ambiguous(Right model) { super(model); }
    }

    /** Declares the same competing parameter types in reverse order. */
    private static final class Reversed extends ViewModel {
        /**
         * Accepts the right interface.
         * @param model application model being wrapped
         */
        Reversed(Right model) { super(model); }

        /**
         * Accepts the left interface.
         * @param model application model being wrapped
         */
        Reversed(Left model) { super(model); }
    }

    /** Demonstrates that a model superclass and an unrelated interface can also compete. */
    private static final class Mixed extends ViewModel {
        /**
         * Accepts the superclass.
         * @param model application model being wrapped
         */
        Mixed(Parent model) { super(model); }

        /**
         * Accepts the unrelated interface.
         * @param model application model being wrapped
         */
        Mixed(Right model) { super(model); }
    }

    /** Shows how a constructor for the concrete model resolves competing interface matches. */
    private static final class Resolved extends ViewModel {
        /**
         * Accepts the first interface.
         * @param model application model being wrapped
         */
        Resolved(Left model) { super(model); fail("The exact type must take precedence"); }

        /**
         * Accepts the other interface.
         * @param model application model being wrapped
         */
        Resolved(Right model) { super(model); fail("The exact type must take precedence"); }

        /**
         * Accepts the concrete model that implements both interfaces.
         * @param model application model being wrapped
         */
        Resolved(Model model) { super(model); }
    }

    /** Chooses the exact class before its ancestry, and a subinterface before its parent interface. */
    @Test
    void selectsUniqueMostSpecificType() {
        try (var context = new ViewModelContext()) {
            assertEquals(Model.class, ((SpecificViewModel) ViewModels.of(context, new Model(), SpecificViewModel.class)).chosen);
            assertEquals(Parent.class, ((SpecificViewModel) ViewModels.of(context, new Parent(), SpecificViewModel.class)).chosen);
            assertEquals(Object.class, ((SpecificViewModel) ViewModels.of(context, new FallbackModel(), SpecificViewModel.class)).chosen);
            assertEquals(Narrow.class, ((InterfaceViewModel) ViewModels.of(context, new Model(), InterfaceViewModel.class)).chosen);
            assertInstanceOf(Resolved.class, ViewModels.of(context, new Model(), Resolved.class));
        }
    }

    /** Reports all incomparable winners in a stable order and diagnoses an absent candidate separately. */
    @Test
    void diagnosesCompetingOrMissingConstructors() {
        try (var context = new ViewModelContext()) {
            var model = new Model();
            for (var type : new Class<?>[]{Ambiguous.class, Reversed.class}) {
                String diagnostic = assertThrows(IllegalArgumentException.class,
                        () -> ViewModels.of(context, model, type)).getMessage();
                int left = diagnostic.indexOf("(" + Left.class.getName() + ")");
                int right = diagnostic.indexOf("(" + Right.class.getName() + ")");
                assertTrue(diagnostic.contains(model.getClass().getName()), diagnostic);
                assertTrue(diagnostic.contains(type.getName()), diagnostic);
                assertTrue(left >= 0 && right > left, diagnostic);
            }
            String mixed = assertThrows(IllegalArgumentException.class,
                    () -> ViewModels.of(context, model, Mixed.class)).getMessage();
            assertTrue(mixed.contains("(" + Parent.class.getName() + ")"), mixed);
            assertTrue(mixed.contains("(" + Right.class.getName() + ")"), mixed);
            var missing = assertThrows(IllegalArgumentException.class,
                    () -> ViewModels.of(context, new Object(), Ambiguous.class));
            assertTrue(missing.getMessage().contains("No constructor taking the Model"));
        }
    }

    /**
     * Model that invokes a test action during construction.
     * @param duringConstruction action that observes the context
     */
    private record CallbackModel(Runnable duringConstruction) {}

    /** Runs a model-supplied callback after the base class has registered itself. */
    private static final class CallbackViewModel extends ViewModel {
        /**
         * Registers the view model and invokes the supplied action.
         * @param model model supplying the constructor action
         */
        CallbackViewModel(CallbackModel model) {
            super(model);
            model.duringConstruction().run();
        }
    }

    /** Restores the outer binding after nested success or failure, then restores LEGACY on exit. */
    @Test
    void restoresScopedContextAndCleansUpFailedRegistrations() {
        try (var outer = new ViewModelContext(); var inner = new ViewModelContext()) {
            assertSame(ViewModels.LEGACY, ViewModels.constructingContext());
            var failure = new IllegalStateException("constructor fixture");
            var innerModel = new CallbackModel(() -> assertSame(inner, ViewModels.constructingContext()));
            var failedModel = new CallbackModel(() -> {
                assertSame(inner, ViewModels.constructingContext());
                throw failure;
            });
            var outerModel = new CallbackModel(() -> {
                assertSame(outer, ViewModels.constructingContext());
                var nested = ViewModels.of(inner, innerModel, CallbackViewModel.class);
                assertSame(nested, inner.viewModels().get(innerModel));
                assertSame(outer, ViewModels.constructingContext());
                assertSame(failure, assertThrows(IllegalStateException.class,
                        () -> ViewModels.of(inner, failedModel, CallbackViewModel.class)));
                assertFalse(inner.viewModels().containsKey(failedModel));
                assertSame(outer, ViewModels.constructingContext());
            });
            var viewModel = ViewModels.of(outer, outerModel, CallbackViewModel.class);
            assertSame(viewModel, ViewModels.of(outer, outerModel, CallbackViewModel.class));
            assertSame(ViewModels.LEGACY, ViewModels.constructingContext());
            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> ViewModels.of(inner, failedModel, CallbackViewModel.class)));
            assertSame(ViewModels.LEGACY, ViewModels.constructingContext());
        }
    }
}
