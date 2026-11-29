package de.neitzel.fx.view;

import java.lang.annotation.*;

/** A compiled, non-executing default declaration contributed by a registry service. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Repeatable(ViewModelRegistrations.class)
public @interface ViewModelRegistration {
    /**
     * Identifies the application model type handled by this registration.
     *
     * @return the application model type handled by this registration
     */
    Class<?> model();

    /**
     * Builds the registration for a generated view model.
     *
     * @return the registration for a generated view model
     */
    Class<? extends ViewModel> generated();

    /**
     * Identifies the view-model type registered as a default for the model.
     *
     * @return the view-model type registered as a default for the model
     */
    Class<? extends ViewModel> defaultType();
}
