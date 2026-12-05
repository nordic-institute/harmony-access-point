package eu.domibus.core.certificate;

import com.google.common.collect.Lists;
import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.crypto.NoKeyStoreContentInformationException;
import eu.domibus.api.exceptions.RequestValidationException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.pki.*;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.api.property.encryption.PasswordDecryptionService;
import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.api.util.DomibusStringUtil;
import eu.domibus.core.alerts.configuration.common.AlertConfigurationService;
import eu.domibus.core.alerts.configuration.generic.RepetitiveAlertConfiguration;
import eu.domibus.core.alerts.model.common.AlertType;
import eu.domibus.core.alerts.service.EventService;
import eu.domibus.core.audit.AuditService;
import eu.domibus.core.certificate.provision.HarmonyCertificateGenerator;
import eu.domibus.core.certificate.revocation.AbstractCertificateRevocationCheckStrategy;
import eu.domibus.core.certificate.revocation.CertificateRevocationCheckService;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.rest.validators.FieldBlacklistValidator;
import eu.domibus.core.util.SecurityUtilImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.PKIUtil;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.io.FileUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.Security;
import java.security.cert.*;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.function.BooleanSupplier;

import static eu.domibus.logging.DomibusMessageCode.SEC_CERTIFICATE_SOON_REVOKED;
import static eu.domibus.logging.DomibusMessageCode.SEC_DOMIBUS_CERTIFICATE_REVOKED;
import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Created by Cosmin Baciu on 07-Jul-16.
 */
