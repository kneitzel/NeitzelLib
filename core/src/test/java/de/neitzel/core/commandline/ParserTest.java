package de.neitzel.core.commandline;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises the option boundary and help lookup under locale-sensitive casing. */
@Isolated
final class ParserTest {
    /** Reject null names and values before dispatch, including after a valid flag. */
    @Tag("CORE-10")
    @Test
    void rejectsNullBeforeAnyCallback() {
        var calls = new ArrayList<List<String>>();
        var parser = new Parser();
        parser.addParameter(Parameter.builder().name("--flag").callback(calls::add).build());
        parser.addParameter(Parameter.builder().name("--required").minNumberValues(1)
                .maxNumberValues(1).callback(calls::add).build());
        parser.addParameter(Parameter.builder().name("--optional").maxNumberValues(1)
                .callback(calls::add).build());
        parser.addParameter(Parameter.builder().name("default").isDefaultParameter(true)
                .maxNumberValues(2).callback(calls::add).build());
        for (String[] args : new String[][]{{null}, {"--flag", null}, {"--required", null},
                {"--optional", null}, {"value", null}, {"--flag", "--required", null}}) {
            var error = assertThrows(IllegalArgumentException.class, () -> parser.parse(args));
            assertEquals("Null argument at index " + (args.length - 1), error.getMessage());
            assertTrue(calls.isEmpty());
        }
    }

    /** Absent input dispatches nothing and an empty string remains a supplied value. */
    @Tag("CORE-10")
    @Test
    void acceptsEmptyInputAndPreservesEmptyValues() {
        var calls = new ArrayList<List<String>>();
        var parser = new Parser();
        parser.addParameter(Parameter.builder().name("--value").maxNumberValues(1)
                .callback(calls::add).build());
        parser.parse(null);
        parser.parse(new String[0]);
        assertTrue(calls.isEmpty());
        parser.parse(new String[]{"--value", ""});
        assertEquals(List.of(List.of("")), calls);
    }

    /** The validated sequence is stable even if a callback modifies the source array. */
    @Tag("CORE-10")
    @Test
    void dispatchesOnlyValidatedTokens() {
        var parser = new Parser();
        var values = new ArrayList<List<String>>();
        String[] input = {"--first", "--second", "original"};
        parser.addParameter(Parameter.builder().name("--first").callback(ignored -> input[2] = "changed").build());
        parser.addParameter(Parameter.builder().name("--second").minNumberValues(1)
                .maxNumberValues(1).callback(values::add).build());
        parser.parse(input);
        assertEquals(List.of(List.of("original")), values);
    }

    /** Checks that an upper-case alias starts a new option while mixed-case values survive parsing. */
    @Tag("CORE-07")
    @Test
    void resolvesAliasesWithoutChangingValues() {
        var previous = Locale.getDefault();
        var stdout = System.out;
        var bytes = new ByteArrayOutputStream();
        try (var capture = new PrintStream(bytes)) {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            var calls = new ArrayList<List<String>>();
            var parser = new Parser();
            parser.addParameter(Parameter.builder().name("--initial").maxNumberValues(1).callback(calls::add).build());
            parser.addParameter(Parameter.builder().name("--finish").alias("--alias").maxNumberValues(1)
                    .longDescription("finish help").callback(calls::add).build());
            parser.parse(new String[]{"--INITIAL", "--ALIAS", "MiXeD"});
            assertEquals(List.of(List.of(), List.of("MiXeD")), calls);
            System.setOut(capture);
            parser.helpCommandCallback(List.of("--ALIAS"));
            assertEquals("finish help", bytes.toString().strip());
            bytes.reset();
            parser.helpCommandCallback(null);
            String summary = bytes.toString();
            assertTrue(summary.contains("Moegliche Parameter"));
            bytes.reset();
            parser.helpCommandCallback(List.of());
            assertEquals(summary, bytes.toString());
        } finally {
            System.setOut(stdout);
            Locale.setDefault(previous);
        }
    }
}
