package eu.domibus.core.property.tools;

import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.env.HarmonyBootstrapRead;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.tools.HarmonyConfigImportClassification.Deployment;
import eu.domibus.core.property.tools.HarmonyConfigImportClassification.Evaluation;
import eu.domibus.core.property.tools.HarmonyConfigImportClassification.ImportedRow;
import eu.domibus.core.util.HarmonyCommandLine;
import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static eu.domibus.core.property.tools.HarmonyOfflineConfigStore.DATABASE_URL;
import static eu.domibus.core.property.tools.HarmonyOfflineConfigStore.DATABASE_USER;

/**
 * Imports the {@code domibus.properties} of a Domibus configuration location into the
 * {@code HARMONY_AP_CONFIG} store, on demand and with every node stopped. It serves the migration
 * of a Harmony 2.x installation and the incorporation of a native Domibus one alike: the origin
 * is a configuration location, whoever wrote it. Plain JDBC, no Spring, no Envers, launched with
 * the {@code java -cp WEB-INF/lib/*} pattern of {@link eu.domibus.api.util.BCryptPasswordHash}.
 *
 * <p>Every entry of the origin receives one outcome, by where the authority of its setting sits
 * in Harmony 3.0.0. An entry the application reads from the store becomes a row. An entry the
 * deployment owns is never a row: it passes when Harmony 3.0.0 already runs with its value, when
 * the operator declared the setting, when the migration places the file it names or when the
 * target changed it by design, and is refused otherwise. A run that meets one refusal writes
 * nothing. The decision half is {@link HarmonyConfigImportClassification}, which opens no connection.
 *
 * <p>The origin is never changed here. The command that runs this tool owns the order of the
 * migration and its completion.
 */
public final class HarmonyConfigImport {

    static final int EXIT_OK = 0;
    static final int EXIT_ERROR = 1;
    static final int EXIT_REFUSED = 2;

    static final String ORIGIN_FILE_NAME = "domibus.properties";

    private static final String ORIGIN_CONFIG = "--origin-config";
    private static final String ORIGIN_HOME = "--origin-home";
    private static final String DEPLOYMENT_KEYS = "--deployment-keys";
    private static final String INSTALLER_VARIABLES = "--installer-variables";
    private static final String DRY_RUN = "--dry-run";

    private static final String USAGE = "Usage: HarmonyConfigImport " + ORIGIN_CONFIG + " <directory> " + ORIGIN_HOME
            + " <path> " + DEPLOYMENT_KEYS + " <property=variable,...> [" + DATABASE_URL + " <url> " + DATABASE_USER + " <user>] ["
            + INSTALLER_VARIABLES + " <variables>] [" + DRY_RUN + "]";

    private HarmonyConfigImport() {
    }

    public static void main(String[] args) {
        System.exit(run(args));
    }

    static int run(String... args) {
        HarmonyCommandLine commandLine;
        try {
            commandLine = HarmonyCommandLine.parse(args, Set.of(ORIGIN_CONFIG, ORIGIN_HOME, DATABASE_URL, DATABASE_USER,
                    DEPLOYMENT_KEYS, INSTALLER_VARIABLES), Set.of(DRY_RUN));
        } catch (IllegalArgumentException refusedArguments) {
            System.err.println(refusedArguments.getMessage());
            System.err.println(USAGE);
            return EXIT_ERROR;
        }
        String originConfig = commandLine.value(ORIGIN_CONFIG);
        String originHome = commandLine.value(ORIGIN_HOME);
        String url = commandLine.value(DATABASE_URL);
        String user = commandLine.value(DATABASE_USER);
        boolean dryRun = commandLine.has(DRY_RUN);
        Map<String, String> deploymentVariables = pairs(commandLine.value(DEPLOYMENT_KEYS));
        if (deploymentVariables.isEmpty()) {
            // without them the settings the deployment owns would be written as rows that mask it
            System.err.println("Option [" + DEPLOYMENT_KEYS + "] is required and names at least one property=variable pair.");
            System.err.println(USAGE);
            return EXIT_ERROR;
        }
        if (originConfig == null || originHome == null || (!dryRun && (url == null || user == null))) {
            System.err.println(USAGE);
            return EXIT_ERROR;
        }

        Path file = Paths.get(originConfig, ORIGIN_FILE_NAME);
        if (!Files.isRegularFile(file)) {
            System.out.println("No Domibus configuration at [" + file + "]: nothing to import.");
            return EXIT_OK;
        }

        try {
            Map<String, String> origin = readProperties(file);
            if (StringUtils.isNotBlank(origin.get(DomainService.GENERAL_SCHEMA_PROPERTY))) {
                System.out.println("refuse: [" + originConfig + "] is a multitenant configuration. "
                        + "This migration admits single tenancy origins only.");
                return EXIT_REFUSED;
            }
            // an unresolved environment is refused here, before any entry is judged
            HarmonyProvenance provenance = HarmonyProvenance.fromBootIndexes();
            Evaluation evaluation = HarmonyConfigImportClassification.evaluate(origin, new Deployment(provenance, loadFactoryDefaults(),
                    deploymentVariables, names(commandLine.value(INSTALLER_VARIABLES)), originHome));
            if (evaluation.refused()) {
                evaluation.print(Map.of());
                System.out.println("The import is refused. Nothing was written.");
                return EXIT_REFUSED;
            }
            if (dryRun) {
                evaluation.print(Map.of());
                System.out.println("Dry run: " + evaluation.rows().size() + " of " + origin.size()
                        + " entries would become stored rows. Nothing was written.");
                return EXIT_OK;
            }
            int imported;
            try (Connection connection = HarmonyOfflineConfigStore.open(commandLine)) {
                Map<String, String> stored = storedRows(connection);
                evaluation.print(stored);
                List<ImportedRow> missing = evaluation.missingRows(stored);
                insertRows(connection, missing);
                imported = missing.size();
            }
            System.out.println("Harmony configuration import complete: imported " + imported + " row(s).");
            return EXIT_OK;
        } catch (SQLException | IOException | RuntimeException importFailure) {
            System.err.println("Harmony configuration import failed: " + importFailure.getMessage());
            return EXIT_ERROR;
        }
    }

