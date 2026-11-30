package de.neitzel.fx.example.grid;

import de.neitzel.fx.view.ResultRow;

import javafx.fxml.*;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;

import java.io.IOException;
import java.util.Map;

/** A fresh FXML row bound once to an immutable Product. */
public final class ProductRow {

    /** Creates an instance of {@code ProductRow}. */
    public ProductRow() {}

    /** FXML-injected {@code Label} for identifier used to look up this entry. */
    @FXML private Label id;
    /** FXML-injected {@code Label} for name used to resolve the requested entry. */
    @FXML private Label name;
    /** FXML-injected {@code Label} for product category used for filtering and grouping. */
    @FXML private Label category;
    /** FXML-injected {@code Label} for number of product units represented by the row. */
    @FXML private Label quantity;
    /** FXML-injected {@code Label} for exact decimal unit price of the product. */
    @FXML private Label price;

    /**
     * Builds the FXML row view used to display a product.
     *
     * @param p product model rendered in the row
     * @return the FXML row view used to display a product
     */
    public static ResultRow create(Product p) {
        try {
            var loader = new FXMLLoader(ProductRow.class.getResource("ProductRow.fxml"));
            HBox root = loader.load();
            ProductRow c = loader.getController();
            c.id.setText(Long.toString(p.id()));
            c.name.setText(show(p.name()));
            c.category.setText(show(p.category()));
            c.quantity.setText(show(p.quantity()));
            c.price.setText(show(p.price()));
            return new ResultRow(
                    root,
                    Map.of(
                            "id",
                            c.id,
                            "name",
                            c.name,
                            "category",
                            c.category,
                            "quantity",
                            c.quantity,
                            "price",
                            c.price),
                    () -> {});
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load product row", e);
        }
    }

    /**
     * Updates the row controls from a product model.
     *
     * @param v value supplied for conversion
     * @return display text for the supplied cell value
     */
    private static String show(Object v) {
        return v == null ? "(missing)" : v.toString();
    }
}
