package de.neitzel.fx.view;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The ViewModels already built, one for each Model instance.
 * <p>
 * Instances are compared by identity, so two Models that are equal still get two ViewModels.
 */
final class ViewModels {

    /**
     * ViewModels already built, keyed by Model identity.
     */
    static final ViewModelContext LEGACY = new ViewModelContext();

    // Preserve the single-argument constructor used by custom and generated ViewModels.
    /** Model context bound for the duration of a view-model constructor invocation. */
    private static final ScopedValue<ViewModelContext> CONSTRUCTING = ScopedValue.newInstance();

    /**
     * Prevents instantiation.
     */
    private ViewModels() {
    }

    /**
     * Obtains the view model associated with an application model.
     *
     * @param model application object represented by the view or result row
     * @return view model resolved for this model instance and type
     */
    static Object of(Object model) {
        return of(model, null);
    }

    /**
     * Obtains the view model associated with an application model.
     *
     * @param model application object represented by the view or result row
     * @param viewModelClass explicit class to resolve for the application model
     * @return view model resolved for this model instance and type
     */
    static Object of(Object model, Class<?> viewModelClass) {
        return of(LEGACY, model, viewModelClass);
    }

    /**
     * Retrieves the context active during construction of a view model.
     *
     * @return model context active while the current view-model instance is created
     */
    static ViewModelContext constructingContext() {
        return CONSTRUCTING.orElse(LEGACY);
    }

    /**
     * Gets or builds the ViewModel for this Model identity in the caller's context.
     * @param context context in which the operation resolves its inputs
     * @param model application object represented by the view or result row
     * @param viewModelClass explicit class to resolve for the application model
     * @return view model resolved for this model instance and type
     */
    static Object of(ViewModelContext context, Object model, Class<?> viewModelClass) {
        Map<Object, Object> instances = context.viewModels();
        Class<?> selected = ViewModelDefaults.select(model.getClass(), viewModelClass, model.getClass().getClassLoader());
        Object existing = instances.get(model);
        if (existing != null) {
            if (viewModelClass != null && viewModelClass != ViewModel.class
                    && !selected.isInstance(existing)) {
                throw new IllegalArgumentException(
                        "ViewModel is " + existing.getClass().getName()
                                + " but the View names " + viewModelClass.getName());
            }
            return existing;
        }
        try {
            Object created = ScopedValue.where(CONSTRUCTING, context)
                    .call(() -> selected == ViewModel.class ? new ViewModel(model) : construct(model, selected));
            instances.put(model, created);
            return created;
        } catch (RuntimeException | Error failure) {
            instances.remove(model);
            throw failure;
        }
    }

    /**
     * Returns the ViewModel class named on a Controller or Component, or {@code null} when the
     * type names none.
     *
     * @param type the Controller or Component class
     * @return the named class, or {@code null}
     */
    static Class<?> namedOn(Class<?> type) {
        if (type == null) {
            return null;
        }
        ViewModelClass annotation = type.getAnnotation(ViewModelClass.class);
        if (annotation == null) {
            return null;
        }
        return annotation.value();
    }

    /**
     * Constructs a ViewModel or a replacement with the Model instance.
     * <p>
     * A {@link ViewModel} registers itself from its constructor, before its Attributes are walked.
     *
     * @param model          the Model instance
     * @param viewModelClass the class to construct
     * @return the constructed object
     */
    private static Object construct(Object model, Class<?> viewModelClass) {
        Constructor<?> constructor = constructor(model, viewModelClass);
        constructor.setAccessible(true);
        try {
            return constructor.newInstance(model);
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Could not construct " + viewModelClass.getName(), failure);
        } catch (IllegalAccessException | InstantiationException failure) {
            throw new IllegalStateException("Could not construct " + viewModelClass.getName(), failure);
        }
    }

    /**
     * Selects the unique most-specific single-argument constructor accepting the model.
     *
     * @param model instance supplying the runtime model type
     * @param viewModelClass the class to construct
     * @return the only matching constructor without a more specific alternative
     * @throws IllegalArgumentException if no constructor matches or several remain equally specific
     */
    private static Constructor<?> constructor(Object model, Class<?> viewModelClass) {
        Class<?> modelType = model.getClass();
        List<? extends Constructor<?>> candidates = Arrays.stream(viewModelClass.getDeclaredConstructors())
                .filter(candidate -> candidate.getParameterCount() == 1
                        && candidate.getParameterTypes()[0].isAssignableFrom(modelType))
                .toList();
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException(
                    "No constructor taking the Model on " + viewModelClass.getName());
        }
        List<? extends Constructor<?>> mostSpecific = candidates.stream()
                .filter(candidate -> candidates.stream().noneMatch(other -> other != candidate
                        && candidate.getParameterTypes()[0].isAssignableFrom(other.getParameterTypes()[0])))
                .toList();
        if (mostSpecific.size() == 1) {
            return mostSpecific.getFirst();
        }
        String signatures = mostSpecific.stream().map(Constructor::toGenericString).sorted()
                .collect(Collectors.joining(", "));
        throw new IllegalArgumentException("Ambiguous constructors on " + viewModelClass.getName()
                + " for model " + modelType.getName() + ": " + signatures);
    }
}
