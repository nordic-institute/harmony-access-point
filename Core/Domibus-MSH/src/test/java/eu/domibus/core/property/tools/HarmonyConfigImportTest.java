package eu.domibus.core.property.tools;

import eu.domibus.HarmonyDeployedSchema;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.lock.DBSynchronizationHelper;
import eu.domibus.api.property.encryption.PasswordEncryptionService;
import eu.domibus.core.property.GlobalPropertyMetadataManager;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.PropertyProviderHelper;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.property.store.HarmonyStoredPropertyDao;
import eu.domibus.core.property.store.HarmonyStoredPropertyEntity;
import eu.domibus.core.property.store.HarmonyStoredPropertySource;
import eu.domibus.core.property.tools.HarmonyConfigImportClassification.Deployment;
import eu.domibus.core.property.tools.HarmonyConfigImportClassification.Evaluation;
import eu.domibus.core.property.tools.HarmonyConfigImportClassification.ImportedRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.transaction.PlatformTransactionManager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HarmonyConfigImportTest {

    private static final String URL = HarmonyDeployedSchema.url("harmonyConfigImportTest");
    private static final String ORIGIN_HOME = "/etc/harmony-ap";
    private static final String DEPLOYMENT_VARIABLES = "domibus.datasource.url=HARMONY_DB_URL,domibus.database.schema=HARMONY_DB_SCHEMA";
    @TempDir
    Path tempDir;

    private Connection keepAlive;

    @BeforeEach
    void setUp() throws SQLException {
        keepAlive = DriverManager.getConnection(URL);
        HarmonyDeployedSchema.applyTo(keepAlive);
    }

    @AfterEach
    void tearDown() throws SQLException {
        HarmonyDeployedSchema.dropFrom(keepAlive);
        keepAlive.close();
    }

    private record Run(int exitCode, String output) {
    }

    /** Runs the tool through its entry path under a resolved environment and captures both streams. */
    private static Run run(IntSupplier tool) {
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PrintStream capture = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            System.setOut(capture);
            System.setErr(capture);
            return new Run(tool.getAsInt(), output.toString(StandardCharsets.UTF_8));
        } finally {
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
    }

    private Path originWith(String content) throws IOException {
        Files.writeString(tempDir.resolve(HarmonyConfigImport.ORIGIN_FILE_NAME), content, StandardCharsets.UTF_8);
        return tempDir;
    }

    private int rowCount() throws SQLException {
        try (Statement statement = keepAlive.createStatement();
             ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM HARMONY_AP_CONFIG")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private void insertGlobalRow(String name, String value) throws SQLException {
        try (PreparedStatement statement = keepAlive.prepareStatement(
                "INSERT INTO HARMONY_AP_CONFIG (DOMAIN_CODE, PROPERTY_NAME, PROPERTY_VALUE) VALUES (?, ?, ?)")) {
            statement.setString(1, HarmonyPropertyScope.GLOBAL_SENTINEL);
            statement.setString(2, name);
            statement.setString(3, value);
            statement.executeUpdate();
        }
    }

    /** The application's own store over the rows of the test database, so a read is the one the ladder serves. */
    private HarmonyStoredPropertySource storeSnapshot() {
        HarmonyStoredPropertyDao dao = mock(HarmonyStoredPropertyDao.class);
        when(dao.findAll()).thenAnswer(invocation -> storedEntities());
        HarmonyStoredPropertySource storeSource = new HarmonyStoredPropertySource();
        MutablePropertySources sources = new MutablePropertySources();
        sources.addLast(storeSource);
        ConfigurableEnvironment environment = mock(ConfigurableEnvironment.class);
        when(environment.getPropertySources()).thenReturn(sources);
        GlobalPropertyMetadataManager metadata = mock(GlobalPropertyMetadataManager.class);
        new HarmonyPropertyStore(dao, mock(DBSynchronizationHelper.class), metadata,
                new HarmonyPropertyScope(mock(PropertyProviderHelper.class), metadata),
                mock(PasswordEncryptionService.class), environment, mock(DomainContextProvider.class),
                mock(PlatformTransactionManager.class), mock(HarmonyProvenance.class)).refreshSnapshot();
        return storeSource;
    }

    private List<HarmonyStoredPropertyEntity> storedEntities() throws SQLException {
        List<HarmonyStoredPropertyEntity> entities = new ArrayList<>();
        try (Statement statement = keepAlive.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT DOMAIN_CODE, PROPERTY_NAME, PROPERTY_VALUE FROM HARMONY_AP_CONFIG")) {
            while (rows.next()) {
                HarmonyStoredPropertyEntity entity = new HarmonyStoredPropertyEntity();
                entity.setDomainCode(rows.getString(1));
                entity.setPropertyName(rows.getString(2));
                entity.setPropertyValue(rows.getString(3));
                entities.add(entity);
            }
        }
        return entities;
    }

    // --- The write and the application read ----------------------------------------------------

    @Test
    void aRowTheToolWritesIsReadBackUnderTheBareName() throws Exception {
        HarmonyConfigImport.insertRows(keepAlive, List.of(new ImportedRow("domibus.alert.active", "true")));

        assertEquals("true", storeSnapshot().getProperty("domibus.alert.active"));
    }

    @Test
    void aRuntimeFailureOnTheSecondInsertRollsBackTheFirstAndRestoresAutoCommit() throws Exception {
        assertEquals(0, rowCount());
        assertTrue(keepAlive.getAutoCommit());
        IllegalStateException failure = new IllegalStateException("second insert refused");
        Connection failingConnection = mock(Connection.class, delegatesTo(keepAlive));
        AtomicInteger attempts = new AtomicInteger();
        doAnswer(invocation -> {
            PreparedStatement realInsert = keepAlive.prepareStatement(invocation.getArgument(0));
            PreparedStatement failingInsert = mock(PreparedStatement.class, delegatesTo(realInsert));
            doAnswer(call -> {
                if (attempts.incrementAndGet() == 2) {
                    throw failure;
                }
                return realInsert.executeUpdate();
            }).when(failingInsert).executeUpdate();
            return failingInsert;
        }).when(failingConnection).prepareStatement(anyString());

        IllegalStateException propagated = assertThrows(IllegalStateException.class,
                () -> HarmonyConfigImport.insertRows(failingConnection, List.of(
                        new ImportedRow("domibus.alert.active", "true"),
                        new ImportedRow("domibus.ui.title.name", "Harmony"))));

        assertEquals(2, attempts.get());
        assertSame(failure, propagated);
        assertTrue(keepAlive.getAutoCommit());
        assertEquals(0, rowCount());
    }

    @Test
    void emptyFileWritesNothing() throws Exception {
        HarmonyProvenance provenance = HarmonyProvenance.fromIndexes(
                HarmonyProvenance.parseIndexes(Map.of()), Map.of(), Map.of());
        Deployment deployment = new Deployment(provenance, Map.of(), Map.of(), Set.of(), ORIGIN_HOME);
        Evaluation evaluation = HarmonyConfigImportClassification.evaluate(Map.of(), deployment);
        HarmonyConfigImport.insertRows(keepAlive, evaluation.rows());

        assertTrue(evaluation.rows().isEmpty());
        assertEquals(0, rowCount());
    }

    // --- The read and the write ----------------------------------------------------------------

    @Test
    void aValueOutsideLatin1SurvivesTheReadAndTheRow() throws Exception {
        Path origin = originWith("domibus.ui.title.name=Pääsypiste Ω 接入点\n");

        Map<String, String> entries = HarmonyConfigImport.readProperties(origin.resolve(HarmonyConfigImport.ORIGIN_FILE_NAME));
        HarmonyProvenance provenance = HarmonyProvenance.fromIndexes(
                HarmonyProvenance.parseIndexes(Map.of()), Map.of(), Map.of());
        Deployment deployment = new Deployment(provenance, Map.of(), Map.of(), Set.of(), ORIGIN_HOME);
        HarmonyConfigImport.insertRows(keepAlive, HarmonyConfigImportClassification.evaluate(entries, deployment).rows());

        assertEquals("Pääsypiste Ω 接入点", HarmonyConfigImport.storedRows(keepAlive).get("domibus.ui.title.name"));
    }

    @Test
    void anExistingRowPrevailsAndIsReported() throws Exception {
        insertGlobalRow("domibus.alert.active", "false");
        insertGlobalRow("domibus.ui.title.name", "Gateway");
        Path origin = originWith("domibus.alert.active=true\ndomibus.ui.title.name=Gateway\ndomibus.msh.messageid.suffix=example.org\n");

        Run run = run(() -> HarmonyConfigImport.run("--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", DEPLOYMENT_VARIABLES,
                "--db-url", URL, "--db-user", ""));

        assertEquals(HarmonyConfigImport.EXIT_OK, run.exitCode(), run.output());
        assertTrue(run.output().contains("kept [domibus.alert.active]: a stored row already exists and prevails. "
                + "Its value differs from the 2.x configuration." + System.lineSeparator()));
        assertTrue(run.output().contains("kept [domibus.ui.title.name]: a stored row already exists and prevails."
                + System.lineSeparator()));
        assertTrue(run.output().contains("import [domibus.msh.messageid.suffix] as a stored configuration row."), run.output());
        assertTrue(run.output().contains("imported 1 row(s)"));
        Map<String, String> stored = HarmonyConfigImport.storedRows(keepAlive);
        assertEquals("false", stored.get("domibus.alert.active"));
        assertEquals("example.org", stored.get("domibus.msh.messageid.suffix"));
        assertEquals(3, rowCount());
    }

    // --- The entry path ------------------------------------------------------------------------

    @Test
    void dryRunEvaluatesThroughTheRealEntryPathAndWritesNothing() throws Exception {
        Path origin = originWith("domibus.alert.active=true\n");

        Run run = run(() -> HarmonyConfigImport.run("--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", DEPLOYMENT_VARIABLES, "--dry-run"));

        assertEquals(HarmonyConfigImport.EXIT_OK, run.exitCode(), run.output());
        assertTrue(run.output().contains("import [domibus.alert.active] as a stored configuration row."));
        assertTrue(Files.exists(origin.resolve(HarmonyConfigImport.ORIGIN_FILE_NAME)), "the origin is never changed");
        assertEquals(0, rowCount());
    }

    @Test
    void aRefusalEndsTheRunWithItsOwnStatusAndWritesNothing() throws Exception {
        Path origin = originWith("domibus.alert.active=true\ndomibus.datasource.poolName=legacy\n");

        Run run = run(() -> HarmonyConfigImport.run("--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", DEPLOYMENT_VARIABLES,
                "--db-url", URL, "--db-user", ""));

        assertEquals(HarmonyConfigImport.EXIT_REFUSED, run.exitCode(), run.output());
        assertTrue(run.output().contains("refuse [domibus.datasource.poolName]"));
        assertEquals(0, rowCount());
    }

    @Test
    void aMultitenantOriginIsRefusedBeforeAnythingElse() throws Exception {
        Path origin = originWith("domibus.database.general.schema=general\ndomibus.alert.active=true\n");

        Run run = run(() -> HarmonyConfigImport.run("--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", DEPLOYMENT_VARIABLES, "--dry-run"));

        assertEquals(HarmonyConfigImport.EXIT_REFUSED, run.exitCode());
        assertEquals("refuse: [" + origin + "] is a multitenant configuration. This migration admits single tenancy "
                + "origins only." + System.lineSeparator(), run.output());
    }

    @Test
    void anAbsentOriginFileIsNothingToImport() {
        Run run = run(() -> HarmonyConfigImport.run("--origin-config", tempDir.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", DEPLOYMENT_VARIABLES, "--dry-run"));

        assertEquals(HarmonyConfigImport.EXIT_OK, run.exitCode());
    }

    /** Without the keys the deployment owns, an origin's store locations and broker file would be written as rows. */
    @Test
    void theDeploymentKeysAreRequiredBeforeAnythingIsEvaluatedInADryRunToo() throws Exception {
        Path origin = originWith("domibus.alert.active=true\n");

        for (String[] arguments : List.of(
                new String[]{"--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--dry-run"},
                new String[]{"--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", "", "--dry-run"},
                new String[]{"--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", " , ",
                        "--db-url", URL, "--db-user", ""},
                new String[]{"--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys",
                        "domibus.datasource.url=HARMONY_DB_URL,domibus.database.schema", "--dry-run"})) {
            Run run = run(() -> HarmonyConfigImport.run(arguments));

            assertEquals(HarmonyConfigImport.EXIT_ERROR, run.exitCode(), run.output());
            assertTrue(run.output().startsWith("Option [--deployment-keys] is required and names at least one property=variable pair."),
                    run.output());
            assertFalse(run.output().contains("import ["), "refused before the origin is read");
        }
        assertEquals(0, rowCount());
    }

    @Test
    void missingDatabaseCoordinatesRefuseOutsideDryRun() {
        Run run = run(() -> HarmonyConfigImport.run("--origin-config", tempDir.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", DEPLOYMENT_VARIABLES));

        assertEquals(HarmonyConfigImport.EXIT_ERROR, run.exitCode());
        assertTrue(run.output().startsWith("Usage: HarmonyConfigImport"));
    }

    @Test
    void aPasswordGivenAsAnArgumentIsRefusedBeforeAnythingIsReadAndNeverEchoed() throws Exception {
        Path origin = originWith("domibus.alert.active=true\n");

        for (String[] arguments : List.of(
                new String[]{"--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", DEPLOYMENT_VARIABLES, "--dry-run", "--db-password", "s3cret"},
                new String[]{"--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", DEPLOYMENT_VARIABLES, "--db-url", "--db-password", "s3cret"},
                new String[]{"--origin-config", origin.toString(), "--origin-home", ORIGIN_HOME, "--deployment-keys", DEPLOYMENT_VARIABLES, "--dry-run", "s3cret"})) {
            Run run = run(() -> HarmonyConfigImport.run(arguments));

            assertEquals(HarmonyConfigImport.EXIT_ERROR, run.exitCode(), run.output());
            assertFalse(run.output().contains("s3cret"), run.output());
            assertFalse(run.output().contains("import ["), "refused before the origin is read");
            assertTrue(run.output().contains("Usage: HarmonyConfigImport"));
        }
    }

    // --- The two samples -----------------------------------------------------------------------

}
