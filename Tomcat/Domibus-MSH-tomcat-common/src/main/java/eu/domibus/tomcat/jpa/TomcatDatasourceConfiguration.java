package eu.domibus.tomcat.jpa;

import com.zaxxer.hikari.HikariDataSource;
import eu.domibus.api.datasource.DataSourceConstants;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.jpa.BaseDatasourceConfiguration;
import eu.domibus.core.property.PrimitivePropertyTypesManager;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.DataSourceInitializer;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jndi.JndiObjectFactoryBean;

import javax.sql.DataSource;
import java.sql.SQLException;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.apache.commons.lang3.time.DateUtils.MILLIS_PER_SECOND;

/**
 * @author Cosmin Baciu
 * @since 4.0
 */
@Configuration
public class TomcatDatasourceConfiguration extends BaseDatasourceConfiguration {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TomcatDatasourceConfiguration.class);

    private TomcatDatasourceHelper tomcatDatasourceHelper;

    public TomcatDatasourceConfiguration(DomibusPropertyProvider domibusPropertyProvider,
                                         PrimitivePropertyTypesManager primitivePropertyTypesManager,
                                         TomcatDatasourceHelper tomcatDatasourceHelper) {
        super(domibusPropertyProvider, primitivePropertyTypesManager);
        this.tomcatDatasourceHelper = tomcatDatasourceHelper;
    }

    @Override
    protected DataSource getReadWriteDataSource() {
        return getMainDataSource();
    }

    @Override
    protected DataSource getReadOnlyDataSource() {
        final String jndiDatasourceName = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_JNDI_NAME);
        if (StringUtils.isNotBlank(jndiDatasourceName)) {
            LOG.info("Configured replica datasource using JNDI: [{}]. The main database properties configured in domibus.properties are ignored. ", jndiDatasourceName);
            return getDatasourceBasedOnJndi(jndiDatasourceName);
        }
        return getReplicaDataSource();
    }

    @Bean(name = DataSourceConstants.DOMIBUS_JDBC_QUARTZ_DATA_SOURCE, destroyMethod = "close")
    public DataSource quartzDatasource() {
        return getQuartzDataSource();
    }

    private DataSource getMainDataSource() {
        final String jndiDatasourceName = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_JNDI_NAME);
        if (StringUtils.isNotBlank(jndiDatasourceName)) {
            LOG.info("Configured main datasource using JNDI: [{}]. The main database properties configured in domibus.properties are ignored. ", jndiDatasourceName);
            return getDatasourceBasedOnJndi(jndiDatasourceName);
        }

        LOG.info("Getting main datasource using Hikari");
        final HikariDataSource hikariDataSource = getHikariDataSource(DOMIBUS_DATASOURCE_DRIVER_CLASS_NAME, DOMIBUS_DATASOURCE_URL, DOMIBUS_DATASOURCE_USER,
                DOMIBUS_DATASOURCE_PASSWORD, DOMIBUS_DATASOURCE_MAX_LIFETIME, DOMIBUS_DATASOURCE_MAX_POOL_SIZE, DOMIBUS_DATASOURCE_CONNECTION_TIMEOUT,
                DOMIBUS_DATASOURCE_IDLE_TIMEOUT, DOMIBUS_DATASOURCE_MINIMUM_IDLE, DOMIBUS_DATASOURCE_POOL_NAME);

        final boolean h2Database = tomcatDatasourceHelper.isH2Database();
        if (h2Database) {
            try {
                initializeH2DatabaseIfNeeded();
            } catch (SQLException e) {
                final String message = "Could not initialize H2 database. Application will stop";
                LOG.error(message, e);
                throw new DomibusCoreException(message);
            }
        }

        return hikariDataSource;
    }

    private DataSource getDatasourceBasedOnJndi(String jndiDatasourceName) {
        LOG.debug("Getting datasource for JNDI [{}]", jndiDatasourceName);
        JndiObjectFactoryBean jndiDataSource = new JndiObjectFactoryBean();
        jndiDataSource.setJndiName(jndiDatasourceName);
        try {
            jndiDataSource.afterPropertiesSet();
        } catch (Exception e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not find JNDI datasource with name [" + jndiDatasourceName + "]", e);
        }
        return (DataSource) jndiDataSource.getObject();
    }

    private void initializeH2DatabaseIfNeeded() throws SQLException {
        LOG.info("Checking if we need to initialize H2 database");

        final HikariDataSource h2QuartzDataSourceForInitialization = getH2DataSourceWithoutSchema();
        boolean schemaInitialized = tomcatDatasourceHelper.sequenceExists(h2QuartzDataSourceForInitialization, "DOMIBUS_SCALABLE_SEQUENCE", "domibus");

        if (schemaInitialized) {
            LOG.info("No needed to initialize: H2 database has been already initialized");
            return;
        }

        LOG.info("Start initializing H2 database");
        final DataSourceInitializer dataSourceInitializer = dataSourceInitializer(h2QuartzDataSourceForInitialization);
        dataSourceInitializer.afterPropertiesSet();
        LOG.info("Finished initializing H2 database");

    }

    private HikariDataSource getH2DataSourceWithoutSchema() {
        final HikariDataSource hikariDataSource = getHikariDataSource(DOMIBUS_DATASOURCE_DRIVER_CLASS_NAME, DOMIBUS_DATASOURCE_URL, DOMIBUS_DATASOURCE_USER,
                DOMIBUS_DATASOURCE_PASSWORD, DOMIBUS_DATASOURCE_MAX_LIFETIME, DOMIBUS_DATASOURCE_MAX_POOL_SIZE, DOMIBUS_DATASOURCE_CONNECTION_TIMEOUT,
                DOMIBUS_DATASOURCE_IDLE_TIMEOUT, DOMIBUS_DATASOURCE_MINIMUM_IDLE, DOMIBUS_DATASOURCE_POOL_NAME);

        LOG.info("Removing schema from H2 URL [{}] to initialize H2 database", hikariDataSource.getJdbcUrl());
        final String h2UrlWithoutSchema = tomcatDatasourceHelper.removeSchemaFromH2Url(hikariDataSource.getJdbcUrl());
        LOG.info("Removed schema from H2 URL, new URL is [{}]", h2UrlWithoutSchema);
        hikariDataSource.setJdbcUrl(h2UrlWithoutSchema);
        return hikariDataSource;
    }

    private DataSource getQuartzDataSource() {
        final String jndiDatasourceName = domibusPropertyProvider.getProperty(DOMIBUS_QUARTZ_DATASOURCE_JNDI_NAME);
        if (StringUtils.isNotBlank(jndiDatasourceName)) {
            LOG.info("Configured Quartz datasource using JNDI: [{}]. The Quartz database properties configured in domibus.properties are ignored. ", jndiDatasourceName);
            return getDatasourceBasedOnJndi(jndiDatasourceName);
        }

        LOG.info("Getting Quartz datasource using Hikari");
        return getHikariDataSource(DOMIBUS_QUARTZ_DATASOURCE_DRIVER_CLASS_NAME, DOMIBUS_QUARTZ_DATASOURCE_URL,
                DOMIBUS_QUARTZ_DATASOURCE_USER, DOMIBUS_QUARTZ_DATASOURCE_PASSWORD, DOMIBUS_QUARTZ_DATASOURCE_MAX_LIFETIME,
                DOMIBUS_QUARTZ_DATASOURCE_MAX_POOL_SIZE, DOMIBUS_QUARTZ_DATASOURCE_CONNECTION_TIMEOUT, DOMIBUS_QUARTZ_DATASOURCE_IDLE_TIMEOUT,
                DOMIBUS_QUARTZ_DATASOURCE_MINIMUM_IDLE, DOMIBUS_QUARTZ_DATASOURCE_POOL_NAME);
    }

    public DataSourceInitializer dataSourceInitializer(DataSource dataSource) {
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.addScript(new ClassPathResource("sql-scripts/domibus-h2-init.sql"));
        populator.addScript(new ClassPathResource("sql-scripts/domibus-h2.sql"));
        populator.addScript(new ClassPathResource("sql-scripts/domibus-h2-data.sql"));
        populator.setContinueOnError(false); // Fail on error
        populator.setIgnoreFailedDrops(false); // Fail if drop statements fail

        DataSourceInitializer initializer = new DataSourceInitializer();
        initializer.setDataSource(dataSource);
        initializer.setDatabasePopulator(populator);
        return initializer;
    }

    private HikariDataSource getHikariDataSource(String datasourceDriverClassName, String datasourceUrl, String datasourceUser, String datasourcePassword,
                                                 String datasourceMaxLifetime, String datasourceMaxPoolSize, String datasourceConnectionTimeout,
                                                 String datasourceIdleTimeout, String datasourceMinimumIdle, String datasourcePoolName) {
        HikariDataSource dataSource = new HikariDataSource();
        final String driverClassName = domibusPropertyProvider.getProperty(datasourceDriverClassName);
        dataSource.setDriverClassName(driverClassName);

        String dataSourceURL = domibusPropertyProvider.getProperty(datasourceUrl);
        dataSource.setJdbcUrl(dataSourceURL);

        final String user = domibusPropertyProvider.getProperty(datasourceUser);
        dataSource.setUsername(user);

        // a password is read as literal text, so the scheduler's falls back to the main one here and never through a placeholder
        final String password = DOMIBUS_QUARTZ_DATASOURCE_PASSWORD.equals(datasourcePassword)
                ? getStringPropertyValueWithfallback(DOMIBUS_QUARTZ_DATASOURCE_PASSWORD, DOMIBUS_DATASOURCE_PASSWORD)
                : domibusPropertyProvider.getProperty(datasourcePassword); //NOSONAR

        dataSource.setPassword(password);

        final Integer maxLifetimeInSecs = domibusPropertyProvider.getIntegerProperty(datasourceMaxLifetime);
        dataSource.setMaxLifetime(maxLifetimeInSecs * MILLIS_PER_SECOND);

        final Integer maxPoolSize = domibusPropertyProvider.getIntegerProperty(datasourceMaxPoolSize);
        dataSource.setMaximumPoolSize(maxPoolSize);

        final Integer connectionTimeout = domibusPropertyProvider.getIntegerProperty(datasourceConnectionTimeout);
        dataSource.setConnectionTimeout(connectionTimeout * MILLIS_PER_SECOND);

        final Integer idleTimeout = domibusPropertyProvider.getIntegerProperty(datasourceIdleTimeout);
        dataSource.setIdleTimeout(idleTimeout * MILLIS_PER_SECOND);

        final Integer minimumIdle = domibusPropertyProvider.getIntegerProperty(datasourceMinimumIdle);
        dataSource.setMinimumIdle(minimumIdle);

        final String poolName = domibusPropertyProvider.getProperty(datasourcePoolName);
        if (!StringUtils.isBlank(poolName)) {
            dataSource.setPoolName(poolName);
        }

        return dataSource;
    }

    private HikariDataSource getReplicaDataSource() {
        HikariDataSource dataSource = new HikariDataSource();

        final String dataSourceURL = domibusPropertyProvider.getProperty(DOMIBUS_DATASOURCE_REPLICA_URL);
        dataSource.setJdbcUrl(dataSourceURL);

        String driverClassName = getStringPropertyValueWithfallback(DOMIBUS_DATASOURCE_REPLICA_DRIVER_CLASS_NAME, DOMIBUS_DATASOURCE_DRIVER_CLASS_NAME);
        dataSource.setDriverClassName(driverClassName);

        String user = getStringPropertyValueWithfallback(DOMIBUS_DATASOURCE_REPLICA_USER, DOMIBUS_DATASOURCE_USER);
        dataSource.setUsername(user);

        String password = getStringPropertyValueWithfallback(DOMIBUS_DATASOURCE_REPLICA_PASSWORD, DOMIBUS_DATASOURCE_PASSWORD); //NOSONAR
        dataSource.setPassword(password);

        Integer maxLifetimeInSecs = getIntegerPropertyValueWithFallback(DOMIBUS_DATASOURCE_REPLICA_MAX_LIFETIME, DOMIBUS_DATASOURCE_MAX_LIFETIME);
        dataSource.setMaxLifetime(maxLifetimeInSecs * MILLIS_PER_SECOND);

        Integer maxPoolSize = getIntegerPropertyValueWithFallback(DOMIBUS_DATASOURCE_REPLICA_MAX_POOL_SIZE, DOMIBUS_DATASOURCE_MAX_POOL_SIZE);
        dataSource.setMaximumPoolSize(maxPoolSize);

        Integer connectionTimeout = getIntegerPropertyValueWithFallback(DOMIBUS_DATASOURCE_REPLICA_CONNECTION_TIMEOUT, DOMIBUS_DATASOURCE_CONNECTION_TIMEOUT);
        dataSource.setConnectionTimeout(connectionTimeout * MILLIS_PER_SECOND);

        Integer idleTimeout = getIntegerPropertyValueWithFallback(DOMIBUS_DATASOURCE_REPLICA_IDLE_TIMEOUT, DOMIBUS_DATASOURCE_IDLE_TIMEOUT);
        dataSource.setIdleTimeout(idleTimeout * MILLIS_PER_SECOND);

        Integer minimumIdle = getIntegerPropertyValueWithFallback(DOMIBUS_DATASOURCE_REPLICA_MINIMUM_IDLE, DOMIBUS_DATASOURCE_MINIMUM_IDLE);
        dataSource.setMinimumIdle(minimumIdle);

        String poolName = getStringPropertyValueWithfallback(DOMIBUS_DATASOURCE_REPLICA_POOL_NAME, DOMIBUS_DATASOURCE_POOL_NAME);
        if (!StringUtils.isBlank(poolName)) {
            dataSource.setPoolName(poolName);
        }

        return dataSource;
    }

    private Integer getIntegerPropertyValueWithFallback(String replicaPropertyName, String mainPropertyName) {
        String propertyValueAsString = getStringPropertyValueWithfallback(replicaPropertyName, mainPropertyName);
        return primitivePropertyTypesManager.getIntegerValue(mainPropertyName, propertyValueAsString);
    }

    private String getStringPropertyValueWithfallback(String replicaPropertyName, String mainPropertyName) {
        String propertyValue = domibusPropertyProvider.getProperty(replicaPropertyName);
        if (StringUtils.isNotBlank(propertyValue)) {
            LOG.debug("Returning datasource property [{}]", replicaPropertyName);
            return propertyValue;
        }
        // fallback to default datasource property
        propertyValue = domibusPropertyProvider.getProperty(mainPropertyName);
        LOG.info("Falling back to default datasource property [{}]", mainPropertyName);
        return propertyValue;
    }

}
