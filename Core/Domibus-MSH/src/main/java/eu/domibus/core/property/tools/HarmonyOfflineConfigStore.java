package eu.domibus.core.property.tools;

import eu.domibus.core.property.env.HarmonyEnvironmentSecret;
import eu.domibus.core.util.HarmonyCommandLine;
import org.springframework.jdbc.core.PreparedStatementCallback;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;

import static eu.domibus.core.property.encryption.PasswordEncryptionServiceImpl.ENC_END;
import static eu.domibus.core.property.encryption.PasswordEncryptionServiceImpl.ENC_START;

/** Connection and atomic write mechanics for offline configuration maintenance. */
final class HarmonyOfflineConfigStore {

    static final String DATABASE_URL = "--db-url";
    static final String DATABASE_USER = "--db-user";
    private static final String DATABASE_PASSWORD_VARIABLE = "HARMONY_DB_PASSWORD";

    private HarmonyOfflineConfigStore() {
    }

    static Connection open(HarmonyCommandLine commandLine) throws SQLException {
        String password = new HarmonyEnvironmentSecret(System::getenv).read(DATABASE_PASSWORD_VARIABLE);
        return DriverManager.getConnection(commandLine.value(DATABASE_URL), commandLine.value(DATABASE_USER), password);
    }

    static boolean encrypted(String value) {
        return value.startsWith(ENC_START) && value.endsWith(ENC_END);
    }

    static <T> T write(Connection connection, String sql, PreparedStatementCallback<T> work) throws SQLException {
        boolean previousAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            T result = work.doInPreparedStatement(statement);
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException writeFailure) {
            connection.rollback();
            throw writeFailure;
        } finally {
            connection.setAutoCommit(previousAutoCommit);
        }
    }
}
