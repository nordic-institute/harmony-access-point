package eu.domibus.core.certificate.provision;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordDecryptionService;
import eu.domibus.core.certificate.HarmonyStoreMutationCoordinator;
import eu.domibus.core.certificate.HarmonyStoreFile;
import eu.domibus.core.certificate.HarmonyStorePasswordFile;
import eu.domibus.core.property.GlobalPropertyMetadataManager;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.PropertyProviderHelper;
import eu.domibus.core.property.PropertyRetrieveManager;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.env.HarmonyProvenance.Channel;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.property.store.HarmonyPropertyStore.StoredChange;
import eu.domibus.core.property.store.HarmonyStoredPropertySource.StoredRow;
import eu.domibus.core.property.vault.PropertyVaultHelper;
import eu.domibus.core.util.HarmonyDeliveryDiagnosis;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_PERSISTENCE_TYPE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_TYPE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_PROFILES_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_TYPE;
import static eu.domibus.core.property.HarmonyPropertyScope.GLOBAL_SENTINEL;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HarmonyIdentityMaterialAdmissionTest {

    private static final Domain DEFAULT = DomainService.DEFAULT_DOMAIN;

    private static final String ALIAS = "org1_gw";

    private static final String SUBJECT = "CN=org1_gw,O=MyOrg,C=FI";

    @TempDir
    Path security;

    @Mock
    DomainContextProvider domainContextProvider;

    @Mock
    DomibusConfigurationService domibusConfigurationService;

    @Mock
    HarmonyStoreMutationCoordinator storeMutationCoordinator;

    @Mock
    HarmonyPropertyStore harmonyPropertyStore;

    @Mock
    DomibusPropertyProvider domibusPropertyProvider;

    @Mock
    PasswordDecryptionService passwordDecryptionService;

    @Mock
    DomibusLocalCacheService domibusLocalCacheService;

    @Mock
    HarmonyProvenance harmonyProvenance;

    @Mock
    HarmonyPropertyScope harmonyPropertyScope;

    @Mock
    GlobalPropertyMetadataManager globalPropertyMetadataManager;

    @Mock
    PropertyProviderHelper propertyProviderHelper;

    @Mock
    PropertyRetrieveManager propertyRetrieveManager;

    @Mock
    PropertyVaultHelper propertyVaultHelper;

    @Mock
    HarmonyIdentityEstablishmentRecord establishmentRecord;

    /** The configuration double: what the operator declares, what the rows hold, what else is configured. */
    private final Map<String, String> environment = new HashMap<>();
    private final Map<String, String> declared = new HashMap<>();
    private final Map<String, String> configured = new HashMap<>();
    private final Map<String, StoredRow> rows = new LinkedHashMap<>();
    private final Map<String, String> servedAfterConfirmationRefresh = new HashMap<>();
    private final Set<String> vaultManaged = new HashSet<>();
    private boolean vaultActive;
    private boolean multiTenant;
    private boolean recorded;
    private int refreshes;

    private final List<Path> inspectedDeliveries = new ArrayList<>();

    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(HarmonyIdentityMaterialAdmission.class);

    private Path keystore;
    private Path truststore;
    private Path certificate;

    @BeforeEach
    void configurationDouble() {
        keystore = security.resolve("ap-keystore.p12");
        truststore = security.resolve("ap-truststore.p12");
        certificate = security.resolve("certs").resolve("identity-org1_gw.cer");
        configured.put(DOMIBUS_SECURITY_KEYSTORE_LOCATION, keystore.toString());
        configured.put(DOMIBUS_SECURITY_KEYSTORE_TYPE, "pkcs12");
        configured.put(DOMIBUS_SECURITY_TRUSTSTORE_LOCATION, truststore.toString());
        configured.put(DOMIBUS_SECURITY_TRUSTSTORE_TYPE, "pkcs12");
        configured.put(DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS, ALIAS);
        environment.put("HARMONY_IDENTITY_CERT_DN", SUBJECT);
        environment.put("HARMONY_IDENTITY_CERT_PATH", certificate.toString());
        environment.put("HARMONY_NODE_ID", "node-1");

        doAnswer(run -> {
            run.getArgument(0, Runnable.class).run();
            return null;
        }).when(storeMutationCoordinator).run(any());
        when(harmonyPropertyScope.effectiveScope(any(), anyString())).thenReturn(GLOBAL_SENTINEL);
        when(harmonyPropertyStore.storedRow(anyString(), anyString())).thenAnswer(read ->
                Optional.ofNullable(rows.get(HarmonyPropertyScope.servedKey(read.getArgument(0), read.getArgument(1)))));
        when(harmonyPropertyStore.saveRow(any(), anyString(), anyString())).thenAnswer(write -> {
            String key = write.getArgument(1, String.class);
            String stored = encrypted(write.getArgument(2, String.class));
            StoredRow predecessor = rows.put(HarmonyPropertyScope.servedKey(GLOBAL_SENTINEL, key),
                    new StoredRow(GLOBAL_SENTINEL, key, stored));
            return new StoredChange(predecessor != null, predecessor == null ? null : predecessor.storedValue(), stored);
        });
        when(passwordDecryptionService.decryptPropertyIfEncrypted(isNull(), anyString(), anyString()))
                .thenAnswer(decrypt -> decrypted(decrypt.getArgument(2, String.class)));
        when(domibusPropertyProvider.getProperty(any(Domain.class), anyString()))
                .thenAnswer(read -> served(read.getArgument(1, String.class)));
        when(domibusPropertyProvider.getBooleanProperty(any(Domain.class), anyString()))
                .thenAnswer(read -> Boolean.valueOf(served(read.getArgument(1, String.class))));
        when(harmonyProvenance.governingFeed(anyString(), anyString())).thenAnswer(ask -> {
            String key = ask.getArgument(1, String.class);
            return declared.containsKey(key) ? Optional.of(new Feed(Channel.OPERATOR, "HARMONY_" + key.toUpperCase().replace('.', '_')))
                    : Optional.empty();
        });
        when(propertyProviderHelper.isMultiTenantAware()).thenAnswer(ask -> multiTenant);
        when(propertyRetrieveManager.getGlobalOrDomainPropertyFromEnvironment(eq(DOMIBUS_PROPERTY_VAULT_ACTIVE), any()))
                .thenAnswer(ask -> Boolean.toString(vaultActive));
        DomibusPropertyMetadata domainProperty = new DomibusPropertyMetadata("any", DomibusPropertyMetadata.Usage.DOMAIN, true);
        when(globalPropertyMetadataManager.getPropertyMetadata(anyString())).thenReturn(domainProperty);
        when(propertyVaultHelper.isPropertyManagedInVault(anyString(), any(), any()))
                .thenAnswer(ask -> vaultManaged.contains(ask.getArgument(0, String.class)));
        when(establishmentRecord.isRecorded()).thenAnswer(ask -> recorded);
        doAnswer(evict -> {
            refreshes++;
            return null;
        }).when(domibusLocalCacheService).clearCache(anyString());

        log.start();
        logger.addAppender(log);
    }

    @AfterEach
    void detachLog() {
        logger.detachAppender(log);
    }

    private HarmonyIdentityMaterialAdmission admission() {
        return new HarmonyIdentityMaterialAdmission(domainContextProvider, domibusConfigurationService,
                storeMutationCoordinator, harmonyPropertyStore, domibusPropertyProvider, passwordDecryptionService,
                domibusLocalCacheService, harmonyProvenance, harmonyPropertyScope, globalPropertyMetadataManager,
                propertyProviderHelper, propertyRetrieveManager, propertyVaultHelper, establishmentRecord, environment::get);
    }

    // --- The configuration double ------------------------------------------------------------------

    /**
     * The provider's answer for the default domain, the one domain the admission reads: a
     * declaration above the row, the row above everything else configured. Every row lives in
     * the global scope, which is what single tenancy serves.
     */
    private String served(String key) {
        if (refreshes >= 2 && servedAfterConfirmationRefresh.containsKey(key)) {
            return servedAfterConfirmationRefresh.get(key);
        }
        if (declared.containsKey(key)) {
            return declared.get(key);
        }
        StoredRow row = rows.get(HarmonyPropertyScope.servedKey(GLOBAL_SENTINEL, key));
        if (row != null) {
            return decrypted(row.storedValue());
        }
        return configured.get(key);
    }

    private static String encrypted(String value) {
        return "ENC(" + value + ")";
    }

    private static String decrypted(String stored) {
        return stored.startsWith("ENC(") ? stored.substring(4, stored.length() - 1) : stored;
    }

    private String row(String key) {
        StoredRow stored = rows.get(HarmonyPropertyScope.servedKey(GLOBAL_SENTINEL, key));
        return stored == null ? null : decrypted(stored.storedValue());
    }

    private void storedRow(String key, String value) {
        rows.put(HarmonyPropertyScope.servedKey(GLOBAL_SENTINEL, key), new StoredRow(GLOBAL_SENTINEL, key, encrypted(value)));
    }

    private void operatorDeclares(String key, String value) {
        declared.put(key, value);
    }

    private List<String> logged() {
        return log.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private boolean logged(String fragment) {
        return logged().stream().anyMatch(line -> line.contains(fragment));
    }

    private List<String> deliveryNotices() {
        return log.list.stream()
                .filter(event -> event.getLevel() == Level.WARN && event.getFormattedMessage().contains(" will be refused: "))
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    /**
     * The diagnosis with its delivery inspection answered from the given shapes, the one physical
     * fact a JVM test cannot produce, and every other call real, so the stores are still written
     * and read as the admission does.
     */
    private MockedStatic<HarmonyDeliveryDiagnosis> deliveriesShapedAs(Map<Path, DeliveryShape> shapes) {
        return mockStatic(HarmonyDeliveryDiagnosis.class, call -> {
            if (call.getMethod().getName().equals("deliveryShape") && call.getArguments().length == 1) {
                Path destination = call.getArgument(0, Path.class);
                inspectedDeliveries.add(destination);
                return Optional.ofNullable(shapes.get(destination));
            }
            return call.callRealMethod();
        });
    }

    // --- The stores on disk ----------------------------------------------------------------------------

    private static X509Certificate seedKeystore(Path store, String storePassword, String alias, String keyPassword)
            throws Exception {
        Files.createDirectories(store.getParent());
        KeyStore keyStore = KeyStore.getInstance("pkcs12");
        keyStore.load(null, null);
        KeyPair keyPair = HarmonyCertificateGenerator.generateKeyPair();
        X509Certificate certificate = HarmonyCertificateGenerator.selfSignedCertificate(
                HarmonyCertificateGenerator.CertificateProfile.AS4_SIGNING, keyPair, SUBJECT, null);
        keyStore.setKeyEntry(alias, keyPair.getPrivate(), keyPassword.toCharArray(), new Certificate[]{certificate});
        try (var content = Files.newOutputStream(store)) {
            keyStore.store(content, storePassword.toCharArray());
        }
        return certificate;
    }

    /** An identity a completed earlier start left: both stores, their rows, the exported certificate and the record. */
    private void establishedIdentity(String storePassword, String keyPassword) throws Exception {
        HarmonyStoreFile.writeCertificate(certificate, seedKeystore(keystore, storePassword, ALIAS, keyPassword));
        HarmonySecurityDirectory.seedEmptyStore(truststore, storePassword);
        storedRow(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, storePassword);
        storedRow(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, storePassword);
        storedRow(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, keyPassword);
        recorded = true;
    }

    // --- The decision table ----------------------------------------------------------------------------

    @Test
    void aSettledIdentityIsValidatedOnlyAndReportsWhatItFound() throws Exception {
        establishedIdentity("store-password", "key-password");
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        admission().admit();

        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        verify(establishmentRecord, never()).record(anyString());
        assertTrue(logged("AP identity material found on this volume: keystore and truststore present, nothing generated."));
        assertFalse(logged("Creating new"));
        assertTrue(logged("The AS4 identity stores are admitted"), "the admission reports its own completion");
        assertFalse(logged("Skipping the AS4 identity admission"));
        assertEquals(List.of(), deliveryNotices(), "stores in an ordinary directory carry no delivery notice");
    }

    @Test
    void anImmutableDeliveryOfEitherIdentityStoreIsNoticedOnceTheAdmissionSucceeds() throws Exception {
        establishedIdentity("store-password", "key-password");
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        try (MockedStatic<HarmonyDeliveryDiagnosis> diagnosis = deliveriesShapedAs(Map.of(
                keystore, DeliveryShape.SINGLE_FILE_MOUNT, truststore, DeliveryShape.READ_ONLY_DELIVERY))) {
            admission().admit();
        }

        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        assertTrue(logged("AP identity material found on this volume: keystore and truststore present, nothing generated."));
        assertEquals(List.of(
                "Changes to the AP identity keystore in domain [" + DEFAULT.getCode() + "] at [" + keystore
                        + "] will be refused: the destination is a single-file mount that cannot take a complete replacement.",
                "Changes to the AP identity truststore in domain [" + DEFAULT.getCode() + "] at [" + truststore
                        + "] will be refused: the destination is a read-only delivery that cannot take a complete replacement."
                        + " This includes certificate updates from administration and dynamic discovery."),
                deliveryNotices());
    }

    @Test
    void aRecordedIdentityWhoseKeystoreIsGoneRefusesAndWritesNothing() throws Exception {
        establishedIdentity("store-password", "key-password");
        Files.delete(keystore);
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        HarmonyProvisionRefusal refusal;
        try (MockedStatic<HarmonyDeliveryDiagnosis> diagnosis = deliveriesShapedAs(Map.of(
                keystore, DeliveryShape.SINGLE_FILE_MOUNT, truststore, DeliveryShape.READ_ONLY_DELIVERY))) {
            refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());
        }

        assertEquals(HarmonyProvisionRefusal.Reason.IDENTITY_MATERIAL_LOST, refusal.getReason());
        assertTrue(refusal.getMessage().contains("Refusing to start rather than generating a new identity"));
        assertTrue(refusal.getMessage().contains("DELETE FROM HARMONY_AP_PROVISIONED WHERE NAME = 'identity-stores'"));
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        verify(establishmentRecord, never()).record(anyString());
        assertEquals(List.of(), deliveryNotices(), "a refused admission announces no delivery");
        assertFalse(logged("The AS4 identity stores are admitted"), "a refused admission reports no completion");
    }

    @Test
    void aRecordedIdentityWhoseTruststoreIsGoneRefusesAndWritesNothing() throws Exception {
        establishedIdentity("store-password", "key-password");
        Files.delete(truststore);
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.IDENTITY_MATERIAL_LOST, refusal.getReason());
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    void materialWithoutARecordIsValidatedItsRowsWrittenAndTheRecordCompleted() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "key-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, "key-password");
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        admission().admit();

        assertEquals("store-password", row(DOMIBUS_SECURITY_KEYSTORE_PASSWORD));
        assertEquals("trust-password", row(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD));
        assertEquals("key-password", row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD));
        InOrder order = inOrder(harmonyPropertyStore, establishmentRecord);
        order.verify(harmonyPropertyStore, times(3)).saveRow(eq(DEFAULT), anyString(), anyString());
        order.verify(establishmentRecord).record("node-1");
        assertEquals(before, HarmonySecurityDirectory.snapshot(security), "adopted material is byte-identical and nothing is exported for it");
        assertFalse(Files.exists(certificate), "an adoption exports no certificate");
    }

    @Test
    void anExistingKeystoreBesideAMissingTruststoreValidatesTheOneAndEstablishesTheOther() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        byte[] keystoreBytes = Files.readAllBytes(keystore);

        admission().admit();

        assertArrayEquals(keystoreBytes, Files.readAllBytes(keystore));
        assertTrue(Files.isRegularFile(truststore));
        String truststorePassword = row(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        assertNotNull(truststorePassword);
        assertFalse(HarmonySecurityDirectory.openStore(truststore, truststorePassword).aliases().hasMoreElements(), "the truststore is born empty");
        assertTrue(logged("Creating new AP identity truststore."));
        assertFalse(logged("Creating new AP identity keystore."));
        verify(establishmentRecord).record("node-1");
    }

    @Test
    void anExistingTruststoreBesideAMissingKeystoreEstablishesTheKeystore() throws Exception {
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");

        admission().admit();

        assertTrue(Files.isRegularFile(keystore));
        String storePassword = row(DOMIBUS_SECURITY_KEYSTORE_PASSWORD);
        assertNotNull(HarmonySecurityDirectory.openStore(keystore, storePassword).getKey(ALIAS, row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD).toCharArray()));
        X509Certificate generated = (X509Certificate) HarmonySecurityDirectory.openStore(keystore, storePassword).getCertificate(ALIAS);
        assertArrayEquals(generated.getEncoded(), Files.readAllBytes(certificate), "the generation exports its certificate");
        assertTrue(logged("Creating new AP identity keystore."));
        assertFalse(logged("Creating new AP identity truststore."));
    }

    @Test
    void aFirstStartEstablishesBothStoresTheirRowsTheCertificateAndTheRecord() throws Exception {
        admission().admit();

        String storePassword = row(DOMIBUS_SECURITY_KEYSTORE_PASSWORD);
        String truststorePassword = row(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        assertNotNull(storePassword);
        assertNotNull(truststorePassword);
        assertEquals(storePassword, row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD), "the entry is protected with the store password");
        assertNotNull(HarmonySecurityDirectory.openStore(keystore, storePassword).getKey(ALIAS, storePassword.toCharArray()));
        assertFalse(HarmonySecurityDirectory.openStore(truststore, truststorePassword).aliases().hasMoreElements(), "peers are trusted explicitly, never implicitly");
        X509Certificate inStore = (X509Certificate) HarmonySecurityDirectory.openStore(keystore, storePassword).getCertificate(ALIAS);
        assertArrayEquals(inStore.getEncoded(), Files.readAllBytes(certificate));
        assertTrue(logged("Creating new AP identity keystore."));
        assertTrue(logged("Creating new AP identity truststore."));
        // rows before files, every artifact before the record
        InOrder order = inOrder(harmonyPropertyStore, establishmentRecord);
        order.verify(harmonyPropertyStore).saveRow(DEFAULT, DOMIBUS_SECURITY_KEYSTORE_PASSWORD, storePassword);
        order.verify(harmonyPropertyStore).saveRow(DEFAULT, DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, storePassword);
        order.verify(harmonyPropertyStore).saveRow(DEFAULT, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, truststorePassword);
        order.verify(establishmentRecord).record("node-1");
    }

    // --- The interruption states ------------------------------------------------------------------------

    @Test
    void rowsWithoutFilesEstablishAgainUnderTheRowsPasswordsWithoutRegenerating() throws Exception {
        storedRow(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "row-store-password");
        storedRow(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, "row-key-password");
        storedRow(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "row-trust-password");

        admission().admit();

        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        assertNotNull(HarmonySecurityDirectory.openStore(keystore, "row-store-password").getKey(ALIAS, "row-key-password".toCharArray()));
        assertNotNull(HarmonySecurityDirectory.openStore(truststore, "row-trust-password"));
        verify(establishmentRecord).record("node-1");
    }

    @Test
    void rowsAndFilesWithoutARecordValidateUnderTheRowsCompleteTheRecordAndRepairNoExport() throws Exception {
        establishedIdentity("store-password", "key-password");
        recorded = false;
        Files.delete(certificate);
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        admission().admit();

        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        verify(establishmentRecord).record("node-1");
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        assertFalse(Files.exists(certificate), "a continuation over a present keystore exports nothing");
    }

    @Test
    void aSecondStartOverASettledIdentityWritesNothing() throws Exception {
        admission().admit();
        recorded = true;
        Map<String, String> afterFirstStart = HarmonySecurityDirectory.snapshot(security);
        log.list.clear();

        admission().admit();

        assertEquals(afterFirstStart, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, times(3)).saveRow(any(), anyString(), anyString());
        verify(establishmentRecord, times(1)).record(anyString());
        assertFalse(logged("Creating new"));
    }

    // --- The replay --------------------------------------------------------------------------------------

    private byte[] payloadOf(Path store) throws IOException {
        return Files.readAllBytes(store);
    }

    @Test
    void aPayloadEqualToTheStorePublishesNothing() throws Exception {
        establishedIdentity("store-password", "key-password");
        environment.put("HARMONY_IDENTITY_TRUSTSTORE_B64", Base64.getEncoder().encodeToString(payloadOf(truststore)));
        FileTime before = Files.getLastModifiedTime(truststore);

        admission().admit();

        assertEquals(before, Files.getLastModifiedTime(truststore));
        assertTrue(logged("The payload HARMONY_IDENTITY_TRUSTSTORE_B64 equals the AP identity truststore"));
    }

    @Test
    void aPayloadWithDifferentBytesReplacesTheStoreBeforeItIsValidated() throws Exception {
        establishedIdentity("store-password", "key-password");
        Path delivered = security.resolve("delivered-truststore.p12");
        HarmonySecurityDirectory.seedEmptyStore(delivered, "delivered-password");
        byte[] payload = payloadOf(delivered);
        environment.put("HARMONY_IDENTITY_TRUSTSTORE_B64", Base64.getMimeEncoder().encodeToString(payload));
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "delivered-password");

        admission().admit();

        assertArrayEquals(payload, Files.readAllBytes(truststore));
        assertEquals("delivered-password", row(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD));
        assertTrue(logged("The payload HARMONY_IDENTITY_TRUSTSTORE_B64 was published as the AP identity truststore"));
    }

    @Test
    void aPayloadThatDoesNotDecodeRefusesNamingTheVariableAndLeavesTheStore() throws Exception {
        establishedIdentity("store-password", "key-password");
        // the lenient decoders of the platform would skip the stray characters and publish junk
        environment.put("HARMONY_IDENTITY_KEYSTORE_B64", "bm90IGEgc3RvcmU=!");
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        IllegalStateException refusal = assertThrows(IllegalStateException.class, () -> admission().admit());

        assertTrue(refusal.getMessage().contains("HARMONY_IDENTITY_KEYSTORE_B64"));
        assertTrue(refusal.getMessage().contains(keystore.toString()));
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    void aStoreThatCannotBeComparedWithItsPayloadRefusesAndLeavesIt() throws Exception {
        establishedIdentity("store-password", "key-password");
        environment.put("HARMONY_IDENTITY_KEYSTORE_B64", Base64.getEncoder().encodeToString(payloadOf(truststore)));
        byte[] keystoreBytes = Files.readAllBytes(keystore);
        Set<PosixFilePermission> readable = Files.getPosixFilePermissions(keystore);
        Files.setPosixFilePermissions(keystore, Set.of());
        assumeFalse(Files.isReadable(keystore), "a user that reads a file without permission bits cannot stage the comparison fault");
        try {
            IllegalStateException refusal = assertThrows(IllegalStateException.class, () -> admission().admit());

            assertTrue(refusal.getMessage().contains("could not be compared with the payload HARMONY_IDENTITY_KEYSTORE_B64"));
        } finally {
            Files.setPosixFilePermissions(keystore, readable);
        }
        assertArrayEquals(keystoreBytes, Files.readAllBytes(keystore));
    }

    // --- The two confirmations ---------------------------------------------------------------------------

    @Test
    void aRowThatDoesNotDecryptToTheValidatedPasswordRefusesTheStart() throws Exception {
        establishedIdentity("store-password", "key-password");
        recorded = false;
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "store-password");
        when(harmonyPropertyStore.saveRow(any(), eq(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD), anyString())).thenAnswer(write -> {
            rows.put(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD,
                    new StoredRow(GLOBAL_SENTINEL, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, encrypted("another-value")));
            return new StoredChange(false, null, encrypted("another-value"));
        });
        rows.remove(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

        IllegalStateException refusal = assertThrows(IllegalStateException.class, () -> admission().admit());

        assertTrue(refusal.getMessage().contains("does not hold the AP identity truststore password"));
    }

    @Test
    void anEffectiveResolutionThatDiffersFromTheValidatedPasswordRefusesTheStart() throws Exception {
        establishedIdentity("store-password", "key-password");
        servedAfterConfirmationRefresh.put(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "served-by-something-else");

        IllegalStateException refusal = assertThrows(IllegalStateException.class, () -> admission().admit());

        assertTrue(refusal.getMessage().contains("The effective value of [" + DOMIBUS_SECURITY_KEYSTORE_PASSWORD + "]"));
    }

    // --- The scope and the cache ----------------------------------------------------------------------------

    @Test
    void everyReadAndWriteCarriesTheDomainAndTheContextIsRestoredToAbsent() throws Exception {
        admission().admit();

        verify(domibusPropertyProvider, never()).getProperty(anyString());
        verify(domibusPropertyProvider, never()).getProperty(isNull(), anyString());
        verify(harmonyPropertyStore, times(3)).saveRow(eq(DEFAULT), anyString(), anyString());
        InOrder order = inOrder(domainContextProvider, storeMutationCoordinator);
        order.verify(domainContextProvider).setCurrentDomain(DEFAULT);
        order.verify(storeMutationCoordinator).run(any());
        order.verify(domainContextProvider).clearCurrentDomain();
    }

    @Test
    void theCacheIsEvictedAfterEachRefresh() throws Exception {
        establishedIdentity("store-password", "key-password");

        admission().admit();

        InOrder order = inOrder(harmonyPropertyStore, domibusLocalCacheService);
        order.verify(harmonyPropertyStore).refreshSnapshot();
        order.verify(domibusLocalCacheService).clearCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE);
        order.verify(harmonyPropertyStore).refreshSnapshot();
        order.verify(domibusLocalCacheService).clearCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE);
        verify(harmonyPropertyStore, times(2)).refreshSnapshot();
    }

    // --- The Vault ------------------------------------------------------------------------------------------

    @Test
    void aVaultManagedCredentialIsValidatedAndNeverWrittenIntoARow() throws Exception {
        seedKeystore(keystore, "vault-password", ALIAS, "vault-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");
        vaultActive = true;
        vaultManaged.add(DOMIBUS_SECURITY_KEYSTORE_PASSWORD);
        configured.put(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "vault-password");

        admission().admit();

        verify(harmonyPropertyStore, never()).saveRow(any(), eq(DOMIBUS_SECURITY_KEYSTORE_PASSWORD), anyString());
        assertNull(row(DOMIBUS_SECURITY_KEYSTORE_PASSWORD));
        assertEquals("vault-password", row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD),
                "the private property is not the Vault's, so it takes the store's value after the entry opened under it");
        assertEquals("trust-password", row(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD));
    }

    @Test
    void aPrivateEntryThatDoesNotOpenUnderTheVaultServedStorePasswordRefusesBeforeAnyCopy() throws Exception {
        seedKeystore(keystore, "vault-password", ALIAS, "another-key-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");
        vaultActive = true;
        vaultManaged.add(DOMIBUS_SECURITY_KEYSTORE_PASSWORD);
        configured.put(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "vault-password");

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.KEY_ENTRY_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("the store's password is used for the entry"));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    void aVaultManagedKeyPasswordWithoutAValueRefusesWithoutFallingBackToTheStorePassword() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "store-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");
        vaultActive = true;
        vaultManaged.add(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.KEY_ENTRY_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("managed by the Vault, which holds no value"));
        verify(propertyVaultHelper).isPropertyManagedInVault(eq(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD), any(), any());
        verify(harmonyPropertyStore, never()).saveRow(any(), eq(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD), anyString());
    }

    // --- The key password and the handover files -------------------------------------------------------------

    @Test
    void aDeclaredKeyPasswordProtectsTheGeneratedEntryAndItsRowHoldsIt() throws Exception {
        operatorDeclares(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, "operator-key-password");

        admission().admit();

        String storePassword = row(DOMIBUS_SECURITY_KEYSTORE_PASSWORD);
        assertNotNull(HarmonySecurityDirectory.openStore(keystore, storePassword).getKey(ALIAS, "operator-key-password".toCharArray()));
        assertEquals("operator-key-password", row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD));
    }

    @Test
    void aPasswordFileBesideTheStoreIsReadOnceMovedIntoTheRowAndLeftWithANotice() throws Exception {
        seedKeystore(keystore, "filed-password", ALIAS, "filed-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "filed-trust-password");
        Path keystorePasswordFile = HarmonyStorePasswordFile.storePasswordFile(keystore);
        Path truststorePasswordFile = HarmonyStorePasswordFile.storePasswordFile(truststore);
        HarmonyStorePasswordFile.write(keystorePasswordFile, "filed-password");
        HarmonyStorePasswordFile.write(truststorePasswordFile, "filed-trust-password");

        admission().admit();

        assertEquals("filed-password", row(DOMIBUS_SECURITY_KEYSTORE_PASSWORD));
        assertEquals("filed-trust-password", row(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD));
        assertEquals("filed-password", row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD));
        assertTrue(Files.isRegularFile(keystorePasswordFile), "the file is left in place");
        assertTrue(logged("The AP identity keystore password was read from the file [" + keystorePasswordFile + "], which is no longer read"));
        assertTrue(logged("The AP identity truststore password was read from the file [" + truststorePasswordFile + "], which is no longer read"));
    }

    @Test
    void aKeyPasswordFileBesideTheKeystoreIsReadOnceAndMovedIntoTheRow() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "own-key-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "store-password");
        Path keyPasswordFile = HarmonyStorePasswordFile.keyEntryPasswordFile(keystore);
        HarmonyStorePasswordFile.write(keyPasswordFile, "own-key-password");

        admission().admit();

        assertEquals("own-key-password", row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD));
        assertTrue(Files.isRegularFile(keyPasswordFile));
        assertTrue(logged("The AP identity keystore key password was read from the file [" + keyPasswordFile + "], which is no longer read"));
    }

    @Test
    void anExistingEntryThatOpensWithTheStorePasswordIsAdoptedAndItsKeyRowRecordsThatPassword() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "store-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");

        admission().admit();

        assertEquals("store-password", row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD));
    }

    @Test
    void aDeclaredKeyPasswordThatDoesNotOpenTheEntryRefusesWithoutFallingBack() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "store-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, "not-the-key-password");
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.KEY_ENTRY_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("AP identity keystore key password came from the operator environment"));
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    void aStoreThatDoesNotOpenUnderItsRowRefusesNamingTheRowAndWritesNothing() throws Exception {
        establishedIdentity("store-password", "key-password");
        storedRow(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "not-the-password");
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("AP identity truststore validation failed."));
        assertTrue(refusal.getMessage().contains("came from its stored row"));
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    void aStoreWithNoPasswordAnywhereRefusesNamingTheEmptyChain() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "store-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("No AP identity keystore password is available: no operator value is set, no row is stored"));
    }

    @Test
    void aSuppliedNonAsciiPasswordRefusesEstablishmentAndWritesNothing() throws Exception {
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "Ä1aöπ€üñ-Στλς");
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_NOT_ASCII, refusal.getReason());
        assertTrue(refusal.getMessage().contains("came from the operator environment"));
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        verify(establishmentRecord, never()).record(anyString());
    }

    @Test
    void anUnreadableStoreRefusesAsAFileFaultNotAsAPassword() throws Exception {
        establishedIdentity("store-password", "key-password");
        Files.writeString(truststore, "left truncated by a disk fault");

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_UNREADABLE, refusal.getReason());
        assertTrue(refusal.getMessage().contains("cannot be read"));
    }

    // --- The hardware keystore, the export and the second domain ----------------------------------------------

    @Test
    void aHardwareKeystoreIsOutOfThePictureWhileTheTruststoreIsAdmitted() throws Exception {
        configured.put(DOMIBUS_SECURITY_KEYSTORE_PERSISTENCE_TYPE, "PKCS11");

        try (MockedStatic<HarmonyDeliveryDiagnosis> diagnosis = deliveriesShapedAs(Map.of(
                keystore, DeliveryShape.SINGLE_FILE_MOUNT, truststore, DeliveryShape.SINGLE_FILE_MOUNT))) {
            admission().admit();
        }

        assertFalse(Files.exists(keystore));
        assertFalse(Files.exists(certificate));
        assertTrue(Files.isRegularFile(truststore));
        verify(establishmentRecord, never()).isRecorded();
        verify(establishmentRecord, never()).record(anyString());
        verify(harmonyPropertyStore, times(1)).saveRow(eq(DEFAULT), eq(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD), anyString());
        assertEquals(List.of(truststore), inspectedDeliveries, "the hardware keystore has no file delivery to inspect");
        assertEquals(1, deliveryNotices().size());
        assertTrue(deliveryNotices().get(0).startsWith("Changes to the AP identity truststore"));
    }

    @Test
    void anAdoptedKeystoreLeavesADifferingOrMissingExportAsItIs() throws Exception {
        establishedIdentity("store-password", "key-password");
        Files.writeString(certificate, "not the certificate");

        admission().admit();

        assertEquals("not the certificate", Files.readString(certificate), "a differing export is not repaired");
        assertFalse(logged("Exported the AP identity certificate"));
        Files.delete(certificate);

        admission().admit();

        assertFalse(Files.exists(certificate), "a missing export is not repaired");
        assertFalse(logged("Exported the AP identity certificate"));
    }

    // --- Present empty values -----------------------------------------------------------------------------

    @Test
    void aPresentEmptyStorePasswordIsValidatedAsTheValueItIsAndRefusesAProtectedStore() throws Exception {
        establishedIdentity("store-password", "key-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "");
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("AP identity keystore password came from the operator environment"));
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    void aStoredEmptyKeyPasswordIsValidatedAsTheValueItIsAndNeverFallsBackToTheStorePassword() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "store-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");
        storedRow(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, "");

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.KEY_ENTRY_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("AP identity keystore key password came from its stored row"));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    void aStoreThatGenuinelyOpensUnderAnEmptyPasswordIsAdmittedUnderIt() throws Exception {
        seedKeystore(keystore, "", ALIAS, "");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "");
        operatorDeclares(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, "");

        admission().admit();

        assertEquals("", row(DOMIBUS_SECURITY_KEYSTORE_PASSWORD));
        assertEquals("", row(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD));
        assertEquals("", row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD));
        verify(establishmentRecord).record("node-1");
    }

    @Test
    void anEmptySuppliedStorePasswordRefusesEstablishmentAndWritesNothing() throws Exception {
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "");
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("a nonempty password is required to create it"));
        assertTrue(refusal.getMessage().contains("AP identity keystore password came from the operator environment"));
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        verify(establishmentRecord, never()).record(anyString());
    }

    @Test
    void anEmptySuppliedKeyPasswordRefusesEstablishmentAndWritesNothing() throws Exception {
        operatorDeclares(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, "");
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        HarmonyProvisionRefusal refusal = assertThrows(HarmonyProvisionRefusal.class, () -> admission().admit());

        assertEquals(HarmonyProvisionRefusal.Reason.KEY_ENTRY_PASSWORD_REJECTED, refusal.getReason());
        assertTrue(refusal.getMessage().contains("a nonempty password is required to create it"));
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        verify(establishmentRecord, never()).record(anyString());
    }

    // --- The legacy alias and the security profiles --------------------------------------------------------

    @Test
    void aBlankLegacyAliasRefusesTheValidationBeforeAnyPrivateCustody() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "store-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");
        configured.put(DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS, "");

        IllegalStateException fault = assertThrows(IllegalStateException.class, () -> admission().admit());

        assertTrue(fault.getMessage().contains("cannot be validated"));
        assertTrue(fault.getMessage().contains(DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    void aLegacyAliasTheKeystoreDoesNotHoldRefusesTheValidationBeforeAnyPrivateCustody() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "store-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");
        configured.put(DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS, "another_alias");

        IllegalStateException fault = assertThrows(IllegalStateException.class, () -> admission().admit());

        assertTrue(fault.getMessage().contains("holds no entry under the alias [another_alias]"));
        assertTrue(fault.getMessage().contains(keystore.toString()));
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    void activeProfilesAdoptTheKeystoreWithoutValidatingOrKeepingTheGlobalPrivatePassword() throws Exception {
        configured.put(DOMIBUS_SECURITY_PROFILES_ACTIVE, "true");
        seedKeystore(keystore, "store-password", ALIAS, "a-profile-key-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");
        storedRow(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, "an-older-row");

        admission().admit();

        verify(harmonyPropertyStore, never()).saveRow(any(), eq(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD), anyString());
        assertEquals("an-older-row", row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD), "an earlier row is conserved, not reclassified");
        assertEquals("store-password", row(DOMIBUS_SECURITY_KEYSTORE_PASSWORD));
        verify(establishmentRecord).record("node-1");
    }

    @Test
    void activeProfilesGenerateTheBasicMaterialWithoutAGlobalPrivateRow() throws Exception {
        configured.put(DOMIBUS_SECURITY_PROFILES_ACTIVE, "true");

        admission().admit();

        String storePassword = row(DOMIBUS_SECURITY_KEYSTORE_PASSWORD);
        assertNotNull(storePassword);
        assertNotNull(HarmonySecurityDirectory.openStore(keystore, storePassword).getKey(ALIAS, storePassword.toCharArray()),
                "the generated entry is protected under the store password the channels resolved to");
        assertNull(row(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD), "no global private row for a property no profile reads");
        verify(harmonyPropertyStore, times(2)).saveRow(eq(DEFAULT), anyString(), anyString());
        assertTrue(Files.isRegularFile(certificate), "the generation still exports its certificate");
        verify(establishmentRecord).record("node-1");
    }

    // --- Multitenancy: the admission serves the prepared deployment only ------------------------------

    /**
     * The directory a second domain of a multitenant deployment keeps its stores in, under the
     * security directory. The admission reads no domain's declarations under multitenancy, so
     * the directory is what the test inspects: whatever the second domain holds, nothing of the
     * admission's may appear there.
     */
    private Path secondDomainDirectory() throws IOException {
        Path blueDirectory = security.resolve("blue");
        Files.createDirectories(blueDirectory);
        return blueDirectory;
    }

    /** Every collaborator the admission would touch past its entry, which under multitenancy it must not. */
    private void verifyNoCollaboratorWasTouched() {
        verifyNoInteractions(domainContextProvider, domibusConfigurationService, storeMutationCoordinator,
                harmonyPropertyStore, domibusPropertyProvider, passwordDecryptionService, domibusLocalCacheService,
                harmonyProvenance, harmonyPropertyScope, globalPropertyMetadataManager, propertyRetrieveManager,
                propertyVaultHelper, establishmentRecord);
        verify(propertyProviderHelper).isMultiTenantAware();
    }

    private List<String> warnings() {
        return log.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    /** The default domain's stores present and their passwords declared, with no row and no record yet. */
    private void defaultDomainStoresDeclared() throws Exception {
        seedKeystore(keystore, "store-password", ALIAS, "store-password");
        HarmonySecurityDirectory.seedEmptyStore(truststore, "trust-password");
        operatorDeclares(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, "store-password");
        operatorDeclares(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, "trust-password");
    }

    /**
     * The defect this arm detects: a deployment-wide identity payload reaching a domain's store
     * under multitenancy. Both payloads are declared, each a store that opens under the declared
     * passwords, so the only thing that can move is the bytes on disk, and each is reported once.
     */
    @Test
    void underMultitenancyADeclaredPayloadIsReportedAsNotAppliedAndPublishedNowhere() throws Exception {
        multiTenant = true;
        defaultDomainStoresDeclared();
        Path blueDirectory = secondDomainDirectory();
        seedKeystore(blueDirectory.resolve("ap-keystore.p12"), "store-password", ALIAS, "store-password");
        HarmonySecurityDirectory.seedEmptyStore(blueDirectory.resolve("ap-truststore.p12"), "trust-password");
        Path deliveredKeystore = security.resolve("delivered-keystore.p12");
        Path deliveredTruststore = security.resolve("delivered-truststore.p12");
        seedKeystore(deliveredKeystore, "store-password", ALIAS, "store-password");
        HarmonySecurityDirectory.seedEmptyStore(deliveredTruststore, "trust-password");
        environment.put("HARMONY_IDENTITY_KEYSTORE_B64", Base64.getEncoder().encodeToString(payloadOf(deliveredKeystore)));
        environment.put("HARMONY_IDENTITY_TRUSTSTORE_B64", Base64.getEncoder().encodeToString(payloadOf(deliveredTruststore)));
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        admission().admit();

        assertEquals(before, HarmonySecurityDirectory.snapshot(security), "no store of any domain takes a payload's bytes");
        assertFalse(logged("was published as"), "nothing is published");
        assertEquals(List.of(
                "The payload HARMONY_IDENTITY_KEYSTORE_B64 is declared but not applied: the AS4 identity"
                        + " admission does not run under multitenancy.",
                "The payload HARMONY_IDENTITY_TRUSTSTORE_B64 is declared but not applied: the AS4 identity"
                        + " admission does not run under multitenancy."),
                warnings(), "one notice per declared payload, in the order of the variables");
        assertTrue(logged("Skipping the AS4 identity admission: it serves single tenancy deployments only."));
        assertFalse(logged("The AS4 identity stores are admitted"));
        verifyNoCollaboratorWasTouched();
    }

    /**
     * The defect this arm detects: identity material generated, validated or recorded for a
     * domain under multitenancy. Nothing is declared and the second domain holds no store, which
     * is where an admission that leaves only when a payload is declared would still generate, and
     * where one that only skips the replay would still validate the default domain's stores and
     * write their rows.
     */
    @Test
    void underMultitenancyADomainWithoutStoresGetsNothingGeneratedRecordedOrWritten() throws Exception {
        multiTenant = true;
        defaultDomainStoresDeclared();
        Path blueDirectory = secondDomainDirectory();
        Map<String, String> before = HarmonySecurityDirectory.snapshot(security);

        admission().admit();

        try (Stream<Path> files = Files.list(blueDirectory)) {
            assertEquals(List.of(), files.toList(), "no store is created for the second domain");
        }
        assertFalse(logged("Creating new"), "nothing is generated for any domain");
        assertEquals(before, HarmonySecurityDirectory.snapshot(security));
        assertTrue(logged("Skipping the AS4 identity admission: it serves single tenancy deployments only."));
        assertEquals(List.of(), warnings(), "nothing declared, nothing reported");
        assertEquals(List.of(), deliveryNotices(), "no delivery is inspected");
        assertFalse(logged("The AS4 identity stores are admitted"));
        verifyNoCollaboratorWasTouched();
    }
}
