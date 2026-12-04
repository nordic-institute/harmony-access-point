package org.niis.harmony.migration;

import liquibase.change.custom.CustomTaskChange;
import liquibase.database.Database;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.CustomChangeException;
import liquibase.exception.ValidationErrors;
import liquibase.resource.ResourceAccessor;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Completes the temporary-ID preparation after the SQL preparation prefix.
 *
 * <p>The selection and mutations follow the preparation procedures of 2.6.0-to-3.0.0-step-01.sql.
 * Each mutation runs directly on Liquibase's connection, outside the stored call that MySQL can
 * re-execute after a 1615 with earlier DDL effects still present. The SQL prefix owns the session
 * constants.
 */
public final class HarmonyTemporaryIdPreparationChange implements CustomTaskChange {

  private record Table(String schema, String name) {
    String identifier() {
      return quote(schema) + "." + quote(name);
    }
  }

  @Override
  public void execute(Database database) throws CustomChangeException {
    Connection connection = ((JdbcConnection) database.getConnection()).getUnderlyingConnection();
    try (Statement statement = connection.createStatement()) {
      String column;
      try (ResultSet result = statement.executeQuery("SELECT @TEMPORARY_ID_COLUMN")) {
        result.next();
        column = result.getString(1);
      }
      execute(statement, "CALL LOG_INFO(CONCAT('Adding temporary ID column named [', @TEMPORARY_ID_COLUMN, '] to tables'))");
      List<Table> tables = new ArrayList<>();
      try (ResultSet result = statement.executeQuery("""
          SELECT t.TABLE_SCHEMA, t.TABLE_NAME
          FROM information_schema.TABLES t
          WHERE t.TABLE_SCHEMA = DATABASE()
            AND t.TABLE_TYPE = 'BASE TABLE'
            AND UPPER(t.TABLE_NAME) like 'TB_%'
            AND NOT EXISTS (
              SELECT 1
              FROM information_schema.COLUMNS c
              WHERE c.TABLE_SCHEMA = t.TABLE_SCHEMA
                AND c.TABLE_NAME = t.TABLE_NAME
                AND c.COLUMN_NAME = @TEMPORARY_ID_COLUMN
            )
          """)) {
        while (result.next()) {
          tables.add(new Table(result.getString(1), result.getString(2)));
        }
      }
      for (Table table : tables) {
        String name = table.identifier();
        execute(statement, "CALL LOG_VERBOSE(" + literal("          Table [" + table.name() + "]") + ")");
        mutate(statement, "ALTER TABLE " + name + " ADD COLUMN " + quote(column) + " BIGINT");
        execute(statement, "SET @row_num = 0");
        mutate(statement, "UPDATE " + name + " SET " + quote(column) + " = (@row_num := @row_num + 1)");
        execute(statement, "DO SLEEP(@FLUSH_DELAY)");
        mutate(statement, "ALTER TABLE " + name + " ADD KEY idx_UPGR_ID (" + quote(column) + ")");
      }
      execute(statement, "CALL LOG_INFO('Finished adding the temporary ID columns')");
      execute(statement, "CALL LOG_INFO('Finished UPGRADE_UUID_TO_TSID_PREPARATIONS')");
    } catch (SQLException e) {
      throw new CustomChangeException("Temporary ID preparation failed", e);
    }
  }

  private static void mutate(Statement statement, String sql) throws SQLException {
    execute(statement, "SET @sql_stmt = " + literal(sql));
    execute(statement, "CALL LOG_VERBOSE(CONCAT('          running [', @sql_stmt, ']'))");
    execute(statement, sql);
    execute(statement, "CALL LOG_VERBOSE('          ...done')");
  }

  private static void execute(Statement statement, String sql) throws SQLException {
    boolean result = statement.execute(sql);
    while (result || statement.getUpdateCount() != -1) {
      if (result) {
        try (ResultSet rows = statement.getResultSet()) {
          while (rows.next()) {
            // Consume the SQL helpers' result sets before the next statement.
          }
        }
      }
      result = statement.getMoreResults();
    }
  }

  private static String quote(String value) {
    return "`" + value.replace("`", "``") + "`";
  }

  private static String literal(String value) {
    return "'" + value.replace("'", "''") + "'";
  }

  @Override
  public String getConfirmationMessage() {
    return "Temporary ID preparation completed";
  }

  @Override
  public void setUp() {
    // No setup required.
  }

  @Override
  public void setFileOpener(ResourceAccessor resourceAccessor) {
    // No external resources.
  }

  @Override
  public ValidationErrors validate(Database database) {
    return new ValidationErrors();
  }
}
