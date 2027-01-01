package de.neitzel.core.commandline;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

/**
 * The `Parameter` class defines a command-line parameter with associated metadata,
 * such as constraints on the number of values it accepts, descriptions, and aliases.
 * It also allows specifying callbacks to handle parameter processing.
 * <p>
 * This class is intended to be used as part of a command-line parser, enabling
 * structured handling of arguments provided via the command line.
 * The no-argument constructor leaves reference fields unset. Before registration,
 * supply a name and an alias list (possibly empty). Supply a callback for
 * non-help options. The builder supplies an empty alias list by default.
 */
@Builder
@Getter
@Setter
@AllArgsConstructor
public class Parameter {

    /**
     * The `name` variable represents the primary identifier for a parameter.
     * This string is used to uniquely identify a command-line parameter when parsing
     * arguments. It serves as the key for registering and retrieving parameters in a
     * command-line parser.
     * <p>
     * The value of `name` is case-insensitive and can be used alongside aliases to
     * recognize and process parameters provided in the command-line input.
     * @return primary case-insensitive command-line option name
     * @param name primary case-insensitive command-line option name
     */
    private @Nullable String name;

    /**
     * Specifies the minimum number of values required for this parameter.
     * <p>
     * This variable enforces a constraint on the number of arguments that must
     * be provided for the parameter during command-line parsing. If the number of
     * provided arguments is less than this value, an exception will be thrown during parsing.
     * <p>
     * It is primarily used in validation logic within the command-line parser
     * to ensure the required input is received for proper processing of the parameter.
     * @return specifies the minimum number of values required for this parameter
     * @param minNumberValues specifies the minimum number of values required for this parameter
     */
    private int minNumberValues;

    /**
     * Specifies the maximum number of values that the corresponding parameter can accept.
     * <p>
     * This field is used to validate and enforce constraints during command-line parsing.
     * If more values than specified are provided for a parameter, the parser throws an exception
     * to indicate a violation of this constraint.
     * <p>
     * A value of 0 implies that the parameter does not support any values, while a positive
     * value indicates the exact maximum limit of acceptable values.
     * @return specifies the maximum number of values that the corresponding parameter can accept
     * @param maxNumberValues specifies the maximum number of values that the corresponding parameter can accept
     */
    private int maxNumberValues;

    /**
     * Indicates whether the parameter allows multiple entries.
     * <p>
     * If set to {@code true}, the parameter can be specified multiple times
     * on the command-line. This allows the association of multiple values
     * or options with the same parameter name.
     * <p>
     * If set to {@code false}, the parameter can be specified only once
     * during command-line parsing.
     * @return indicates whether the parameter allows multiple entries
     * @param multipleEntries indicates whether the parameter allows multiple entries
     */
    private boolean multipleEntries;

    /**
     * A concise, human-readable description of the parameter's purpose and functionality.
     * <p>
     * This description provides a brief summary to help users understand the
     * essential role of the parameter within the command-line parser. It is typically
     * displayed in usage instructions, help messages, or command summaries.
     * @return a concise, human-readable description of the parameter's purpose and functionality
     * @param shortDescription a concise, human-readable description of the parameter's purpose and functionality
     */
    private @Nullable String shortDescription;

    /**
     * A detailed, extended description of the parameter's purpose and usage.
     * <p>
     * This description provides deeper context about what the parameter represents,
     * how it fits into the overall command-line application, and any nuances
     * associated with its use. It is displayed when help or additional documentation
     * for a specific parameter is requested.
     * @return a detailed, extended description of the parameter's purpose and usage
     * @param longDescription a detailed, extended description of the parameter's purpose and usage
     */
    private @Nullable String longDescription;

    /**
     * A callback function that processes a list of string arguments for a specific parameter.
     * The callback is invoked during command-line parsing when a parameter is recognized,
     * passing the associated values of the parameter for further processing.
     * <p>
     * The provided {@link Consumer} implementation defines the logic to
     * handle or validate the values supplied for a command-line parameter. The values
     * passed are determined based on the parameter's configuration (e.g., minimum and
     * maximum number of associated values).
     * <p>
     * This field is typically set for the `Parameter` class to enable custom handling
     * of parameter-specific logic, such as invoking a help command or performing
     * business logic with the values parsed from the command-line arguments.
     * @return callback invoked when the event occurs
     * @param callback callback invoked when the event occurs
     */
    private @Nullable Consumer<List<String>> callback;

    /**
     * Indicates whether the parameter is designated as the help command.
     * <p>
     * When set to {@code true}, this parameter is treated as the special help command
     * within the command-line parser. A parameter marked as the help command typically
     * provides users with information about available options or detailed descriptions
     * of specific commands when invoked. If this flag is enabled, a custom callback
     * method for displaying help context is automatically associated with the parameter.
     * @param isHelpCommand indicates whether the parameter is designated as the help command
     * @return indicates whether the parameter is designated as the help command
     */
    private boolean isHelpCommand;

    /**
     * Indicates whether the parameter is designated as the default parameter.
     * <p>
     * The default parameter is a special type of parameter that can accept arguments
     * without an explicit prefix or identifier. It is used when a provided command-line
     * argument does not match any defined parameter and does not start with a special
     * character (e.g., '-') typically used to denote named parameters.
     * <p>
     * If this field is set to {@code true}, the parameter is treated as the default
     * parameter. Only one parameter can be assigned this role within the parser.
     * Attempting to assign multiple default parameters or a default parameter without
     * accepting values (both `minNumberValues` and `maxNumberValues` set to 0) will
     * result in an exception during configuration.
     * <p>
     * This property is utilized during the parsing process to determine whether an
     * unmatched argument should be handled as a default parameter value, simplifying
     * the handling of positional arguments or other unnamed input data.
     * @param isDefaultParameter indicates whether the parameter is designated as the default parameter
     * @return indicates whether the parameter is designated as the default parameter
     */
    private boolean isDefaultParameter;

