package eu.domibus.api.util;

public interface DatabaseUtil {

    String DATABASE_USER = "databaseUtil";

    String getDatabaseUserName();

    boolean isPartitionable();
}
