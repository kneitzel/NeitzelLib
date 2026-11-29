package de.neitzel.fx.injection.fixture;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

/** Supplies the entry fixture for {@code Entry}. */
@Getter
@Setter
@RequiredArgsConstructor
public final class Entry {
    /** Name used to resolve the requested entry. */
    private String name = "Ada";
}
