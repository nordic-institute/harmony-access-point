package eu.domibus.core.certificate;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.api.property.HarmonyPropertyLockedException.Reason;
import eu.domibus.core.certificate.provision.HarmonyCertificateGenerator;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.property.store.HarmonyStoredPropertySource.StoredRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD;
import static eu.domibus.core.property.env.HarmonyProvenance.OPERATOR_INDEX;
import static eu.domibus.core.property.HarmonyPropertyScope.GLOBAL_SENTINEL;
import static eu.domibus.core.property.HarmonyPropertyScope.SUPER_SENTINEL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonyTlsResourceAuthorityTest {

    private static final String KEYSTORE_PASSWORD = "keystore-credential";
    private static final String TRUSTSTORE_PASSWORD = "truststore-credential";
    private static final String ALIAS = "tls";
    private static final String SUBJECT = "CN=node.example.test";
    private static final Domain BLUE = new Domain("blue", "Blue");
    private static final Domain RED = new Domain("red", "Red");

    private static final String PKCS12_MAC_ALGORITHM = "keystore.pkcs12.macAlgorithm";
    private static final String PKCS12_CERT_PROTECTION = "keystore.pkcs12.certProtectionAlgorithm";

    @TempDir
    Path root;

    @Mock
    DomibusConfigurationService domibusConfigurationService;

    @Mock
    HarmonyPropertyScope harmonyPropertyScope;

    @Mock
    HarmonyPropertyStore harmonyPropertyStore;

    @Mock
    DomibusPropertyProvider domibusPropertyProvider;

    @Mock
    DomibusRawPropertyProvider domibusRawPropertyProvider;

    @Mock
    DomainService domainService;

    @Mock
    ObjectProvider<DomibusPropertyProvider> propertyProviders;

    @Mock
    ObjectProvider<DomibusRawPropertyProvider> rawPropertyProviders;

    @Mock
    ObjectProvider<DomainService> domainServices;

    private Path security;
    private Path configuration;
    private Path connectorKeystore;
    private Path connectorTruststore;
    private Path independentTruststore;
    private X509Certificate certificate;

    private final Map<String, String> environment = new HashMap<>();
    private final Map<String, String> indexes = new HashMap<>();
    private final Map<String, String> systemProperties = new HashMap<>();
    private final Map<String, String> locations = new HashMap<>();

    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(HarmonyTlsResourceAuthority.class);

    @BeforeEach
    void securityVolume() throws Exception {
        security = Files.createDirectories(root.resolve("security"));
        configuration = Files.createDirectories(root.resolve("conf"));
        connectorKeystore = security.resolve("tls-keystore.p12");
        connectorTruststore = security.resolve("tls-truststore.p12");
        independentTruststore = security.resolve("external-truststore.p12");
        KeyPair keyPair = HarmonyCertificateGenerator.generateKeyPair();
        certificate = HarmonyCertificateGenerator.selfSignedCertificate(
                HarmonyCertificateGenerator.CertificateProfile.TLS_ENDPOINT, keyPair, SUBJECT, null);
        writeKeystore(connectorKeystore, KEYSTORE_PASSWORD, keyPair, KEYSTORE_PASSWORD);
        writeTruststore(connectorTruststore, TRUSTSTORE_PASSWORD);
        writeTruststore(independentTruststore, "independent-credential");
        HarmonyStorePasswordFile.write(HarmonyStorePasswordFile.storePasswordFile(connectorKeystore), KEYSTORE_PASSWORD);
        HarmonyStorePasswordFile.write(HarmonyStorePasswordFile.storePasswordFile(connectorTruststore), TRUSTSTORE_PASSWORD);

        environment.put("HARMONY_TLS_KEYSTORE_PATH", connectorKeystore.toString());
        environment.put("HARMONY_TLS_KEYSTORE_TYPE", "pkcs12");
        environment.put("HARMONY_TLS_TRUSTSTORE_PATH", connectorTruststore.toString());
        environment.put("HARMONY_TLS_TRUSTSTORE_TYPE", "pkcs12");
        environment.put("HARMONY_TLS_KEY_ALIAS", ALIAS);
        indexes.put(OPERATOR_INDEX, "HARMONY_TLS_KEYSTORE_PATH HARMONY_TLS_TRUSTSTORE_PATH HARMONY_TLS_KEY_ALIAS");

        lenient().when(domibusConfigurationService.getConfigLocation()).thenReturn(configuration.toString());
        lenient().when(domibusConfigurationService.isMultiTenantAware()).thenReturn(false);
        lenient().when(harmonyPropertyScope.effectiveScope(any(), anyString())).thenReturn(GLOBAL_SENTINEL);
        lenient().when(harmonyPropertyStore.storedRow(anyString(), anyString())).thenReturn(Optional.empty());
        lenient().when(domainService.getDomains()).thenReturn(List.of(DomainService.DEFAULT_DOMAIN));
        lenient().when(propertyProviders.getObject()).thenReturn(domibusPropertyProvider);
        lenient().when(rawPropertyProviders.getObject()).thenReturn(domibusRawPropertyProvider);
        lenient().when(domainServices.getObject()).thenReturn(domainService);
        lenient().when(domibusPropertyProvider.getProperty(any(Domain.class), anyString())).thenAnswer(read ->
                locations.getOrDefault(read.getArgument(0, Domain.class).getCode() + " " + read.getArgument(1, String.class), ""));

        log.start();
        logger.addAppender(log);
    }

    @AfterEach
    void detachLog() {
        logger.detachAppender(log);
    }

    private HarmonyTlsResourceAuthority authority() {
        HarmonyProvenance provenance = HarmonyProvenance.fromIndexes(
                HarmonyProvenance.parseIndexes(indexes), environment, systemProperties);
        return new HarmonyTlsResourceAuthority(provenance, domibusConfigurationService, harmonyPropertyScope,
                harmonyPropertyStore, propertyProviders, rawPropertyProviders, domainServices);
    }

    private void locates(Domain domain, String locationProperty, Path store) {
        locations.put(domain.getCode() + " " + locationProperty, store.toString());
    }

    private void sharesTheConnectorStores(Domain domain) {
        locates(domain, DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION, connectorKeystore);
        locates(domain, DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION, connectorTruststore);
        locates(domain, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, connectorTruststore);
    }

    private void storedRow(String scope, String propertyName) {
        when(harmonyPropertyStore.storedRow(scope, propertyName))
                .thenReturn(Optional.of(new StoredRow(scope, propertyName, "stored-value")));
    }

    private List<String> displacedReports() {
        return log.list.stream().map(ILoggingEvent::getFormattedMessage)
                .filter(line -> line.contains("does not govern: its store is the connector's resource at"))
                .collect(Collectors.toList());
    }

    // identity

    @Test
    void theConnectorPathItselfIdentifiesTheStore() {
        assertEquals(TRUSTSTORE_PASSWORD, authority().storeCredentialAt(connectorTruststore.toString()).orElseThrow());
    }

    @Test
    void aLinkToTheConnectorStoreIdentifiesIt() throws Exception {
        Path link = Files.createSymbolicLink(root.resolve("shared.p12"), connectorKeystore);

        assertEquals(KEYSTORE_PASSWORD, authority().storeCredentialAt(link.toString()).orElseThrow());
    }

    @Test
    void aDottedSpellingOfTheConnectorPathIdentifiesIt() throws Exception {
        Files.createDirectories(security.resolve("sub"));
        String dotted = security.resolve("sub/../tls-truststore.p12").toString();

        assertEquals(TRUSTSTORE_PASSWORD, authority().storeCredentialAt(dotted).orElseThrow());
    }

    @Test
    void aRelativeLocationIsReadUnderTheConfigurationLocation() throws Exception {
        Files.createSymbolicLink(configuration.resolve("keystores"), security);

        assertEquals(KEYSTORE_PASSWORD, authority().storeCredentialAt("keystores/tls-keystore.p12").orElseThrow());
        assertTrue(authority().storeCredentialAt("keystores/other.p12").isEmpty());
    }

    @Test
    void anotherFileIsNotTheConnectorStore() {
        assertTrue(authority().storeCredentialAt(independentTruststore.toString()).isEmpty());
    }

    @Test
    void aFileThatDoesNotExistYetIsJudgedByItsDirectoryAndName() {
        assertTrue(authority().storeCredentialAt(security.resolve("new-truststore.p12").toString()).isEmpty());
        assertTrue(authority().storeCredentialAt(root.resolve("absent/tls-truststore.p12").toString()).isEmpty());
    }

    @Test
    void aBlankLocationIsNoConsumer() {
        assertTrue(authority().storeCredentialAt("").isEmpty());
        assertTrue(authority().storeCredentialAt(null).isEmpty());
    }

    @Test
    void aConnectorPathThatCannotBeResolvedIsAFaultNamingItsVariable() throws Exception {
        Files.delete(connectorTruststore);

        IllegalStateException fault = assertThrows(IllegalStateException.class,
                () -> authority().storeCredentialAt(independentTruststore.toString()));

        assertTrue(fault.getMessage().contains("HARMONY_TLS_TRUSTSTORE_PATH"));
    }

    @Test
    void aLinkedConnectorPathKeepsItsCredentialBesideTheDeclaredPathAndItsIdentityOnTheRealFile() throws Exception {
        Path links = Files.createDirectories(root.resolve("links"));
        Path declared = Files.createSymbolicLink(links.resolve("tls-truststore.p12"), connectorTruststore);
        Files.delete(HarmonyStorePasswordFile.storePasswordFile(connectorTruststore));
        HarmonyStorePasswordFile.write(HarmonyStorePasswordFile.storePasswordFile(declared), TRUSTSTORE_PASSWORD);
        environment.put("HARMONY_TLS_TRUSTSTORE_PATH", declared.toString());

        assertEquals(TRUSTSTORE_PASSWORD, authority().storeCredentialAt(connectorTruststore.toString()).orElseThrow());
    }

    // the credentials

    @Test
    void theOperatorsVariableWinsOverTheFileBesideTheStore() {
        environment.put("HARMONY_TLS_TRUSTSTORE_PASSWORD", "operator-credential");

        assertEquals("operator-credential", authority().storeCredentialAt(connectorTruststore.toString()).orElseThrow());
    }

    @Test
    void theCompanionWinsOverTheFileBesideTheStore() throws Exception {
        Path secret = Files.writeString(root.resolve("truststore.secret"), "mounted-credential\n");
        environment.put("HARMONY_TLS_TRUSTSTORE_PASSWORD_FILE", secret.toString());

        assertEquals("mounted-credential", authority().storeCredentialAt(connectorTruststore.toString()).orElseThrow());
    }

    @Test
    void noChannelAtAllIsAFaultNamingTheThreeRungs() throws Exception {
        Files.delete(HarmonyStorePasswordFile.storePasswordFile(connectorTruststore));

        IllegalStateException fault = assertThrows(IllegalStateException.class,
                () -> authority().storeCredentialAt(connectorTruststore.toString()));

        assertTrue(fault.getMessage().contains("HARMONY_TLS_TRUSTSTORE_PASSWORD"));
        assertTrue(fault.getMessage().contains("_FILE"));
        assertTrue(fault.getMessage().contains(connectorTruststore + ".password"));
        assertFalse(fault.getMessage().contains(TRUSTSTORE_PASSWORD));
    }

    @Test
    void theKeyCredentialIsTheKeyVariableElseItsCompanionElseTheKeystoresCredential() throws Exception {
        // a password file an operator placed beside the keystore is no key credential: the key
        // falls back to the store's password
        Files.writeString(Path.of(connectorKeystore + ".key.password"), "hand-planted");
        assertEquals(KEYSTORE_PASSWORD, authority().keyCredentialAt(connectorKeystore.toString()).orElseThrow());

        Path secret = Files.writeString(root.resolve("key.secret"), "mounted-key-credential\n");
        environment.put("HARMONY_TLS_KEY_PASSWORD_FILE", secret.toString());
        assertEquals("mounted-key-credential", authority().keyCredentialAt(connectorKeystore.toString()).orElseThrow());

        environment.put("HARMONY_TLS_KEY_PASSWORD", "key-credential");
        assertEquals("key-credential", authority().keyCredentialAt(connectorKeystore.toString()).orElseThrow());
    }

    // the lock input

    @Test
    void theFourPasswordPropertiesNameTheirStoreInTheGlobalScopeOfASingleTenant() {
        sharesTheConnectorStores(DomainService.DEFAULT_DOMAIN);

        HarmonyTlsResourceAuthority authority = authority();

        assertEquals(Optional.of("HARMONY_TLS_KEYSTORE_PATH"), authority.platformResourceOf(GLOBAL_SENTINEL, DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD));
        assertEquals(Optional.of("HARMONY_TLS_KEYSTORE_PATH"), authority.platformResourceOf(GLOBAL_SENTINEL, DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD));
        assertEquals(Optional.of("HARMONY_TLS_TRUSTSTORE_PATH"), authority.platformResourceOf(GLOBAL_SENTINEL, DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD));
        assertEquals(Optional.of("HARMONY_TLS_TRUSTSTORE_PATH"), authority.platformResourceOf(GLOBAL_SENTINEL, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD));
    }

    @Test
    void aDomainSharingTheConnectorStoreIsLockedAndADomainOnItsOwnStoreIsNot() {
        when(domainService.getDomain("blue")).thenReturn(BLUE);
        when(domainService.getDomain("red")).thenReturn(RED);
        locates(BLUE, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, connectorTruststore);
        locates(RED, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, independentTruststore);

        HarmonyTlsResourceAuthority authority = authority();

        assertEquals(Optional.of("HARMONY_TLS_TRUSTSTORE_PATH"), authority.platformResourceOf("blue", DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD));
        assertTrue(authority.platformResourceOf("red", DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD).isEmpty());
    }

    @Test
    void theGlobalAndSuperScopesOfAMultitenantHoldNoConsumerAndAnyOtherPropertyAnswersWithoutARead() {
        when(domibusConfigurationService.isMultiTenantAware()).thenReturn(true);

        HarmonyTlsResourceAuthority authority = authority();

        assertTrue(authority.platformResourceOf(GLOBAL_SENTINEL, DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD).isEmpty());
        assertTrue(authority.platformResourceOf(SUPER_SENTINEL, DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD).isEmpty());
        assertTrue(authority.platformResourceOf("blue", DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE).isEmpty());
        verifyNoInteractions(domibusPropertyProvider);
    }

    @Test
    void aStoredRowTheResourceDisplacesIsReportedOnceWithoutItsValue() {
        sharesTheConnectorStores(DomainService.DEFAULT_DOMAIN);
        List<String> scopes = new ArrayList<>(List.of(GLOBAL_SENTINEL));
        for (int index = 0; index < 300; index++) {
            Domain domain = new Domain("domain" + index, "Domain " + index);
            sharesTheConnectorStores(domain);
            lenient().when(domainService.getDomain(domain.getCode())).thenReturn(domain);
            scopes.add(domain.getCode());
        }
        Map<String, StoredRow> rows = new HashMap<>();
        for (String scope : scopes) {
            String key = HarmonyPropertyScope.servedKey(scope, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD);
            rows.put(key, new StoredRow(scope, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD, "stored-value"));
        }
        when(harmonyPropertyStore.storedRow(anyString(), anyString())).thenAnswer(read ->
                Optional.ofNullable(rows.get(HarmonyPropertyScope.servedKey(read.getArgument(0), read.getArgument(1)))));
        HarmonyTlsResourceAuthority authority = authority();

        for (int round = 0; round < 2; round++) {
            for (String scope : scopes) {
                authority.platformResourceOf(scope, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD);
            }
        }

        List<String> reports = displacedReports();
        assertEquals(scopes.size(), reports.size());
        for (String scope : scopes) {
            assertEquals(1, reports.stream().filter(report -> report.contains("in scope [" + scope + "]")).count());
        }
        assertTrue(reports.get(0).contains(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD));
        assertTrue(reports.get(0).contains("HARMONY_TLS_TRUSTSTORE_PATH"));
        assertTrue(reports.stream().noneMatch(report -> report.contains("stored-value")));
    }

    // the write authorization

    @Test
    void anIndependentDestinationIsWrittenWhereItStands() {
        String destination = independentTruststore.toString();

        assertEquals(destination, authority().authorizeStoreWrite(destination, new byte[]{1, 2, 3}));
    }

    @Test
    void contentUnderTheConnectorsCredentialIsAllowedAndLandsOnTheRealPath() throws Exception {
        Path link = Files.createSymbolicLink(root.resolve("alias.p12"), connectorTruststore);

        String written = authority().authorizeStoreWrite(link.toString(), truststoreBytes(TRUSTSTORE_PASSWORD));

        assertEquals(connectorTruststore.toRealPath().toString(), written);
    }

    @Test
    void contentUnderAnotherPasswordIsRefusedNamingTheResource() throws Exception {
        byte[] content = truststoreBytes("another-password");

        HarmonyPropertyLockedException refusal = assertThrows(HarmonyPropertyLockedException.class,
                () -> authority().authorizeStoreWrite(connectorTruststore.toString(), content));

        assertEquals(Reason.PLATFORM_RESOURCE, refusal.getReason());
        assertEquals("PLATFORM", refusal.getLockedByChannel());
        assertEquals("HARMONY_TLS_TRUSTSTORE_PATH", refusal.getLockedByVariable());
        assertTrue(refusal.getMessage().contains("is governed by the platform through the connector store at ["));
    }

    @Test
    void aDeclaredTypeTheContentIsNotIsRefusedNamingTheResource() throws Exception {
        environment.put("HARMONY_TLS_TRUSTSTORE_TYPE", "jceks");
        byte[] content = truststoreBytes(TRUSTSTORE_PASSWORD);

        HarmonyPropertyLockedException refusal = assertThrows(HarmonyPropertyLockedException.class,
                () -> authority().authorizeStoreWrite(connectorTruststore.toString(), content));

        assertEquals(Reason.PLATFORM_RESOURCE, refusal.getReason());
        assertEquals("PLATFORM", refusal.getLockedByChannel());
        assertEquals("HARMONY_TLS_TRUSTSTORE_PATH", refusal.getLockedByVariable());
        assertTrue(refusal.getMessage().contains("is governed by the platform through the connector store at ["));
    }

    @Test
    void contentThatOpensUnderAnyPasswordIsRefused() throws Exception {
        byte[] content = passwordlessTruststoreBytes();

        HarmonyPropertyLockedException refusal = assertThrows(HarmonyPropertyLockedException.class,
                () -> authority().authorizeStoreWrite(connectorTruststore.toString(), content));

        assertEquals("HARMONY_TLS_TRUSTSTORE_PATH", refusal.getLockedByVariable());
        assertTrue(refusal.getMessage().contains("opens under another password as well"));
    }

    @Test
    void aKeystoreWhoseNamedEntryDoesNotOpenUnderTheKeyCredentialIsRefused() throws Exception {
        byte[] content = keystoreBytes(KEYSTORE_PASSWORD, "another-key-password");

        HarmonyPropertyLockedException refusal = assertThrows(HarmonyPropertyLockedException.class,
                () -> authority().authorizeStoreWrite(connectorKeystore.toString(), content));

        assertEquals("HARMONY_TLS_KEYSTORE_PATH", refusal.getLockedByVariable());
        assertTrue(refusal.getMessage().contains("the key entry [" + ALIAS + "] does not open under the connector's key credential"));
    }

    @Test
    void aKeystoreWithoutTheConnectorsKeyAliasIsRefusedForTheMissingEntry() throws Exception {
        environment.put("HARMONY_TLS_KEY_ALIAS", "absent-alias");
        byte[] content = keystoreBytes(KEYSTORE_PASSWORD, KEYSTORE_PASSWORD);

        HarmonyPropertyLockedException refusal = assertThrows(HarmonyPropertyLockedException.class,
                () -> authority().authorizeStoreWrite(connectorKeystore.toString(), content));

        assertEquals("HARMONY_TLS_KEYSTORE_PATH", refusal.getLockedByVariable());
        assertTrue(refusal.getMessage().contains("the content holds no entry under the connector's key alias [absent-alias]"));
        assertFalse(refusal.getMessage().contains("does not open under the connector's key credential"));
    }

    @Test
    void aKeystoreWhoseNamedEntryOpensUnderTheKeyCredentialIsAllowed() throws Exception {
        environment.put("HARMONY_TLS_KEY_PASSWORD", "key-credential");

        String written = authority().authorizeStoreWrite(connectorKeystore.toString(), keystoreBytes(KEYSTORE_PASSWORD, "key-credential"));

        assertEquals(connectorKeystore.toRealPath().toString(), written);
    }

    // the coherence rule

    @Test
    void anOperatorDeclarationEqualToThePlatformsCredentialIsAdmittedAtBoot() {
        sharesTheConnectorStores(DomainService.DEFAULT_DOMAIN);
        systemProperties.put(DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD, TRUSTSTORE_PASSWORD);
        when(domibusRawPropertyProvider.getRawPropertyValue(DomainService.DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD))
                .thenReturn(TRUSTSTORE_PASSWORD);

        authority().requireCoherentDeclarations();
    }

    @Test
    void anOperatorDeclarationThatDiffersRefusesTheBootNamingBothChannels() {
        sharesTheConnectorStores(DomainService.DEFAULT_DOMAIN);
        systemProperties.put(DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD, "declared-elsewhere");
        when(domibusRawPropertyProvider.getRawPropertyValue(DomainService.DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD))
                .thenReturn("declared-elsewhere");

        IllegalStateException refusal = assertThrows(IllegalStateException.class, () -> authority().requireCoherentDeclarations());

        assertTrue(refusal.getMessage().contains("does not match the platform's credential of the connector store at"));
        assertTrue(refusal.getMessage().contains(DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD));
        assertTrue(refusal.getMessage().contains("HARMONY_TLS_TRUSTSTORE_PATH"));
        assertFalse(refusal.getMessage().contains("declared-elsewhere"));
        assertFalse(refusal.getMessage().contains(TRUSTSTORE_PASSWORD));
    }

    @Test
    void aStoredRowIsNeverAConflictAndIsReportedOnceAtBoot() {
        sharesTheConnectorStores(DomainService.DEFAULT_DOMAIN);
        storedRow(GLOBAL_SENTINEL, DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD);
        HarmonyTlsResourceAuthority authority = authority();

        authority.requireCoherentDeclarations();
        authority.requireCoherentDeclarations();

        assertEquals(1, displacedReports().size());
        assertTrue(displacedReports().get(0).contains(DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD));
    }

    @Test
    void aCandidateLocationThatWouldConflictIsRefusedAtTheFunnel() {
        systemProperties.put(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD, "declared-elsewhere");
        when(domibusRawPropertyProvider.getRawPropertyValue(DomainService.DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD))
                .thenReturn("declared-elsewhere");

        HarmonyPropertyLockedException refusal = assertThrows(HarmonyPropertyLockedException.class,
                () -> authority().requireCoherentAssociation(null, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, connectorTruststore.toString()));

        assertEquals(Reason.PLATFORM_RESOURCE, refusal.getReason());
        assertEquals(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, refusal.getPropertyName());
        assertEquals("HARMONY_TLS_TRUSTSTORE_PATH", refusal.getLockedByVariable());
        assertTrue(refusal.getMessage().contains("does not match the platform's credential of the connector store at"));
    }

    @Test
    void aCandidateLocationThatOnlyDisplacesARowIsAdmittedAndReported() {
        storedRow(GLOBAL_SENTINEL, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD);

        authority().requireCoherentAssociation(null, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, connectorTruststore.toString());

        assertEquals(1, displacedReports().size());
    }

    @Test
    void aTypeChangeIsJudgedOnTheConsumersEffectiveLocationAndOtherPropertiesReturnAtOnce() {
        locates(DomainService.DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, connectorTruststore);
        systemProperties.put(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD, "declared-elsewhere");
        lenient().when(domibusRawPropertyProvider.getRawPropertyValue(DomainService.DEFAULT_DOMAIN, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD))
                .thenReturn("declared-elsewhere");
        HarmonyTlsResourceAuthority authority = authority();

        assertThrows(HarmonyPropertyLockedException.class,
                () -> authority.requireCoherentAssociation(null, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE, "jks"));
        authority.requireCoherentAssociation(null, "domibus.ui.title.name", "anything");
    }

    @Test
    void theBootWalkVisitsEachDomainOfAMultitenantInItsOwnContext() {
        when(domainService.getDomains()).thenReturn(List.of(BLUE, RED));
        when(harmonyPropertyScope.effectiveScope(any(), anyString())).thenAnswer(scope -> scope.getArgument(0, Domain.class).getCode());
        sharesTheConnectorStores(BLUE);
        locates(RED, DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION, independentTruststore);
        systemProperties.put("blue." + DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD, TRUSTSTORE_PASSWORD);
        systemProperties.put("red." + DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD, "red-own-credential");
        when(domibusRawPropertyProvider.getRawPropertyValue(BLUE, DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD)).thenReturn(TRUSTSTORE_PASSWORD);

        authority().requireCoherentDeclarations();

        when(domibusRawPropertyProvider.getRawPropertyValue(BLUE, DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD)).thenReturn("blue-differs");
        IllegalStateException refusal = assertThrows(IllegalStateException.class, () -> authority().requireCoherentDeclarations());
        assertTrue(refusal.getMessage().contains("[blue]"));
    }

    // fixtures

    private void writeKeystore(Path store, String storePassword, KeyPair keyPair, String keyPassword) throws Exception {
        try (OutputStream content = Files.newOutputStream(store)) {
            content.write(keystoreBytes(storePassword, keyPair, keyPassword));
        }
    }

    private byte[] keystoreBytes(String storePassword, String keyPassword) throws Exception {
        return keystoreBytes(storePassword, HarmonyCertificateGenerator.generateKeyPair(), keyPassword);
    }

    private byte[] keystoreBytes(String storePassword, KeyPair keyPair, String keyPassword) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("pkcs12");
        keyStore.load(null, null);
        X509Certificate own = HarmonyCertificateGenerator.selfSignedCertificate(
                HarmonyCertificateGenerator.CertificateProfile.TLS_ENDPOINT, keyPair, SUBJECT, null);
        keyStore.setKeyEntry(ALIAS, keyPair.getPrivate(), keyPassword.toCharArray(), new Certificate[]{own});
        return bytesOf(keyStore, storePassword);
    }

    private void writeTruststore(Path store, String password) throws Exception {
        try (OutputStream content = Files.newOutputStream(store)) {
            content.write(truststoreBytes(password));
        }
    }

    private byte[] truststoreBytes(String password) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("pkcs12");
        keyStore.load(null, null);
        keyStore.setCertificateEntry("peer", certificate);
        return bytesOf(keyStore, password);
    }

    /** A PKCS12 without a MAC and without encryption: it opens under any password. */
    private byte[] passwordlessTruststoreBytes() throws Exception {
        String macAlgorithm = Security.getProperty(PKCS12_MAC_ALGORITHM);
        String certProtection = Security.getProperty(PKCS12_CERT_PROTECTION);
        Security.setProperty(PKCS12_MAC_ALGORITHM, "NONE");
        Security.setProperty(PKCS12_CERT_PROTECTION, "NONE");
        try {
            return truststoreBytes(TRUSTSTORE_PASSWORD);
        } finally {
            Security.setProperty(PKCS12_MAC_ALGORITHM, macAlgorithm == null ? "HmacPBESHA256" : macAlgorithm);
            Security.setProperty(PKCS12_CERT_PROTECTION, certProtection == null ? "PBEWithHmacSHA256AndAES_256" : certProtection);
        }
    }

    private static byte[] bytesOf(KeyStore keyStore, String password) throws Exception {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        keyStore.store(content, password.toCharArray());
        return content.toByteArray();
    }
}
