package de.neitzel.fx.docking;

import lombok.Getter;
import lombok.Setter;
import java.util.Optional;

/** Attachment options. Additional policies are introduced with their operations. */
@Getter @Setter
public final class DockingOptions {

    /** Creates an instance of {@code DockingOptions}. */
    public DockingOptions() {}

    /**
     * Policy governing how a primary-stage close request reaches the workspace.
     * @return policy governing how a primary-stage close request reaches the workspace
     * @param mainWindowCloseMode policy governing how a primary-stage close request reaches the workspace
     */
    private MainWindowCloseMode mainWindowCloseMode = MainWindowCloseMode.AUTOMATIC;
    /**
     * Application decision evaluated before committing workspace shutdown.
     * @return application decision evaluated before committing workspace shutdown
     * @param beforeShutdown application decision evaluated before committing workspace shutdown
     */
    private java.util.function.Function<ShutdownRequest, java.util.concurrent.CompletionStage<ShutdownDecision>> beforeShutdown =
            request -> java.util.concurrent.CompletableFuture.completedFuture(ShutdownDecision.PROCEED);
    /**
     * Translations for docking actions, failure codes and application message keys. At attachment the manager
     * copies string entries from an ordinary bundle. A {@link de.neitzel.fx.i18n.Messages} catalog obtained
     * from {@link de.neitzel.fx.i18n.Localizer#forClass(Class)} supplies translations in its current locale
     * whenever the manager resolves a label. Missing overrides use the built-in docking wording.
     *
     * -- GETTER --
     * Returns the translation source configured for attachment. The manager snapshots ordinary bundle entries
     * and consults a {@link de.neitzel.fx.i18n.Messages} catalog in its current locale.
     * @return configured bundle, or {@code null} for the built-in docking wording
     *
     * -- SETTER --
     * Selects the translation source for subsequent attachments. The manager copies ordinary bundle entries
     * at attachment. Pass {@link de.neitzel.fx.i18n.Localizer#forClass(Class)} to have labels resolved in the
     * catalog's current locale each time they are requested.
     * @param resourceBundle application translations, or {@code null} for the built-in docking wording
     */
    private java.util.ResourceBundle resourceBundle;
    /**
     * Application policy checked before installing the proposed docking target.
     * @return application policy checked before installing the proposed docking target
     * @param placementRule application policy checked before installing the proposed docking target
     */
    private PlacementRule placementRule = (dockable, target) -> Optional.empty();
    /**
     * Destination used when a requested placement cannot be restored.
     * @return destination used when a requested placement cannot be restored
     * @param fallbackTarget destination used when a requested placement cannot be restored
     */
    private DockTarget fallbackTarget;
    /**
     * Application hook configuring a prepared floating stage.
     * @return application hook configuring a prepared floating stage
     * @param floatingWindowCustomizer application hook configuring a prepared floating stage
     */
    private java.util.function.Consumer<FloatingWindowConfiguration> floatingWindowCustomizer = configuration -> { };
}
