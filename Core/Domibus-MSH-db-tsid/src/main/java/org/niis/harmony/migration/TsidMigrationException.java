package org.niis.harmony.migration;

class TsidMigrationException extends RuntimeException {

  public TsidMigrationException(String message) {
    super(message);
  }

  public TsidMigrationException(String message, Throwable cause) {
    super(message, cause);
  }
}
