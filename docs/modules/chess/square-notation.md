# Square notation

The library needs a shared way to display a board coordinate in a console or a
JavaFX view. A square contains a zero-based file and rank measured from White's
side. The constructor requires both coordinates to lie in the range 0–7.

```text
fileLetter = character with code point 'a' + file
rankNumber = rank + 1
return fileLetter followed by rankNumber
```

```mermaid
flowchart TD
    Start[File and rank] --> Range{Both in 0 through 7?}
    Range -->|No| Reject[Throw IllegalArgumentException]
    Range -->|Yes| Convert[Offset from letter a and add 1 to rank]
    Convert --> Label[Join both parts]
```

For file 4 and rank 3, the letter is e and the number is 4, so the result is
`e4`. Conversion takes constant time and space. The coordinate alone carries
no move, piece or board orientation information.

The implementation and its corner and invalid-coordinate examples are in
[Square.java](../../../chess/src/main/java/de/neitzel/chess/Square.java) and
[SquareTest.java](../../../chess/src/test/java/de/neitzel/chess/SquareTest.java).
