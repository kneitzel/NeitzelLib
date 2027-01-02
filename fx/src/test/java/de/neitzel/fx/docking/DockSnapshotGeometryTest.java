package de.neitzel.fx.docking;

import java.util.List;
import java.util.Map;
import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Exercises numerical geometry rules through the production snapshot validator. */
final class DockSnapshotGeometryTest {

    /** Creates the test suite. */
    DockSnapshotGeometryTest() {
    }

    /** Accepts the root sentinel and both finite positive endpoints. */
    @Tag("FX-12")
    @Test
    void acceptsDefaultRootAndFinitePositiveSizes() {
        assertNull(validate(-1, Double.MIN_VALUE, Double.MAX_VALUE));
        assertNull(validate(Double.MAX_VALUE, Double.MAX_VALUE, Double.MIN_VALUE));
        rejects(validate(1, -1, 1), "Invalid remembered group size");
    }

    /**
     * Rejects each nonpositive or nonfinite value for both the root and group settings.
     *
     * @param value invalid dimension for either field
     */
    @Tag("FX-12")
    @ParameterizedTest
    @ValueSource(doubles = {0.0, -0.0, -2.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void rejectsInvalidRootAndGroupDimensions(double value) {
        rejects(validate(value, 1, 1), "Invalid root extent");
        rejects(validate(1, value, 1), "Invalid remembered group size");
    }

    /**
     * Rejects a floating width accepted by the rectangle type but outside the snapshot contract.
     *
     * @param width invalid floating width
     */
    @Tag("FX-12")
    @ParameterizedTest
    @ValueSource(doubles = {0.0, -0.0, Double.NaN, Double.POSITIVE_INFINITY})
    void rejectsInvalidFloatingWidth(double width) {
        rejects(validate(1, 1, width), "Invalid floating bounds");
    }

    /**
     * Validates a synthetic snapshot with one main root and a floating rectangle.
     *
     * @param rootWidth preferred width of the main root
     * @param groupWidth expanded width of its group
     * @param floatingWidth width of the floating window
     * @return the failure, or {@code null} for an accepted snapshot
     */
    private static DockFailure validate(double rootWidth, double groupWidth, double floatingWidth) {
        var area = new DockAreaId("dock");
        var settings = LayoutSnapshot.GroupSettings.capture(new DockGroupDefinition("dock"));
        var group = new LayoutSnapshot.Group(List.of(area), new DockGroupId("group"), area, settings,
                false, groupWidth, 1, List.of(), null);
        var root = new LayoutSnapshot.Root(LayoutSnapshot.Placement.CENTER, rootWidth, 1, group);
        var main = new LayoutSnapshot.Window(new DockWindowId("main"), true, null, List.of(root));
        var floating = new LayoutSnapshot.Window(new DockWindowId("floating"), false,
                new Rectangle2D(0, 0, floatingWidth, 1), List.of());
        var snapshot = new LayoutSnapshot(LayoutSnapshot.CURRENT_VERSION, List.of(main, floating),
                null, Map.of(), Map.of());
        return DockSnapshotValidation.validate(snapshot, ignored -> { });
    }

    /**
     * Checks that the requested geometry rule caused the rejection.
     *
     * @param failure validator result
     * @param reason expected cause message
     */
    private static void rejects(DockFailure failure, String reason) {
        assertNotNull(failure);
        assertEquals(DockFailure.Code.INVALID_SNAPSHOT, failure.code());
        assertEquals(reason, failure.cause().getMessage());
    }
}
