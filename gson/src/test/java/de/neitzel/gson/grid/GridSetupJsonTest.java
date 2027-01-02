package de.neitzel.gson.grid;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;

import de.neitzel.grid.*;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;

/** Exercises grid setup json through its observable behavior and failure cases. */
class GridSetupJsonTest {

    /** Creates the GridSetupJsonTest fixture. */
    GridSetupJsonTest() {}

    /**
     * Provides the setup step used by {@code GridSetupJsonTest}.
     *
     * @param condition predicate checked against each candidate value
     * @param page bounded page or all-row selection
     * @return the setup step used by {@code GridSetupJsonTest}
     */
    static GridSetup setup(FilterCondition condition, PageRequest page) {
        return new GridSetup(
                1,
                "catalog",
                2,
                List.of(new GridSetup.ColumnState("x", "decimal", new ColumnWidth.Default())),
                List.of(new SortKey("x", SortKey.Direction.DESCENDING)),
                List.of(condition),
                page);
    }

    /** Checks that round trips every built in and exact typed checklist without runtime state. */
    @Test
    void roundTripsEveryBuiltInAndExactTypedChecklistWithoutRuntimeState() {
        var json = new GridSetupJson();
        for (var condition :
                List.of(
                        new TextFilter("x", TextFilter.Operator.EQUALS, " %_ ", false),
                        new NumericFilter(
                                "x",
                                NumericFilter.Operator.RANGE,
                                new BigDecimal("1.23000000000000000000000001"),
                                new BigDecimal("999999999999999999.99")),
                        new MissingFilter("x", true),
                        new ValueFilter(
                                "x",
                                Set.of(
                                        new FilterValue.IntegerValue(Long.MAX_VALUE),
                                        new FilterValue.Text(""),
                                        new FilterValue.Decimal(new BigDecimal("1.20")),
                                        new FilterValue.BooleanValue(false)),
                                true))) {
            for (var page : List.of(new PageRequest.All(), new PageRequest.Paged(0, 50))) {
                var setup = setup(condition, page);
                String encoded = json.encode(setup);
                assertEquals(setup, json.decode(encoded));
                assertFalse(encoded.contains("pageIndex"));
                assertFalse(encoded.contains("approval"));
                assertFalse(encoded.contains("selectedKey"));
            }
        }
    }

    /** Verifies that the implementation rejects malformed future duplicate and unregistered data. */
    @Tag("JSON-02")
    @Test
    void rejectsMalformedFutureDuplicateAndUnregisteredData() {
        var json = new GridSetupJson();
        String valid =
                json.encode(setup(new MissingFilter("x", false), new PageRequest.Paged(0, 50)));
        for (String invalid :
                List.of(
                        valid.replace("\"formatVersion\": 1", "\"formatVersion\": 2"),
                        valid.replace("\"formatVersion\": 1", "\"formatVersion\": 1.5"),
                        valid.replace("\"missing\": false", "\"missing\": \"false\""),
                        valid.replace("\"size\": 50", "\"size\": 50, \"pageIndex\": 5"),
                        valid.replace("\"version\": 1", "\"version\": 9"),
                        valid.replace("neitzel.missing", "missing.registration"),
                        "{\"formatVersion\":1,\"formatVersion\":1}",
                        valid + "{}"))
            assertThrows(IllegalArgumentException.class, () -> json.decode(invalid), invalid);
        assertThrows(
                IllegalArgumentException.class,
                () -> json.encode(setup(new Custom("x", "secret"), new PageRequest.All())));
    }

    /**
     * Test data carrying column id, value for {@code GridSetupJsonTest}.
     *
     * @param columnId identifier of the column in the query schema
     * @param value payload for the application-defined filter codec
     */
    record Custom(String columnId, String value) implements FilterCondition {
        /**
         * Supplies the stable identifier used to match this condition to its evaluator or codec.
         *
         * @return the stable identifier used to match this condition to its evaluator or codec
         */
        public String typeId() {
            return "app.custom";
        }
    }

    /** Checks that custom codecs are explicit versioned and identity checked. */
    @Test
    void customCodecsAreExplicitVersionedAndIdentityChecked() {
        var json = new GridSetupJson();
        json.register(
                new GridSetupJson.FilterCodec() {
                    /** {@inheritDoc} */
                    public String typeId() {
                        return "app.custom";
                    }

                    /** {@inheritDoc} */
                    public int version() {
                        return 3;
                    }

                    /** {@inheritDoc} */
                    public JsonObject encode(FilterCondition c) {
                        var d = new JsonObject();
                        d.addProperty("value", ((Custom) c).value());
                        return d;
                    }

                    /** {@inheritDoc} */
                    public FilterCondition decode(String column, int version, JsonObject d) {
                        return new Custom(column, d.get("value").getAsString());
                    }
                });
        var saved = setup(new Custom("x", "hello"), new PageRequest.All());
        assertEquals(saved, json.decode(json.encode(saved)));
        assertThrows(
                IllegalArgumentException.class,
                () -> json.decode(json.encode(saved).replace("\"version\": 3", "\"version\": 4")));
    }

    /** Checks that width intent survives and non finite negative or unknown width fails. */
    @Test
    void widthIntentSurvivesAndNonFiniteNegativeOrUnknownWidthFails() {
        var json = new GridSetupJson();
        var s = setup(new MissingFilter("x", false), new PageRequest.Paged(0, 50));
        var explicit =
                new GridSetup(
                        1,
                        s.definitionId(),
                        s.definitionVersion(),
                        List.of(
                                new GridSetup.ColumnState(
                                        "x", "decimal", new ColumnWidth.Explicit(175.5))),
                        s.sort(),
                        s.filters(),
                        s.page());
        String encoded = json.encode(explicit);
        assertEquals(explicit, json.decode(encoded));
        for (String invalid :
                List.of(
                        encoded.replace("175.5", "-1"),
                        encoded.replace("175.5", "1e999"),
                        encoded.replace("explicit", "automatic")))
            assertThrows(IllegalArgumentException.class, () -> json.decode(invalid));
    }

    /** Exercises both supported schemas and verifies that the version guard rejects a future one. */
    @Tag("JSON-02")
    @Test
    void selectsSchemasOnlyForVersionsOneAndTwo() {
        var json = new GridSetupJson();
        var first = setup(new MissingFilter("x", false), new PageRequest.Paged(0, 50));
        var second = new GridSetup(2, first.definitionId(), first.definitionVersion(),
                first.columns(), first.sort(), first.filters(), first.page(),
                new GroupingSetup(List.of("x"), List.of()));
        assertEquals(first, json.decode(json.encode(first)));
        String groupingFormat = json.encode(second);
        assertEquals(second, json.decode(groupingFormat));

        String future = groupingFormat.replace("\"formatVersion\": 2", "\"formatVersion\": 3");
        var error = assertThrows(IllegalArgumentException.class, () -> json.decode(future));
        assertEquals("Unsupported setup format version: 3", error.getMessage());
    }
}
