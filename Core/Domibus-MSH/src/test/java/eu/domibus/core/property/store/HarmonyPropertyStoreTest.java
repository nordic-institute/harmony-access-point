package eu.domibus.core.property.store;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.lock.DBSynchronizationHelper;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.encryption.PasswordEncryptionResult;
import eu.domibus.api.property.encryption.PasswordEncryptionService;
import eu.domibus.core.property.GlobalPropertyMetadataManager;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.PropertyProviderHelper;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.env.HarmonyProvenance.Channel;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;
import eu.domibus.core.property.store.HarmonyStoredPropertySource.Snapshot;
import eu.domibus.core.property.store.HarmonyStoredPropertySource.StoredRow;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.persistence.NoResultException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CACHE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_EXCLUDE_REGEX;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class HarmonyPropertyStoreTest {

    HarmonyPropertyStore harmonyPropertyStore;

    @Mock
    HarmonyStoredPropertyDao harmonyStoredPropertyDao;

    @Mock
    GlobalPropertyMetadataManager globalPropertyMetadataManager;

    @Mock
    PropertyProviderHelper propertyProviderHelper;

    @Mock
    PasswordEncryptionService passwordEncryptionService;

    @Mock
    ConfigurableEnvironment environment;

    @Mock
    DomainContextProvider domainContextProvider;

    @Mock
    PlatformTransactionManager transactionManager;

    @Mock
    DBSynchronizationHelper dbSynchronizationHelper;

    @Mock
    HarmonyProvenance harmonyProvenance;

    Domain domain = new Domain("domain1", "DomainName1");
    String propertyName = "domibus.property.name";

    private MutablePropertySources propertySources;
    private HarmonyStoredPropertySource storeSource;
    private ListAppender<ILoggingEvent> storeLog;
    private ListAppender<ILoggingEvent> sourceLog;

    @BeforeEach
    public void setUp() {
        // the real scope rule over the mocked helper and metadata manager: the store keys every
        // row by the scope it derives, which is what the keying cases below exercise
        harmonyPropertyStore = new HarmonyPropertyStore(harmonyStoredPropertyDao, dbSynchronizationHelper,
                globalPropertyMetadataManager, new HarmonyPropertyScope(propertyProviderHelper, globalPropertyMetadataManager),
                passwordEncryptionService, environment, domainContextProvider, transactionManager, harmonyProvenance);
        propertySources = new MutablePropertySources();
        storeSource = new HarmonyStoredPropertySource();
        propertySources.addLast(storeSource);
        storeLog = capture(HarmonyPropertyStore.class);
        sourceLog = capture(HarmonyStoredPropertySource.class);
    }

    @AfterEach
    public void detachTheLogCaptures() {
        logger(HarmonyPropertyStore.class).detachAppender(storeLog);
        logger(HarmonyStoredPropertySource.class).detachAppender(sourceLog);
    }

    private static Logger logger(Class<?> owner) {
        return (Logger) LoggerFactory.getLogger(owner);
    }

    private static ListAppender<ILoggingEvent> capture(Class<?> owner) {
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger(owner).addAppender(appender);
        return appender;
    }

    private static List<String> linesAt(ListAppender<ILoggingEvent> appender, Level level) {
        return appender.list.stream().filter(event -> event.getLevel() == level)
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    private DomibusPropertyMetadata metadata(boolean encrypted, DomibusPropertyMetadata.Usage usage) {
        return new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Type.STRING, true, usage, false, encrypted);
    }

    private void multiTenant() {
        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
    }

    private HarmonyStoredPropertyEntity storedRow(String domainCode, String property, String value) {
        HarmonyStoredPropertyEntity row = new HarmonyStoredPropertyEntity();
        row.setDomainCode(domainCode);
        row.setPropertyName(property);
        row.setPropertyValue(value);
        return row;
    }

    private static StoredRow globalRow(String property, String value) {
        return new StoredRow(HarmonyPropertyScope.GLOBAL_SENTINEL, property, value);
    }

    private static Snapshot snapshotOf(StoredRow... rows) {
        Map<String, Object> effective = new LinkedHashMap<>();
        Map<String, StoredRow> inventory = new LinkedHashMap<>();
        for (StoredRow row : rows) {
            String key = HarmonyPropertyScope.servedKey(row.domainCode(), row.propertyName());
            inventory.put(key, row);
            if (!HarmonyStoreExclusions.excludes(row.propertyName())) {
                effective.put(key, row.storedValue());
            }
        }
        return new Snapshot(effective, inventory);
    }

    @Test
    public void saveRow_upsertsUnderTheDomainAndReturnsRowPreExistence() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.DOMAIN));
        when(harmonyStoredPropertyDao.find(domain.getCode(), propertyName))
                .thenReturn(Optional.of(storedRow(domain.getCode(), propertyName, "before")));

        HarmonyPropertyStore.StoredChange change = harmonyPropertyStore.saveRow(domain, propertyName, "value");

        verify(harmonyStoredPropertyDao, times(1)).saveOrUpdate(domain.getCode(), propertyName, "value");
        // the change carries what the row held before and what the write left, as stored
        Assertions.assertEquals(new HarmonyPropertyStore.StoredChange(true, "before", "value"), change);
    }

    /**
     * The compensation undoes exactly the write it was given: the predecessor goes back as it was
     * stored when the row still holds what the write left, and a row that never pre-existed is
     * deleted. Both run under the store's row, taken first.
     */
    @Test
    public void restoreIfUnchanged_putsThePredecessorBackOrDeletesTheNewRow() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.DOMAIN));
        when(harmonyStoredPropertyDao.find(domain.getCode(), propertyName))
                .thenReturn(Optional.of(storedRow(domain.getCode(), propertyName, "ENC(new)")));

        Assertions.assertEquals(HarmonyPropertyStore.Restoration.RESTORED, harmonyPropertyStore.restoreIfUnchanged(
                domain, propertyName, new HarmonyPropertyStore.StoredChange(true, "ENC(old)", "ENC(new)")));
        Assertions.assertEquals(HarmonyPropertyStore.Restoration.RESTORED, harmonyPropertyStore.restoreIfUnchanged(
                domain, propertyName, new HarmonyPropertyStore.StoredChange(false, null, "ENC(new)")));

        InOrder order = inOrder(dbSynchronizationHelper, harmonyStoredPropertyDao);
        order.verify(dbSynchronizationHelper).acquireLock(HarmonyPropertyStore.STORE_LOCK_KEY);
        // the predecessor is written as it was stored, never re-encrypted
        order.verify(harmonyStoredPropertyDao).saveOrUpdate(domain.getCode(), propertyName, "ENC(old)");
        order.verify(dbSynchronizationHelper).acquireLock(HarmonyPropertyStore.STORE_LOCK_KEY);
        order.verify(harmonyStoredPropertyDao).deleteByKey(domain.getCode(), propertyName);
        verify(passwordEncryptionService, never()).encryptForConfigStore(any(), anyString(), anyString());
    }

    /** A row a later write moved, or deleted, is somebody else's change: nothing is restored. */
    @Test
    public void restoreIfUnchanged_leavesAMovedRowAlone() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.DOMAIN));
        when(harmonyStoredPropertyDao.find(domain.getCode(), propertyName))
                .thenReturn(Optional.of(storedRow(domain.getCode(), propertyName, "later")))
                .thenReturn(Optional.empty());

        Assertions.assertEquals(HarmonyPropertyStore.Restoration.SKIPPED, harmonyPropertyStore.restoreIfUnchanged(
                domain, propertyName, new HarmonyPropertyStore.StoredChange(true, "old", "new")));
        Assertions.assertEquals(HarmonyPropertyStore.Restoration.SKIPPED, harmonyPropertyStore.restoreIfUnchanged(
                domain, propertyName, new HarmonyPropertyStore.StoredChange(true, "old", "new")));

        verify(harmonyStoredPropertyDao, never()).saveOrUpdate(anyString(), anyString(), anyString());
        verify(harmonyStoredPropertyDao, never()).deleteByKey(anyString(), anyString());
    }

    @Test
    public void saveRow_keysAGlobalPropertyUnderTheGlobalSentinel() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.GLOBAL));

        harmonyPropertyStore.saveRow(domain, propertyName, "value");

        verify(harmonyStoredPropertyDao, times(1)).saveOrUpdate(HarmonyPropertyScope.GLOBAL_SENTINEL, propertyName, "value");
    }

    @Test
    public void saveRow_keysASuperPropertyUnderTheSuperSentinel() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.SUPER));

        harmonyPropertyStore.saveRow(null, propertyName, "value");

        verify(harmonyStoredPropertyDao, times(1)).saveOrUpdate(HarmonyPropertyScope.SUPER_SENTINEL, propertyName, "value");
    }

    @Test
    public void saveRow_keysTheGlobalSentinelWhenNoDomainIsGiven() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.DOMAIN));

        harmonyPropertyStore.saveRow(null, propertyName, "value");

        verify(harmonyStoredPropertyDao, times(1)).saveOrUpdate(HarmonyPropertyScope.GLOBAL_SENTINEL, propertyName, "value");
    }

    /**
     * Single tenancy has one configuration scope, so every row is deployment configuration and keys
     * under the global sentinel whatever the property's usage or the caller's domain says.
     */
    @Test
    public void saveRow_keysEveryRowUnderTheGlobalSentinelInSingleTenancy() {
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.DOMAIN));

        harmonyPropertyStore.saveRow(domain, propertyName, "value");

        verify(harmonyStoredPropertyDao, times(1)).saveOrUpdate(HarmonyPropertyScope.GLOBAL_SENTINEL, propertyName, "value");
    }

    @Test
    public void saveRow_wrapsAnEncryptedPropertyAsAnEncryptedRow() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(true, DomibusPropertyMetadata.Usage.DOMAIN));
        when(passwordEncryptionService.isValueEncrypted("cleartext-secret")).thenReturn(false);
        PasswordEncryptionResult encrypted = new PasswordEncryptionResult();
        encrypted.setFormattedBase64EncryptedValue("ENC(Y2lwaGVydGV4dA==)");
        // the deployment key encrypts every store row, whatever domain the write carries
        when(passwordEncryptionService.encryptForConfigStore(null, propertyName, "cleartext-secret")).thenReturn(encrypted);

        harmonyPropertyStore.saveRow(domain, propertyName, "cleartext-secret");

        // no cleartext reaches the store row
        verify(harmonyStoredPropertyDao, times(1)).saveOrUpdate(domain.getCode(), propertyName, "ENC(Y2lwaGVydGV4dA==)");
        verify(harmonyStoredPropertyDao, never()).saveOrUpdate(anyString(), anyString(), eq("cleartext-secret"));
        verify(passwordEncryptionService, never()).encryptForConfigStore(eq(domain), anyString(), anyString());
    }

    @Test
    public void saveRow_keepsAnAlreadyEncryptedValueVerbatim() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(true, DomibusPropertyMetadata.Usage.DOMAIN));
        when(passwordEncryptionService.isValueEncrypted("ENC(YWxyZWFkeQ==)")).thenReturn(true);

        harmonyPropertyStore.saveRow(domain, propertyName, "ENC(YWxyZWFkeQ==)");

        verify(harmonyStoredPropertyDao, times(1)).saveOrUpdate(domain.getCode(), propertyName, "ENC(YWxyZWFkeQ==)");
        verify(passwordEncryptionService, never()).encryptForConfigStore(any(), anyString(), anyString());
    }

    @Test
    public void saveRow_keepsABlankEncryptedValueVerbatim() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(true, DomibusPropertyMetadata.Usage.DOMAIN));

        harmonyPropertyStore.saveRow(domain, propertyName, "");

        verify(harmonyStoredPropertyDao, times(1)).saveOrUpdate(domain.getCode(), propertyName, "");
        verify(passwordEncryptionService, never()).encryptForConfigStore(any(), anyString(), anyString());
    }

    @Test
    public void deleteRow_reportsWhetherARowExisted() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.DOMAIN));
        when(harmonyStoredPropertyDao.find(domain.getCode(), propertyName))
                .thenReturn(Optional.of(storedRow(domain.getCode(), propertyName, "was")))
                .thenReturn(Optional.empty());

        Assertions.assertEquals(new HarmonyPropertyStore.StoredChange(true, "was", null),
                harmonyPropertyStore.deleteRow(domain, propertyName));
        // a missing row is a no-op: the property already resolves without one
        Assertions.assertEquals(new HarmonyPropertyStore.StoredChange(false, null, null),
                harmonyPropertyStore.deleteRow(domain, propertyName));
        verify(harmonyStoredPropertyDao, times(2)).deleteByKey(domain.getCode(), propertyName);
    }

    /**
     * Every scope serves under the key its readers resolve: a global row bare, a super row under
     * the super prefix, a domain row under its domain code. This is what makes a domain row survive
     * a restart instead of being served to every tenant or dropped.
     */
    @Test
    public void refreshSnapshot_servesEveryScopeUnderItsResolutionKey() {
        when(environment.getPropertySources()).thenReturn(propertySources);
        when(harmonyStoredPropertyDao.findAll()).thenReturn(List.of(
                storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, propertyName, "global value"),
                storedRow(HarmonyPropertyScope.SUPER_SENTINEL, propertyName, "super value"),
                storedRow(domain.getCode(), propertyName, "domain value")));

        harmonyPropertyStore.refreshSnapshot();

        Assertions.assertEquals("global value", storeSource.getProperty(propertyName));
        Assertions.assertEquals("super value", storeSource.getProperty("super." + propertyName));
        Assertions.assertEquals("domain value", storeSource.getProperty(domain.getCode() + "." + propertyName));
    }

    /** One read publishes the applied entries and the physical inventory together, keyed per scope. */
    @Test
    public void refreshSnapshot_publishesTheInventoryKeyedPerScope() {
        when(environment.getPropertySources()).thenReturn(propertySources);
        when(harmonyStoredPropertyDao.findAll()).thenReturn(List.of(
                storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, "domibus.z", "global"),
                storedRow("red", "domibus.a", "red"),
                storedRow("blue", "domibus.a", "blue")));

        harmonyPropertyStore.refreshSnapshot();

        Snapshot snapshot = harmonyPropertyStore.currentSnapshot();
        Assertions.assertEquals(Set.of("domibus.z", "red.domibus.a", "blue.domibus.a"), snapshot.storedRows().keySet());
        Assertions.assertEquals(snapshot.storedRows().keySet(), snapshot.effectiveValues().keySet());
        Assertions.assertSame(snapshot, storeSource.snapshot(), "the store reads the installed snapshot without a query");
    }

    @Test
    public void refreshSnapshot_toleratesAnAbsentSource() {
        // some test contexts register no store source. The refresh is a no-op there, never a failure.
        when(environment.getPropertySources()).thenReturn(new MutablePropertySources());

        harmonyPropertyStore.refreshSnapshot();

        Assertions.assertEquals(Snapshot.empty(), harmonyPropertyStore.currentSnapshot());
        verify(harmonyStoredPropertyDao, never()).findAll();
    }

    /**
     * The three deployment-owned properties keep their physical rows, in every scope, and never
     * reach a read or an enumeration: a declared or undeclared cache location and Vault selection
     * come from the deployment alone. Presence and the stored value still answer from the inventory.
     */
    @Test
    public void refreshSnapshot_leavesTheThreeDeploymentOwnedRowsOutOfResolutionAndKeepsThemInTheInventory() {
        when(environment.getPropertySources()).thenReturn(propertySources);
        when(harmonyStoredPropertyDao.findAll()).thenReturn(List.of(
                storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, DOMIBUS_CACHE_LOCATION, "/elsewhere/cache"),
                storedRow("red", DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX, ".*password.*"),
                storedRow(HarmonyPropertyScope.SUPER_SENTINEL, DOMIBUS_PROPERTY_VAULT_EXCLUDE_REGEX, ".*none.*"),
                storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, "domibus.security.tls.truststore.password", "ENC(abc)")));

        harmonyPropertyStore.refreshSnapshot();

        for (String excludedKey : List.of(DOMIBUS_CACHE_LOCATION, "red." + DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX,
                "super." + DOMIBUS_PROPERTY_VAULT_EXCLUDE_REGEX)) {
            Assertions.assertNull(storeSource.getProperty(excludedKey), excludedKey + " is never served");
            Assertions.assertFalse(storeSource.containsProperty(excludedKey), excludedKey + " is never present to resolution");
            Assertions.assertFalse(List.of(storeSource.getPropertyNames()).contains(excludedKey), excludedKey + " is never enumerated");
            Assertions.assertTrue(storeSource.snapshot().storedRows().containsKey(excludedKey), excludedKey + " keeps its physical row");
        }
        // a read-only native TLS value is ordinary application configuration and round-trips
        Assertions.assertEquals("ENC(abc)", storeSource.getProperty("domibus.security.tls.truststore.password"));
        Assertions.assertEquals(List.of("domibus.security.tls.truststore.password"), List.of(storeSource.getPropertyNames()));
        Assertions.assertTrue(HarmonyStoreExclusions.excludes(DOMIBUS_CACHE_LOCATION));
        Assertions.assertFalse(HarmonyStoreExclusions.excludes("domibus.security.tls.truststore.password"));
        // single tenancy: presence and the stored value answer under the global key
        Assertions.assertTrue(harmonyPropertyStore.hasRow(DOMIBUS_CACHE_LOCATION));
        Assertions.assertEquals(Optional.of("/elsewhere/cache"), harmonyPropertyStore.storedValue(DOMIBUS_CACHE_LOCATION));
        Assertions.assertEquals(Optional.empty(), harmonyPropertyStore.storedValue("domibus.absent"));
    }

    /** A later read replaces the whole publication: a row that left the store leaves the inventory too. */
    @Test
    public void refreshSnapshot_replacesTheWholePublication() {
        when(environment.getPropertySources()).thenReturn(propertySources);
        when(harmonyStoredPropertyDao.findAll())
                .thenReturn(List.of(storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, "domibus.a", "1"),
                        storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, DOMIBUS_CACHE_LOCATION, "/x")))
                .thenReturn(List.of(storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, "domibus.b", "2")));

        harmonyPropertyStore.refreshSnapshot();
        harmonyPropertyStore.refreshSnapshot();

        Assertions.assertNull(storeSource.getProperty("domibus.a"));
        Assertions.assertFalse(storeSource.snapshot().storedRows().containsKey(DOMIBUS_CACHE_LOCATION));
        Assertions.assertEquals("2", storeSource.getProperty("domibus.b"));
    }

    @Test
    public void hasRow_answersFromTheSnapshotWithoutQueries() {
        when(environment.getPropertySources()).thenReturn(propertySources);
        storeSource.install(snapshotOf(globalRow(propertyName, "stored value")));

        Assertions.assertTrue(harmonyPropertyStore.hasRow(propertyName));
        Assertions.assertFalse(harmonyPropertyStore.hasRow("domibus.other.name"));

        verifyNoInteractions(harmonyStoredPropertyDao);
    }

    /**
     * The Reset probe asks under the caller's own key, so a row belonging to another domain is not
     * reported as this caller's row and Reset stays disabled where there is nothing to reset.
     */
    @Test
    public void hasRow_probesUnderTheCallersServedKey() {
        multiTenant();
        when(environment.getPropertySources()).thenReturn(propertySources);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.DOMAIN));
        when(domainContextProvider.getCurrentDomainSafely()).thenReturn(domain);
        storeSource.install(snapshotOf(new StoredRow("other", propertyName, "another domain's value")));

        Assertions.assertFalse(harmonyPropertyStore.hasRow(propertyName));

        storeSource.install(snapshotOf(new StoredRow(domain.getCode(), propertyName, "this domain's value")));

        Assertions.assertTrue(harmonyPropertyStore.hasRow(propertyName));
    }

    /**
     * The startup report comes from the installed snapshot without another read: one bounded INFO
     * line for the rows left out by policy and one for the admitted rows a feed above the store
     * masks, each checked against its own resolution key and never counted twice, names only.
     */
    @Test
    public void reportCurrentSnapshot_namesTheRowsLeftOutAndTheRowsMaskedWithoutValues() {
        when(environment.getPropertySources()).thenReturn(propertySources);
        when(harmonyProvenance.governingFeed(HarmonyPropertyScope.GLOBAL_SENTINEL, "domibus.a"))
                .thenReturn(Optional.of(new Feed(Channel.OPERATOR, "HARMONY_A")));
        when(harmonyProvenance.governingFeed(HarmonyPropertyScope.GLOBAL_SENTINEL, "domibus.pool"))
                .thenReturn(Optional.of(new Feed(Channel.DEFAULT, "HARMONY_POOL")));
        when(harmonyProvenance.governingFeed("red", "domibus.a")).thenReturn(Optional.empty());
        storeSource.install(snapshotOf(
                globalRow(DOMIBUS_CACHE_LOCATION, "/secret-path"),
                globalRow("domibus.a", "masked-value"),
                globalRow("domibus.pool", "served"),
                new StoredRow("red", "domibus.a", "the declaration of the global scope leaves the domain row alone")));

        harmonyPropertyStore.reportCurrentSnapshot();

        Assertions.assertEquals(List.of(
                "Saved settings not applied because they are managed in deployment [1]: [global/domibus.cache.location]."
                        + " Change them in the deployment configuration.",
                "Saved settings overridden by deployment configuration [1]: [global/domibus.a]. The saved values are retained."
                        + " Review the deployment configuration to change which values apply."),
                linesAt(storeLog, Level.INFO));
        for (ILoggingEvent event : storeLog.list) {
            Assertions.assertFalse(event.getFormattedMessage().contains("secret-path") || event.getFormattedMessage().contains("masked-value"),
                    "no value renders at any level");
        }
        verify(harmonyStoredPropertyDao, never()).findAll();
        // the excluded row is left out before the masking check, so its key is never asked about
        verify(harmonyProvenance, never()).governingFeed(HarmonyPropertyScope.GLOBAL_SENTINEL, DOMIBUS_CACHE_LOCATION);
    }

    @Test
    public void reportCurrentSnapshot_logsNothingForZeroCounts() {
        when(environment.getPropertySources()).thenReturn(propertySources);
        storeSource.install(snapshotOf(globalRow("domibus.a", "served")));

        harmonyPropertyStore.reportCurrentSnapshot();

        Assertions.assertEquals(List.of(), linesAt(storeLog, Level.INFO));
        Assertions.assertEquals(List.of(), linesAt(storeLog, Level.WARN));
    }

    /** A refresh after the report repeats the lines only when the situation changed, never on every refresh. */
    @Test
    public void aRefreshAfterTheReportLogsAgainOnlyWhenTheSituationChanges() {
        when(environment.getPropertySources()).thenReturn(propertySources);
        when(harmonyStoredPropertyDao.findAll())
                .thenReturn(List.of(storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, DOMIBUS_CACHE_LOCATION, "/x")))
                .thenReturn(List.of(storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, DOMIBUS_CACHE_LOCATION, "/x")))
                .thenReturn(List.of(storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, DOMIBUS_CACHE_LOCATION, "/x"),
                        storedRow("red", DOMIBUS_PROPERTY_VAULT_EXCLUDE_REGEX, ".*")));

        harmonyPropertyStore.refreshSnapshot();
        Assertions.assertEquals(List.of(), linesAt(storeLog, Level.INFO), "nothing reports before the initializer asks");
        harmonyPropertyStore.reportCurrentSnapshot();
        harmonyPropertyStore.refreshSnapshot();
        Assertions.assertEquals(1, linesAt(storeLog, Level.INFO).size(), "an unchanged situation repeats nothing");
        harmonyPropertyStore.refreshSnapshot();

        Assertions.assertEquals(List.of(
                "Saved settings not applied because they are managed in deployment [1]: [global/domibus.cache.location]."
                        + " Change them in the deployment configuration.",
                "Saved settings not applied because they are managed in deployment [2]: [global/domibus.cache.location,"
                        + " red/domibus.property.vault.exclude.regex]. Change them in the deployment configuration."),
                linesAt(storeLog, Level.INFO));
    }

    /** A keyed read served before the first install is reported once at WARN, by its scope, never with a value. */
    @Test
    public void aKeyedReadBeforeTheFirstInstallIsReportedOnceAtWarn() {
        HarmonyStoredPropertySource source = new HarmonyStoredPropertySource();
        Assertions.assertNull(source.getProperty("domibus.a"));
        source.getProperty("red.domibus.b");

        source.install(snapshotOf(globalRow("domibus.a", "late-value"), new StoredRow("red", "domibus.b", "late-too")));

        Assertions.assertEquals(List.of("Saved settings read before configuration was loaded [2]: [global/domibus.a, red/domibus.b]."
                + " Startup continues. Check the affected features after configuration changes."), linesAt(sourceLog, Level.WARN));
        Assertions.assertEquals("late-value", source.getProperty("domibus.a"));
        sourceLog.list.forEach(event -> Assertions.assertFalse(event.getFormattedMessage().contains("late-")));

        // reads after the install are no longer observed and a later install reports nothing
        source.getProperty("domibus.c");
        source.install(snapshotOf(globalRow("domibus.c", "3")));
        Assertions.assertEquals(1, linesAt(sourceLog, Level.WARN).size());
    }

    /**
     * A row the store leaves out was never served late, a missing row neither, and a read of
     * another scope does not count.
     */
    @Test
    public void anExcludedRowAMissingRowOrAnotherScopeIsNotReportedAsAPrematureRead() {
        HarmonyStoredPropertySource source = new HarmonyStoredPropertySource();
        source.getProperty(DOMIBUS_CACHE_LOCATION);
        source.getProperty("domibus.missing");
        source.getProperty("domibus.a");

        source.install(snapshotOf(globalRow(DOMIBUS_CACHE_LOCATION, "/x"), new StoredRow("red", "domibus.a", "domain only")));

        Assertions.assertEquals(List.of(), linesAt(sourceLog, Level.WARN));
    }

    @Test
    public void anInstallWithNoEarlyReadIsSilent() {
        HarmonyStoredPropertySource source = new HarmonyStoredPropertySource();

        source.install(snapshotOf(globalRow("domibus.a", "1")));

        Assertions.assertEquals(List.of(), linesAt(sourceLog, Level.WARN));
    }

    /**
     * A read racing the first install is reported exactly when it was served the snapshot before the
     * load: never lost, and never reported for a read that already returned the loaded value.
     */
    @Test
    public void aReadRacingTheFirstInstallIsReportedExactlyWhenItSawTheUnloadedSnapshot() throws Exception {
        HarmonyStoredPropertySource source = new HarmonyStoredPropertySource();
        Snapshot installed = snapshotOf(globalRow("domibus.a", "1"));
        AtomicBoolean servedBeforeTheLoad = new AtomicBoolean();
        Thread reader = new Thread(() -> {
            for (int i = 0; i < 20_000; i++) {
                if (source.getProperty("domibus.a") == null) {
                    servedBeforeTheLoad.set(true);
                }
            }
        });
        reader.start();
        source.install(installed);
        reader.join();

        Assertions.assertEquals("1", source.getProperty("domibus.a"));
        List<String> warnings = linesAt(sourceLog, Level.WARN);
        Assertions.assertEquals(servedBeforeTheLoad.get() ? 1 : 0, warnings.size());
        warnings.forEach(line -> Assertions.assertTrue(line.contains("[global/domibus.a]")));
    }

    /** At most three sorted names, the rest counted, and the rendered line never beyond five hundred characters. */
    @Test
    public void boundedSummary_namesThreeSortedCountsTheRestAndCapsTheLength() {
        Assertions.assertEquals("P [5]: [global/a, global/b, global/c, +2 more]. Act.",
                HarmonyStoredPropertySource.boundedSummary("P", List.of("global/e", "global/c", "global/a", "global/d", "global/b"), "Act."));
        Assertions.assertEquals("P [1]: [global/a]. Act.", HarmonyStoredPropertySource.boundedSummary("P", List.of("global/a"), "Act."));

        String longName = "global/" + "x".repeat(300);
        String capped = HarmonyStoredPropertySource.boundedSummary("Prefix", List.of(longName, longName + "y", longName + "z", "global/short"), "Action.");
        Assertions.assertTrue(capped.length() <= HarmonyStoredPropertySource.SUMMARY_CHARACTER_CAP, capped.length() + " characters");
        Assertions.assertTrue(capped.startsWith("Prefix [4]: [global/short, "));
        Assertions.assertTrue(capped.endsWith("..., +1 more]. Action."));
    }

    /**
     * The store-context discipline: the ambient domain is cleared for the operation and restored
     * exactly afterwards, including when the operation fails, so a store call never changes the
     * caller's domain context and never runs its rows under the caller's tenant.
     */
    @Test
    public void storeOperations_clearTheAmbientDomainAndRestoreItExactly() {
        DomibusLogger callerLog = DomibusLoggerFactory.getLogger(HarmonyPropertyStoreTest.class);
        callerLog.putMDC(DomibusLogger.MDC_DOMAIN, "domain1");
        try {
            multiTenant();
            when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                    .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.DOMAIN));

            harmonyPropertyStore.saveRow(domain, propertyName, "value");

            InOrder order = inOrder(domainContextProvider, harmonyStoredPropertyDao);
            order.verify(domainContextProvider).clearCurrentDomain();
            order.verify(harmonyStoredPropertyDao).saveOrUpdate(domain.getCode(), propertyName, "value");
            order.verify(domainContextProvider).setCurrentDomain("domain1");
        } finally {
            callerLog.removeMDC(DomibusLogger.MDC_DOMAIN);
        }
    }

    @Test
    public void storeOperations_restoreTheAbsenceOfAnAmbientDomainByLeavingItCleared() {
        when(environment.getPropertySources()).thenReturn(propertySources);
        when(harmonyStoredPropertyDao.findAll()).thenReturn(List.of());

        harmonyPropertyStore.refreshSnapshot();

        verify(domainContextProvider, times(2)).clearCurrentDomain();
        verify(domainContextProvider, never()).setCurrentDomain(anyString());
    }

    /**
     * The row is taken before the first statement the write issues, which is what makes a locking
     * read safe on an engine with snapshot isolation and what serializes writers cluster wide.
     */
    @Test
    public void writes_takeTheStoreRowBeforeTheDao() {
        multiTenant();
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(metadata(false, DomibusPropertyMetadata.Usage.DOMAIN));

        harmonyPropertyStore.saveRow(domain, propertyName, "value");
        harmonyPropertyStore.deleteRow(domain, propertyName);

        InOrder order = inOrder(dbSynchronizationHelper, harmonyStoredPropertyDao);
        order.verify(dbSynchronizationHelper).acquireLock(HarmonyPropertyStore.STORE_LOCK_KEY);
        order.verify(harmonyStoredPropertyDao).saveOrUpdate(domain.getCode(), propertyName, "value");
        order.verify(dbSynchronizationHelper).acquireLock(HarmonyPropertyStore.STORE_LOCK_KEY);
        order.verify(harmonyStoredPropertyDao).deleteByKey(domain.getCode(), propertyName);
    }

    /** A read never contends: taking the row for a read would serialize the whole cluster's reads. */
    @Test
    public void reads_neverTakeTheStoreRow() {
        when(environment.getPropertySources()).thenReturn(propertySources);
        when(harmonyStoredPropertyDao.findAll())
                .thenReturn(List.of(storedRow(HarmonyPropertyScope.GLOBAL_SENTINEL, propertyName, "value")));

        harmonyPropertyStore.refreshSnapshot();

        verifyNoInteractions(dbSynchronizationHelper);
        verify(harmonyStoredPropertyDao, never()).deleteByKey(anyString(), anyString());
    }

    /**
     * A database migrated short of this version has no row to take. The refusal names the row and
     * the reason instead of surfacing the persistence layer's empty-result exception.
     */
    @Test
    public void aMissingLockRowIsRefusedByNameBeforeAnyDaoWrite() {
        doThrow(new NoResultException("no row"))
                .when(dbSynchronizationHelper).acquireLock(HarmonyPropertyStore.STORE_LOCK_KEY);

        IllegalStateException refusal = Assertions.assertThrows(IllegalStateException.class,
                () -> harmonyPropertyStore.saveRow(domain, propertyName, "value"));

        Assertions.assertEquals("The configuration store lock row [harmony-config-store.lock] is missing"
                + " from TB_LOCK, which means this database was not migrated to the schema this version needs.",
                refusal.getMessage());
        verify(harmonyStoredPropertyDao, never()).saveOrUpdate(anyString(), anyString(), anyString());
    }
}
