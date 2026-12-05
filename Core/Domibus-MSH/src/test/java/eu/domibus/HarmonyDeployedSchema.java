package eu.domibus;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * An in-memory H2 store carrying the deployed Access Point schema. The script it loads is the one
 * the database module generates from the authored changelogs, so a test that needs the real table
 * shapes reads them from the same source a deployment does, instead of restating them by hand and
 * drifting from the shipped definition.
 */
public final class HarmonyDeployedSchema {

    /**
     * The option set the integration-test datasource builds its URL from, so the generated script
     * parses and unquoted identifiers resolve the way a deployment resolves them.
     */
    private static final String URL_OPTIONS = ";DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false"
            + ";CASE_INSENSITIVE_IDENTIFIERS=TRUE;NON_KEYWORDS=DAY,VALUE;MODE=MySQL;DATABASE_TO_LOWER=TRUE";

    private static final String SCRIPT = "classpath:/test-sql-scripts/domibus-h2.sql";

    private HarmonyDeployedSchema() {
    }

    /** The JDBC URL of the named in-memory store, carrying the deployment's identifier semantics. */
    public static String url(String databaseName) {
        return "jdbc:h2:mem:" + databaseName + URL_OPTIONS;
    }

    /** Replaces whatever the store held with a fresh copy of the deployed schema. */
    public static void applyTo(Connection connection) throws SQLException {
        dropFrom(connection);
        try (Statement statement = connection.createStatement()) {
            statement.execute("RUNSCRIPT FROM '" + SCRIPT + "'");
        }
    }

    /** Drops the objects of the test store. */
    public static void dropFrom(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("DROP ALL OBJECTS");
        }
    }
}
