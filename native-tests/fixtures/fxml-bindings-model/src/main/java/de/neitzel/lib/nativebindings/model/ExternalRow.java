package de.neitzel.lib.nativebindings.model;

/**
 * Row supplied by a compiled dependency without generated metadata.
 * @param id stable row key
 * @param title title displayed in the declarative column
 */
public record ExternalRow(int id, String title) {}
