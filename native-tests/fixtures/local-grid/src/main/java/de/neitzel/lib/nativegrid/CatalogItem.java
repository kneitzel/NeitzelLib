package de.neitzel.lib.nativegrid;

/**
 * Immutable catalog row for declarative grouping and typed presentation.
 * @param id stable row key
 * @param title displayed product name
 * @param department grouping value
 */
public record CatalogItem(long id, String title, String department) {}
