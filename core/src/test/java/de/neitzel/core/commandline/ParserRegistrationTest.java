package de.neitzel.core.commandline;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** Exercises registration through both public construction paths. */
@Isolated
final class ParserRegistrationTest {
    /** Reject incomplete definitions without leaking any keys or changing dispatch. */
    @Tag("CORE-12")
    @Test
    void rejectsInvalidDefinitionsBeforeRegistration() {
        var nullAlias = candidate().build();
        nullAlias.setAliasList(Arrays.asList("--alias", "--fresh", null));
        assertAll(
                () -> checkRejected(candidate().maxNumberValues(0).build(), "default"),
                () -> checkRejected(candidate().name("--old").alias(" ").build(), "alias"),
                () -> checkRejected(nullAlias, "alias"),
                () -> checkRejected(candidate().name(null).build(), "name"),
                () -> checkRejected(candidate().name("  ").build(), "name"),
                () -> checkRejected(candidate().minNumberValues(-1).build(), "minimum"),
                () -> checkRejected(candidate().maxNumberValues(-1).build(), "maximum"),
                () -> checkRejected(candidate().isDefaultParameter(false).callback(null).build(), "callback"),
                () -> checkRejected(candidate().callback(null).build(), "callback"));
    }

    /**
     * Prepare a replacement default with both new and conflicting keys.
     *
     * @return a fresh builder for one validation case
     */
    private Parameter.ParameterBuilder candidate() {
        return Parameter.builder().name("--new").alias("--alias").alias("--fresh")
                .isDefaultParameter(true).maxNumberValues(1).callback(values -> fail("Rejected callback ran"));
    }

    /**
     * Verify the previous name, alias and positional handler after one failed registration.
     *
     * @param candidate invalid definition
     * @param reason expected diagnostic fragment
     */
    private void checkRejected(Parameter candidate, String reason) {
        var calls = new ArrayList<String>();
        var parser = new Parser();
        parser.addParameter(Parameter.builder().name("--old").alias("--alias")
                .callback(values -> calls.add("old")).build());
        parser.addParameter(Parameter.builder().name("--files").isDefaultParameter(true)
                .minNumberValues(1).callback(calls::addAll).build());
        var error = assertThrows(IllegalArgumentException.class, () -> parser.addParameter(candidate));
        assertFalse(parser.isParameter("--new"));
        assertFalse(parser.isParameter("--fresh"));
        parser.parse(new String[]{"--old", "File", "--ALIAS"});
        assertEquals(List.of("old", "File", "old"), calls);
        var message = error.getMessage();
        assertTrue(message != null && message.contains(reason), message);
    }

    /** Omitted aliases and descriptions work with either constructor path. */
    @Tag("CORE-12")
    @Test
    void acceptsMissingAliases() {
        var calls = new ArrayList<String>();
        var parser = new Parser();
        var flag = new Parameter();
        flag.setName("--flag");
        flag.setCallback(values -> calls.add("flag"));
        parser.addParameter(flag);
        parser.addParameter(Parameter.builder().name("--other").callback(values -> calls.add("other")).build());
        parser.parse(new String[]{"--other", "--FLAG"});
        assertEquals(List.of("other", "flag"), calls);
    }

    /** Later edits cannot invalidate a registration or change automatic help. */
    @Tag("CORE-12")
    @Test
    void retainsRegisteredValuesAndHelp() {
        var calls = new ArrayList<String>();
        var parser = new Parser();
        var aliases = new ArrayList<>(List.of("-f"));
        var files = Parameter.builder().name("--files").isDefaultParameter(true).minNumberValues(1)
                .longDescription("Input files").callback(calls::addAll).build();
        files.setAliasList(aliases);
        parser.addParameter(files);
        parser.addParameter(Parameter.builder().name("--help").isHelpCommand(true).minNumberValues(1).build());
        aliases.clear();
        files.setName(null);
        files.setCallback(null);
        files.setMinNumberValues(2);
        files.setLongDescription(null);
        var stdout = System.out;
        var bytes = new ByteArrayOutputStream();
        try (var capture = new PrintStream(bytes)) {
            System.setOut(capture);
            parser.parse(new String[]{"One", "-F", "Two", "--files", "Three", "--help", "-f"});
        } finally {
            System.setOut(stdout);
        }
        assertEquals(List.of("One", "Two", "Three"), calls);
        assertEquals("Input files", bytes.toString().strip());
    }
}
