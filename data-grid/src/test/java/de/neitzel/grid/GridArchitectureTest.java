package de.neitzel.grid;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.sql.Connection;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies that grid contracts can be used independently of their adapters. */
final class GridArchitectureTest {
    /** Keeps the production classes independent of UI, persistence and database adapters. */
    private static final ArchRule GRID_CONTRACTS_ARE_INDEPENDENT = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage(
                    "javafx..", "java.sql..", "javax.sql..", "com.google.gson..",
                    "de.neitzel.fx..", "de.neitzel.grid.jdbc..", "de.neitzel.gson..")
            .as("GRID-05: Grid contracts are independent of JavaFX, JDBC, Gson and their adapters");

    /** Checks all classes from the production output that contains the grid interface. */
    @Tag("GRID-05")
    @Test
    void productionClassesStayIndependentOfAdapters() {
        var productionLocation = GridSource.class.getProtectionDomain().getCodeSource().getLocation();
        var classes = new ClassFileImporter().importUrl(productionLocation);
        assertTrue(classes.contain(GridSource.class), "Grid production classes must be imported");
        GRID_CONTRACTS_ARE_INDEPENDENT.check(classes);
    }

    /** Proves the same rule identifies a JDBC dependency in a separately imported fixture. */
    @Tag("GRID-05")
    @Test
    void reportsTheJdbcFieldInTheCounterexample() {
        var classes = new ClassFileImporter().importClasses(JdbcGridFixture.class);
        var violation = assertThrows(AssertionError.class, () -> GRID_CONTRACTS_ARE_INDEPENDENT.check(classes));
        String message = violation.getMessage();
        assertTrue(message.contains("Field <" + JdbcGridFixture.class.getName() + ".connection>"), message);
        assertTrue(message.contains(Connection.class.getName()), message);
    }

    /**
     * Models an accidental JDBC dependency in a grid contract.
     *
     * @param connection the JDBC type the architecture rule forbids
     */
    private record JdbcGridFixture(Connection connection) {
    }
}
