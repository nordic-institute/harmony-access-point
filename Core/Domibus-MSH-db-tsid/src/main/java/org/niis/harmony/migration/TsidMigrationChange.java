package org.niis.harmony.migration;

import liquibase.change.custom.CustomTaskChange;
import liquibase.database.Database;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.CustomChangeException;
import liquibase.exception.ValidationErrors;
import liquibase.resource.ResourceAccessor;

import java.sql.Connection;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Liquibase CustomTaskChange that generates TSID values for the UPGR_ mapping tables created by the
 * TSID preparation SQL procedures.
 *
 * <p>The TSID migration runs in five steps:
 * <ol>
 *   <li>SQL preparation creates the mapping tables</li>
 *   <li>{@link HarmonyTemporaryIdPreparationChange} adds temporary IDs</li>
 *   <li>This class generates TSID values into the mapping tables</li>
 *   <li>{@code CALL UPGRADE_UUID_TO_TSID_FINALIZE()} applies the TSIDs</li>
 *   <li>{@code CALL UPGRADE_UUID_TO_TSID_CLEANUP()} removes the temporary mapping state</li>
 * </ol>
 *
 * <p>Configurable parameters (via {@code <param>} in changelog XML):
 * <ul>
 *   <li>{@code batchSize} - rows per commit (default: 50000)</li>
 *   <li>{@code pageSize} - rows per query page (default: 20000)</li>
 * </ul>
 */
public class TsidMigrationChange implements CustomTaskChange {

  private static final Logger LOG = Logger.getLogger(TsidMigrationChange.class.getName());

  private String batchSize = "50000";
  private String pageSize = "20000";

  @SuppressWarnings("unused")
  public void setBatchSize(String batchSize) {
    this.batchSize = batchSize;
  }

  @SuppressWarnings("unused")
  public void setPageSize(String pageSize) {
    this.pageSize = pageSize;
  }

  @Override
  public void execute(Database database) throws CustomChangeException {
    JdbcConnection jdbcConnection = (JdbcConnection) database.getConnection();
    Connection connection = jdbcConnection.getUnderlyingConnection();

    LOG.log(Level.INFO, "Starting TSID migration (batchSize={0}, pageSize={1})",
        new Object[]{batchSize, pageSize});

    try {
      TsidBatchProcessor processor = new TsidBatchProcessor(
          connection,
          Integer.parseInt(batchSize),
          Integer.parseInt(pageSize));
      processor.execute();
    } catch (Exception e) {
      throw new CustomChangeException("TSID migration failed: " + e.getMessage(), e);
    }

    LOG.log(Level.INFO, "TSID migration completed successfully");
  }

  @Override
  public String getConfirmationMessage() {
    return "TSID migration completed";
  }

  @Override
  public void setUp() {
    // No setup required
  }

  @Override
  public void setFileOpener(ResourceAccessor resourceAccessor) {
    // Not used
  }

  @Override
  public ValidationErrors validate(Database database) {
    ValidationErrors errors = new ValidationErrors();
    validatePositiveInt(errors, "batchSize", batchSize);
    validatePositiveInt(errors, "pageSize", pageSize);
    return errors;
  }

  private void validatePositiveInt(ValidationErrors errors, String name, String value) {
    try {
      if (Integer.parseInt(value) <= 0) {
        errors.addError(name + " must be a positive integer, got: " + value);
      }
    } catch (NumberFormatException e) {
      errors.addError(name + " is not a valid integer: " + value);
    }
  }
}
