package eu.domibus.test.common;

import com.zaxxer.hikari.HikariDataSource;

import java.util.Optional;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY_HIBERNATE_DIALECT;

/**
 * Where the integration suite points when it is asked to run against a real engine instead of the
 * embedded store. The integration suite's default is unchanged and stays the embedded store, which is what
 * every ordinary build uses. The witness is selected only when a runner hands it a JDBC URL, and
 * then the whole integration suite runs against the schema a deployment actually receives, which is
 * the point of witnessing it at all.
 *
 * <p>The connection details ride system properties because they are not secret and a runner needs
 * to vary them per engine. The password does not: it travels through the environment, so it never
 * appears in a process listing or in a build log.
 *
 * <p>The integration suite needs four databases on the engine, because the single-tenant contexts and the
 * multi-tenant ones must not share state. The runner provisions all four, and their names are
 * derived here from the one URL it hands over, so the contract stays a single address.
 */
public final class HarmonyWitnessDatasource {

    private static final String URL_PROPERTY = "harmony.witness.jdbc.url";
    private static final String USERNAME_PROPERTY = "harmony.witness.jdbc.username";
    private static final String DRIVER_PROPERTY = "harmony.witness.jdbc.driver";
    private static final String DIALECT_PROPERTY = "harmony.witness.jdbc.dialect";
    private static final String KEY_LOCATION_PROPERTY = "harmony.witness.key.location";
    private static final String PASSWORD_VARIABLE = "HARMONY_WITNESS_DB_PASSWORD";

    /** The general schema of a multi-tenant context, which holds the cross-domain tables. */
    public static final String GENERAL_DATABASE = "test_general";

    private HarmonyWitnessDatasource() {
    }

    /** True when a runner has pointed the integration suite at a real engine. */
    public static boolean isSelected() {
        return url().isPresent();
    }

    /** The database the single-tenant contexts use, named by the URL the runner handed over. */
    public static String singleTenantDatabase() {
        return databaseIn(required(url(), URL_PROPERTY));
    }

    /** The witness URL retargeted at one of the integration suite's four databases. */
    public static String urlFor(String database) {
        String url = required(url(), URL_PROPERTY);
        int start = url.lastIndexOf('/') + 1;
        int end = url.indexOf('?', start);
        return url.substring(0, start) + database + (end < 0 ? "" : url.substring(end));
    }

    /** Applies the selected engine's dialect and connection coordinates to the pool. */
    public static void pointAtWitnessEngine(HikariDataSource dataSource, String database) {
        System.setProperty(DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY_HIBERNATE_DIALECT, dialect());
        dataSource.setDriverClassName(driver());
        dataSource.setJdbcUrl(urlFor(database));
        dataSource.setUsername(username());
        dataSource.setPassword(password());
    }

    public static String username() {
        return required(property(USERNAME_PROPERTY), USERNAME_PROPERTY);
    }

    public static String driver() {
        return required(property(DRIVER_PROPERTY), DRIVER_PROPERTY);
    }

    public static String dialect() {
        return required(property(DIALECT_PROPERTY), DIALECT_PROPERTY);
    }

    /**
     * The directory the witness gives the integration suite for the global property-encryption key, shared by
     * every module that consumes the same configuration store. What travels here is a directory and
     * never a file, because the Access Point appends the file name itself.
     *
     * <p>It is required whenever the witness is selected, and an absent or blank value fails here
     * rather than resolving to something else. Falling back to the factory default is precisely the
     * incoherence this exists to remove: that default anchors the key to each module's own
     * configuration directory, so a key settled by the first module to encrypt a row is not the key
     * the next module looks for, while the rows it wrote stay encrypted in the one shared store.
     */
    public static String keyLocation() {
        return required(property(KEY_LOCATION_PROPERTY), KEY_LOCATION_PROPERTY);
    }

    /**
     * The witness account's password. An empty environment value is a legitimate answer for an
     * engine started without one, so absence and emptiness are the same thing here.
     */
    public static String password() {
        return Optional.ofNullable(System.getenv(PASSWORD_VARIABLE)).orElse("");
    }

    private static Optional<String> url() {
        return property(URL_PROPERTY);
    }

    private static Optional<String> property(String name) {
        return Optional.ofNullable(System.getProperty(name)).filter(value -> !value.isBlank());
    }

    private static String databaseIn(String url) {
        int start = url.lastIndexOf('/') + 1;
        int end = url.indexOf('?', start);
        return end < 0 ? url.substring(start) : url.substring(start, end);
    }

    private static String required(Optional<String> value, String name) {
        return value.orElseThrow(() -> new IllegalStateException(
                "the witness datasource is selected but [" + name + "] carries no value"));
    }
}
