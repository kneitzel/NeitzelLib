package de.neitzel.gson.grid;

import de.neitzel.grid.*;

import java.nio.file.Path;

/** Separate-process CAS probe, deliberately independent of JUnit scheduling. */
public final class GridStoreRace {

    /** Creates the GridStoreRace fixture. */
    public GridStoreRace() {}

    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    public static void main(String[] args) throws Exception {
        var store = new JsonGridSetupStore(Path.of(args[0]), new GridSetupJson());
        try {
            store.save(new GridSetupStore.Key("records", null), args[1], GridFileStoreTest.setup());
        } catch (GridSetupStore.Conflict expected) {
            System.exit(3);
        }
    }
}
