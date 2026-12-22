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

/** Exercises the option boundary and help lookup under locale-sensitive casing. */
@Isolated
final class ParserTest {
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
        } finally {
            System.setOut(stdout);
            Locale.setDefault(previous);
        }
    }
}
