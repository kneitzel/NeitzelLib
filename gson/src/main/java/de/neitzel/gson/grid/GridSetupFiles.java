package de.neitzel.gson.grid;

import de.neitzel.core.config.ApplicationDirectories;
import de.neitzel.grid.GridApplicationConfiguration;

import java.nio.file.Path;

/** Simple opt-in factory; constructing it does not create directories or read preferences. */
public final class GridSetupFiles {
    /** Initializes the grid setup files. */
    private GridSetupFiles() {}

    /**
     * Locates saved grid setups in the application's configuration directory.
     *
     * @param application application associated with the operation
     * @return saved grid setups in the application's configuration directory
     */
    public static GridApplicationConfiguration forApplication(String application) {
        return forApplication(
                application,
                ApplicationDirectories.configurationDirectory(application).resolve("grids"));
    }

    /**
     * Locates saved grid setups in the application's configuration directory.
     *
     * @param application application associated with the operation
     * @param gridDirectory configuration directory for saved grid setups
     * @return saved grid setups in the application's configuration directory
     */
    public static GridApplicationConfiguration forApplication(
            String application, Path gridDirectory) {
        return forApplication(application, gridDirectory, new GridSetupJson());
    }

    /**
     * Locates saved grid setups in the application's configuration directory.
     *
     * @param application application associated with the operation
     * @param gridDirectory configuration directory for saved grid setups
     * @param codecs JSON setup codecs used to read and write the stored setup
     * @return saved grid setups in the application's configuration directory
     */
    public static GridApplicationConfiguration forApplication(
            String application, Path gridDirectory, GridSetupJson codecs) {
        return new GridApplicationConfiguration(
                application, new JsonGridSetupStore(gridDirectory, codecs));
    }
}
