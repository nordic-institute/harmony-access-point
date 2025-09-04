package eu.domibus.tomcat.jpa;

import eu.domibus.api.property.DataBaseEngine;
import eu.domibus.api.property.DomibusConfigurationService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * @author Cosmin Baciu
 * @since 5.2
 *
 * Helper class for Tomcat datasource operations.
 * Provides methods to check if a sequence exists in the database and to handle H2 database URLs.
 */
@Service
public class TomcatDatasourceHelper {

    private DomibusConfigurationService domibusConfigurationService;

    public TomcatDatasourceHelper(DomibusConfigurationService domibusConfigurationService) {
        this.domibusConfigurationService = domibusConfigurationService;
    }

    public boolean sequenceExists(DataSource dataSource, String tableName, String schemaName) throws SQLException {
        String schema = StringUtils.defaultIfBlank(schemaName, "domibus");
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES " +
                "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?";

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, schema);
            statement.setString(2, tableName);

            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getInt(1) > 0;
                }
            }
        }

        return false;
    }

    public boolean isH2Database() {
        return DataBaseEngine.H2 == domibusConfigurationService.getDataBaseEngine();
    }

    public String removeSchemaFromH2Url(String h2Url) {
        if (StringUtils.isBlank(h2Url)) {
            return h2Url;
        }

        // Use regex to remove SCHEMA=value; from the URL (case insensitive)
        return h2Url.replaceAll("(?i)SCHEMA=[^;]+;", "");
    }
}
