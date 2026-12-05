package eu.domibus.tomcat.distribution;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyServedWarContentIT {

    private static final String LIBRARY_PREFIX = "WEB-INF/lib/";

    /** A changelog resource, at the archive root or inside a carried library. */
    private static final Pattern CHANGELOG_RESOURCE = Pattern.compile("(^|/)db/changelog");

    /** The database module's own jar, told apart from the extension jar by the version that follows. */
    private static final Pattern SCAFFOLD_LIBRARY = Pattern.compile(LIBRARY_PREFIX + "harmony-msh-db-\\d.*\\.jar$");

    private static final Pattern LIQUIBASE_LIBRARY = Pattern.compile(LIBRARY_PREFIX + "liquibase-core-.*\\.jar$");

    private static final Pattern EXTENSION_LIBRARY = Pattern.compile(LIBRARY_PREFIX + "harmony-msh-db-tsid-.*\\.jar$");

    /** Entry names of the archive itself. */
    private static List<String> archiveEntries;

    /** Entry names of every carried library, each prefixed by the library that holds it. */
    private static List<String> libraryEntries;

    @BeforeAll
    static void openTheArchive() throws IOException {
        archiveEntries = new ArrayList<>();
        libraryEntries = new ArrayList<>();

        try (JarFile archive = new JarFile(theSingleArchive().toFile())) {
            Enumeration<JarEntry> entries = archive.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                archiveEntries.add(name);
                if (name.startsWith(LIBRARY_PREFIX) && name.endsWith(".jar")) {
                    collectLibraryEntries(archive, name);
                }
            }
        }
    }

    private static void collectLibraryEntries(JarFile archive, String libraryName) throws IOException {
        try (InputStream raw = archive.getInputStream(archive.getEntry(libraryName));
             ZipInputStream library = new ZipInputStream(raw)) {
            for (ZipEntry entry = library.getNextEntry(); entry != null; entry = library.getNextEntry()) {
                libraryEntries.add(libraryName + "!/" + entry.getName());
            }
        }
    }

    private static Path theSingleArchive() throws IOException {
        Path target = Paths.get(System.getProperty("basedir", "."), "target");
        List<Path> found = new ArrayList<>();
        try (DirectoryStream<Path> candidates = Files.newDirectoryStream(target, "*.war")) {
            candidates.forEach(found::add);
        }
        assertEquals(1, found.size(), "expected exactly one web archive under " + target + ", found " + found);
        return found.get(0);
    }

    @Test
    void theLiquibaseRuntimeStaysOutOfTheArchive() {
        assertNoLibraryMatching(LIQUIBASE_LIBRARY);
    }

    @Test
    void theDatabaseModuleStaysOutOfTheArchive() {
        assertNoLibraryMatching(SCAFFOLD_LIBRARY);
    }

    @Test
    void theIdentifierConversionExtensionStaysOutOfTheArchive() {
        assertNoLibraryMatching(EXTENSION_LIBRARY);
    }

    @Test
    void noChangelogResourceTravelsInTheArchive() {
        List<String> offenders = new ArrayList<>();
        archiveEntries.stream().filter(name -> CHANGELOG_RESOURCE.matcher(name).find()).forEach(offenders::add);
        libraryEntries.stream().filter(name -> CHANGELOG_RESOURCE.matcher(name).find()).forEach(offenders::add);
        assertTrue(offenders.isEmpty(), "changelog resources carried by the archive: " + offenders);
    }

    @Test
    void theEmbeddedStoreInitializationScriptsAreStillCarried() {
        assertCarried("sql-scripts/domibus-h2-init.sql");
        assertCarried("sql-scripts/domibus-h2.sql");
        assertCarried("sql-scripts/domibus-h2-data.sql");
    }

    private void assertNoLibraryMatching(Pattern library) {
        List<String> offenders = archiveEntries.stream()
                .filter(name -> library.matcher(name).matches())
                .toList();
        assertTrue(offenders.isEmpty(), "libraries carried by the archive against " + library + ": " + offenders);
    }

    private void assertCarried(String resource) {
        boolean carried = archiveEntries.stream().anyMatch(name -> name.endsWith(resource))
                || libraryEntries.stream().anyMatch(name -> name.endsWith(resource));
        assertTrue(carried, "the archive does not carry " + resource);
    }
}
