package de.neitzel.fx.grid.filter;

import de.neitzel.grid.*;
import de.neitzel.fx.i18n.Messages;

import java.util.*;
import java.util.function.Function;

/** Editor availability never implies evaluation, persistence or adapter support. */
public final class FilterEditors {
    public record Registration(
            String id,
            FilterCapabilities capabilities,
            Set<String> conditionTypes,
            Function<FilterEditorContext, FilterEditor> factory) {
        public Registration {
            if (id == null || id.isBlank())
                throw new IllegalArgumentException("Missing stable editor ID");
            Objects.requireNonNull(capabilities);
            conditionTypes = Set.copyOf(conditionTypes);
            if (conditionTypes.isEmpty())
                throw new IllegalArgumentException("Declare emitted condition types");
            Objects.requireNonNull(factory);
        }

        public void requireEvaluation(String executionId) {
            boolean supported =
                    executionId.equals("local")
                            ? capabilities.localEvaluation()
                            : capabilities.adapters().contains(executionId);
            if (!supported)
                throw new UnsupportedOperationException(
                        "Editor "
                                + id
                                + " does not declare evaluation for "
                                + executionId
                                + "; register a compatible filter or change source");
        }

        public void validate(FilterCondition condition) {
            if (condition != null && !conditionTypes.contains(condition.typeId()))
                throw new UnsupportedOperationException(
                        "Editor " + id + " did not declare condition " + condition.typeId());
        }
    }

    private final Map<String, Registration> registrations = new LinkedHashMap<>();

    public void register(Registration registration) {
        if (registrations.putIfAbsent(registration.id(), registration) != null)
            throw new IllegalArgumentException(
                    "Duplicate editor registration: " + registration.id());
    }

    public Registration require(String id) {
        var registration = registrations.get(id);
        if (registration == null)
            throw new IllegalArgumentException("Register the missing filter editor: " + id);
        return registration;
    }

    public static FilterEditors builtIns() {
        return builtIns(Set.of());
    }

    /**
     * Builds the English editor registry for the specified adapters.
     * @param adapters execution adapters that can evaluate these conditions
     * @return registry of text and numeric editors
     */
    public static FilterEditors builtIns(Set<String> adapters) {
        return builtIns(adapters, DataGridMessages.forLocale(Locale.ENGLISH));
    }

    /**
     * Builds text and numeric editors in the language selected when a popup opens.
     * @param adapters execution adapters that can evaluate these conditions
     * @param messages live catalog shared by the owning grid
     * @return registry with localized built-in editor factories
     */
    public static FilterEditors builtIns(Set<String> adapters, Messages messages) {
        var editors = new FilterEditors();
        for (String id : List.of("neitzel.text", "neitzel.number"))
            editors.register(
                    new Registration(
                            id,
                            new FilterCapabilities(true, true, adapters),
                            Set.of(id, "neitzel.missing", "neitzel.values"),
                            context -> BuiltInFilterEditor.load(context, messages)));
        return editors;
    }
}
