package eu.domibus.test.common;

import com.zaxxer.hikari.HikariDataSource;
import eu.domibus.api.datasource.DataSourceConstants;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import net.ttddyy.dsproxy.listener.logging.SLF4JQueryLoggingListener;
import net.ttddyy.dsproxy.listener.logging.SLF4JLogLevel;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.h2.jdbcx.JdbcDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.InputStreamSource;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import javax.sql.DataSource;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DATABASE_GENERAL_SCHEMA;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * @author Ion Perpegel
 * @since 5.1
 */
@Configuration
public class DomibusMTTestDatasourceConfiguration {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusMTTestDatasourceConfiguration.class);
    public static final String SCHEMA_DEFAULT = "test_domain1";
    public static final String SCHEMA_RED = "test_domain2";

    private static final String INIT_CLAUSE = ";INIT= ";



    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Bean
    public AnnotationConfigWebApplicationContext annotationConfigWebApplicationContext() {
        return new AnnotationConfigWebApplicationContext();
    }

    @Primary
    @Bean(name = {DataSourceConstants.DOMIBUS_JDBC_DATA_SOURCE, DataSourceConstants.DOMIBUS_JDBC_QUARTZ_DATA_SOURCE}, destroyMethod = "close")
    public DataSource domibusDatasource() {
        HikariDataSource dataSource = createDataSource();

        SLF4JQueryLoggingListener loggingListener = new SLF4JQueryLoggingListener();
        loggingListener.setQueryLogEntryCreator(new InlineQueryLogEntryCreator());
        return ProxyDataSourceBuilder
                .create(dataSource)
                .countQuery()
                .logQueryBySlf4j(SLF4JLogLevel.INFO)
                .name("domibusDatasourceProxy")
                .listener(loggingListener)
                .build();
    }

    private HikariDataSource createDataSource() {
        HikariDataSource dataSource = new HikariDataSource();
        if (HarmonyWitnessDatasource.isSelected()) {
            pointAtWitnessEngine(dataSource);
        } else {
            JdbcDataSource h2DataSource = createH2Datasource();
            dataSource.setDriverClassName("org.h2.Driver");
            dataSource.setJdbcUrl(h2DataSource.getUrl());
            dataSource.setUsername(h2DataSource.getUser());
            dataSource.setPassword(h2DataSource.getPassword());
        }
        dataSource.setAutoCommit(false);

        dataSource.setConnectionTestQuery("SELECT 1");
        dataSource.setMaxLifetime(5 * 1000L);
        dataSource.setConnectionTimeout(5 * 1000L);
        dataSource.setIdleTimeout(5 * 1000L);
        dataSource.setMaximumPoolSize(100);
        return dataSource;
    }

    /**
     * The witness path. The general schema and the two domain schemas already exist, provisioned by
     * the deployed changelog before the integration suite started, so none of the embedded store's schema
     * building runs here. The pool connects to the general schema, which is where the H2 path also
     * points once its own building is done.
     */
    private void pointAtWitnessEngine(HikariDataSource dataSource) {
        System.setProperty(DOMIBUS_DATABASE_GENERAL_SCHEMA, HarmonyWitnessDatasource.GENERAL_DATABASE);
        HarmonyWitnessDatasource.pointAtWitnessEngine(dataSource, HarmonyWitnessDatasource.GENERAL_DATABASE);

        HarmonyWitnessSeed.applyToGeneralSchema(HarmonyWitnessDatasource.GENERAL_DATABASE);
        HarmonyWitnessSeed.applyToDomainSchema(SCHEMA_DEFAULT);
        HarmonyWitnessSeed.applyToDomainSchema(SCHEMA_RED);

        LOG.info(highlightInfo("Witnessing the deployed schema on general database ["
                + HarmonyWitnessDatasource.GENERAL_DATABASE + "]"));
    }

    private JdbcDataSource createH2Datasource() {
        JdbcDataSource result = new JdbcDataSource();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        String schemaH2ScriptFullPath = writeScriptFromClasspathToLocalDirectory("schema-h2.sql", "config/database");

        String generalSchemaName = "test_general_" + System.currentTimeMillis();
        LOG.info(highlightInfo("Using schema [" + generalSchemaName + "]"));

        //Enable logs for H2 with ';TRACE_LEVEL_FILE=4' at the end of databaseUrlTemplate
        final String databaseUrlTemplate = "jdbc:h2:mem:%s;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false;CASE_INSENSITIVE_IDENTIFIERS=TRUE;" +
                "NON_KEYWORDS=DAY,VALUE;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_LOCK_TIMEOUT=3000" + INIT_CLAUSE

                + createGeneralSchemaSqlScripts(generalSchemaName)
                + createDomainSQLScripts(SCHEMA_DEFAULT)
                + createDomainSQLScripts(SCHEMA_RED)

                + " runscript from '" + FilenameUtils.separatorsToUnix(schemaH2ScriptFullPath) + "'";

        System.setProperty(DOMIBUS_DATABASE_GENERAL_SCHEMA, generalSchemaName);
        final String generalSchema = domibusPropertyProvider.getProperty(DOMIBUS_DATABASE_GENERAL_SCHEMA);
        String databaseUrl = String.format(databaseUrlTemplate, generalSchema);
        String poolUrl = databaseUrl.substring(0, databaseUrl.indexOf(INIT_CLAUSE));
        LOG.info("Using database URL [{}]", poolUrl);

        // H2 runs INIT on every physical connection, so the pool would rebuild the schema a hundred
        // times and the domain validity checks could read it mid rebuild. The schema is built once
        // here and the pool receives a URL without INIT, with DB_CLOSE_DELAY=-1 keeping the database
        // alive in between.
        buildSchemaOnce(databaseUrl);

        result.setUrl(poolUrl);
        result.setUser("sa");
        result.setPassword("");
        return result;
    }

    private static void buildSchemaOnce(String databaseUrlWithInit) {
        try (Connection bootstrap = DriverManager.getConnection(databaseUrlWithInit, "sa", "")) {
            LOG.info("Built the test schema once on connection [{}]", bootstrap.getMetaData().getURL());
        } catch (SQLException e) {
            LOG.error(e.getMessage(), e);
            fail("Could not build the test database schema from [" + databaseUrlWithInit + "]");
        }
    }

    private String createGeneralSchemaSqlScripts(String name) {
        String script = "DROP ALL OBJECTS;\n" +
                "DROP TABLE IF EXISTS SPRING_SESSION_ATTRIBUTES;\n" +
                "DROP TABLE IF EXISTS SPRING_SESSION;\n" +
                "CREATE SCHEMA IF NOT EXISTS " + name + ";\n" +
                "SET SCHEMA " + name + ";";
        String generalSchemaCreateScript = writeScriptToLocalDirectory(script, "create_" + name + "_schema.sql");
        String generalSchemaDDLScript = writeScriptFromClasspathToLocalDirectory("domibus-h2-multi-tenancy.sql", "test-sql-scripts");
        String generalSchemaDataScript = writeScriptFromClasspathToLocalDirectory("domibus-h2-multi-tenancy-data.sql", "test-sql-scripts");

        return createSQLScripts(generalSchemaCreateScript, generalSchemaDDLScript, generalSchemaDataScript);
    }

    private String createDomainSQLScripts(String name) {
        String script = "CREATE SCHEMA IF NOT EXISTS " + name + ";\n" +
                "SET SCHEMA " + name + ";";
        String domainSchemaCreateScript = writeScriptToLocalDirectory(script, "create_" + name + "_schema.sql");
        String domainSchemaDDLScript = writeScriptFromClasspathToLocalDirectory("domibus-h2.sql", "test-sql-scripts");
        String domainSchemaDataScript = writeScriptFromClasspathToLocalDirectory("domibus-h2-data.sql", "test-sql-scripts");

        return createSQLScripts(domainSchemaCreateScript, domainSchemaDDLScript, domainSchemaDataScript);
    }

    private String createSQLScripts(String createScript, String ddlScript, String dataScript) {
        return "runscript from '" + FilenameUtils.separatorsToUnix(createScript) + "'\\;"
                + "runscript from '" + FilenameUtils.separatorsToUnix(ddlScript) + "'\\;"
                + "runscript from '" + FilenameUtils.separatorsToUnix(dataScript) + "'\\;";
    }

    private String writeScriptToLocalDirectory(String script, String scriptName) {
        ByteArrayResource sourceRes = new ByteArrayResource(script.getBytes());

        return writeScript(scriptName, sourceRes);
    }

    private String writeScriptFromClasspathToLocalDirectory(String scriptName, String scriptDirectory) {
        String sourceScriptPath = scriptDirectory + "/" + scriptName;
        URL resource = this.getClass().getResource(sourceScriptPath);
        if (resource != null) {
            LOG.info("write script from resource [{}]", resource.getPath());
        }
        ClassPathResource sourceRes = new ClassPathResource(sourceScriptPath);

        try {
            LOG.info("write script from sourceRes [{}]", sourceRes.getURL());
        } catch (IOException e) {
            LOG.error("resource not found [{}]", sourceScriptPath);
        }
        return writeScript(scriptName, sourceRes);
    }

    private static String writeScript(String scriptName, InputStreamSource sourceRes) {

        final File testSqlScriptsDirectory = new File("target/test-sql-scripts");
        final File domibusScript = new File(testSqlScriptsDirectory, scriptName);
        String scriptFullPath = null;
        try {
            scriptFullPath = domibusScript.getCanonicalPath();
        } catch (IOException e) {
            LOG.error(e.getMessage(), e);
            fail("Could not get the full path for script [" + domibusScript + "]");
        }

        try (InputStream inputStream = sourceRes.getInputStream()) {
            LOG.debug("Database: Writing file [{}]", domibusScript);
            final byte[] data = IOUtils.toByteArray(inputStream);
            FileUtils.writeByteArrayToFile(domibusScript, data);
        } catch (IOException e) {
            LOG.error(e.getMessage(), e);
            fail("Could not write script from resource [" + sourceRes + "] to the local file [" + domibusScript + "]");
        }
        return scriptFullPath;
    }

    private static String highlightInfo(String message) {
        return "\n\n\n"+
                "**************** INFO **************** INFO **************** INFO **************** \n"+
                message+"\n"+
                "*******************************************************************************************\n\n\n";
    }


}
