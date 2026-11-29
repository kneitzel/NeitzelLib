package de.neitzel.fx.control;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.jsoup.Jsoup;

/** Immutable prepared HTML, shareable between viewers without sharing external-image permission.
 * Preparation performs no network requests and may be expensive; call it off the FX thread.
 */
@lombok.RequiredArgsConstructor(access = lombok.AccessLevel.PACKAGE)
public final class HtmlDocument {
    /** Maximum input size accepted by the HTML parser. */
    private static final int MAX_BYTES = 32 * 1024 * 1024;
    /** Prepared HTML representation that avoids external image loads. */
    private final String offlineHtml;
    /** Prepared HTML representation that permits eligible remote images. */
    private final String externalImagesHtml;
    /** Whether the parsed document references eligible external images. */
    private final boolean hasExternalImages;

    /** Reads at most 32 MiB, detects the saved character encoding, and never modifies the file.
     * @param file filesystem location read or written by this operation
     * @return at most 32 MiB, detects the saved character encoding, and never modifies the file
     * @throws IOException if the input or output operation cannot be completed
     */
    public static HtmlDocument read(Path file) throws IOException {
        Objects.requireNonNull(file, "file");
        try (var input = Files.newInputStream(file)) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IOException("HTML exceeds the 32 MiB preview limit.");
            return HtmlPresentation.prepare(Jsoup.parse(new ByteArrayInputStream(bytes), null, ""));
        }
    }

    /**
     * Parses the supplied HTML for offline rendering and optional external images.
     *
     * @param html source markup supplied for presentation
     * @return parsed representation for offline and optional external-image rendering
     */
    public static HtmlDocument parse(String html) { return parse(html, null); }

    /** An optional HTTP(S) source address resolves relative images; it is never fetched.
     * @param html source markup supplied for presentation
     * @param source base URI for resolving relative references
     * @return parsed representation for offline and optional external-image rendering
     */
    public static HtmlDocument parse(String html, URI source) {
        Objects.requireNonNull(html, "html");
        if (source != null && httpUri(source.toString()) == null) {
            throw new IllegalArgumentException("HTML source must be an HTTP(S) address.");
        }
        if (html.length() > MAX_BYTES || html.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("HTML exceeds the 32 MiB preview limit.");
        }
        return HtmlPresentation.prepare(Jsoup.parse(html, source == null ? "" : source.toASCIIString()));
    }

    /**
     * Reports whether the parsed document contains remote image references.
     *
     * @return whether the parsed document contains remote image references
     */
    public boolean hasExternalImages() { return hasExternalImages; }
    /**
     * Renders the document with external image loads suppressed.
     *
     * @return prepared HTML representation that avoids external image loads
     */
    String offlineHtml() { return offlineHtml; }
    /**
     * Renders the document with the eligible remote images enabled.
     *
     * @return prepared HTML representation that permits eligible remote images
     */
    String externalImagesHtml() { return externalImagesHtml; }

    /**
     * Examines an image reference before including it in the rendered document.
     *
     * @param value reference text extracted from the document
     * @param base starting configuration or location for resolving the requested value
     * @return permitted image URI or the value signaling an unusable reference
     */
    static URI imageUri(String value, URI base) {
        if (value.isBlank()) return null;
        try {
            URI uri = new URI(value.startsWith("//") ? "https:" + value : value);
            if (!uri.isAbsolute() && base != null) uri = base.resolve(uri);
            return httpUri(uri.toString());
        } catch (URISyntaxException invalid) { return null; }
    }

    /**
     * Accepts references supported by the external HTTP image policy.
     *
     * @param value reference text extracted from the document
     * @return HTTP or HTTPS URI when accepted by the viewer policy
     */
    static URI httpUri(String value) {
        try {
            URI uri = new URI(value.strip());
            return uri.getHost() != null && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    ? uri : null;
        } catch (URISyntaxException invalid) { return null; }
    }
}
