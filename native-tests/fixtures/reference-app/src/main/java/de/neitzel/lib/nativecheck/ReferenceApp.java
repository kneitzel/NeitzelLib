package de.neitzel.lib.nativecheck;

import de.neitzel.grid.FilterValue;
import de.neitzel.grid.GroupPath;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Command-line reference consumer with a packaged resource and a DataGrid dependency. */
public final class ReferenceApp {

    /** Prevents construction of the command-line entry point. */
    private ReferenceApp() {}

    /**
     * Prints a result derived from the embedded resource and a group path.
     *
     * @param args unused command-line arguments
     * @throws IOException if the packaged resource cannot be read
     */
    public static void main(String[] args) throws IOException {
        try (var input = ReferenceApp.class.getResourceAsStream("/fixture-value.txt")) {
            if (input == null) {
                System.err.println("Missing packaged resource fixture-value.txt");
                System.exit(2);
                return;
            }
            String label = new String(input.readAllBytes(), StandardCharsets.UTF_8).strip();
            var path = new GroupPath(List.of(new GroupPath.Segment(label, new FilterValue.Text("sample"))));
            System.out.printf("group=%s depth=%d%n", label, path.segments().size());
        }
    }
}
