package de.neitzel.core.config;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises application directories through its observable behavior and failure cases. */
class ApplicationDirectoriesTest {

    /** Creates the ApplicationDirectoriesTest fixture. */
    ApplicationDirectoriesTest() {}

    /** Checks that mac preferences use application support. */
    @Test void macPreferencesUseApplicationSupport() {
        assertEquals(Path.of("/Users/test/Library/Application Support/ActiveSideDeviceFX"),
                ApplicationDirectories.configurationDirectory("ActiveSideDeviceFX", "Mac OS X", Path.of("/Users/test"), Map.of()));
    }
    /** Checks that platform overrides use native folders without relative paths. */
    @Tag("CORE-06")
    @Test void platformOverridesUseNativeFoldersWithoutRelativePaths() {
        assertEquals(Path.of("/roaming/ActiveSideDeviceFX"), ApplicationDirectories.configurationDirectory(
                "ActiveSideDeviceFX", "Windows 11", Path.of("/users/test"), Map.of("APPDATA", "/roaming")));
        assertEquals(Path.of("/users/test/AppData/Roaming/ActiveSideDeviceFX"), ApplicationDirectories.configurationDirectory(
                "ActiveSideDeviceFX", "Windows 11", Path.of("/users/test"), Map.of()));
        assertEquals(Path.of("/config/ActiveSideDeviceFX"), ApplicationDirectories.configurationDirectory(
                "ActiveSideDeviceFX", "Linux", Path.of("/home/test"), Map.of("XDG_CONFIG_HOME", "/config")));
        assertEquals(Path.of("/home/test/.config/ActiveSideDeviceFX"), ApplicationDirectories.configurationDirectory(
                "ActiveSideDeviceFX", "Linux", Path.of("/home/test"), Map.of("XDG_CONFIG_HOME", "relative")));
    }
    /** Checks that application name cannot escape its native directory. */
    @Test void applicationNameCannotEscapeItsNativeDirectory() {
        for (String invalid : new String[]{"", ".", "..", "../elsewhere", "/absolute", "nested/name", "nested\\name"}) {
            assertThrows(IllegalArgumentException.class, () -> ApplicationDirectories.configurationDirectory(
                    invalid, "Linux", Path.of("/home/test"), Map.of()), invalid);
        }
    }
}
