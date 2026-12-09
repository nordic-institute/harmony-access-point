package eu.domibus.core.property.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HarmonyTranslateReaderTest {

    @TempDir
    Path tempDir;

    @Test
    void refusesAMissingCatalog() {
        // a check over a catalog that is not there would report nothing wrong
        HarmonyTranslateReader reader = new HarmonyTranslateReader(Path.of("/nonexistent/harmony-env.ap.ini"));

        assertThrows(IllegalStateException.class, reader::read);
    }

    @Test
    void refusesANullCatalogPath() {
        HarmonyTranslateReader reader = new HarmonyTranslateReader(null);

        assertThrows(IllegalStateException.class, reader::read);
    }

    @Test
    void commitsOnTranslateRowPresenceOnly() throws IOException {
        Path catalog = writeCatalog(
                "# comment",
                "[HARMONY_DB_URL]",
                "type      = jdbcurl",
                "translate = Direct DOMIBUS_DATASOURCE_URL",
                "",
                "[HARMONY_LIST]",
                "type      = listt",
                "list.sep  = ,",
                "list.upstreamsep = |",
                "translate = Reencode some.list.key",
                "",
                "[HARMONY_NOT_TRANSLATED]",
                "default   = literal x",
                "",
                "[HARMONY_DUAL]",
                "translate = Direct key.a",
                "translate = Reencode key.a",
                "");
        Map<String, HarmonyTranslateRow> rows = new HarmonyTranslateReader(catalog).read();

        assertEquals("Direct DOMIBUS_DATASOURCE_URL", rows.get("HARMONY_DB_URL").translate());
        // the kind's sub-fields belong to the bootstrap: only the key declaration is read
        assertEquals("Reencode some.list.key", rows.get("HARMONY_LIST").translate());
        // no translate row -> not part of the surface
        assertFalse(rows.containsKey("HARMONY_NOT_TRANSLATED"));
        // duplicate translate keys: last write wins, the bash driver's rule
        assertEquals("Reencode key.a", rows.get("HARMONY_DUAL").translate());
    }

    private Path writeCatalog(String... lines) throws IOException {
        Path catalog = tempDir.resolve("harmony-env.ap.ini");
        Files.writeString(catalog, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
        return catalog;
    }
}
