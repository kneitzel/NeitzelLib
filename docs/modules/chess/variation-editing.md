# Reversible variation editing

An editor owns its copy of a document. Each edit acts on the current
tree and stores its previous content when it changes the document.
Node values are immutable, so the undo history can share the unchanged
positions, child lists and comments. New edits clear the redo stack.
Selecting a move that already exists keeps both stacks.

```text
save the current document content
apply the operation
if the operation fails, restore the saved content
if the content changed, push the saved version and clear redo
```

```mermaid
flowchart TD
    Edit[Edit request] --> Snapshot[Capture current content]
    Snapshot --> Apply[Apply changes]
    Apply --> Success{Succeeded?}
    Success -->|No| Restore[Restore captured content]
    Success -->|Yes| Changed{Document changed?}
    Changed -->|Yes| History[Save undo version and clear redo]
    Changed -->|No| Keep[Keep current history]
```

Suppose e5 and c5 are alternatives after e4. Promoting c5 places it
first without changing its identity. Removing c5 removes all its
descendants. Undo restores those identities, child order and comments.
Redo removes the same branch again. A new line receives fresh identities
after undo, keeping old references from resolving to unrelated nodes.

Subtree insertion visits the source in child order and checks each move
on its destination path. A repeated continuation keeps its existing
annotations. If any move is illegal, the editor restores the entire
destination. Reordering checks that the new child list is a permutation
of the existing children. The editor snapshots the node index per change,
so the initial history implementation takes linear space per change in
the number of indexed nodes. Node content is shared across snapshots.

See [VariationEditor.java](../../../chess/src/main/java/de/neitzel/chess/study/VariationEditor.java)
and the [editor tests](../../../chess/src/test/java/de/neitzel/chess/study/VariationEditorTest.java).
