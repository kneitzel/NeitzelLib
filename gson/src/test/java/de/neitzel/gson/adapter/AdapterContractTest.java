package de.neitzel.gson.adapter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Verifies the two JSON adapters as registered with Gson. */
final class AdapterContractTest {

    /** Creates the test suite. */
    AdapterContractTest() {
    }

    /** Preserves fractional seconds and rejects a malformed timestamp. */
    @Test
    void roundTripsAnInstant() {
        var gson = new GsonBuilder().registerTypeAdapter(Instant.class, new InstantTypeAdapter()).create();
        var time = Instant.parse("2026-01-02T03:04:05.123456789Z");
        assertEquals("\"2026-01-02T03:04:05.123456789Z\"", gson.toJson(time));
        assertEquals(time, gson.fromJson(gson.toJson(time), Instant.class));
        assertThrows(JsonParseException.class, () -> gson.fromJson("\"not-a-timestamp\"", Instant.class));
    }

    /** Omits a named field on write and delegates reads and null handling to Gson. */
    @Test
    void omitsOnlyTheSelectedFieldOnWrite() {
        var adapter = new ExcludeFieldsAdapter<>(Sample.class, Set.of("internal"), new GsonBuilder());
        var gson = new GsonBuilder().registerTypeAdapter(Sample.class, adapter.nullSafe()).create();
        String json = gson.toJson(new Sample("visible", "private"));
        assertFalse(JsonParser.parseString(json).getAsJsonObject().has("internal"));
        assertEquals(new Sample("visible", null), gson.fromJson(json, Sample.class));
        assertEquals(new Sample("visible", "accepted"), gson.fromJson(
                "{\"name\":\"visible\",\"internal\":\"accepted\"}", Sample.class));
        assertEquals("null", gson.toJson(null, Sample.class));
        assertNull(gson.fromJson("null", Sample.class));
    }

    /**
     * Payload used to distinguish included and excluded fields.
     *
     * @param name public field
     * @param internal excluded field
     */
    private record Sample(String name, String internal) {
    }
}
