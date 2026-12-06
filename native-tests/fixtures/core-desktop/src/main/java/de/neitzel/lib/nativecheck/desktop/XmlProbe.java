package de.neitzel.lib.nativecheck.desktop;

import de.neitzel.core.util.XmlUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Checks the JAXP parser and transformer selected by core's public XML helpers. */
public final class XmlProbe {

    /** This application runs through its entry point. */
    private XmlProbe() {
    }

    /**
     * Validates and formats a well-formed file and verifies that malformed XML is rejected.
     * @param args paths of the well-formed and malformed XML fixtures
     * @throws IOException if either fixture file cannot be read
     */
    public static void main(String[] args) throws IOException {
        String valid = Files.readString(Path.of(args[0]));
        String invalid = Files.readString(Path.of(args[1]));
        String formatted = XmlUtils.format(valid);
        if (!XmlUtils.checkXml(valid) || !XmlUtils.checkXml(formatted)
                || !formatted.contains("\n    <message>one &amp; two</message>")) {
            throw new AssertionError("XML could not be formatted and parsed with its escaped text intact");
        }
        if (XmlUtils.checkXml(invalid) || !XmlUtils.format(invalid).equals(invalid)) {
            throw new AssertionError("Malformed XML was accepted or rewritten");
        }
        System.out.println("PASS JAXP parse, format and malformed XML");
    }
}
