# Variation tree

A node stores the position reached by one path. The root has neither an
incoming move nor a parent. Child identities are ordered, with the
first child extending the main line. Node identities stay stable after
appending a sibling.

```text
find the selected parent
if the move already appears among its children, return that node
verify and play the move from the parent's position
assign an identity and append it to the ordered children
```

```mermaid
flowchart TD
    Start[Selected parent and proposed move] --> Exists{Existing child for this move?}
    Exists -->|Yes| Select[Return that identity]
    Exists -->|No| Validate[Validate and play at the parent]
    Validate --> New[Assign identity and append child]
```

For example, after e4, Black can choose e5 or c5. Both are children of
the e4 node. To inspect c5, follow its parent links to e4 and the root,
then reverse that list to get the chronology.

```mermaid
flowchart LR
    Root[Initial position] --> E4[e4]
    Root --> D4[d4]
    E4 --> E5[e5]
    E4 --> C5[c5]
```

Two sequences may transpose to the same board. Nf3 Nf6 Nc3 Nc6 and
Nc3 Nc6 Nf3 Nf6 reach equal position snapshots but keep separate nodes.
Repetition and later annotations belong to the selected path.

Append checks the children of one node and verifies one move. Walking
the path takes time and space linear in its depth. Returned node and
path snapshots can be kept for reading while the tree grows.

See [VariationTree.java](../../../chess/src/main/java/de/neitzel/chess/study/VariationTree.java)
and its [regression tests](../../../chess/src/test/java/de/neitzel/chess/study/VariationTreeTest.java).
