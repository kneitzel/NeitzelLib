package de.neitzel.fx.view;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.MenuItem;

/** Validates FXML command declarations and wires them to their targets. */
final class CommandBindingApplier {

    /** Initializes the command binding applier. */
    private CommandBindingApplier() {
    }

    /**
     * Checks command declarations before installing handlers on controls.
     *
     * @param lists binding declarations to validate together
     * @param namespace namespace qualifying the stable identifier
     */
    static void validate(List<BindingList> lists, Map<String, Object> namespace) {
        var commands = new IdentityHashMap<Object, CommandBinding>();
        var propertyBindings = new ArrayList<Object>();
        for (BindingList list : lists) {
            for (Object element : list.getElements()) {
                if (element instanceof CommandBinding binding) {
                    Object control = target(namespace, binding);
                    if (commands.put(control, binding) != null) {
                        throw invalid(namespace, binding, "duplicate owner for disable and onAction");
                    }
                } else if (element instanceof DirectBinding binding) {
                    addConflict(propertyBindings, namespace, binding.getControl(), binding.getProperty());
                } else if (element instanceof ComputedBinding binding) {
                    addConflict(propertyBindings, namespace, binding.getControl(), binding.getProperty());
                }
            }
        }
        for (Object control : propertyBindings) {
            CommandBinding command = commands.get(control);
            if (command != null) {
                throw invalid(namespace, command, "another binding owns disable or onAction");
            }
        }
    }

    /**
     * Records conflicting declarations against their binding targets.
     *
     * @param targets target controls checked for conflicting command actions
     * @param namespace namespace qualifying the stable identifier
     * @param control target control identifier or node used by the binding
     * @param property named attribute or observable endpoint used in the operation
     */
    private static void addConflict(List<Object> targets, Map<String, Object> namespace,
                                    String control, String property) {
        if ("disable".equals(property) || "onAction".equals(property)) {
            targets.add(namespace.get(control));
        }
    }

    /**
     * Installs command dispatch and state bindings for a validated declaration.
     *
     * @param namespace namespace qualifying the stable identifier
     * @param viewModel object providing observable state and commands to the view
     * @param binding declaration connecting a view endpoint and its model
     * @param lifetime scope owning listeners and resources for the view
     */
    static void apply(Map<String, Object> namespace, Object viewModel, CommandBinding binding,
                      ViewLifetime lifetime) {
        var target = target(namespace, binding);
        var command = command(namespace, binding, viewModel);
        try {
            var registration = target instanceof ButtonBase button
                    ? CommandBindings.bind(button, command) : CommandBindings.bind((MenuItem) target, command);
            lifetime.own(registration::close);
        } catch (IllegalArgumentException failure) {
            throw invalid(namespace, binding, failure.getMessage());
        }
    }

    /**
     * Finds the action target for the command declaration.
     *
     * @param namespace namespace qualifying the stable identifier
     * @param binding declaration connecting a view endpoint and its model
     * @return the action target for the command declaration
     */
    private static Object target(Map<String, Object> namespace, CommandBinding binding) {
        var target = namespace.get(binding.getControl());
        if (target == null) {
            throw invalid(namespace, binding, "unknown target fx:id");
        }
        if (!(target instanceof ButtonBase) && !(target instanceof MenuItem)) {
            throw invalid(namespace, binding, "target must be a ButtonBase or MenuItem");
        }
        return target;
    }

    /**
     * Resolves the command referenced by the FXML binding.
     *
     * @param namespace namespace qualifying the stable identifier
     * @param binding declaration connecting a view endpoint and its model
     * @param viewModel object providing observable state and commands to the view
     * @return the command referenced by the FXML binding
     */
    private static Command command(Map<String, Object> namespace, CommandBinding binding, Object viewModel) {
        var path = binding.getPath();
        if (path == null || path.isBlank() || path.contains(".")) {
            throw invalid(namespace, binding, "expected a simple command path");
        }
        var getter = "get" + Character.toUpperCase(path.charAt(0)) + path.substring(1);
        try {
            var value = viewModel.getClass().getMethod(getter).invoke(viewModel);
            if (value instanceof Command command) {
                return command;
            }
            throw invalid(namespace, binding, getter + "() must return a Command instance");
        } catch (NoSuchMethodException | IllegalAccessException failure) {
            throw invalid(namespace, binding, "missing accessible command getter " + getter + "()");
        } catch (InvocationTargetException failure) {
            throw new IllegalArgumentException(
                    invalid(namespace, binding, "command getter " + getter + "() failed").getMessage(),
                    failure.getCause());
        }
    }

    /**
     * Describes an invalid command binding using its declaration context.
     *
     * @param namespace namespace qualifying the stable identifier
     * @param binding declaration connecting a view endpoint and its model
     * @param reason explanation shown when the operation cannot proceed
     * @return an invalid command binding using its declaration context
     */
    private static IllegalArgumentException invalid(Map<String, Object> namespace, CommandBinding binding,
                                                     String reason) {
        return new IllegalArgumentException("Invalid CommandBinding in " + namespace.get(FXMLLoader.LOCATION_KEY)
                + " for " + binding.getControl() + " (disable/onAction), path " + binding.getPath() + ": " + reason);
    }
}
