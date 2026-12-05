package eu.domibus.core.crypto;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.crypto.NoKeyStoreContentInformationException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.KeystorePersistenceInfo;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.certificate.HarmonyStoreMutationCoordinator;
import eu.domibus.core.certificate.provision.HarmonyCertificateGenerator;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.util.TLSMshTrustManager;
import mockit.Delegate;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.apache.cxf.configuration.security.KeyStoreType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.security.KeyStore;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
@ExtendWith(JMockitExtension.class)
class TLSMshCertificateManagerImplTest {

    @Tested
    TLSMshCertificateManagerImpl tlsMshCertificateManager;

    @Injectable
    private CertificateService certificateService;

    @Injectable
    DomibusLocalCacheService domibusLocalCacheService;

    @Injectable
    DomainContextProvider domainContextProvider;

    @Injectable
    private SignalService signalService;

    @Injectable
    private DomibusConfigurationService domibusConfigurationService;

    @Injectable
    DomainService domainService;

    @Injectable
    CertificateHelper certificateHelper;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    DomibusRawPropertyProvider domibusRawPropertyProvider;

    @Injectable
    TLSMshCertificateManagerHelper tlsMshCertificateManagerHelper;

    @Injectable
    TLSMshTrustManager tlsMshTrustManager;

    @Injectable
    TLSMshTrustStorePersistenceInfoImpl tlsMshTruststorePersistenceInfo;

    @Injectable
    TLSMshKeyStorePersistenceInfoImpl tlsMshKeystorePersistenceInfo;

    @Injectable
    HarmonyStoreMutationCoordinator storeMutationCoordinator;

    @Test
    void aTlsPrivateKeyPasswordOfSpacesDoesNotFallBackToTheStorePassword() throws Exception {
        var keyPair = HarmonyCertificateGenerator.generateKeyPair();
        var certificate = HarmonyCertificateGenerator.selfSignedCertificate(
                HarmonyCertificateGenerator.CertificateProfile.TLS_ENDPOINT,
                keyPair, "CN=localhost", "DNS:localhost");
        var store = KeyStore.getInstance("JKS");
        store.load(null, null);
        store.setKeyEntry("key", keyPair.getPrivate(), "   ".toCharArray(), new Certificate[]{certificate});
        new Expectations() {{
            tlsMshKeystorePersistenceInfo.getFileLocation();
            result = "configured.jks";
            certificateService.getStore(tlsMshKeystorePersistenceInfo);
            result = store;
            tlsMshKeystorePersistenceInfo.getKeyEntryPassword();
            result = "   ";
        }};
        var parameters = tlsMshCertificateManager.getTlsClientParameters("default");
        Assertions.assertNotNull(parameters.getKeyManagers()[0]);
        new Verifications() {{
            tlsMshKeystorePersistenceInfo.getPassword();
            times = 0;
        }};
    }

    /**
     * The platform's store boundary, doubled so that it runs what it is given. Every mutating case
     * below therefore also pins that the operation enters it: an operation that skipped the
     * boundary would never run, and the assertions on the work itself would go red.
     */
    private static Delegate<Void> theBoundaryRunningItsOperation() {
        return new Delegate<Void>() {
            void run(Runnable operation) {
                operation.run();
            }
        };
    }

    private static <T> Delegate<T> theBoundaryAnsweringItsOperation() {
        return new Delegate<T>() {
            T execute(Supplier<T> operation) {
                return operation.get();
            }
        };
    }

    @Test
    void replaceTrustStore(@Injectable KeystorePersistenceInfo persistenceInfo,
                                  @Injectable KeyStoreContentInfo contentInfo) {
        new Expectations() {{
            storeMutationCoordinator.run((Runnable) any);
            result = theBoundaryRunningItsOperation();

            certificateService.createOrReplaceStore(contentInfo, (KeystorePersistenceInfo) any);
        }};

        tlsMshCertificateManager.replaceTrustStore(contentInfo);

        new Verifications() {{
            tlsMshCertificateManager.resetTLSTruststore();
        }};
    }

    @Test
    void getTrustStoreEntries(@Injectable KeystorePersistenceInfo persistenceInfo) {
        List<Object> entries = new ArrayList<>();

        new Expectations(tlsMshCertificateManager) {{
            tlsMshCertificateManager.getPersistenceInfo();
            result = persistenceInfo;
            certificateService.getStoreEntries(persistenceInfo);
            result = entries;
        }};

        List<TrustStoreEntry> result = tlsMshCertificateManager.getTrustStoreEntries();

        assertEquals(entries, result);
        new Verifications() {{
            certificateService.getStoreEntries(persistenceInfo);
        }};
    }

    @Test
    void getTrustStoreEntries_throwsExceptionForMissingTrustStore(@Injectable KeystorePersistenceInfo persistenceInfo) {
        new Expectations(tlsMshCertificateManager) {{
            tlsMshCertificateManager.getPersistenceInfo();
            result = persistenceInfo;

            certificateService.getStoreEntries(persistenceInfo);
            result = new NoKeyStoreContentInformationException("");
        }};

        assertEquals(new ArrayList<>(), tlsMshCertificateManager.getTrustStoreEntries());
    }

    @Test
    void addCertificate(@Injectable KeyStoreType trustStore, @Injectable byte[] certificateData, @Injectable KeystorePersistenceInfo persistenceInfo) {
        String alias = "mockalias";

        new Expectations(tlsMshCertificateManager) {{
            storeMutationCoordinator.execute((Supplier<Boolean>) any);
            result = theBoundaryAnsweringItsOperation();

            tlsMshCertificateManager.getPersistenceInfo();
            result = persistenceInfo;
            certificateService.addCertificate(persistenceInfo, certificateData, alias, true);
            result = true;
        }};

        boolean result = tlsMshCertificateManager.addCertificate(certificateData, alias);

        Assertions.assertTrue(result);
        new Verifications() {{
            certificateService.addCertificate(persistenceInfo, certificateData, alias, true);
            tlsMshCertificateManager.resetTLSTruststore();
        }};
    }

    @Test
    void removeCertificate(@Injectable KeyStoreType trustStore, @Injectable KeystorePersistenceInfo persistenceInfo) {
        String alias = "mockalias";

        new Expectations(tlsMshCertificateManager) {{
            storeMutationCoordinator.execute((Supplier<Boolean>) any);
            result = theBoundaryAnsweringItsOperation();

            tlsMshCertificateManager.getPersistenceInfo();
            result = persistenceInfo;
            certificateService.removeCertificate(persistenceInfo, alias);
            result = true;
        }};

        boolean result = tlsMshCertificateManager.removeCertificate(alias);

        Assertions.assertTrue(result);
        new Verifications() {{
            certificateService.removeCertificate(persistenceInfo, alias);
            tlsMshCertificateManager.resetTLSTruststore();
        }};
    }


    @Test
    void resetCacheTLSTruststore(@Injectable Domain domain) {
        new Expectations(tlsMshCertificateManager) {{
            domainContextProvider.getCurrentDomain();
            result = domain;
        }};

        tlsMshCertificateManager.resetTLSTruststore();

        new Verifications() {{
            signalService.signalTLSTrustStoreUpdate(domain);
        }};
    }
}
