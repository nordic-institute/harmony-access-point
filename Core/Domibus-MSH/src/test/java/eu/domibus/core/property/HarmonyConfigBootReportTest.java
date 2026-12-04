package eu.domibus.core.property;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.lock.DBSynchronizationHelper;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.encryption.PasswordEncryptionService;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.property.store.HarmonyStoredPropertyDao;
import eu.domibus.core.property.store.HarmonyStoredPropertySource;
import eu.domibus.core.property.store.HarmonyStoredPropertySource.Snapshot;
import eu.domibus.core.property.store.HarmonyStoredPropertySource.StoredRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.transaction.PlatformTransactionManager;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CACHE_LOCATION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonyConfigBootReportTest {

    private static final String GLOBAL_ROW = HarmonyPropertyScope.GLOBAL_SENTINEL;

    @Mock
    HarmonyStoredPropertyDao harmonyStoredPropertyDao;

    @Mock
    PlatformTransactionManager transactionManager;

    @Mock
    GlobalPropertyMetadataManager globalPropertyMetadataManager;

    @Mock
    PasswordEncryptionService passwordEncryptionService;

    @Mock
    ConfigurableEnvironment environment;

    @Mock
    DomainContextProvider domainContextProvider;

    @Mock
    PropertyProviderHelper propertyProviderHelper;

    @Mock
    DomainService domainService;

    @Mock
    DomibusConfigurationService domibusConfigurationService;

    @Mock
    DBSynchronizationHelper dbSynchronizationHelper;

    // a real store around the mocked DAO, spied so the ordering against the report stays
    // verifiable, with the store source registered and installed the way the root context does
    HarmonyPropertyStore harmonyPropertyStore;

    HarmonyStoredPropertySource storeSource;

    ListAppender<ILoggingEvent> storeLog;

    @BeforeEach
    void registerTheStoreSource() {
        storeSource = new HarmonyStoredPropertySource();
        MutablePropertySources propertySources = new MutablePropertySources();
        propertySources.addLast(storeSource);
        lenient().when(environment.getPropertySources()).thenReturn(propertySources);
        storeLog = new ListAppender<>();
        storeLog.start();
        storeLogger().addAppender(storeLog);
    }

    @AfterEach
    void detachTheLogCapture() {
        storeLogger().detachAppender(storeLog);
    }

    private static Logger storeLogger() {
        return (Logger) LoggerFactory.getLogger(HarmonyPropertyStore.class);
    }

    /**
     * A real provenance over real class indexes. {@code HARMONY_POOL_MAX} is a published default,
     * {@code domibus.only.raw} has no HARMONY_* feed but a native {@code DOMIBUS_ONLY_RAW} variable
     * (the raw channel), {@code HARMONY_NODE_ID} is platform-derived.
     */
    private HarmonyProvenance provenance(Map<String, String> harmonyEnv,
                                         Map<String, String> systemProperties,
                                         Map<String, String> systemEnvironment) {
        HarmonyProvenance.Indexes indexes = HarmonyProvenance.parseIndexes(Map.of(
                HarmonyProvenance.OPERATOR_INDEX, "HARMONY_DB_URL:domibus.datasource.url",
                HarmonyProvenance.DERIVED_INDEX, "HARMONY_NODE_ID:domibus.node.id",
                HarmonyProvenance.LEGACY_INDEX, "SSL_ENABLED:HARMONY_TLS_ENABLED:domibus.tls.enabled",
                HarmonyProvenance.DEFAULT_INDEX, "HARMONY_POOL_MAX:domibus.pool.max"));
        Map<String, String> environment = new LinkedHashMap<>(harmonyEnv);
        environment.putAll(systemEnvironment);
        return HarmonyProvenance.fromIndexes(indexes, environment, systemProperties);
    }

    private HarmonyConfigBootReport bootReport(HarmonyProvenance provenance) {
        // a real scope rule over the mocked helper, single tenancy by the mock's default, so every
        // row keys under the global sentinel as the cases expect
        harmonyPropertyStore = spy(new HarmonyPropertyStore(harmonyStoredPropertyDao,
                dbSynchronizationHelper, globalPropertyMetadataManager,
                new HarmonyPropertyScope(propertyProviderHelper, globalPropertyMetadataManager),
                passwordEncryptionService, environment, domainContextProvider, transactionManager, provenance));
        return new HarmonyConfigBootReport(provenance, harmonyPropertyStore,
                propertyProviderHelper, domainService, domibusConfigurationService);
    }

    private static StoredRow globalRow(String property, String value) {
        return new StoredRow(GLOBAL_ROW, property, value);
    }

    private List<String> infoLines() {
        return storeLog.list.stream().filter(event -> event.getLevel() == Level.INFO)
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    /**
     * The root context loaded the store and settled the encryption key before the initializer
     * runs: the initializer reports from that installed snapshot and never reads or writes the
     * store a second time.
     */
    @Test
    void initializeReportsTheInstalledSnapshotAndNeitherReadsNorWritesTheStore() {
        HarmonyProvenance provenance = provenance(Map.of("HARMONY_DB_URL", "jdbc:op"), Map.of(), Map.of());
        storeSource.install(new Snapshot(Map.of("domibus.datasource.url", "jdbc:stored"),
                Map.of("domibus.datasource.url", globalRow("domibus.datasource.url", "jdbc:stored"))));

        bootReport(provenance).report();

        verify(harmonyPropertyStore).reportCurrentSnapshot();
        // the masked row is retained: served by the snapshot underneath the declaration, never deleted
        assertEquals("jdbc:stored", storeSource.getProperty("domibus.datasource.url"));
        verify(harmonyStoredPropertyDao, never()).findAll();
        verify(harmonyStoredPropertyDao, never()).deleteByKey(anyString(), anyString());
        verify(harmonyStoredPropertyDao, never()).saveOrUpdate(anyString(), anyString(), anyString());
        verifyNoInteractions(dbSynchronizationHelper);
        assertEquals(List.of("Saved settings overridden by deployment configuration [1]: [global/domibus.datasource.url]."
                + " The saved values are retained. Review the deployment configuration to change which values apply."),
                infoLines());
    }

    /**
     * The report is truthful to the installed snapshot: a row left out by policy and a masked row
     * each get their line.
     */
    @Test
    void theReportNamesTheRowsLeftOutAndTheRowsMaskedFromTheInstalledSnapshot() {
        HarmonyProvenance provenance = provenance(
                Map.of("HARMONY_DB_URL", "jdbc:op", "HARMONY_TLS_ENABLED", "true", "HARMONY_POOL_MAX", "20"),
                Map.of(), Map.of("DOMIBUS_ONLY_RAW", "raw-value"));
        storeSource.install(new Snapshot(
                Map.of("domibus.datasource.url", "jdbc:stored", "domibus.tls.enabled", "false",
                        "domibus.only.raw", "stored-raw", "domibus.pool.max", "7", "domibus.ui.title.name", "Harmony"),
                Map.of("domibus.datasource.url", globalRow("domibus.datasource.url", "jdbc:stored"),
                        "domibus.tls.enabled", globalRow("domibus.tls.enabled", "false"),
                        "domibus.only.raw", globalRow("domibus.only.raw", "stored-raw"),
                        "domibus.pool.max", globalRow("domibus.pool.max", "7"),
                        "domibus.ui.title.name", globalRow("domibus.ui.title.name", "Harmony"),
                        DOMIBUS_CACHE_LOCATION, globalRow(DOMIBUS_CACHE_LOCATION, "/elsewhere"))));

        bootReport(provenance).report();

        assertEquals(List.of(
                "Saved settings not applied because they are managed in deployment [1]: [global/domibus.cache.location]."
                        + " Change them in the deployment configuration.",
                // the operator, legacy and raw feeds mask, the published default and the unfed row serve
                "Saved settings overridden by deployment configuration [3]: [global/domibus.datasource.url,"
                        + " global/domibus.only.raw, global/domibus.tls.enabled]. The saved values are retained."
                        + " Review the deployment configuration to change which values apply."),
                infoLines());
    }

    /** No line at all for a zero count: an empty store boots without a report. */
    @Test
    void anEmptyStoreReportsNothing() {
        bootReport(provenance(Map.of(), Map.of(), Map.of())).report();

        assertEquals(List.of(), infoLines());
    }

    /**
     * The marker file's two jobs are existing and naming the database schema, so a file carrying
     * only the schema line has nothing to denounce.
     */
    @Test
    void aMarkerFileCarryingOnlyTheSchemaLineIsSilent() throws Exception {
        Domain red = new Domain("red", "Red");
        markerFileOf(red, "red.domibus.database.schema=harmony_red\n");

        assertEquals(List.of(), bootReport(provenance(Map.of(), Map.of(), Map.of())).ignoredMarkerKeys(red));
    }

    @Test
    void aMarkerFileCarryingFurtherKeysNamesThemSorted() throws Exception {
        Domain red = new Domain("red", "Red");
        markerFileOf(red, "red.domibus.database.schema=harmony_red\n"
                + "red.domibus.passwordPolicy.pattern=.*\n"
                + "red.domibus.alert.active=false\n");

        assertEquals(List.of("red.domibus.alert.active", "red.domibus.passwordPolicy.pattern"),
                bootReport(provenance(Map.of(), Map.of(), Map.of())).ignoredMarkerKeys(red));
    }

    /** The domain already booted through discovery: an unreadable file is reported, never fatal. */
    @Test
    void anUnreadableMarkerFileIsSkipped() throws Exception {
        Domain red = new Domain("red", "Red");
        when(domibusConfigurationService.getConfigurationFileName(red)).thenReturn("domains/red/red-domibus.properties");
        when(domibusConfigurationService.getResource(anyString())).thenThrow(new IllegalStateException("gone"));

        assertEquals(List.of(), bootReport(provenance(Map.of(), Map.of(), Map.of())).ignoredMarkerKeys(red));
    }

    private void markerFileOf(Domain domain, String content) throws Exception {
        when(domibusConfigurationService.getConfigurationFileName(domain))
                .thenReturn("domains/" + domain.getCode() + "/" + domain.getCode() + "-domibus.properties");
        when(domibusConfigurationService.getResource(anyString()))
                .thenReturn(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void operatorConfigLineSortsNamesAndRendersTheContract() {
        // deliberately unsorted input: the composer owns the ordering
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("HARMONY_TLS_ENABLED", "true");
        variables.put("HARMONY_DB_URL", "jdbc:mysql://db/harmony");

        // pinned digest literal: the census composer must keep producing exactly this vector
        assertEquals("operator config: 2 vars [HARMONY_DB_URL HARMONY_TLS_ENABLED] digest c0e3b4105183",
                HarmonyConfigBootReport.operatorConfigLine(variables));
    }

    @Test
    void operatorConfigLineExcludesPerNodeVariablesFromNamesAndDigest() {
        Map<String, String> withNodeId = Map.of(
                "HARMONY_DB_URL", "jdbc:mysql://db/harmony",
                "HARMONY_TLS_ENABLED", "true",
                "HARMONY_NODE_ID", "node1");
        Map<String, String> withoutNodeId = Map.of(
                "HARMONY_DB_URL", "jdbc:mysql://db/harmony",
                "HARMONY_TLS_ENABLED", "true");

        // a per-node variable changes neither the name list nor the digest
        assertEquals(HarmonyConfigBootReport.operatorConfigLine(withoutNodeId),
                HarmonyConfigBootReport.operatorConfigLine(withNodeId));
    }

    @Test
    void operatorConfigLineDigestIsDeterministicAndTracksValues() {
        String line = HarmonyConfigBootReport.operatorConfigLine(Map.of("HARMONY_DB_URL", "jdbc:a"));

        assertEquals(line, HarmonyConfigBootReport.operatorConfigLine(Map.of("HARMONY_DB_URL", "jdbc:a")));
        assertNotEquals(line, HarmonyConfigBootReport.operatorConfigLine(Map.of("HARMONY_DB_URL", "jdbc:b")));
    }

    @Test
    void operatorConfigLineRendersTheEmptySet() {
        assertEquals("operator config: 0 vars [] digest e3b0c44298fc",
                HarmonyConfigBootReport.operatorConfigLine(Map.of()));
    }
}