    /** The property=variable pairs of the list, none when the list is absent or holds an entry that is no pair. */
    private static Map<String, String> pairs(String commaSeparated) {
        Map<String, String> pairs = new HashMap<>();
        if (commaSeparated != null) {
            for (String entry : commaSeparated.split(",")) {
                if (entry.isBlank()) {
                    continue;
                }
                String pair = entry.trim();
                int separator = pair.indexOf('=');
                if (separator <= 0 || separator == pair.length() - 1) {
                    return Map.of();
                }
                pairs.put(pair.substring(0, separator), pair.substring(separator + 1));
            }
        }
        return pairs;
    }

    private static Set<String> names(String commaSeparated) {
        Set<String> names = new HashSet<>();
        if (commaSeparated != null) {
            for (String name : commaSeparated.split(",")) {
                if (!name.isBlank()) {
                    names.add(name.trim());
                }
            }
        }
        return names;
    }

    /** Rows of the global scope, the one a single tenancy application reads under the bare name. */
    static Map<String, String> storedRows(Connection connection) throws SQLException {
        Map<String, String> stored = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT PROPERTY_NAME, PROPERTY_VALUE FROM HARMONY_AP_CONFIG WHERE DOMAIN_CODE = ?")) {
            statement.setString(1, HarmonyPropertyScope.GLOBAL_SENTINEL);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    stored.put(rows.getString(1), rows.getString(2));
                }
            }
        }
        return stored;
    }

    static void insertRows(Connection connection, List<ImportedRow> rows) throws SQLException {
        if (rows.isEmpty()) {
            return;
        }
        // the rows commit together or not at all, so a failure never leaves half an import
        HarmonyOfflineConfigStore.write(connection,
                "INSERT INTO HARMONY_AP_CONFIG (DOMAIN_CODE, PROPERTY_NAME, PROPERTY_VALUE) VALUES (?, ?, ?)",
                statement -> {
                    for (ImportedRow row : rows) {
                        statement.setString(1, HarmonyPropertyScope.GLOBAL_SENTINEL);
                        statement.setString(2, row.property());
                        statement.setString(3, row.value());
                        statement.executeUpdate();
                    }
                    return null;
                });
    }

    /** Reads the origin file as UTF-8, the encoding the origin application read it in. */
    static Map<String, String> readProperties(Path file) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        Map<String, String> entries = new LinkedHashMap<>();
        for (String name : properties.stringPropertyNames()) {
            entries.put(name, properties.getProperty(name));
        }
        return entries;
    }

    private static Map<String, String> loadFactoryDefaults() throws IOException {
        Map<String, String> defaults = new HashMap<>();
        loadClasspathProperties(HarmonyBootstrapRead.DEFAULT_PROPERTIES_RESOURCE, defaults);
        loadClasspathProperties(HarmonyBootstrapRead.SERVER_PROPERTIES_RESOURCE, defaults);
        return defaults;
    }

    private static void loadClasspathProperties(String resource, Map<String, String> into) throws IOException {
        try (InputStream in = HarmonyConfigImport.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                return;
            }
            Properties properties = new Properties();
            properties.load(in);
            for (String name : properties.stringPropertyNames()) {
                into.put(name, properties.getProperty(name));
            }
        }
    }

}