    /**
     * A list of alias names associated with a parameter.
     * <p>
     * This variable holds alternative names that can be used
     * to reference the parameter in command-line input. Each alias
     * functions as an equivalent to the primary parameter name.
     * Aliases are case-insensitive when used within the command-line parser.
     * <p>
     * The aliases associated with a parameter allow greater flexibility
     * and user convenience when specifying parameters during command-line execution.
     * @return a list of alias names associated with a parameter
     * @param aliasList a list of alias names associated with a parameter
     */
    private @Nullable List<String> aliasList;

    /**
     * Represents a command-line parameter definition within the application.
     * <p>
     * This class encapsulates the metadata and configuration of a command-line parameter,
     * including its name, aliases, descriptions, value constraints, and behavior. Instances
     * of this class are used to define and manage the parameters that the `Parser` class
     * recognizes and processes.
     * <p>
     * A parameter can be configured as a default parameter or as a help command. The default
     * parameter serves as a catch-all for unmatched command-line inputs, while the help
     * command provides usage information for users.
     */
    public Parameter() {
    }

    /**
     * Starts a command-line parameter definition with no aliases.
     *
     * @return a new parameter builder
     */
    public static ParameterBuilder builder() {
        return new ParameterBuilder();
    }

    /**
     * Configures a command-line parameter before registering it with a parser.
     */
    public static class ParameterBuilder {

        /** Primary case-insensitive name matched by the parser. */
        private @Nullable String name;

        /** Minimum number of values accepted for each occurrence. */
        private int minNumberValues;

        /** Maximum number of values accepted for each occurrence. */
        private int maxNumberValues;

        /** Whether the same option may appear more than once. */
        private boolean multipleEntries;

        /** Summary shown in the usage listing. */
        private @Nullable String shortDescription;

        /** Detailed description shown in option help. */
        private @Nullable String longDescription;

        /** Handler invoked with the parsed option values. */
        private @Nullable Consumer<List<String>> callback;

        /** Whether this option serves as the help command. */
        private boolean isHelpCommand;

        /** Whether this option receives unmatched positional arguments. */
        private boolean isDefaultParameter;


        // Lombok would copy @Nullable from both the model and the builder field.
        /**
         * Sets the primary name while configuring the parameter.
         *
         * @param name primary name, or null to clear it
         * @return this builder
         */
        public ParameterBuilder name(@Nullable String name) {
            this.name = name;
            return this;
        }

        /**
         * Sets the usage summary while configuring the parameter.
         *
         * @param shortDescription usage summary, or null to clear it
         * @return this builder
         */
        public ParameterBuilder shortDescription(@Nullable String shortDescription) {
            this.shortDescription = shortDescription;
            return this;
        }

        /**
         * Sets the detailed help while configuring the parameter.
         *
         * @param longDescription detailed help, or null to clear it
         * @return this builder
         */
        public ParameterBuilder longDescription(@Nullable String longDescription) {
            this.longDescription = longDescription;
            return this;
        }

        /**
         * Sets the option handler while configuring the parameter.
         *
         * @param callback option handler, or null to clear it
         * @return this builder
         */
        public ParameterBuilder callback(@Nullable Consumer<List<String>> callback) {
            this.callback = callback;
            return this;
        }

        /** Alias names accumulated in insertion order. */
        private @Nullable ArrayList<String> aliasList;

        /** Creates a builder with the default parameter settings. */
        ParameterBuilder() {
        }

        /**
         * Appends an alternative name for this parameter.
         *
         * @param alias alternative command-line name
         * @return this builder
         */
        public ParameterBuilder alias(String alias) {
            aliasesForUpdate().add(alias);
            return this;
        }

        /**
         * Appends the supplied alternative names in iteration order.
         *
         * @param aliasList names to append
         * @return this builder
         * @throws NullPointerException if the collection is null
         */
        public ParameterBuilder aliasList(Collection<? extends String> aliasList) {
            Objects.requireNonNull(aliasList, "aliasList cannot be null");
            aliasesForUpdate().addAll(aliasList);
            return this;
        }

        /**
         * Removes every alias accumulated so far.
         *
         * @return this builder
         */
        public ParameterBuilder clearAliasList() {
            if (aliasList != null) {
                aliasList.clear();
            }
            return this;
        }

        /**
         * Creates a parameter with the configured settings and an unmodifiable alias snapshot.
         *
         * @return a new parameter
         */
        public Parameter build() {
            List<String> values = aliasList == null ? Collections.emptyList() : aliasList;
            List<String> aliases = switch (values.size()) {
                case 0 -> Collections.emptyList();
                case 1 -> Collections.singletonList(values.getFirst());
                default -> Collections.unmodifiableList(new ArrayList<>(values));
            };
            return new Parameter(name, minNumberValues, maxNumberValues, multipleEntries,
                    shortDescription, longDescription, callback, isHelpCommand, isDefaultParameter,
                    aliases);
        }

        /**
         * Allocates the alias collection on the first append.
         *
         * @return the mutable alias collection
         */
        private ArrayList<String> aliasesForUpdate() {
            if (aliasList == null) {
                aliasList = new ArrayList<>();
            }
            return aliasList;
        }
    }

}
