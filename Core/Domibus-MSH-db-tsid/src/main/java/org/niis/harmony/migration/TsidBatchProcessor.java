package org.niis.harmony.migration;

import java.sql.BatchUpdateException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Generates TSID values for UPGR_ mapping tables created by the TSID preparation SQL procedures.
 * Processes tables in batches using keyset pagination for O(n) performance on large tables.
 */
final class TsidBatchProcessor {

  private static final Logger LOG = Logger.getLogger(TsidBatchProcessor.class.getName());

  private static final Pattern VALID_TABLE_NAME = Pattern.compile("UPGR_[A-Z0-9_]+");
  private static final int MAX_COLLISION_RETRIES = 10;

  private static final String DISCOVER_TABLES_QUERY =
      "SELECT table_name " +
          "FROM information_schema.tables " +
          "WHERE table_schema = DATABASE() " +
          "AND table_name LIKE 'UPGR_%' " +
          "AND table_name NOT IN (" +
          "'UPGR_TB_CONFIGURATION_FLAGS', " +
          "'UPGR_FK_CONSTRAINTS', " +
          "'UPGR_LOG_UUID_TO_TSID', " +
          "'UPGR_TB_RECEIPT', " +
          "'UPGR_TB_SJ_MESSAGE_FRAGMENT', " +
          "'UPGR_TB_SIGNAL_MESSAGE', " +
          "'UPGR_TB_SIGNAL_MESSAGE_LOG', " +
          "'UPGR_TB_SIGNAL_MESSAGE_RAW', " +
          "'UPGR_TB_USER_MESSAGE_LOG', " +
          "'UPGR_TB_USER_MESSAGE_RAW', " +
          "'UPGR_TB_LOGS', " +
          "'UPGR_TB_DOMIBUS_TABLES')";

  private final Connection connection;
  private final int batchSize;
  private final int pageSize;
  private final TsidConverter converter;
  private final LinkedHashSet<Long> recentTsids;

  public TsidBatchProcessor(Connection connection, int batchSize, int pageSize) {
    this.connection = connection;
    this.batchSize = batchSize;
    this.pageSize = pageSize;
    this.converter = new TsidConverter();
    this.recentTsids = LinkedHashSet.newLinkedHashSet(pageSize);
  }

  public void execute() throws SQLException {
    List<String> tables = discoverMappingTables();

    if (tables.isEmpty()) {
      LOG.info("No UPGR_ mapping tables found. Skipping TSID generation.");
      return;
    }
    LOG.log(Level.INFO, "Found {0} mapping tables to process", tables.size());

    boolean originalAutoCommit = connection.getAutoCommit();
    try {
      connection.setAutoCommit(false);
      for (String table : tables) {
        processTable(table);
      }
    } catch (SQLException | RuntimeException e) {
      rollbackQuietly(e);
      throw e;
    } finally {
      connection.setAutoCommit(originalAutoCommit);
    }
  }

  private List<String> discoverMappingTables() throws SQLException {
    List<String> tables = new ArrayList<>();

    try (
        Statement stmt = connection.createStatement();
        ResultSet rs = stmt.executeQuery(DISCOVER_TABLES_QUERY)
    ) {
      while (rs.next()) {
        String name = rs.getString("table_name");
        validateTableName(name);
        tables.add(name);
      }
    }

    return tables;
  }

  private void validateTableName(String tableName) {
    if (!VALID_TABLE_NAME.matcher(tableName).matches()) {
      throw new IllegalArgumentException("Unexpected mapping table name: " + tableName);
    }
  }

  private void processTable(String tableName) throws SQLException {
    long totalRecords = countRecords(tableName);
    LOG.log(Level.INFO, "Processing [{0}]: {1} records", new Object[]{tableName, totalRecords});
    if (totalRecords == 0) {
      return;
    }

    long lastSeenPk = Long.MIN_VALUE;
    long processedCount = 0;
    recentTsids.clear();

    try (
        PreparedStatement selectStmt = connection.prepareStatement(
        "SELECT old_pk FROM " + tableName +
            " WHERE old_pk > ? ORDER BY old_pk LIMIT " + pageSize);
        PreparedStatement updateStmt = connection.prepareStatement(
            "UPDATE " + tableName + " SET new_pk = ? WHERE old_pk = ?")
    ) {
      boolean hasMore = true;
      while (hasMore) {
        selectStmt.setLong(1, lastSeenPk);
        int rowsInPage = 0;

        try (ResultSet rs = selectStmt.executeQuery()) {
          while (rs.next()) {
            rowsInPage++;
            long oldPk = rs.getLong(1);
            lastSeenPk = oldPk;

            long newPk = generateUniqueTsid(oldPk, tableName);
            trackRecentTsid(newPk);

            updateStmt.setLong(1, newPk);
            updateStmt.setLong(2, oldPk);
            updateStmt.addBatch();

            if (++processedCount % batchSize == 0) {
              flushBatch(updateStmt, tableName, processedCount, totalRecords);
            }
          }
        }

        if (rowsInPage > 0 && processedCount % batchSize != 0) {
          flushBatch(updateStmt, tableName, processedCount, totalRecords);
        }

        hasMore = (rowsInPage == pageSize);
      }
    }
  }

  private long countRecords(String tableName) throws SQLException {
    try (
        Statement stmt = connection.createStatement();
        ResultSet rs = stmt.executeQuery("SELECT COUNT(old_pk) FROM " + tableName)
    ) {
      rs.next();
      return rs.getLong(1);
    }
  }

  private long generateUniqueTsid(long oldPk, String tableName) {
    long tsid;
    int attempt = 0;

    do {
      tsid = converter.calculateTsid(oldPk, attempt > 0).toLong();
      attempt++;
    } while (recentTsids.contains(tsid) && attempt < MAX_COLLISION_RETRIES);

    if (recentTsids.contains(tsid)) {
      throw new TsidMigrationException(
          "TSID collision unresolved in " + tableName +
              " for old_pk=" + oldPk + " after " + MAX_COLLISION_RETRIES + " retries");
    }

    return tsid;
  }

  private void trackRecentTsid(long tsid) {
    if (recentTsids.size() >= pageSize) {
      Iterator<Long> it = recentTsids.iterator();
      it.next();
      it.remove();
    }

    recentTsids.add(tsid);
  }

  private void flushBatch(PreparedStatement updateStmt, String tableName,
      long processedCount, long totalRecords) throws SQLException {
    try {
      int[] results = updateStmt.executeBatch();
      if (Arrays.stream(results).anyMatch(r -> r == 0)) {
        throw new TsidMigrationException("Row with old_pk not found in " + tableName);
      }
    } catch (BatchUpdateException e) {
      if (isDuplicateKeyError(e)) {
        throw new TsidMigrationException(
            "TSID uniqueness violation in " + tableName +
                ". Collision resolution was insufficient.", e);
      }
      throw e;
    }

    connection.commit();
    LOG.log(Level.INFO, "[{0}] Committed [{1} / {2}] rows",
        new Object[]{tableName, processedCount, totalRecords});
  }

  private boolean isDuplicateKeyError(BatchUpdateException e) {
    String msg = e.getMessage();
    return msg != null && (msg.contains("Duplicate entry") || msg.contains("1062"));
  }

  private void rollbackQuietly(Exception cause) {
    try {
      connection.rollback();
    } catch (SQLException rollbackEx) {
      LOG.log(Level.SEVERE, "Rollback failed", rollbackEx);
      cause.addSuppressed(rollbackEx);
    }
  }
}
