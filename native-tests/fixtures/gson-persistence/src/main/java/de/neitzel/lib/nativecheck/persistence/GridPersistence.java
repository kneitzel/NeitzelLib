package de.neitzel.lib.nativecheck.persistence;

import com.google.gson.JsonObject;
import de.neitzel.grid.ColumnWidth;
import de.neitzel.grid.FilterCondition;
import de.neitzel.grid.FilterValue;
import de.neitzel.grid.GridSetup;
import de.neitzel.grid.GridSetupStore;
import de.neitzel.grid.GroupPath;
import de.neitzel.grid.GroupingSetup;
import de.neitzel.grid.MissingFilter;
import de.neitzel.grid.PageRequest;
import de.neitzel.grid.SortKey;
import de.neitzel.gson.grid.GridSetupJson;
import de.neitzel.gson.grid.JsonGridSetupStore;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Exercises the public, versioned grid-setup file store. */
final class GridPersistence {
    /** Identity shared by the independent store processes. */
    private static final GridSetupStore.Key KEY = new GridSetupStore.Key("catalog", "workspace");
    /** Stable identifier of the application filter codec. */
    private static final String CODEC_ID = "fixture.prefix";

    /** Prevents construction of this process command handler. */
    private GridPersistence() {}

    /**
     * Performs one store operation without sharing process state with other calls.
     *
     * @param directory directory containing actual store files
     * @param args command-line operation, directory and operation-specific arguments
     * @throws IOException if a store cannot be read or written
     */
    static void run(Path directory, String[] args) throws IOException {
        var json = new GridSetupJson();
        if (!"grid-unknown".equals(args[0])) {
            json.register(new PrefixCodec());
        }
        var store = new JsonGridSetupStore(directory, json);
        switch (args[0]) {
            case "grid-path" -> System.out.println(store.path(KEY).getFileName());
            case "grid-write" -> write(store, args[2], args[3]);
            case "grid-read" -> read(store, setup(args[2]), args[3]);
            case "grid-legacy" -> read(store, legacySetup(), args[2]);
            case "grid-unknown", "grid-corrupt" -> rejected(store);
            default -> throw new IllegalArgumentException("Unknown operation: " + args[0]);
        }
    }

    /**
     * Saves the requested setup and reports a stale revision with exit status three.
     *
     * @param store setup store shared with other processes
     * @param expected expected file revision or the absent revision token
     * @param prefix custom filter value distinguishing this writer
     * @throws IOException if the file cannot be written
     */
    private static void write(JsonGridSetupStore store, String expected, String prefix)
            throws IOException {
        try {
            System.out.println("written " + store.save(KEY, expected, setup(prefix)));
        } catch (GridSetupStore.Conflict conflict) {
            System.out.println("conflict " + conflict.getMessage());
            System.exit(3);
        }
    }

    /**
     * Verifies the contents and digest returned by a successful read.
     *
     * @param store setup store shared with other processes
     * @param expected setup expected after decoding
     * @param revision digest of the bytes on disk
     * @throws IOException if the setup file cannot be read
     */
    private static void read(JsonGridSetupStore store, GridSetup expected, String revision)
            throws IOException {
        var stored = store.load(KEY);
        if (!expected.equals(stored.setup())
                || !revision.equals(stored.revision())
                || !revision.equals(store.revision(KEY))) {
            throw new IllegalStateException("Unexpected persisted setup or revision: " + stored);
        }
        System.out.println("grid-read");
    }

    /**
     * Reports decoder rejection with exit status four while preserving I/O failures.
     *
     * @param store setup store shared with other processes
     * @throws IOException if the setup file cannot be read
     */
    private static void rejected(JsonGridSetupStore store) throws IOException {
        try {
            store.load(KEY);
        } catch (IllegalArgumentException rejection) {
            System.out.println(rejection.getMessage());
            System.exit(4);
            return;
        }
        throw new IllegalStateException("Expected the saved setup to be rejected");
    }

    /**
     * Creates a setup that exercises the version-two format and custom codec.
     *
     * @param prefix custom filter value distinguishing this writer
     * @return expected current setup
     */
    private static GridSetup setup(String prefix) {
        return new GridSetup(
                2,
                "catalog",
                3,
                List.of(
                        new GridSetup.ColumnState("name", "text", new ColumnWidth.Explicit(175.5)),
                        new GridSetup.ColumnState("department", "text", new ColumnWidth.Default())),
                List.of(new SortKey("name", SortKey.Direction.DESCENDING)),
                List.of(new Prefix("name", prefix), new MissingFilter("department", false)),
                new PageRequest.Paged(0, 40),
                new GroupingSetup(
                        List.of("department"),
                        List.of(new GroupingSetup.Choice(
                                new GroupPath(List.of(
                                        new GroupPath.Segment("department", new FilterValue.Text("Books")))),
                                true))));
    }

    /**
     * Describes the setup expected from the committed version-one document.
     *
     * @return expected legacy setup
     */
    private static GridSetup legacySetup() {
        return new GridSetup(
                1,
                "catalog",
                2,
                List.of(new GridSetup.ColumnState("name", "text", new ColumnWidth.Default())),
                List.of(new SortKey("name", SortKey.Direction.ASCENDING)),
                List.of(),
                new PageRequest.All());
    }

    /**
     * Application-defined filter.
     *
     * @param columnId column selected by the filter
     * @param prefix prefix persisted as the codec payload
     */
    private record Prefix(String columnId, String prefix) implements FilterCondition {
        /** {@inheritDoc} */
        @Override
        public String typeId() {
            return CODEC_ID;
        }
    }

    /** Explicit codec supplied by the consumer without reflective model access. */
    private static final class PrefixCodec implements GridSetupJson.FilterCodec {
        /** Creates the stateless application filter codec. */
        private PrefixCodec() {}

        /** {@inheritDoc} */
        @Override
        public String typeId() {
            return CODEC_ID;
        }

        /** {@inheritDoc} */
        @Override
        public int version() {
            return 3;
        }

        /** {@inheritDoc} */
        @Override
        public JsonObject encode(FilterCondition condition) {
            var data = new JsonObject();
            data.addProperty("prefix", ((Prefix) condition).prefix());
            return data;
        }

        /** {@inheritDoc} */
        @Override
        public FilterCondition decode(String column, int version, JsonObject data) {
            return new Prefix(column, data.get("prefix").getAsString());
        }
    }
}
