package de.neitzel.fx.example.preview;

import de.neitzel.fxdesigner.preview.PreviewSession;
import de.neitzel.fx.view.ViewDependencies;

/** The sample owns no timers, network connections or background work to release.
 * @param <M> model type
 * @param model application object represented by the view or result row
 * @param context context in which the operation resolves its inputs
 */
record SampleSession<M>(M model, ViewDependencies context)
        implements PreviewSession<M, ViewDependencies> {
    /** {@inheritDoc} */
    @Override
    public void close() {}
}
