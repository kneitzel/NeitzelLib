package de.neitzel.injection;

import lombok.Getter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Represents a component in a dependency injection framework.
 * <p>
 * A component is a unit of functionality that is managed by the framework, allowing
 * for controlled instantiation and lifecycle management. The component is associated
 * with a specific type and a scope. The scope determines whether the component is
 * instantiated as a singleton or as a prototype.
 */
@Getter
public class ComponentData {

    /**
     * Represents the type of the component being managed by the dependency injection framework.
     * <p>
     * This variable holds the class object corresponding to the specific type of the component.
     * It is used to identify and instantiate the component during the dependency injection process.
     * The type is immutable and is specified when the component is created.
     * @return kind of value expected by the caller
     */
    /*@ spec_public nullable @*/ private final Class<?> type;

    /**
     * Defines the lifecycle and instantiation rules for the associated component.
     * <p>
     * The {@code Scope} determines whether the component is created as a singleton
     * (a single shared instance) or as a prototype (a new instance for each request).
     * <p>
     * This variable is immutable and represents the specific {@code Scope} assigned
     * to the component, influencing its behavior within the dependency injection framework.
     * @return extent of the data covered by this request
     */
    /*@ spec_public nullable @*/ private final Scope scope;

    /**
     * Defines the constructor the framework will use when instantiating this component.
     * The constructor is determined during scanning based on @Inject annotations and availability rules.
     * @return defines the constructor the framework will use when instantiating this component
     */
    private final Constructor<?> injectionConstructor;

    /**
     * Holds all fields annotated with {@code @Inject}. They are populated immediately after construction.
     * @return fields populated by field injection after construction
     */
    private final List<Field> injectableFields;

    /**
     * Contains all setter methods annotated with {@code @Inject}. These are invoked post-construction
     * to perform setter-based dependency injection.
     * @return setters invoked for method injection after construction
     */
    private final List<Method> injectableSetters;

    /**
     * Stores the instantiated object associated with the component.
     * <p>
     * This field holds the actual instance of the component's type within the dependency
     * injection framework. For components with a {@code SINGLETON} scope, this field is
     * set only once and shared across the entire application. For components with a
     * {@code PROTOTYPE} scope, this field may be null since a new instance is created
     * upon each request.
     * @return object supplying the requested member or service
     */
    /*@ spec_public nullable @*/ private Object instance;

    /**
     * Constructs a new ComponentData instance with the specified type and an initial instance.
     * <p>
     * This can be used to add Singletons manually without scanning for them.
     *
     * @param type     the class type of the component
     * @param instance the initial instance of the component
     */
    public ComponentData(Class<?> type, Object instance) {
        this(type, Scope.SINGLETON);
        this.instance = instance;
    }

    /**
     * Constructs a new Component instance with the specified type and scope.
     *
     * @param type  the class type of the component
     * @param scope the scope of the component, which determines its lifecycle
     */
    public ComponentData(Class<?> type, Scope scope) {
        this(type, scope, null, List.of(), List.of());
    }

    /**
     * Constructs a new ComponentData instance with the specified parameters.
     *
     * @param type                 the class type of the component
     * @param scope                the scope of the component, which determines its lifecycle
     * @param injectionConstructor the constructor to be used for injection, if any
     * @param injectableFields     the fields to be injected, if any
     * @param injectableSetters    the setter methods to be used for injection, if any
     */
    public ComponentData(Class<?> type,
                         Scope scope,
                         Constructor<?> injectionConstructor,
                         List<Field> injectableFields,
                         List<Method> injectableSetters) {
        this.type = type;
        this.scope = scope;
        this.injectionConstructor = injectionConstructor;
        this.injectableFields = injectableFields == null ? List.of() : List.copyOf(injectableFields);
        this.injectableSetters = injectableSetters == null ? List.of() : List.copyOf(injectableSetters);
    }

    /**
     * Sets the instance for this component if it is configured with a {@code SINGLETON} scope.
     * An empty singleton accepts the supplied reference. Passing {@code null} leaves it empty.
     * If a non-null instance has already been set, this method rejects reassignment.
     *
     * @param instance the object instance to associate with this component
     * @throws IllegalStateException if an instance has already been set for this {@code SINGLETON} component
     */
    /*@ public normal_behavior
      @ requires scope != Scope.SINGLETON;
      @ assignable \nothing;
      @ ensures this.instance == \old(this.instance);
      @ also
      @ public normal_behavior
      @ requires scope == Scope.SINGLETON && this.instance == null;
      @ assignable this.instance;
      @ ensures this.instance == \old(instance);
      @ also
      @ public exceptional_behavior
      @ requires scope == Scope.SINGLETON && this.instance != null;
      @ assignable \nothing;
      @ signals_only IllegalStateException, NullPointerException;
      @ signals (Exception e) this.instance == \old(this.instance)
      @     && (type == null ? e instanceof NullPointerException : e instanceof IllegalStateException);
      @*/
    public void setInstance(/*@ nullable @*/ Object instance) {
        if (scope != Scope.SINGLETON) {
            return;
        }
        if (this.instance != null) {
            throw new IllegalStateException("Instance already set for singleton: " + type.getName());
        }
        this.instance = instance;
    }
}
