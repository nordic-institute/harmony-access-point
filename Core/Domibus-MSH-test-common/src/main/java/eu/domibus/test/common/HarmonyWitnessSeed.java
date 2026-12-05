package eu.domibus.test.common;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.function.Consumer;

/**
 * The accounts the integration suite signs in with, written into a witnessed database.
 *
 * <p>The embedded store receives them from the fixture changelog, whose account changesets are
 * marked for that store alone and so never reach another engine. A deployed schema carries the
 * platform's own seed and nothing test-only, which is exactly why witnessing it is worth
 * anything, so the integration suite's accounts are put in here instead, after the deployment's own
 * changelogs have run.
 *
 * <p>Roles are not created blindly. The deployed seed already carries the two the platform ships
 * and the accounts are attached to those by name, so the only role written here is one the
 * deployed schema does not define. What a test then signs in against is the deployment's own role
 * row.
 *
 * <p>The values mirror the fixture changelog's account changesets, which stay the embedded
 * store's source: the two move together. They are throwaway test accounts, and this module's
 * artifact reaches no deployed application.
 *
 * <p>A witnessed database outlives every context of its run, so this is written to be repeatable:
 * it removes exactly the rows it owns before it writes them.
 */
public final class HarmonyWitnessSeed {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyWitnessSeed.class);

    private static final String ADMINISTRATOR_ID = "197001010000000001";
    private static final String USER_ID = "197001010000000002";
    private static final String SUPER_ID = "197001010000000003";

    private static final String ADMINISTRATOR_PASSWORD_HASH =
            "$2a$10$5uKS72xK2ArGDgb2CwjYnOzQcOmB7CPxK6fz2MGcDBM9vJ4rUql36";
    private static final String USER_PASSWORD_HASH =
            "$2a$10$HApapHvDStTEwjjneMCvxuqUKVyycXZRfXMwjU0rRmaWMsjWQp/Zu";

    private static final String ADMINISTRATOR_ROLE = "ROLE_ADMIN";
    private static final String USER_ROLE = "ROLE_USER";
    private static final String SUPER_ROLE = "ROLE_AP_ADMIN";

    private static final String PLUGIN_USER_ORIGINAL_USER =
            "urn:oasis:names:tc:ebcore:partyid-type:unregistered:C1";
    private static final String PLUGIN_CERTIFICATE_ID =
            "CN=blue_gw,O=eDelivery,C=BE:10370035830817850458";

    private HarmonyWitnessSeed() {
    }

    /**
     * The accounts of one schema that holds messages and users, which is the single-tenant
     * database and each domain schema of a multi-tenant context.
     */
    public static void applyToDomainSchema(String database) {
        inDatabase(database, connection -> {
            removeOwnedAccounts(connection);
            long administratorRole = roleId(connection, ADMINISTRATOR_ROLE, ADMINISTRATOR_ID);
            long userRole = roleId(connection, USER_ROLE, USER_ID);
            long superRole = roleId(connection, SUPER_ROLE, SUPER_ID);

            insertUser(connection, ADMINISTRATOR_ID, "admin", ADMINISTRATOR_PASSWORD_HASH);
            insertUser(connection, USER_ID, "user", USER_PASSWORD_HASH);
            insertUser(connection, SUPER_ID, "super", ADMINISTRATOR_PASSWORD_HASH);
            insertUserRole(connection, ADMINISTRATOR_ID, administratorRole);
            insertUserRole(connection, USER_ID, userRole);
            insertUserRole(connection, SUPER_ID, superRole);

            insertPluginUser(connection, "admin", ADMINISTRATOR_PASSWORD_HASH, ADMINISTRATOR_ROLE, null);
            insertPluginUser(connection, "user", USER_PASSWORD_HASH, USER_ROLE, PLUGIN_USER_ORIGINAL_USER);
            insertPluginCertificate(connection, PLUGIN_CERTIFICATE_ID, ADMINISTRATOR_ROLE);
        });
        LOG.info("Seeded the integration suite's accounts into the witnessed database [{}]", database);
    }

    /**
     * The general schema of a multi-tenant context, which holds no accounts of its own and only
     * the map from a user name to the domain it belongs to.
     */
    public static void applyToGeneralSchema(String database) {
        inDatabase(database, connection -> {
            execute(connection, "DELETE FROM TB_USER_DOMAIN WHERE USER_NAME IN ('admin','user')");
            insertUserDomain(connection, ADMINISTRATOR_ID, "admin");
            insertUserDomain(connection, USER_ID, "user");
        });
        LOG.info("Seeded the user domains into the witnessed general schema [{}]", database);
    }

    private static void removeOwnedAccounts(Connection connection) {
        String ownedUsers = ADMINISTRATOR_ID + "," + USER_ID + "," + SUPER_ID;
        execute(connection, "DELETE FROM TB_USER_PASSWORD_HISTORY WHERE USER_ID IN (" + ownedUsers + ")");
        execute(connection, "DELETE FROM TB_USER_ROLES WHERE USER_ID IN (" + ownedUsers + ")");
        execute(connection, "DELETE FROM TB_USER WHERE ID_PK IN (" + ownedUsers + ")");
        execute(connection, "DELETE FROM TB_PLUGIN_USER_PASSWD_HISTORY WHERE USER_ID IN"
                + " (SELECT ID_PK FROM TB_AUTHENTICATION_ENTRY WHERE USERNAME IN ('admin','user'))");
        execute(connection, "DELETE FROM TB_AUTHENTICATION_ENTRY WHERE USERNAME IN ('admin','user')"
                + " OR CERTIFICATE_ID = '" + PLUGIN_CERTIFICATE_ID + "'");
    }

    /**
     * The identifier of a role, taken from the deployed seed where it defines one and created
     * under the fixture's own identifier where it does not.
     */
    private static long roleId(Connection connection, String roleName, String identifierIfAbsent) {
        try (PreparedStatement query =
                     connection.prepareStatement("SELECT ID_PK FROM TB_USER_ROLE WHERE ROLE_NAME = ?")) {
            query.setString(1, roleName);
            try (ResultSet found = query.executeQuery()) {
                if (found.next()) {
                    return found.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("could not read the role [" + roleName + "]", e);
        }
        execute(connection, "INSERT INTO TB_USER_ROLE (ID_PK, ROLE_NAME) VALUES ("
                + identifierIfAbsent + ", '" + roleName + "')");
        return Long.parseLong(identifierIfAbsent);
    }

    private static void insertUser(Connection connection, String identifier, String name, String passwordHash) {
        execute(connection, "INSERT INTO TB_USER (ID_PK, USER_NAME, USER_PASSWORD, USER_ENABLED,"
                + " USER_DELETED, DEFAULT_PASSWORD) VALUES (" + identifier + ", '" + name + "', '"
                + passwordHash + "', 1, 0, 1)");
    }

    private static void insertUserRole(Connection connection, String userIdentifier, long roleIdentifier) {
        execute(connection, "INSERT INTO TB_USER_ROLES (USER_ID, ROLE_ID) VALUES ("
                + userIdentifier + ", " + roleIdentifier + ")");
    }

    private static void insertPluginUser(Connection connection, String name, String passwordHash,
                                         String role, String originalUser) {
        String originalUserValue = originalUser == null ? "NULL" : "'" + originalUser + "'";
        execute(connection, "INSERT INTO TB_AUTHENTICATION_ENTRY (USERNAME, PASSWD, AUTH_ROLES,"
                + " ORIGINAL_USER, DEFAULT_PASSWORD, PASSWORD_CHANGE_DATE) VALUES ('" + name + "', '"
                + passwordHash + "', '" + role + "', " + originalUserValue + ", 1, (UTC_TIMESTAMP))");
    }

    private static void insertPluginCertificate(Connection connection, String certificateId, String role) {
        execute(connection, "INSERT INTO TB_AUTHENTICATION_ENTRY (CERTIFICATE_ID, AUTH_ROLES)"
                + " VALUES ('" + certificateId + "', '" + role + "')");
    }

    private static void insertUserDomain(Connection connection, String identifier, String name) {
        execute(connection, "INSERT INTO TB_USER_DOMAIN (ID_PK, USER_NAME, DOMAIN) VALUES ("
                + identifier + ", '" + name + "', 'default')");
    }

    private static void execute(Connection connection, String statement) {
        try (PreparedStatement prepared = connection.prepareStatement(statement)) {
            prepared.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("the witness seed statement failed: " + statement, e);
        }
    }

    private static void inDatabase(String database, Consumer<Connection> statements) {
        try {
            Class.forName(HarmonyWitnessDatasource.driver());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("the witness driver is not on the classpath", e);
        }
        try (Connection connection = DriverManager.getConnection(
                HarmonyWitnessDatasource.urlFor(database),
                HarmonyWitnessDatasource.username(),
                HarmonyWitnessDatasource.password())) {
            connection.setAutoCommit(false);
            statements.accept(connection);
            connection.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("could not seed the witnessed database [" + database + "]", e);
        }
    }
}
