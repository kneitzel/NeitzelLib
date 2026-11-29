package de.neitzel.fx.example.grid;

import java.math.BigDecimal;

/** Immutable demo row; no FX-owned state is read on a worker.
 * @param id identifier used to look up this entry
 * @param name product or item label used in the grid row
 * @param category product category used for filtering and grouping
 * @param quantity number of product units represented by the row
 * @param price exact decimal unit price of the product
 */
public record Product(long id, String name, String category, Long quantity, BigDecimal price) {}
