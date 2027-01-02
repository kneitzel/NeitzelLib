package de.neitzel.core.commandline;

import org.jspecify.annotations.Nullable;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The Parser class is responsible for parsing and handling command-line arguments.
 * It allows for the registration of known parameters and provides mechanisms
 * to validate and process command-line input.
 */
@Slf4j
public class Parser {

    /**
     * Values used by dispatch and help after validation.
     *
     * @param name original option spelling for help ordering
     * @param min minimum value count
     * @param max effective maximum value count
     * @param shortDescription optional summary
     * @param longDescription optional detailed help
     * @param callback application or automatic help handler
     */
    private record Registration(String name, int min, int max, @Nullable String shortDescription,
                                @Nullable String longDescription, Consumer<List<String>> callback) {
    }

    /** Names and aliases share the same case-insensitive lookup table. */
    private final Map<String, Registration> parameters = new HashMap<>();

    /** Handler for positional arguments, if configured. */
    private @Nullable Registration defaultParameter;

    /**
     * Constructs a new instance of the `Parser` class.
     * <p>
     * The `Parser` class is responsible for parsing and processing
     * command-line arguments. It interprets input data based on defined
     * parameters and provides structured access to arguments, enabling
     * streamlined application configuration and execution.
     * <p>
     * This constructor initializes the parser without any predefined
     * configuration or parameters. Users can define parameters,
     * add handlers, and parse command-line arguments using available
     * methods in the class.
     */
    public Parser() {
    }

    /**
     * Registers a snapshot under the case-insensitive name and aliases. A missing alias
     * list is empty. Help options use this parser's help handler. Later edits to the
     * definition have no effect. A rejected registration leaves all mappings intact.
     *
     * @param parameter definition to register
     * @throws IllegalArgumentException if the name or an alias is null or blank, a value
     *         count is negative, a default accepts no values, or a non-help option lacks a callback
     */
    public void addParameter(final Parameter parameter) {
        String name = requiredKey(parameter.getName(), "name");
        List<String> keys = new ArrayList<>();
        keys.add(name.toLowerCase(Locale.ROOT));
        List<String> aliases = parameter.getAliasList();
        if (aliases != null) {
            for (String alias : aliases) {
                keys.add(requiredKey(alias, "alias").toLowerCase(Locale.ROOT));
            }
        }

        int min = parameter.getMinNumberValues();
        int max = parameter.getMaxNumberValues();
        boolean isDefault = parameter.isDefaultParameter();
        if (min < 0) throw new IllegalArgumentException(name + " has a negative minimum");
        if (max < 0) throw new IllegalArgumentException(name + " has a negative maximum");
        if (isDefault && min == 0 && max == 0) {
            throw new IllegalArgumentException("The default parameter " + name + " must accept values");
        }
        Consumer<List<String>> callback = parameter.isHelpCommand() ? this::helpCommandCallback : parameter.getCallback();
        if (callback == null) throw new IllegalArgumentException(name + " requires a callback");

        var registration = new Registration(name, min, Math.max(min, max),
                parameter.getShortDescription(), parameter.getLongDescription(), callback);
        for (String key : keys) {
            parameters.put(key, registration);
        }
        if (isDefault) defaultParameter = registration;
    }

