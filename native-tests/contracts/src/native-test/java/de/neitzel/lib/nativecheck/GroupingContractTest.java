package de.neitzel.lib.nativecheck;

import de.neitzel.grid.FilterValue;
import de.neitzel.grid.GroupColumn;
import de.neitzel.grid.GroupPath;
import de.neitzel.grid.GroupProjection;
import de.neitzel.grid.GridRow;
import de.neitzel.grid.MemoryColumn;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Runs a public DataGrid contract through both Maven test launchers. */
@DisabledIfSystemProperty(named = "native.tests.mode", matches = "skipped")
class GroupingContractTest {

    /** Creates the fixture used by Jupiter. */
    GroupingContractTest() {}

    /**
     * Checks the runner and a resource supplied only on the test classpath.
     *
     * @throws IOException if the test resource cannot be read
     */
    @BeforeEach
    void verifyFixture() throws IOException {
        boolean nativeRuntime = "runtime".equals(System.getProperty("org.graalvm.nativeimage.imagecode"));
        assertEquals(nativeRuntime ? "native" : "jvm", System.getProperty("native.tests.runtime"),
                "Launcher must identify the runtime in which it actually runs");
        try (var resource = getClass().getResourceAsStream("/contract-mode.txt")) {
            assertNotNull(resource, "Missing test resource contract-mode.txt");
            assertEquals("grouping", new String(resource.readAllBytes(), StandardCharsets.UTF_8).strip());
        }
    }

    /** Keeps stable keys within a group of rows sharing a displayed category. */
    @Test
    void groupsRowsByCategory() {
        var category = new GroupColumn<String>("category", MemoryColumn.Kind.TEXT,
                FilterValue.Text::new, GroupColumn::display);
        var source = List.of(new GridRow<>(7, "tools"), new GridRow<>(9, "books"), new GridRow<>(4, "tools"));
        var groups = GroupProjection.project(GroupProjection.capture(source, List.of(category)), List.of("category"));
        var tools = groups.stream().filter(group -> group.label().equals("tools")).findFirst().orElseThrow();
        assertEquals(List.of(7, 4), tools.rows().stream().map(GridRow::key).toList());
    }

    /** Provides a selectable case that can fail in the Native Image while the JVM remains green. */
    @Test
    void preservesExpectedRuntimeValue() {
        boolean nativeRuntime = "runtime".equals(System.getProperty("org.graalvm.nativeimage.imagecode"));
        boolean failNative = "native-assertion".equals(System.getProperty("native.tests.mode"));
        String fixtureKey = nativeRuntime && failNative ? "broken" : "reference";
        var path = new GroupPath(List.of(new GroupPath.Segment("category", new FilterValue.Text(fixtureKey))));
        assertEquals(new FilterValue.Text("reference"), path.segments().getFirst().value(),
                "Native assertion control must report the changed value");
    }
}
