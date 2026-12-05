package eu.domibus.core.property.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Subset reader for one component catalog: captures each {@code [HARMONY_X]} block's
 * {@code translate} field (last write wins, the bash driver's duplicate-key rule). A
 * {@code translate} row is the only eligibility criterion, and every other catalog field is
 * ignored here: the bootstrap applies the kinds and their sub-fields before the JVM starts. Reads
 * exactly one component {@code .ini}: the shared+component merge is a resolve-time concern.
 *
 * <p>Both copies must stay identical.
 */
public final class HarmonyTranslateReader {

    private final Path catalogPath;

    public HarmonyTranslateReader(Path catalogPath) {
        this.catalogPath = catalogPath;
    }

    /**
     * Parses the catalog into HARMONY name to translate row, in file order. A missing or unreadable
     * catalog fails fast: a check over a catalog that is not there would report nothing wrong.
     */
    public Map<String, HarmonyTranslateRow> read() {
        if (catalogPath == null || !Files.isReadable(catalogPath)) {
            throw new IllegalStateException("The component catalog at [" + catalogPath
                    + "] is missing or not readable. Refusing to check a catalog that cannot be read");
        }

        Parser parser = new Parser();
        try {
            for (String raw : Files.readAllLines(catalogPath)) {
                parser.accept(raw.trim());
            }
        } catch (IOException readFailure) {
            throw new IllegalStateException("The component catalog at [" + catalogPath
                    + "] could not be read. Refusing to check a catalog that cannot be read", readFailure);
        }

        return parser.finish();
    }

    /**
     * One-pass INI state machine: a fresh instance per {@link #read()} call keeps parsing
     * reentrant (the mutable section state never touches the reader instance). Each block commits
     * its field at the next header or end of file.
     */
    private static final class Parser {
        private final Map<String, HarmonyTranslateRow> rows = new LinkedHashMap<>();
        private String section;
        private String translate;

        void accept(String line) {
            if (line.isEmpty() || line.startsWith("#")) {
                return;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                startSection(line);
                return;
            }
            captureField(line);
        }

        private void startSection(String line) {
            commit();
            String header = line.substring(1, line.length() - 1);
            section = header.startsWith("HARMONY_") ? header : null;
            translate = null;
        }

        private void captureField(String line) {
            int separatorIndex = line.indexOf('=');
            if (section == null || separatorIndex < 1) {
                return;
            }
            String key = line.substring(0, separatorIndex).trim();
            if ("translate".equals(key)) {
                translate = line.substring(separatorIndex + 1).trim();
            }
        }

        private void commit() {
            if (section != null && translate != null) {
                rows.put(section, new HarmonyTranslateRow(translate));
            }
        }

        Map<String, HarmonyTranslateRow> finish() {
            commit();
            return rows;
        }
    }
}
