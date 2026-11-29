package de.neitzel.fx.view;

import java.lang.annotation.*;

/** Container for generated registry declarations. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ViewModelRegistrations {
    /**
     * Reads the model-registration metadata from its annotation.
     *
     * @return the model-registration metadata from its annotation
     */
    ViewModelRegistration[] value();
}
