package de.neitzel.injection.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Selects the scan root when creating an ApplicationContext from a configuration class. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Config {
    /**
     * Specifies the base package for component scanning within the dependency
     * injection framework. Classes within the defined package and its sub-packages
     * can be scanned and identified as candidates for dependency injection.
     *
     * @return the base package name as a string; returns an empty string by default
     * to scan the package of the configuration class.
     */
    String basePackage() default "";
}