    /**
     * Check a lookup key without changing its spelling.
     *
     * @param key candidate name or alias
     * @param field field to identify in the diagnostic
     * @return the supplied key
     * @throws IllegalArgumentException if the key is null or blank
     */
    private static String requiredKey(@Nullable String key, String field) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Parameter " + field + " must not be null or blank");
        }
        return key;
    }

    /**
     * Handles the help command when invoked in the command-line interface, providing information about available parameters.
     * If no arguments are provided, it lists all possible parameters and their short descriptions.
     * If specific arguments are supplied, it provides the detailed description of the corresponding parameter.
     * In case an unknown parameter is specified, it indicates so to the user.
     *
     * @param arguments a list of strings representing the user-provided arguments. If empty or {@code null},
     *                  the method lists all available parameters with their short descriptions. If a parameter name
     *                  is provided in the list, its detailed information is displayed. If an unrecognized parameter
     *                  is provided, a corresponding message is shown.
     */
    public void helpCommandCallback(final @Nullable List<String> arguments) {
        if (arguments == null || arguments.size() == 0) {
            System.out.println("Moegliche Parameter der Applikation:");
            parameters.values().stream()
                    .distinct()
                    .sorted(Comparator.comparing(Registration::name))
                    .forEach(p -> System.out.println(p.shortDescription()));
        } else {
            String name = arguments.getFirst().toLowerCase(Locale.ROOT);
            Registration parameter = parameters.getOrDefault("-" + name, parameters.get(name));

            if (parameter == null) {
                System.out.println("Unbekannter Parameter: " + arguments.get(0));
            } else {
                System.out.println(parameter.longDescription());
            }
        }
    }

    /**
     * Parses an array of command-line arguments and processes them as defined by the application's parameters.
     * <p>
     * The method iteratively checks each argument in the provided array, validates it against
     * the registered parameters, and invokes the corresponding processing callback if applicable.
     * Unrecognized parameters or missing required values will result in an {@code IllegalArgumentException}.
     *
     * <p>The parser checks a snapshot for null tokens before dispatching any callback. This prevents
     * a callback from changing later tokens through the original array.
     *
     * @param args tokens in order, or null for no arguments
     * @throws IllegalArgumentException if any token is null (with its zero-based index),
     *         a parameter is unknown or required values are missing
     */
    public void parse(final String @Nullable [] args) {
        if (args == null || args.length == 0) return;
        String[] tokens = args.clone();
        for (int i = 0; i < tokens.length; i++) {
            if (tokens[i] == null) throw new IllegalArgumentException("Null argument at index " + i);
        }
        ArgumentProvider provider = new ArgumentProvider(tokens);
        while (provider.hasNext()) {
            String token = Objects.requireNonNull(provider.peek());
            log.debug("Parsing argument: {}", token);
            String next = token.toLowerCase(Locale.ROOT);
            if (!isParameter(next)) {
                log.error("Unknown Parameter: " + next);
                throw new IllegalArgumentException("Unknown argument: " + next);
            }

            Registration parameter = parameters.get(next);
            if (parameter == null) {
                parameter = Objects.requireNonNull(defaultParameter, "default parameter");
            } else {
                provider.next();
            }

            if (!provider.hasNext(parameter.min())) {
                String message = "Parameter " + next + " requires " + parameter.min() + " more elements!";
                log.error(message);
                throw new IllegalArgumentException(message);
            }

            parameter.callback().accept(getOptions(provider, parameter.min(), parameter.max()));
        }
    }

    /**
     * Checks whether a given parameter string matches a valid parameter within the defined constraints.
     *
     * @param param the parameter string to be checked. This can either be a key defined in the `parameters` map
     *              or a potential default parameter if it does not start with a dash ("-").
     * @return {@code true} if the parameter is a valid entry in the `parameters` map or matches the default parameter;
     * {@code false} otherwise, including when the parameter starts with a dash ("-").
     */
    protected boolean isParameter(final String param) {
        if (parameters.containsKey(param.toLowerCase(Locale.ROOT))) return true;
        if (param.startsWith("-")) return false;
        return defaultParameter != null;
    }

    /**
     * Retrieves a list of options by consuming arguments from the provided {@link ArgumentProvider}
     * within the range specified by the minimum and maximum values.
     *
     * @param provider The source providing the command-line arguments. This object allows
     *                 retrieving and examining argument strings in sequence.
     * @param min required values, already checked for availability
     * @param max effective upper bound established at registration
     * @return required values followed by optional values up to the next registered key
     */
    private List<String> getOptions(ArgumentProvider provider, int min, int max) {
        List<String> result = new ArrayList<>();

        int current = 0;
        while (current < max && provider.hasNext()) {
            if (current < min || !parameters.containsKey(
                    Objects.requireNonNull(provider.peek()).toLowerCase(Locale.ROOT))) {
                result.add(Objects.requireNonNull(provider.next()));
                current++;
            } else {
                break;
            }
        }

        return result;
    }
}
