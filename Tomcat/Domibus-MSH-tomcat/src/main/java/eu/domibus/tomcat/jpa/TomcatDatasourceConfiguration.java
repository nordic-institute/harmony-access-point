package eu.domibus.tomcat.jpa;

import com.zaxxer.hikari.HikariDataSource;
import eu.domibus.api.datasource.DataSourceConstants;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.jpa.BaseDatasourceConfiguration;
import eu.domibus.core.property.PrimitivePropertyTypesManager;
import eu.domibus.tomcat.environment.NoH2DatabaseCondition;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.apache.commons.lang3.time.DateUtils.MILLIS_PER_SECOND;

/**
 * @author Cosmin Baciu
 * @since 4.0
 */
@Conditional(NoH2DatabaseCondition.class)
@Configuration
public class TomcatDatasourceConfiguration extends BaseDatasourceConfiguration {

    private HikariDataSource defaultDataSource;

    public TomcatDatasourceConfiguration(DomibusPropertyProvider domibusPropertyProvider,
                                         PrimitivePropertyTypesManager primitivePropertyTypesManager) {
        super(domibusPropertyProvider, primitivePropertyTypesManager);
    }

    @Override
    protected DataSource getReadWriteDataSource() {
        return getDefaultDataSource();
    }

    @Override
    protected DataSource getReadOnlyDataSource() {
        return getReplicaDataSource();
    }

    @Bean(name = DataSourceConstants.DOMIBUS_JDBC_QUARTZ_DATA_SOURCE, destroyMethod = "close")
    public DataSource quartzDatasource() {
        return getDefaultDataSource();
    }

    private HikariDataSource getDefaultDataSource() {
        if (defaultDataSource == null) {
            defaultDataSource = getMainDataSource();
        }
        return defaultDataSource;
    }

    private HikariDataSource getMainDataSource() {
        HikariDataSource dataSource = new HikariDataSource();

        final String dataSourceURL = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_URL);
        dataSource.setJdbcUrl(dataSourceURL);

        final String driverClassName = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_DRIVER_CLASS_NAME);
        dataSource.setDriverClassName(driverClassName);

        final String user = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_USER);
        dataSource.setUsername(user);

        final String password = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_PASSWORD); //NOSONAR
        dataSource.setPassword(password);

        final Integer maxLifetimeInSecs = domibusPropertyProvider.getIntegerProperty(DOMIBUS_DATASOURCE_MAX_LIFETIME);
        dataSource.setMaxLifetime(maxLifetimeInSecs * MILLIS_PER_SECOND);

        final Integer maxPoolSize = domibusPropertyProvider.getIntegerProperty(DOMIBUS_DATASOURCE_MAX_POOL_SIZE);
        dataSource.setMaximumPoolSize(maxPoolSize);

        final Integer connectionTimeout = domibusPropertyProvider.getIntegerProperty(DOMIBUS_DATASOURCE_CONNECTION_TIMEOUT);
        dataSource.setConnectionTimeout(connectionTimeout * MILLIS_PER_SECOND);

        final Integer idleTimeout = domibusPropertyProvider.getIntegerProperty(DOMIBUS_DATASOURCE_IDLE_TIMEOUT);
        dataSource.setIdleTimeout(idleTimeout * MILLIS_PER_SECOND);

        final Integer minimumIdle = domibusPropertyProvider.getIntegerProperty(DOMIBUS_DATASOURCE_MINIMUM_IDLE);
        dataSource.setMinimumIdle(minimumIdle);

        final String poolName = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_POOL_NAME);
        if (!StringUtils.isBlank(poolName)) {
            dataSource.setPoolName(poolName);
        }

        return dataSource;
    }

    private HikariDataSource getReplicaDataSource() {
        HikariDataSource dataSource = new HikariDataSource();

        final String dataSourceURL = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_URL);
        dataSource.setJdbcUrl(dataSourceURL);

        String driverClassName = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_DRIVER_CLASS_NAME);
        if (StringUtils.isBlank(driverClassName)) {
            // fallback to default datasource property
            driverClassName = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_DRIVER_CLASS_NAME);
        }
        dataSource.setDriverClassName(driverClassName);

        String user = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_USER);
        if (StringUtils.isBlank(driverClassName)) {
            user = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_USER);
        }
        dataSource.setUsername(user);

        String password = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_PASSWORD); //NOSONAR
        if (StringUtils.isBlank(driverClassName)) {
            password = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_PASSWORD); //NOSONAR
        }
        dataSource.setPassword(password);

        String maxLifetimeInSecsString = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_MAX_LIFETIME);
        if (StringUtils.isBlank(maxLifetimeInSecsString)) {
            maxLifetimeInSecsString = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_MAX_LIFETIME);
        }
        Integer maxLifetimeInSecs = primitivePropertyTypesManager.getIntegerValue(DOMIBUS_DATASOURCE_MAX_LIFETIME, maxLifetimeInSecsString);
        dataSource.setMaxLifetime(maxLifetimeInSecs * MILLIS_PER_SECOND);

        String maxPoolSizeString = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_MAX_POOL_SIZE);
        if (StringUtils.isBlank(maxPoolSizeString)) {
            maxPoolSizeString = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_MAX_POOL_SIZE);
        }
        Integer maxPoolSize = primitivePropertyTypesManager.getIntegerValue(DOMIBUS_DATASOURCE_MAX_POOL_SIZE, maxPoolSizeString);
        dataSource.setMaximumPoolSize(maxPoolSize);

        String connectionTimeoutString = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_CONNECTION_TIMEOUT);
        if (StringUtils.isBlank(connectionTimeoutString)) {
            connectionTimeoutString = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_CONNECTION_TIMEOUT);
        }
        Integer connectionTimeout = primitivePropertyTypesManager.getIntegerValue(DOMIBUS_DATASOURCE_CONNECTION_TIMEOUT, connectionTimeoutString);
        dataSource.setConnectionTimeout(connectionTimeout * MILLIS_PER_SECOND);

        String idleTimeoutString = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_IDLE_TIMEOUT);
        if (StringUtils.isBlank(idleTimeoutString)) {
            idleTimeoutString = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_IDLE_TIMEOUT);
        }
        Integer idleTimeout = primitivePropertyTypesManager.getIntegerValue(DOMIBUS_DATASOURCE_IDLE_TIMEOUT, idleTimeoutString);
        dataSource.setIdleTimeout(idleTimeout * MILLIS_PER_SECOND);

        String minimumIdleString = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_MINIMUM_IDLE);
        if (StringUtils.isBlank(minimumIdleString)) {
            minimumIdleString = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_MINIMUM_IDLE);
        }
        Integer minimumIdle = primitivePropertyTypesManager.getIntegerValue(DOMIBUS_DATASOURCE_MINIMUM_IDLE, minimumIdleString);
        dataSource.setMinimumIdle(minimumIdle);

        String poolName = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_POOL_NAME);
        if (StringUtils.isBlank(maxPoolSizeString)) {
            poolName = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_POOL_NAME);
        }
        if (!StringUtils.isBlank(poolName)) {
            dataSource.setPoolName(poolName);
        }

        return dataSource;
    }

}