@SuppressWarnings({"ResultOfMethodCallIgnored", "ConstantConditions", "UnusedAssignment", "JUnitMalformedDeclaration"})
@ExtendWith(JMockitExtension.class)
public class CertificateServiceImplTest {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CertificateServiceImplTest.class);

    private static final String NON_ASCII_UPLOAD_PASSWORD = "Ä1aöπ€üñ-Στλς";

    private static final String DESTINATION_STORE_PASSWORD = "destination-store-password";

    private static String TEST_CERTIFICATE_CONTENT;
    private static String TEST_CERTIFICATE_CONTENT_PEM;

    @BeforeAll
    public static void setup() throws IOException {
        String certificateFilepath = Thread.currentThread().getContextClassLoader().getResource("eu/domibus/core/certificate/certificate.pem").getPath();
        TEST_CERTIFICATE_CONTENT_PEM = FileUtils.readFileToString(new File(certificateFilepath), "UTF-8");
        TEST_CERTIFICATE_CONTENT = TEST_CERTIFICATE_CONTENT_PEM.replaceFirst("-----BEGIN CERTIFICATE-----\n", "")
                .replaceFirst("\n-----END CERTIFICATE-----", "");
    }

    @Tested
    CertificateServiceImpl certificateService;

    @Test
    void replacingAStoreRetainsAnExistingKeyPasswordOfSpaces(@Injectable KeystorePersistenceInfo persistenceInfo) throws Exception {
        var pair = HarmonyCertificateGenerator.generateKeyPair();
        var certificate = HarmonyCertificateGenerator.selfSignedCertificate(
                HarmonyCertificateGenerator.CertificateProfile.AS4_SIGNING,
                pair, "CN=identity", null);
        KeyStore uploaded = KeyStore.getInstance("JKS");
        uploaded.load(null, null);
        uploaded.setKeyEntry("key", pair.getPrivate(), "upload-password".toCharArray(), new java.security.cert.Certificate[]{certificate});
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        uploaded.store(bytes, "upload-password".toCharArray());
        KeyStoreContentInfo info = new KeyStoreContentInfo();
        info.setName("identity");
        info.setFileName("uploaded.jks");
        info.setType("JKS");
        info.setPassword("upload-password");
        info.setContent(bytes.toByteArray());
        KeyStore destination = KeyStore.getInstance("JKS");
        destination.load(null, null);
        new Expectations() {{
            persistenceInfo.getType();
            result = "JKS";
            persistenceInfo.getKeyEntryPassword();
            result = "   ";
            certificateHelper.getNewKeystore("JKS");
            result = destination;
            domibusStringUtil1.isValidString("key");
            result = true;
        }};
        assertTrue(certificateService.replaceStore(info, persistenceInfo, false));
        assertNotNull(destination.getKey("key", "   ".toCharArray()));
    }

    @Tested
    CertificateHelper realCertificateHelper;

    @Injectable
    AbstractCertificateRevocationCheckStrategy certificateRevocationCheckStrategy;

    @Injectable
    private DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    CertificateDao certificateDao;

    @Injectable
    private EventService eventService;

    @Injectable
    CertificateHelper certificateHelper;

    @Injectable
    protected DomibusTaskExecutor domainTaskExecutor;

    @Injectable
    HarmonyStoreMutationCoordinator storeMutationCoordinator;

    @Injectable
    private PasswordDecryptionService passwordDecryptionService;

    @Injectable
    private DomainContextProvider domainContextProvider;

    @Injectable
    AlertConfigurationService alertConfigurationService;

    @Injectable
    AuditService auditService;

    @Injectable
    KeystorePersistenceService keystorePersistenceService;

    @Injectable
    SecurityUtilImpl securityUtil;

    @Injectable
    FieldBlacklistValidator fieldBlacklistValidator;

    @Injectable
    DomibusStringUtil domibusStringUtil1;

    @Injectable
    CertificateRevocationCheckService certificateRevocationCheckService;


    PKIUtil pkiUtil = new PKIUtil();

    @BeforeEach
    public void init() {
        Security.addProvider(new BouncyCastleProvider());
    }

    @Test
    public void testIsCertificateChainValidPathV1() throws CertificateException {
        new Expectations() {{
            certificateRevocationCheckService.isCertificateValid((X509Certificate) any);
            result = true;
        }};

        String certStrPath1 = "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";

        final byte[] bytes = Base64.decodeBase64(certStrPath1);
        org.bouncycastle.jcajce.provider.asymmetric.x509.CertificateFactory certificateFactory = new org.bouncycastle.jcajce.provider.asymmetric.x509.CertificateFactory();
        List<? extends java.security.cert.Certificate> certificateChain = certificateFactory.engineGenerateCertPath(new ByteArrayInputStream(bytes)).getCertificates();
        LOG.info("Certificate chain: {}", certificateChain);

        Assertions.assertTrue(certificateService.isCertificateChainValid(certificateChain));

        new Verifications() {{
            certificateRevocationCheckService.isCertificateValid((X509Certificate) any);
            times = 3;
        }};
    }


    @Test
    public void testIsCertificateChainValidPathV1Revoked() throws CertificateException {
        new Expectations() {{
            certificateRevocationCheckService.isCertificateValid((X509Certificate) any);
            result = false;
        }};

        String certStrPath1 = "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";

        final byte[] bytes = Base64.decodeBase64(certStrPath1);
        org.bouncycastle.jcajce.provider.asymmetric.x509.CertificateFactory certificateFactory = new org.bouncycastle.jcajce.provider.asymmetric.x509.CertificateFactory();
        List<? extends java.security.cert.Certificate> certificateChain = certificateFactory.engineGenerateCertPath(new ByteArrayInputStream(bytes)).getCertificates();
        LOG.info("Certificate chain: {}", certificateChain);

        Assertions.assertFalse(certificateService.isCertificateChainValid(certificateChain));
    }

    @Test
    public void testCertificateChain() throws CertificateException {

        InputStream in = new ByteArrayInputStream(TEST_CERTIFICATE_CONTENT_PEM.getBytes());
        CertificateFactory certFactory = CertificateFactory.getInstance("X.509");
        final java.security.cert.Certificate certificate = certFactory.generateCertificate(in);
        LOG.info("Certificate: {}", certificate);

        Assertions.assertNotNull(certificate);
    }

    @Test
    public void testIsCertificateChainValid(@Injectable final KeyStore trustStore) throws Exception {
        final String receiverAlias = "red_gw";

        final X509Certificate rootCertificate = pkiUtil.createCertificate(BigInteger.ONE, null);
        final X509Certificate receiverCertificate = pkiUtil.createCertificate(BigInteger.ONE, null);

        new Expectations(certificateService) {{
            trustStore.getCertificateChain(receiverAlias);
            result = new X509Certificate[]{receiverCertificate, rootCertificate};

            certificateService.isCertificateValid(rootCertificate);
            result = true;

            certificateService.isCertificateValid(receiverCertificate);
            result = true;
        }};

        boolean certificateChainValid = certificateService.isCertificateChainValid(trustStore, receiverAlias);
        assertTrue(certificateChainValid);

        new Verifications() {{ // a "verification block"
            // Verifies an expected invocation:
            certificateService.isCertificateValid(rootCertificate);
            times = 1;
            certificateService.isCertificateValid(receiverCertificate);
            times = 1;
        }};
    }

    @Test
    public void testIsCertificateChainValidWithNotValidCertificateRoot(@Injectable final KeyStore trustStore) throws Exception {
        final String receiverAlias = "red_gw";

        final X509Certificate rootCertificate = pkiUtil.createCertificate(BigInteger.ONE, null);
        final X509Certificate receiverCertificate = pkiUtil.createCertificate(BigInteger.ONE, null);

        new Expectations(certificateService) {{
            trustStore.getCertificateChain(receiverAlias);
            result = new X509Certificate[]{receiverCertificate, rootCertificate};

            certificateService.isCertificateValid(receiverCertificate);
            result = false;
        }};

        boolean certificateChainValid = certificateService.isCertificateChainValid(trustStore, receiverAlias);
        assertFalse(certificateChainValid);

        new Verifications() {{
            certificateService.isCertificateValid(receiverCertificate);
            times = 1;

            certificateService.isCertificateValid(rootCertificate);
            times = 0;
        }};
    }

    @Test
    public void testIsCertificateValid(@Injectable final X509Certificate certificate) throws CertificateNotYetValidException, CertificateExpiredException {
        new Expectations(certificateService) {{
            certificate.checkValidity(); //do nothing

            certificateRevocationCheckService.isCertificateValid(certificate);
            result = true;
        }};

        boolean certificateValid = certificateService.isCertificateValid(certificate);
        assertTrue(certificateValid);
    }

    @Test
    public void testIsCertificateValidWithExpiredCertificate(@Injectable final X509Certificate certificate) {
        new Expectations(certificateService) {{
            certificateService.checkValidity(certificate);
            result = false;
        }};

        boolean certificateValid = certificateService.isCertificateValid(certificate);
        assertFalse(certificateValid);
    }

    @Test
    public void testCheckValidityValidWithExpiredCertificate() throws Exception {
        X509Certificate x509Certificate = pkiUtil.createCertificate(BigInteger.ONE, Date.from(LocalDate.now().minusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant()),
                Date.from(LocalDate.now().minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant()), null);
        boolean certificateValid = certificateService.checkValidity(x509Certificate);
        assertFalse(certificateValid);
    }

    @Test
    public void testCheckValidityWithNotYetValidCertificate() throws Exception {
        X509Certificate x509Certificate = pkiUtil.createCertificate(BigInteger.ONE, Date.from(LocalDate.now().plusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant()),
                Date.from(LocalDate.now().plusDays(5).atStartOfDay(ZoneId.systemDefault()).toInstant()), null);

        boolean certificateValid = certificateService.checkValidity(x509Certificate);
        assertFalse(certificateValid);
    }

    private static Enumeration<String> getStringEnumeration(String... array) {
        return new Enumeration<>() {
            final Iterator<String> a = Arrays.asList(array).iterator();

            @Override
            public boolean hasMoreElements() {
                return a.hasNext();
            }

            @Override
            public String nextElement() {
                return a.next();
            }
        };
    }

    @Test
    public void testGetTrustStoreEntries(@Injectable final KeyStore trustStore,
                                         @Injectable final X509Certificate blueCertificate,
                                         @Injectable final X509Certificate redCertificate) throws KeyStoreException {
        final Date validFrom = Date.from(ZonedDateTime.now(ZoneOffset.UTC).toInstant());
        final Date validUntil = Date.from(ZonedDateTime.now(ZoneOffset.UTC).plusDays(10).toInstant());
        Enumeration<String> aliasEnum = getStringEnumeration("blue_gw", "red_gw");
        new Expectations() {{
            trustStore.aliases();
            result = aliasEnum;

            blueCertificate.getSubjectDN().getName();
            result = "C=BE,O=eDelivery,CN=blue_gw";
            blueCertificate.getIssuerDN().getName();
            result = "C=BE,O=eDelivery,CN=blue_gw";
            blueCertificate.getNotBefore();
            result = validFrom;
            blueCertificate.getNotAfter();
            result = validUntil;

            redCertificate.getSubjectDN().getName();
            result = "C=BE,O=eDelivery,CN=red_gw";
            redCertificate.getIssuerDN().getName();
            result = "C=BE,O=eDelivery,CN=red_gw";
            redCertificate.getNotBefore();
            result = validFrom;
            redCertificate.getNotAfter();
            result = validUntil;

            trustStore.getCertificate("blue_gw");
            result = blueCertificate;
            trustStore.getCertificate("red_gw");
            result = redCertificate;
        }};
        final List<TrustStoreEntry> trustStoreEntries = certificateService.getStoreEntries(trustStore);
        assertEquals(2, trustStoreEntries.size());

        TrustStoreEntry trustStoreEntry = trustStoreEntries.get(0);
        assertEquals("blue_gw", trustStoreEntry.getName());
        assertEquals("C=BE,O=eDelivery,CN=blue_gw", trustStoreEntry.getSubject());
        assertEquals("C=BE,O=eDelivery,CN=blue_gw", trustStoreEntry.getIssuer());
        assertEquals(0, validFrom.compareTo(trustStoreEntry.getValidFrom()));
        assertEquals(0, validUntil.compareTo(trustStoreEntry.getValidUntil()));

        trustStoreEntry = trustStoreEntries.get(1);
        assertEquals("red_gw", trustStoreEntry.getName());
        assertEquals("C=BE,O=eDelivery,CN=red_gw", trustStoreEntry.getSubject());
        assertEquals("C=BE,O=eDelivery,CN=red_gw", trustStoreEntry.getIssuer());
        assertEquals(0, validFrom.compareTo(trustStoreEntry.getValidFrom()));
        assertEquals(0, validUntil.compareTo(trustStoreEntry.getValidUntil()));
    }


    @Test
    public void testGetTrustStoreEntriesWithKeyStoreException(@Injectable final KeyStore trustStore) throws KeyStoreException {

        new Expectations() {{
            trustStore.aliases();
            result = new KeyStoreException();
        }};
        assertEquals(0, certificateService.getStoreEntries(trustStore).size());
    }

    @Test
    public void saveCertificateAndLogRevocation(@Injectable KeyStore keyStore, @Injectable KeyStore trustStore) {

        certificateService.saveCertificateAndLogRevocation(trustStore, keyStore, () -> false);

        new Verifications() {{
            certificateService.saveCertificateData(trustStore, keyStore, (BooleanSupplier)any);
            times = 1;
            certificateService.logCertificateRevocationWarning((BooleanSupplier)any);
            times = 1;
        }};
    }

    @Test
    public void saveCertificateData(@Injectable KeyStore keyStore, @Injectable KeyStore trustStore) {
        final Certificate cert1 = new Certificate();
        final Certificate cert2 = new Certificate();
        final List<Certificate> certificates = Lists.newArrayList(cert1, cert2);
        new Expectations(certificateService) {{
            certificateService.groupAllKeystoreCertificates(trustStore, keyStore);
            result = certificates;
        }};
        certificateService.saveCertificateData(trustStore, keyStore, () -> false);
        new Verifications() {{
            certificateDao.saveOrUpdate(withInstanceOf(Certificate.class));
            times = 2;
        }};
    }

    @Test
    public void logCertificateRevocationWarning(@Mocked final DomibusLogger LOG) {
        final Certificate soonRevokedCertificate = new Certificate();
        final Date now = new Date();
        final String soonRevokedAlias = "Cert1";
        soonRevokedCertificate.setNotAfter(now);
        soonRevokedCertificate.setAlias(soonRevokedAlias);
        soonRevokedCertificate.setCertificateType(CertificateType.PRIVATE);
        final List<Certificate> unNotifiedSoonRevokedCertificates = Lists.newArrayList(soonRevokedCertificate);

        final String revokedAlias = "Cert2";
        final Certificate revokedCertificate = new Certificate();
        revokedCertificate.setNotAfter(now);
        revokedCertificate.setAlias(revokedAlias);
        revokedCertificate.setCertificateType(CertificateType.PUBLIC);
        final List<Certificate> unNotifiedRevokedCertificates = Lists.newArrayList(revokedCertificate);

        new Expectations() {{
            certificateDao.getUnNotifiedSoonRevoked();
            result = unNotifiedSoonRevokedCertificates;
            certificateDao.getUnNotifiedRevoked();
            result = unNotifiedRevokedCertificates;
        }};
        certificateService.logCertificateRevocationWarning(() -> false);

        new Verifications() {{
            LOG.securityWarn(SEC_CERTIFICATE_SOON_REVOKED, CertificateType.PRIVATE, soonRevokedAlias, now);
            times = 1;
            LOG.securityError(SEC_DOMIBUS_CERTIFICATE_REVOKED, CertificateType.PUBLIC, revokedAlias, now);
            times = 1;
            certificateDao.updateRevocation(soonRevokedCertificate);
            times = 1;
            certificateDao.updateRevocation(revokedCertificate);
            times = 1;
        }};
    }

    @Test
    public void retrieveCertificates(@Injectable final KeyStore keyStore, @Injectable final KeyStore trustStore) {

        Certificate certificate = new Certificate();
        certificate.setNotAfter(new Date());
        final List<Certificate> trustStoreCertificates = Lists.newArrayList(certificate);
        certificate = new Certificate();
        certificate.setNotAfter(new Date());
        final List<Certificate> keyStoreCertificates = Lists.newArrayList(certificate);

        new Expectations(certificateService) {{
            domibusPropertyProvider.getIntegerProperty(CertificateServiceImpl.REVOCATION_TRIGGER_OFFSET_PROPERTY);
            result = 15;
            times = 2;
            certificateService.extractCertificateFromKeyStore(trustStore);
            result = trustStoreCertificates;
            certificateService.extractCertificateFromKeyStore(keyStore);
            result = keyStoreCertificates;
        }};

        List<Certificate> certificates = certificateService.groupAllKeystoreCertificates(trustStore, keyStore);
        assertEquals(CertificateType.PUBLIC, certificates.get(0).getCertificateType());
        assertEquals(CertificateType.PRIVATE, certificates.get(1).getCertificateType());

    }

    @Test
    public void updateCertificateStatus() {
        new Expectations(certificateService) {{
            domibusPropertyProvider.getIntegerProperty(CertificateServiceImpl.REVOCATION_TRIGGER_OFFSET_PROPERTY);
            result = 15;
        }};

        Date now = new Date();

        Calendar c = Calendar.getInstance();
        c.setTime(now);
        c.add(Calendar.DATE, 16);
        CertificateStatus certificateStatus = certificateService.getCertificateStatus(c.getTime());
        assertEquals(CertificateStatus.OK, certificateStatus);

        c = Calendar.getInstance();
        c.setTime(now);
        c.add(Calendar.DATE, 14);
        certificateStatus = certificateService.getCertificateStatus(c.getTime());
        assertEquals(CertificateStatus.SOON_REVOKED, certificateStatus);

        c = Calendar.getInstance();
        c.setTime(now);
        c.add(Calendar.DATE, -1);
        certificateStatus = certificateService.getCertificateStatus(c.getTime());
        assertEquals(CertificateStatus.REVOKED, certificateStatus);
    }


    @Test
    public void extractCertificateFromKeyStore(@Injectable final KeyStore keyStore,
                                               @Injectable final X509Certificate x509Certificate) throws KeyStoreException, ParseException {
        final String keystoreAlias = "keystoreAlias";
        SimpleDateFormat format = new SimpleDateFormat("yyyy/MM/dd");
        final Date notBefore = format.parse("2017/02/20");
        final Date notAfter = format.parse("2017/04/20");

        Enumeration<String> aliases = getStringEnumeration(keystoreAlias);

        new Expectations() {{

            keyStore.aliases();
            result = aliases;

            keyStore.getCertificate(keystoreAlias);
            result = x509Certificate;

            x509Certificate.getNotBefore();
            result = notBefore;

            x509Certificate.getNotAfter();
            result = notAfter;

        }};

        List<Certificate> certificates = certificateService.extractCertificateFromKeyStore(keyStore);
        assertEquals(1, certificates.size());
        assertEquals(certificates.get(0).getNotBefore(), notBefore);
        assertEquals(certificates.get(0).getNotAfter(), notAfter);
    }

    @Test
    public void sendCertificateImminentExpirationAlerts(final @Injectable RepetitiveAlertConfiguration imminentExpirationCertificateConfiguration, @Injectable final Certificate certificate) throws ParseException {

        SimpleDateFormat parser = new SimpleDateFormat("dd/MM/yyy HH:mm:ss");
        Date notAfter = parser.parse("23/10/1977 00:00:00");
        final int imminentExpirationDelay = 10;
        final int imminentExpirationFrequency = 14;
        final String alias = "blue_gw";
        final Date today = Date.from(ZonedDateTime.now(ZoneOffset.UTC).withHour(0).withMinute(0).withSecond(0).withNano(0).toInstant());
        final Date maxDate = Date.from(ZonedDateTime.now(ZoneOffset.UTC).plusDays(imminentExpirationDelay).toInstant());
        final Date notificationDate = Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusDays(imminentExpirationFrequency).toInstant());
        List<Certificate> certificates = new ArrayList<>();
        certificates.add(certificate);
        new Expectations() {{

            imminentExpirationCertificateConfiguration.isActive();
            result = true;

            imminentExpirationCertificateConfiguration.getDelay();
            result = imminentExpirationDelay;

            imminentExpirationCertificateConfiguration.getFrequency();
            result = imminentExpirationFrequency;

            certificateDao.findImminentExpirationToNotifyAsAlert(with(greaterThan(notificationDate)), today, with(greaterThan(maxDate)));
            result = certificates;

            certificate.getAlias();
            result = alias;

            certificate.getNotAfter();
            result = notAfter;

        }};
        certificateService.sendCertificateImminentExpirationAlerts(() -> false);
        new VerificationsInOrder() {{
            certificateDao.findImminentExpirationToNotifyAsAlert(with(greaterThan(notificationDate)), today, with(greaterThan(maxDate)));
            times = 1;
            certificateDao.saveOrUpdate(certificates.get(0));
            times = 1;
            eventService.enqueueImminentCertificateExpirationEvent(alias, notAfter);
            times = 1;
        }};
    }

    @Test
    public void sendCertificateExpiredAlerts(final @Injectable RepetitiveAlertConfiguration expiredCertificateConfiguration,
                                             @Injectable final Certificate certificate) throws ParseException {

        SimpleDateFormat parser = new SimpleDateFormat("dd/MM/yyy HH:mm:ss");
        Date notAfter = parser.parse("23/10/1977 00:00:00");
        final int revokedDuration = 10;
        final int revokedFrequency = 14;
        final String alias = "blue_gw";
        Date endNotification = Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusDays(revokedDuration).toInstant());
        Date notificationDate = Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusDays(revokedFrequency).toInstant());
        List<Certificate> certificates = new ArrayList<>();
        certificates.add(certificate);

        new Expectations() {{

            expiredCertificateConfiguration.isActive();
            result = true;

            expiredCertificateConfiguration.getDelay();
            result = revokedDuration;

            expiredCertificateConfiguration.getFrequency();
            result = revokedFrequency;

            certificateDao.findExpiredToNotifyAsAlert(with(greaterThan(notificationDate)), with(greaterThan(endNotification)));
            result = certificates;

            certificate.getAlias();
            result = alias;

            certificate.getNotAfter();
            result = notAfter;

        }};
        certificateService.sendCertificateExpiredAlerts(() -> false);
        new VerificationsInOrder() {{
            certificateDao.findExpiredToNotifyAsAlert(with(greaterThan(notificationDate)), with(greaterThan(endNotification)));
            times = 1;
            certificateDao.saveOrUpdate(certificates.get(0));
            times = 1;
            eventService.enqueueCertificateExpiredEvent(alias, notAfter);
            times = 1;
        }};
    }

    private static Delegate<Date> greaterThan(Date expected) {
        return new Delegate<Date>() {
            public boolean greater(Date arg) {
                return arg.after(expected);
            }
        };
    }

    @Test
    public void sendCertificateExpiredAlertsModuleInactive(@Injectable RepetitiveAlertConfiguration repetitiveAlertConfiguration) {
        new Expectations() {{
            alertConfigurationService.getConfiguration(AlertType.CERT_EXPIRED);
            result = repetitiveAlertConfiguration;

            repetitiveAlertConfiguration.isActive();
            result = false;
        }};
        certificateService.sendCertificateExpiredAlerts(() -> false);
        new VerificationsInOrder() {{
        }};
    }

    @Test
    public void sendCertificateImminentExpirationAlertsModuleInactive(@Injectable RepetitiveAlertConfiguration imminentExpirationCertificateModuleConfiguration) {
        new Expectations() {{
            imminentExpirationCertificateModuleConfiguration.isActive();
            result = false;
        }};
        certificateService.sendCertificateImminentExpirationAlerts(() -> false);
        new VerificationsInOrder() {{
        }};
    }

    @Test
    public void testPemFormatCertificateContent() {
        boolean result = this.certificateService.isPemFormat(TEST_CERTIFICATE_CONTENT_PEM);
        assertTrue(result);

        byte[] binaryCert = TEST_CERTIFICATE_CONTENT.getBytes();
        boolean nonPemResult = this.certificateService.isPemFormat(Arrays.toString(binaryCert));
        assertFalse(nonPemResult);
    }

    @Test
    public void testLoadCertificateFromString() {
        String certStr = TEST_CERTIFICATE_CONTENT_PEM;

        X509Certificate cert = this.certificateService.loadCertificate(certStr);
        Assertions.assertNotNull(cert);

        String certStr2 = java.util.Base64.getMimeEncoder().encodeToString(certStr.getBytes());
        X509Certificate cert2 = this.certificateService.loadCertificate(certStr2);
        Assertions.assertNotNull(cert2);

        X509Certificate cert3 = this.certificateService.loadCertificate(TEST_CERTIFICATE_CONTENT);
        Assertions.assertNotNull(cert3);

        Assertions.assertEquals(cert.toString(), cert2.toString());
        Assertions.assertEquals(cert.toString(), cert3.toString());
    }

    @Test
    public void testConvertCertificateContent() {
        String subject = "OU=DEV, O=DIGIT, EMAILADDRESS=uumds@uumds.eu, C=BE, ST=Belgium, CN=UUMDS tests client certificate VALID";
        String fingerprint = "6bdfa1594a8b6ce48fe44ff6bb1989af7f3abd26c635ca304e8ee9036dfb36d7";

        TrustStoreEntry entry = this.certificateService.convertCertificateContent(TEST_CERTIFICATE_CONTENT_PEM);
        Assertions.assertEquals(subject, entry.getSubject());
        Assertions.assertEquals(fingerprint, entry.getFingerprints());
    }

    @Test
    void serializeCertificateChainIntoPemFormatTest(@Injectable java.security.cert.Certificate certificate) {
        List<java.security.cert.Certificate> certificates = new ArrayList<>();
        certificates.add(certificate);

        Assertions.assertThrows(DomibusCertificateException.class, () -> certificateService.serializeCertificateChainIntoPemFormat(certificates));
    }

    @Test
    public void throwsExceptionWhenFailingToRemoveExistingCertificateFromTheTrustStore(@Injectable KeystorePersistenceInfo persistenceInfo,
                                                                                       @Injectable KeyStore trustStore) throws KeyStoreException {

        new Expectations(certificateService) {{
            certificateService.getStore(persistenceInfo);
            result = trustStore;
            trustStore.containsAlias("alias");
            result = true;
            trustStore.deleteEntry("alias");
            result = new KeyStoreException();
        }};

        // When
        Assertions.assertThrows(ConfigurationException.class, () -> certificateService.removeCertificate(persistenceInfo, "alias"));
    }

    @Test
    public void persistsTheTrustStoreAfterRemovingCertificate(@Injectable KeyStore store,
                                                              @Injectable KeystorePersistenceInfo persistenceInfo) {

        final String alias = "alias";

        new Expectations(certificateService) {{
            certificateService.getStore(persistenceInfo);
            result = store;
            certificateService.doRemoveCertificate(store, alias);
            result = true;
        }};

        certificateService.removeCertificate(persistenceInfo, alias);

        new Verifications() {{
            keystorePersistenceService.saveStore(store, persistenceInfo);
            times = 1;
        }};
    }

    @Test
    public void doesNotPersistTheTrustStoreWhenRemovingCertificateThatDoesNotAlterItsContent(@Injectable KeyStore store,
                                                                                             @Injectable KeystorePersistenceInfo persistenceInfo) {

        final String alias = "alias";

        new Expectations(certificateService) {{
            certificateService.getStore(persistenceInfo);
            result = store;
            certificateService.doRemoveCertificate(store, alias);
            result = false;
        }};

        certificateService.removeCertificate(persistenceInfo, alias);

        new Verifications() {{
            keystorePersistenceService.saveStore(store, persistenceInfo);
            times = 0;
        }};
    }

    @Test
    public void throwsExceptionWhenFailingToOverwriteExistingCertificateIntoTheTrustStore(@Injectable X509Certificate certificate,
                                                                                          @Injectable KeyStore trustStore) throws KeyStoreException {
        new Expectations() {{
            trustStore.containsAlias("alias");
            result = true;

            trustStore.deleteEntry("alias");
            result = new KeyStoreException();

            certificate.getSerialNumber();
            result = BigInteger.valueOf(123);

            certificate.getIssuerDN().getName();
            result = "C=BE,O=eDelivery,CN=blue_gw";
        }};

        // When
        Assertions.assertThrows(ConfigurationException.class,
                () -> certificateService.doAddCertificate(trustStore, certificate, "alias", true));
    }


    @Disabled
    @Test
    public void throwsExceptionWhenFailingToLoadTheCurrentTrustStore_NoSuchAlgorithmException(@Injectable KeyStoreContentInfo storeInfo,
                                                                                              @Injectable KeystorePersistenceInfo persistenceInfo,
                                                                                              @Injectable KeyStore store) {
        new Expectations(certificateService) {{
            certificateService.getStore(persistenceInfo);
            result = store;
            certificateService.loadStore(storeInfo);
            result = new CryptoException("");
        }};

        // When
        Assertions.assertThrows(CryptoException.class, () -> certificateService.replaceStore(storeInfo, persistenceInfo, true));

        new Verifications() {{
            auditService.addStoreReplacedAudit(anyString);
            times = 0;
        }};
    }

    /**
     * An upload whose name and password match the current store is published as its own bytes,
     * so its password goes on protecting the store and is held to the destination alphabet. The
     * refusal runs before any write, so the installation is untouched.
     */
    @Test
    public void refusesToPublishAnUploadWhosePasswordOutsidePrintableAsciiWouldProtectTheStore(@Injectable KeystorePersistenceInfo persistenceInfo) throws Exception {
        KeyStoreContentInfo storeInfo = uploadOf(storeWithCertificate("partner"), "uploaded.jks");
        new Expectations() {{
            persistenceInfo.getFileLocation();
            result = "/stores/uploaded.jks";
            persistenceInfo.getPassword();
            result = NON_ASCII_UPLOAD_PASSWORD;
            domibusStringUtil1.isValidString(anyString);
            result = true;
        }};

        RequestValidationException refusal = assertThrows(RequestValidationException.class,
                () -> certificateService.replaceStore(storeInfo, persistenceInfo, false));
        assertThat(refusal.getMessage(), containsString("Harmony requires printable ASCII for that destination password."));

        verifyNoStoreWasReplaced();
    }

    /**
     * An upload allowed to change the store's properties hands its password to the store, so the
     * destination alphabet holds.
     */
    @Test
    public void refusesToAdoptAnUploadPasswordOutsidePrintableAsciiAsTheStorePassword(@Injectable KeystorePersistenceInfo persistenceInfo) throws Exception {
        KeyStoreContentInfo storeInfo = uploadOf(storeWithCertificate("partner"), "uploaded.jks");
        storeInfo.setAllowChangingDiskStoreProps(true);
        new Expectations() {{
            domibusStringUtil1.isValidString(anyString);
            result = true;
        }};

        assertThrows(RequestValidationException.class,
                () -> certificateService.replaceStore(storeInfo, persistenceInfo, false));

        verifyNoStoreWasReplaced();
    }

    /**
     * Copied into a store under the current properties, a certificate-only upload protects nothing
     * with its password, so the password only opens the source and the source provider decides.
     * No key password is configured, and the fallback to the upload password stays unused because
     * no key entry needs it.
     */
    @Test
    public void copiesTheCertificatesOfAnUploadOpenedWithAPasswordOutsidePrintableAscii(@Injectable KeystorePersistenceInfo persistenceInfo) throws Exception {
        KeyStore source = storeWithCertificate("partner");
        KeyStoreContentInfo storeInfo = uploadOf(source, "uploaded.jks");
        KeyStore destination = emptyStore("pkcs12");
        new Expectations() {{
            persistenceInfo.getName();
            result = "domibus.truststore";
            persistenceInfo.getType();
            result = "pkcs12";
            certificateHelper.getNewKeystore("pkcs12");
            result = destination;
            domibusStringUtil1.isValidString("partner");
            result = true;
        }};

        assertTrue(certificateService.replaceStore(storeInfo, persistenceInfo, false));

        assertEquals(source.getCertificate("partner"), reopened(destination).getCertificate("partner"));
        new Verifications() {{
            keystorePersistenceService.saveStore(destination, persistenceInfo);
            times = 1;
            auditService.addStoreReplacedAudit("domibus.truststore");
            times = 1;
        }};
    }

    /** A copied key settles under the configured key password, so the upload password only opened the source. */
    @Test
    public void copiesAKeyOfAnUploadOpenedWithAPasswordOutsidePrintableAsciiUnderTheConfiguredKeyPassword(@Injectable KeystorePersistenceInfo persistenceInfo) throws Exception {
        KeyPair pair = HarmonyCertificateGenerator.generateKeyPair();
        KeyStoreContentInfo storeInfo = uploadOf(storeWithKey("identity", pair), "uploaded.jks");
        KeyStore destination = emptyStore("pkcs12");
        new Expectations() {{
            persistenceInfo.getName();
            result = "domibus.keystore";
            persistenceInfo.getType();
            result = "pkcs12";
            persistenceInfo.getKeyEntryPassword();
            result = "destination-key-password";
            certificateHelper.getNewKeystore("pkcs12");
            result = destination;
            domibusStringUtil1.isValidString("identity");
            result = true;
        }};

        assertTrue(certificateService.replaceStore(storeInfo, persistenceInfo, false));

        assertArrayEquals(pair.getPrivate().getEncoded(),
                reopened(destination).getKey("identity", "destination-key-password".toCharArray()).getEncoded());
        new Verifications() {{
            keystorePersistenceService.saveStore(destination, persistenceInfo);
            times = 1;
            auditService.addStoreReplacedAudit("domibus.keystore");
            times = 1;
        }};
    }

    /**
     * With no key password configured the copy protects a key with the upload password, so the
     * destination alphabet holds.
     */
    @Test
    public void refusesToProtectACopiedKeyWithAnUploadPasswordOutsidePrintableAscii(@Injectable KeystorePersistenceInfo persistenceInfo) throws Exception {
        KeyStoreContentInfo storeInfo = uploadOf(storeWithKey("identity", HarmonyCertificateGenerator.generateKeyPair()), "uploaded.jks");
        KeyStore destination = emptyStore("jks");
        new Expectations() {{
            certificateHelper.getNewKeystore("jks");
            result = destination;
            domibusStringUtil1.isValidString(anyString);
            result = true;
        }};

        assertThrows(RequestValidationException.class,
                () -> certificateService.replaceStore(storeInfo, persistenceInfo, false));

        verifyNoStoreWasReplaced();
    }

    private void verifyNoStoreWasReplaced() {
        new Verifications() {{
            keystorePersistenceService.saveStore((KeyStoreContentInfo) any, (KeystorePersistenceInfo) any);
            times = 0;
            keystorePersistenceService.saveStore((byte[]) any, (KeystorePersistenceInfo) any);
            times = 0;
            keystorePersistenceService.saveStore((KeyStore) any, (KeystorePersistenceInfo) any);
            times = 0;
            auditService.addStoreReplacedAudit(anyString);
            times = 0;
        }};
    }

    /**
     * An upload identical to the current store writes nothing, so it is answered as identical
     * whatever its password alphabet: the alphabet rule guards writes, never no-ops.
     */
    @Test
    public void answersAnIdenticalUploadAsIdenticalWhateverThePasswordAlphabet(@Injectable KeystorePersistenceInfo persistenceInfo) throws Exception {
        KeyStoreContentInfo storeInfo = uploadOf(emptyStore("pkcs12"), "uploaded.p12");
        KeyStoreContentInfo diskContentInfo = uploadOf(emptyStore("pkcs12"), "current.p12");
        new Expectations() {{
            keystorePersistenceService.loadStore(persistenceInfo);
            result = diskContentInfo;
            securityUtil.areKeystoresIdentical((KeyStore) any, (KeyStore) any);
            result = true;
        }};

        boolean replaced = certificateService.replaceStore(storeInfo, persistenceInfo, true);

        assertFalse(replaced);
        new Verifications() {{
            keystorePersistenceService.saveStore((KeyStoreContentInfo) any, (KeystorePersistenceInfo) any);
            times = 0;
            keystorePersistenceService.saveStore((byte[]) any, (KeystorePersistenceInfo) any);
            times = 0;
            keystorePersistenceService.saveStore((KeyStore) any, (KeystorePersistenceInfo) any);
            times = 0;
            auditService.addStoreReplacedAudit(anyString);
            times = 0;
        }};
    }

    /**
     * The upload of the given store, serialized under the shared non ASCII password, so the upload
     * flow really opens it with that password and every decision under test runs after the load.
     */
    private KeyStoreContentInfo uploadOf(KeyStore source, String fileName) throws Exception {
        ByteArrayOutputStream storeBytes = new ByteArrayOutputStream();
        source.store(storeBytes, NON_ASCII_UPLOAD_PASSWORD.toCharArray());
        KeyStoreContentInfo storeInfo = new KeyStoreContentInfo();
        storeInfo.setName("domibus.truststore");
        storeInfo.setFileName(fileName);
        storeInfo.setType(source.getType());
        storeInfo.setPassword(NON_ASCII_UPLOAD_PASSWORD);
        storeInfo.setContent(storeBytes.toByteArray());
        return storeInfo;
    }

    private static KeyStore emptyStore(String storeType) throws Exception {
        KeyStore store = KeyStore.getInstance(storeType);
        store.load(null, null);
        return store;
    }

    private static KeyStore storeWithCertificate(String alias) throws Exception {
        KeyStore store = emptyStore("jks");
        store.setCertificateEntry(alias, HarmonyCertificateGenerator.selfSignedCertificate(
                HarmonyCertificateGenerator.CertificateProfile.AS4_SIGNING,
                HarmonyCertificateGenerator.generateKeyPair(), "CN=" + alias, null));
        return store;
    }

    /** The key is protected by the store's own password, as the copy expects to open it. */
    private static KeyStore storeWithKey(String alias, KeyPair pair) throws Exception {
        KeyStore store = emptyStore("jks");
        X509Certificate certificate = HarmonyCertificateGenerator.selfSignedCertificate(
                HarmonyCertificateGenerator.CertificateProfile.AS4_SIGNING, pair, "CN=" + alias, null);
        store.setKeyEntry(alias, pair.getPrivate(), NON_ASCII_UPLOAD_PASSWORD.toCharArray(),
                new java.security.cert.Certificate[]{certificate});
        return store;
    }

    /** The destination as the persistence service writes it under the store's configured password, opened again. */
    private static KeyStore reopened(KeyStore destination) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        destination.store(bytes, DESTINATION_STORE_PASSWORD.toCharArray());
        KeyStore reopened = KeyStore.getInstance(destination.getType());
        reopened.load(new ByteArrayInputStream(bytes.toByteArray()), DESTINATION_STORE_PASSWORD.toCharArray());
        return reopened;
    }

    @Test
    public void refusesAFirstCreationChangingALockedCoordinateBeforeAnyDiskWrite(@Injectable KeyStoreContentInfo contentInfo,
                                                                                 @Injectable KeystorePersistenceInfo persistenceInfo) {
        new Expectations() {{
            persistenceInfo.exists();
            result = false;
            keystorePersistenceService.refuseWhenUploadChangesLockedProperty(contentInfo, persistenceInfo);
            result = new HarmonyPropertyLockedException("domibus.security.tls.truststore.password", "OPERATOR", "HARMONY_TLS_TRUSTSTORE_PASSWORD",
                    HarmonyPropertyLockedException.Reason.DECLARED, null);
        }};

        assertThrows(HarmonyPropertyLockedException.class, () -> certificateService.createOrReplaceStore(contentInfo, persistenceInfo));

        new Verifications() {{
            persistenceInfo.createDefault(anyString, anyString);
            times = 0;
            keystorePersistenceService.saveStore((KeyStoreContentInfo) any, (KeystorePersistenceInfo) any);
            times = 0;
            keystorePersistenceService.saveStore((byte[]) any, (KeystorePersistenceInfo) any);
            times = 0;
            keystorePersistenceService.saveStore((KeyStore) any, (KeystorePersistenceInfo) any);
            times = 0;
        }};
    }

    @Disabled
    @Test
    public void throwsExceptionWhenFailingToPersistTheCurrentTrustStore_CertificateException(@Injectable KeyStoreContentInfo storeInfo,
                                                                                             @Injectable KeystorePersistenceInfo persistenceInfo,
                                                                                             @Injectable KeyStore store) {
        new Expectations(certificateService) {{
            certificateService.getStore(persistenceInfo);
            result = store;
            certificateService.loadStore(storeInfo);
            result = new CryptoException("");
        }};

        // When
        CryptoException cryptoException = assertThrows(CryptoException.class, () -> certificateService.replaceStore(storeInfo, persistenceInfo, true));
        assertThat(cryptoException.getMessage(), containsString("Could not replace store"));

        new Verifications() {{
            auditService.addStoreReplacedAudit(anyString);
            times = 0;
        }};
    }

    @Test
    public void doesNotPersistTheTrustStoreWhenAddingCertificateThatDoesNotAlterItsContent(@Injectable CertificateEntry certificateEntry,
                                                                                           @Injectable KeyStore store,
                                                                                           @Injectable KeystorePersistenceInfo persistenceInfo) {

        List<CertificateEntry> certificates = Collections.singletonList(certificateEntry);

        new Expectations(certificateService) {{
            certificateService.getStore(persistenceInfo);
            result = store;
            certificateService.doAddCertificate(store, certificateEntry.getCertificate(), certificateEntry.getAlias(), false);
            result = false;
        }};

        certificateService.doAddCertificatesAndSave(persistenceInfo, certificates, false);

        new Verifications() {{
            keystorePersistenceService.saveStore(store, persistenceInfo);
            times = 0;
        }};

    }

    @Test
    public void overwritesTrustedCertificateWhenAddingExistingCertificateIntoTheTrustStoreWithIntentionOfOverwritingIt(@Injectable X509Certificate certificate,
                                                                                                                       @Injectable KeyStore trustStore) throws KeyStoreException {
        final String alias = "alias";

        new Expectations() {{
            trustStore.containsAlias(alias);
            result = true;

            certificate.getSerialNumber();
            result = BigInteger.valueOf(123);

            certificate.getIssuerDN().getName();
            result = "C=BE,O=eDelivery,CN=blue_gw";
        }};

        // When
        boolean result = certificateService.doAddCertificate(trustStore, certificate, alias, true);

        // Then
        Assertions.assertTrue(result, "Should have returned true when adding an existing certificate to the trust store with the intention of overwriting it");
        new Verifications() {{
            trustStore.deleteEntry(alias);
            trustStore.setCertificateEntry(alias, certificate);
        }};
    }

    @Test
    public void overwritesTrustedCertificateWhenAddingExistingCertificateIntoTheTrustStoreAndItIsIdentical(@Injectable X509Certificate certificate,
                                                                                                           @Injectable KeyStore trustStore) throws KeyStoreException {
        final String alias = "alias";

        new Expectations() {{
            trustStore.containsAlias(alias);
            result = true;

            certificate.getSerialNumber();
            result = BigInteger.valueOf(123);

            certificate.getIssuerDN().getName();
            result = "C=BE,O=eDelivery,CN=blue_gw";
        }};

        // When
        boolean result = certificateService.doAddCertificate(trustStore, certificate, alias, true);

        // Then
        Assertions.assertTrue(result, "Should have returned true when adding an existing certificate to the trust store with the intention of overwriting it");
        new Verifications() {{
            certificateHelper.containsAndIdentical((KeyStore)any, anyString, (X509Certificate) any);
            times = 0;

            trustStore.deleteEntry(alias);
            trustStore.setCertificateEntry(alias, certificate);
        }};
    }

    @Test
    public void insertsTrustedCertificateWhenAddingNonExistingCertificateIntoTheTrustStore(@Injectable X509Certificate certificate,
                                                                                           @Injectable KeyStore trustStore) throws KeyStoreException {
        final String alias = "alias";
        new Expectations() {{
            trustStore.containsAlias(alias);
            result = false;

            certificate.getSerialNumber();
            result = BigInteger.valueOf(123);

            certificate.getIssuerDN().getName();
            result = "C=BE,O=eDelivery,CN=blue_gw";
        }};

        // When
        boolean result = certificateService.doAddCertificate(trustStore, certificate, alias, true);

        // Then
        Assertions.assertTrue(result, "Should have returned true when adding a non-existing certificate to the trust store");
        new Verifications() {{
            trustStore.deleteEntry(alias);
            times = 0;
            trustStore.setCertificateEntry(alias, certificate);
        }};
    }

    @Test
    public void throwsExceptionWhenFailingToStoreTrustedCertificateIntoTheTrustStore(@Injectable X509Certificate certificate,
                                                                                     @Injectable KeyStore trustStore) throws KeyStoreException {
        new Expectations() {{
            trustStore.containsAlias("alias");
            result = false;

            trustStore.setCertificateEntry("alias", certificate);
            result = new KeyStoreException();

            certificate.getSerialNumber();
            result = BigInteger.valueOf(123);

            certificate.getIssuerDN().getName();
            result = "C=BE,O=eDelivery,CN=blue_gw";
        }};

        // When
        Assertions.assertThrows(ConfigurationException.class,
                () -> certificateService.doAddCertificate(trustStore, certificate, "alias", true));
    }

    @Test
    public void throwsExceptionWhenRemovingCertificateFromTheTrustStoreButFailingToCheckThePresenceOfItsAlias(@Injectable KeyStore trustStore) throws KeyStoreException {

        new Expectations() {{
            trustStore.containsAlias("alias");
            result = new KeyStoreException();
        }};

        // When
        CryptoException cryptoException = assertThrows(CryptoException.class, () -> certificateService.doRemoveCertificate(trustStore, "alias"));
        assertThat(cryptoException.getMessage(), containsString("Error while trying to get the alias from the store. This should never happen"));
    }

    @Test
    public void doesNothingWhenRemovingNonExistingCertificateFromTheTrustStore(@Injectable KeyStore trustStore) throws KeyStoreException {
        new Expectations() {{
            trustStore.containsAlias("alias");
            result = false;
        }};

        // When
        boolean result = certificateService.doRemoveCertificate(trustStore, "alias");

        // Then
        Assertions.assertFalse(result, "Should have returned false when removing a non-existing certificate from the trust store");
    }

    @Test
    public void removesTrustedCertificateWhenRemovingExistingCertificateFromTheTrustStore(@Injectable KeyStore trustStore) throws KeyStoreException {
        new Expectations() {{
            trustStore.containsAlias("alias");
            result = true;
        }};

        // When
        boolean result = certificateService.doRemoveCertificate(trustStore, "alias");

        // Then
        Assertions.assertTrue(result, "Should have returned true when removing an existing certificate from the trust store");
        new Verifications() {{
            trustStore.deleteEntry("alias");
        }};
    }

    @Test
    public void throwsExceptionWhenAddingCertificateIntoTheTrustStoreButFailingToCheckThePresenceOfItsAlias(@Injectable X509Certificate certificate,
                                                                                                            @Injectable KeyStore trustStore) throws KeyStoreException {
        new Expectations() {{
            trustStore.containsAlias("alias");
            result = new KeyStoreException();
        }};

        // When
        CryptoException cryptoException = assertThrows(CryptoException.class,
                () -> certificateService.doAddCertificate(trustStore, certificate, "alias", true));
        assertThat(cryptoException.getMessage(), containsString("Error while trying to get the alias from the store. This should never happen"));
    }

    @Test
    public void returnsFalseWhenAddingExistingCertificateIntoTheTrustStoreWithoutIntentionOfOverwritingIt(@Injectable X509Certificate certificate,
                                                                                                          @Injectable KeyStore trustStore) throws KeyStoreException {
        new Expectations() {{
            trustStore.containsAlias("alias");
            result = true;
        }};

        // When
        boolean result = certificateService.doAddCertificate(trustStore, certificate, "alias", false);

        // Then
        Assertions.assertFalse(result, "Should have returned false when adding an existing certificate to the trust store without the intention of overwriting it");
    }


    @Test
    public void loadTrustStoreFromContent(@Injectable KeyStore keystore)
            throws KeyStoreException, CertificateException, IOException, NoSuchAlgorithmException {
        KeyStoreContentInfo storeInfo = new KeyStoreContentInfo(certificateHelper);
        storeInfo.setContent("content".getBytes());
        new Expectations(certificateService) {{
            certificateHelper.getNewKeystore(anyString);
            result = new IOException();
        }};

        // When
        CryptoException cryptoException = assertThrows(CryptoException.class, () -> certificateService.loadStore(storeInfo));
        assertThat(cryptoException.getMessage(), containsString("[DOM_001]:Could not load store named"));
    }

    @Test
    void loadStore_throwsExceptionWhenNoKeystoreContentInformationAvailable() {
        Assertions.assertThrows(NoKeyStoreContentInformationException.class, () -> certificateService.loadStore(null));
    }

    @Test
    public void doAddCertificates(@Injectable KeyStore store, @Injectable KeystorePersistenceInfo persistenceInfo,
                                  @Injectable CertificateEntry cert1, @Injectable CertificateEntry cert2) {
        List<CertificateEntry> certificates = Arrays.asList(cert1, cert2);
        boolean overwrite = true;

        new Expectations(certificateService) {{
            certificateService.getStore(persistenceInfo);
            result = store;
            certificateService.doAddCertificate(store, (X509Certificate) any, anyString, overwrite);
            result = true;
            keystorePersistenceService.saveStore(store, persistenceInfo);
        }};

        boolean added = certificateService.doAddCertificatesAndSave(persistenceInfo, certificates, overwrite);

        assertTrue(added);
        new Verifications() {{
            keystorePersistenceService.saveStore(store, persistenceInfo);
        }};
    }

    @Test
    public void doAddCertificatesNotAdded(@Injectable KeyStore store, @Injectable KeystorePersistenceInfo persistenceInfo,
                                          @Injectable CertificateEntry cert1, @Injectable CertificateEntry cert2) {
        List<CertificateEntry> certificates = Arrays.asList(cert1, cert2);
        boolean overwrite = true;

        new Expectations(certificateService) {{
            certificateService.getStore(persistenceInfo);
            result = store;
            certificateService.doAddCertificate(store, (X509Certificate) any, anyString, overwrite);
            result = false;
        }};

        boolean added = certificateService.doAddCertificatesAndSave(persistenceInfo, certificates, overwrite);

        assertFalse(added);
        new Verifications() {{
            keystorePersistenceService.saveStore(store, persistenceInfo);
            times = 0;
        }};
    }

    @Test
    public void doRemoveCertificates(@Injectable KeyStore store, @Injectable KeystorePersistenceInfo persistenceInfo) {
        final String alias1 = "alias1";
        final String alias2 = "alias2";
        List<String> certificates = Arrays.asList(alias1, alias2);

        new Expectations(certificateService) {{
            certificateService.getStore(persistenceInfo);
            result = store;
            certificateService.doRemoveCertificate(store, anyString);
            result = true;
            keystorePersistenceService.saveStore(store, persistenceInfo);
        }};

        boolean removed = certificateService.doRemoveCertificatesAndPersist(persistenceInfo, certificates);

        assertTrue(removed);
        new Verifications() {{
            keystorePersistenceService.saveStore(store, persistenceInfo);
        }};
    }

    @Test
    public void doRemoveCertificatesNotRemoved(@Injectable KeyStore store, @Injectable KeystorePersistenceInfo persistenceInfo) {

        final String alias1 = "alias1";
        final String alias2 = "alias2";
        List<String> certificates = Arrays.asList(alias1, alias2);

        new Expectations(certificateService) {{
            certificateService.getStore(persistenceInfo);
            result = store;
            certificateService.doRemoveCertificate(store, anyString);
            result = false;
        }};

        boolean removed = certificateService.doRemoveCertificatesAndPersist(persistenceInfo, certificates);

        assertFalse(removed);
        new Verifications() {{
            keystorePersistenceService.saveStore(store, persistenceInfo);
            times = 0;
        }};
    }

    @Test
    public void testGetCertificatePolicyIdentifiers() throws Exception {
        String id1 = "1.3.6.1.4.1.7879.13.25";
        String id2 = "0.4.0.2042.1.1";
        X509Certificate certificate = pkiUtil.createCertificate(BigInteger.ONE, null, Arrays.asList(id1, id2));
        List<String> list = certificateService.getCertificatePolicyIdentifiers(certificate);

        assertEquals(2, list.size());
        assertEquals(id1, list.get(0));
        assertEquals(id2, list.get(1));
    }

    @Test
    public void testGetCertificatePolicyIdentifiersWithNoPolicyExtension() throws Exception {
        X509Certificate certificate = pkiUtil.createCertificate(BigInteger.ONE, null, null);
        List<String> list = certificateService.getCertificatePolicyIdentifiers(certificate);

        assertEquals(0, list.size());
    }

    @Test
    void testCopyStoreContent() throws Exception {
        String storePassword = "test123";

        try (InputStream inputStream = this.getClass().getClassLoader().getResourceAsStream("keystores/mixed.jks")) {
            byte[] contentBytes = inputStream.readAllBytes();
            KeyStoreContentInfo storeInfo = realCertificateHelper.createStoreContentInfo("srcStore", "mixed.jks", contentBytes, storePassword, false);
            KeyStore srcStore = certificateService.loadStore(storeInfo);

            KeyStore destStore = realCertificateHelper.getNewKeystore("JKS");
            certificateService.copyStoreContent(srcStore, destStore, storePassword, storePassword);
            Assertions.assertEquals(2, Collections.list(destStore.aliases()).size());
        }
    }

    /**
     * A domain whose migration fails reaches the caller that asked for it, and the message
     * announcing the store persisted for every domain is not emitted.
     */
    @Test
    public void saveStoresFromDBToDiskLetsAFailedMigrationReachItsCaller(@Injectable KeystorePersistenceInfo persistenceInfo,
                                                                         @Injectable Domain domain) {
        DomibusCertificateException migrationFailure =
                new DomibusCertificateException("the store could not be persisted");
        new Expectations() {{
            persistenceInfo.getName();
            result = "domibus.truststore";

            domainTaskExecutor.submit((Runnable) any, domain);
            result = migrationFailure;
        }};

        assertSame(migrationFailure, assertThrows(DomibusCertificateException.class,
                () -> certificateService.saveStoresFromDBToDisk(persistenceInfo, Collections.singletonList(domain))));
    }
}
