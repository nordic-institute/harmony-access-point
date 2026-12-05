package eu.domibus.core.certificate;

import com.google.common.collect.Lists;
import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.crypto.NoKeyStoreContentInformationException;
import eu.domibus.api.crypto.SameResourceCryptoException;
import eu.domibus.api.exceptions.RequestValidationException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.pki.*;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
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
import eu.domibus.core.certificate.revocation.CertificateRevocationCheckService;
import eu.domibus.core.certificate.revocation.DomibusCertificateRevocationCheckException;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.rest.validators.FieldBlacklistValidator;
import eu.domibus.core.util.SecurityUtilImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.output.ByteArrayOutputStream;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.ASN1OctetString;
import org.bouncycastle.asn1.x509.CertificatePolicies;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.PolicyInformation;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.openssl.jcajce.JcaMiscPEMGenerator;
import org.bouncycastle.util.io.pem.PemObject;
import org.bouncycastle.util.io.pem.PemObjectGenerator;
import org.bouncycastle.util.io.pem.PemReader;
import org.bouncycastle.util.io.pem.PemWriter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.naming.InvalidNameException;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import jakarta.validation.ValidationException;
import jakarta.xml.bind.DatatypeConverter;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CERTIFICATE_REVOCATION_OFFSET;
import static eu.domibus.logging.DomibusMessageCode.SEC_CERTIFICATE_SOON_REVOKED;
import static eu.domibus.logging.DomibusMessageCode.SEC_DOMIBUS_CERTIFICATE_REVOKED;

/**
 * @author Cosmin Baciu
 * @author Ion Perpegel
 * @since 3.2
 */
@Service
public class CertificateServiceImpl implements CertificateService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CertificateServiceImpl.class);

    public static final String REVOCATION_TRIGGER_OFFSET_PROPERTY = DOMIBUS_CERTIFICATE_REVOCATION_OFFSET;

    private final CertificateRevocationCheckService certificateRevocationCheckService;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final CertificateDao certificateDao;

    private final EventService eventService;

    private final CertificateHelper certificateHelper;

    private final KeystorePersistenceService keystorePersistenceService;

    protected final DomibusTaskExecutor domainTaskExecutor;

    private final PasswordDecryptionService passwordDecryptionService;

    private final DomainContextProvider domainContextProvider;

    private final AlertConfigurationService alertConfigurationService;

    protected final AuditService auditService;

    private final SecurityUtilImpl securityUtil;

    private final FieldBlacklistValidator fieldBlacklistValidator;

    private final DomibusStringUtil domibusStringUtil1;

    private final HarmonyStoreMutationCoordinator storeMutationCoordinator;

    public CertificateServiceImpl(CertificateRevocationCheckService certificateRevocationCheckService,
                                  DomibusPropertyProvider domibusPropertyProvider,
                                  CertificateDao certificateDao,
                                  EventService eventService,
                                  CertificateHelper certificateHelper,
                                  KeystorePersistenceService keystorePersistenceService,
                                  DomibusTaskExecutor domainTaskExecutor,
                                  PasswordDecryptionService passwordDecryptionService,
                                  DomainContextProvider domainContextProvider,
                                  SecurityUtilImpl securityUtil,
                                  AlertConfigurationService alertConfigurationService,
                                  AuditService auditService,
                                  FieldBlacklistValidator fieldBlacklistValidator,
                                  DomibusStringUtil domibusStringUtil1,
                                  HarmonyStoreMutationCoordinator storeMutationCoordinator) {
        this.certificateRevocationCheckService = certificateRevocationCheckService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.certificateDao = certificateDao;
        this.eventService = eventService;
        this.certificateHelper = certificateHelper;
        this.keystorePersistenceService = keystorePersistenceService;
        this.domainTaskExecutor = domainTaskExecutor;
        this.passwordDecryptionService = passwordDecryptionService;
        this.domainContextProvider = domainContextProvider;
        this.alertConfigurationService = alertConfigurationService;
        this.auditService = auditService;
        this.securityUtil = securityUtil;
        this.fieldBlacklistValidator = fieldBlacklistValidator;
        this.domibusStringUtil1 = domibusStringUtil1;
        this.storeMutationCoordinator = storeMutationCoordinator;
        fieldBlacklistValidator.init();
    }

    @Override
    public boolean isCertificateChainValid(List<? extends java.security.cert.Certificate> certificateChain) {
        for (java.security.cert.Certificate certificate : certificateChain) {
            boolean certificateValid = isCertificateValid((X509Certificate) certificate);
            if (!certificateValid) {
                LOG.warn("Sender certificate not valid [{}]", certificate);
                return false;
            }
            LOG.debug("Sender certificate valid [{}]", certificate);
        }
        return true;
    }

    @Override
    public boolean isCertificateChainValid(KeyStore keyStore, String alias) throws DomibusCertificateException {
        X509Certificate[] certificateChain = null;
        try {
            certificateChain = getCertificateChain(keyStore, alias);
        } catch (KeyStoreException e) {
            throw new DomibusCertificateException("Error getting the certificate chain from the store for [" + alias + "]", e);
        }
        if (certificateChain == null || certificateChain.length == 0 || certificateChain[0] == null) {
            throw new DomibusCertificateException("Could not find alias in the store [" + alias + "]");
        }

        for (X509Certificate certificate : certificateChain) {
            boolean certificateValid = isCertificateValid(certificate);
            if (!certificateValid) {
                return false;
            }
        }

        return true;
    }

    @Override
    public boolean isCertificateValid(X509Certificate cert) throws DomibusCertificateException {
        boolean isValid = checkValidity(cert);
        if (!isValid) {
            LOG.warn("Certificate is not valid:[{}] ", cert);
            return false;
        }
        return certificateRevocationCheckService.isCertificateValid(cert);
    }

    @Override
    public String extractCommonName(final X509Certificate certificate) throws InvalidNameException {

        final String dn = certificate.getSubjectDN().getName();
        LOG.debug("DN is:[{}]", dn);
        final LdapName ln = new LdapName(dn);
        for (final Rdn rdn : ln.getRdns()) {
            if (StringUtils.equalsIgnoreCase(rdn.getType(), "CN")) {
                LOG.debug("CN is: " + rdn.getValue());
                return rdn.getValue().toString();
            }
        }
        throw new IllegalArgumentException("The certificate does not contain a common name (CN): " + certificate.getSubjectDN().getName());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveCertificateAndLogRevocation(final KeyStore trustStore, final KeyStore keyStore, BooleanSupplier shouldStop) {
        saveCertificateData(trustStore, keyStore, shouldStop);
        logCertificateRevocationWarning(shouldStop);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void sendCertificateAlerts(BooleanSupplier shouldStop) {
        sendCertificateImminentExpirationAlerts(shouldStop);
        sendCertificateExpiredAlerts(shouldStop);
    }

    @Override
    public X509Certificate loadCertificate(String content) {
        if (StringUtils.isEmpty(content)) {
            throw new DomibusCertificateException("Certificate content cannot be null.");
        }

        return loadCertificate(content.getBytes(StandardCharsets.UTF_8), isPemFormat(content));
    }

    @Override
    public X509Certificate loadCertificate(byte[] content) {
        return loadCertificate(content, true);
    }

    protected X509Certificate loadCertificate(byte[] content, boolean isPemFormat) {
        if (ArrayUtils.isEmpty(content)) {
            throw new DomibusCertificateException("Certificate content cannot be null.");
        }

        CertificateFactory certFactory;
        X509Certificate cert;
        try {
            certFactory = CertificateFactory.getInstance("X.509");
        } catch (CertificateException e) {
            throw new DomibusCertificateException("Could not initialize certificate factory", e);
        }

        try (InputStream contentStream = new ByteArrayInputStream(content)) {
            InputStream resultStream = contentStream;
            if (!isPemFormat) {
                resultStream = Base64.getMimeDecoder().wrap(contentStream);
            }
            cert = (X509Certificate) certFactory.generateCertificate(resultStream);
        } catch (IOException | CertificateException e) {
            throw new DomibusCertificateException("Could not generate certificate", e);
        }
        return cert;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String serializeCertificateChainIntoPemFormat(List<? extends java.security.cert.Certificate> certificates) {
        StringWriter sw = new StringWriter();
        for (java.security.cert.Certificate certificate : certificates) {
            try (PemWriter pw = new PemWriter(sw)) {
                PemObjectGenerator gen = new JcaMiscPEMGenerator(certificate);
                pw.writeObject(gen);
            } catch (IOException e) {
                throw new DomibusCertificateException(String.format("Error while serializing certificates:[%s]", certificate.getType()), e);
            }
        }
        final String certificateChainValue = sw.toString();
        LOG.debug("Serialized certificates:[{}]", certificateChainValue);
        return certificateChainValue;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public X509Certificate[] getCertificatesWithProvider(X509Certificate[] certificates, String provider) {
        List<java.security.cert.Certificate> serCerts = Arrays.asList(certificates);
        LOG.debug("Reloading certificates with [{}]", provider);
        return deserializeCertificateChainFromPemFormat(serializeCertificateChainIntoPemFormat(serCerts), provider).toArray(new X509Certificate[]{});
    }


    /**
     * {@inheritDoc}
     */
    @Override
    public List<X509Certificate> deserializeCertificateChainFromPemFormat(String chain, String provider) {
        List<X509Certificate> certificates = new ArrayList<>();
        try (PemReader reader = new PemReader(new StringReader(chain))) {
            CertificateFactory cf;
            PemObject pemObject;
            if (provider == null) {
                LOG.debug("Loading Certificate factory with default provider");
                cf = CertificateFactory.getInstance("X509");
            } else {
                LOG.debug("Loading Certificate factory with provider:[{}]", provider);
                cf = CertificateFactory.getInstance("X509", provider);
            }
            while ((pemObject = reader.readPemObject()) != null) {
                if (pemObject.getType().equals("CERTIFICATE")) {
                    java.security.cert.Certificate c = cf.generateCertificate(new ByteArrayInputStream(pemObject.getContent()));
                    final X509Certificate certificate = (X509Certificate) c;
                    LOG.debug("Deserialized certificate:[{}]", certificate.getSubjectDN());
                    certificates.add(certificate);
                } else {
                    throw new DomibusCertificateException("Unknown type " + pemObject.getType());
                }
            }

        } catch (IOException | CertificateException | NoSuchProviderException e) {
            throw new DomibusCertificateException("Error while instantiating certificates from pem", e);
        }
        return certificates;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public java.security.cert.Certificate extractLeafCertificateFromChain(List<? extends java.security.cert.Certificate> certificates) {
        if (LOG.isTraceEnabled()) {
            LOG.trace("Extracting leaf certificate from chain");
            for (java.security.cert.Certificate certificate : certificates) {
                LOG.trace("Certificate:[{}]", certificate);
            }
        }
        Set<String> issuerSet = new HashSet<>();
        Map<String, X509Certificate> subjectMap = new HashMap<>();
        for (java.security.cert.Certificate certificate : certificates) {
            X509Certificate x509Certificate = (X509Certificate) certificate;
            final String subjectName = x509Certificate.getSubjectDN().getName();
            subjectMap.put(subjectName, x509Certificate);
            final String issuerName = x509Certificate.getIssuerDN().getName();
            issuerSet.add(issuerName);
            LOG.debug("Certificate subject:[{}] issuer:[{}]", subjectName, issuerName);
        }

        final Set<String> allSubject = subjectMap.keySet();
        //There should always be one more subject more than issuers. Indeed the root CA has the same value as issuer and subject.
        allSubject.removeAll(issuerSet);
        //the unique entry in the set is the leaf.
        if (allSubject.size() == 1) {
            final String leafSubjet = allSubject.iterator().next();
            LOG.debug("Not an issuer:[{}]", leafSubjet);
            return subjectMap.get(leafSubjet);
        }
        if (certificates.size() == 1) {
            LOG.trace("In case of unique self-signed certificate, the issuer and the subject are the same: returning it.");
            return certificates.get(0);
        }
        LOG.error("Certificate exchange type is X_509_PKIPATHV_1 but no leaf certificate has been found");
        return null;
    }

    @Override
    public TrustStoreEntry convertCertificateContent(String certificateContent) {
        X509Certificate cert = loadCertificate(certificateContent);
        return createTrustStoreEntry(null, cert);
    }

    @Override
    public TrustStoreEntry createTrustStoreEntry(X509Certificate cert, String alias) {
        LOG.debug("Create TrustStore Entry for [{}] = [{}] ", alias, cert);
        return createTrustStoreEntry(alias, cert);
    }

    public boolean replaceStore(KeyStoreContentInfo storeInfo, KeystorePersistenceInfo persistenceInfo, boolean checkEqual) {
        if (storeInfo.isReadOnly()) {
            LOG.warn("Will skip replacing the KeyStore because it is read-only");
            return false;
        }

        if (StringUtils.isEmpty(storeInfo.getType())) {
            storeInfo.setType(certificateHelper.getStoreType(storeInfo.getFileName()));
        }
        String storeName = persistenceInfo.getName();
        try {
            KeyStore uploadedStore = loadStore(storeInfo);
            if (checkEqual && storesAreEqual(persistenceInfo, storeName, uploadedStore)) {
                return false;
            }
            validateAliases(uploadedStore);
            if (sameProperties(storeInfo, persistenceInfo)) {
                LOG.info("New and current stores have the same type and password, so persisting it with these values.");
                requirePrintableAsciiDestinationPassword(storeInfo.getPassword());
                keystorePersistenceService.saveStore(storeInfo.getContent(), persistenceInfo);
            } else if (storeInfo.isAllowChangingDiskStoreProps()) {
                LOG.info("New and current stores have different type and/or password and isAllowChangingDiskStoreProps is true, so persisting it with new properties.");
                requirePrintableAsciiDestinationPassword(storeInfo.getPassword());
                keystorePersistenceService.saveStore(storeInfo, persistenceInfo);
            } else {
                // we need to copy the certificates to a store with the same props as the ones on disk store
                LOG.info("New and current stores have different type and/or password and isAllowChangingDiskStoreProps is false, so persisting it with the old properties.");
                //get the existing store type
                String storeType = persistenceInfo.getType();

                //if it's blank it means it is the first time the store is persisted(the user didn't configure it yet in domibus.properties and it uploads the store via the UI)
                if (StringUtils.isBlank(storeType)) {
                    storeType = storeInfo.getType();
                }
                KeyStore destStore = certificateHelper.getNewKeystore(storeType);

                //get the existing key password for the store
                String keyEntryPassword = persistenceInfo.getKeyEntryPassword();
                // An empty password means no key password was configured before this first upload.
                if (StringUtils.isEmpty(keyEntryPassword)) {
                    keyEntryPassword = storeInfo.getPassword();
                    if (holdsKeyEntry(uploadedStore)) {
                        requirePrintableAsciiDestinationPassword(keyEntryPassword);
                    }
                }

                copyStoreContent(uploadedStore, destStore, storeInfo.getPassword(), keyEntryPassword);
                keystorePersistenceService.saveStore(destStore, persistenceInfo);
            }
            LOG.info("Store [{}] successfully replaced with entries [{}].", storeName, getStoreEntries(uploadedStore));

            auditService.addStoreReplacedAudit(storeName);
            return true;
        } catch (HarmonyPropertyLockedException | RequestValidationException | HarmonyImmutableDeliveryException refusal) {
            // Boundary refusals cross unchanged so their callers retain the structured fields
            // and remediation text instead of receiving a wrapped crypto failure.
            throw refusal;
        } catch (Exception exc) {
            throw new CryptoException("Could not replace store " + storeName, exc);
        }
    }

    @Override
    public void createOrReplaceStore(KeyStoreContentInfo contentInfo, KeystorePersistenceInfo keystorePersistenceInfo) {
        String storeName = contentInfo.getName();
        String storeFileName = contentInfo.getFileName();
        boolean replaced;
        try {
            KeystorePersistenceInfo tempKeystorePersistenceInfo = keystorePersistenceInfo;
            final boolean truststoreExists = keystorePersistenceInfo.exists();
            if (!truststoreExists) {
                // the surrogate info below mirrors the upload, so the check must run against the
                // real one or a first creation would write disk before refusing: the surrogate
                // does not know the locked coordinates
                keystorePersistenceService.refuseWhenUploadChangesLockedProperty(contentInfo, keystorePersistenceInfo);
                tempKeystorePersistenceInfo = keystorePersistenceInfo.createDefault(storeFileName, contentInfo.getPassword());
            }

            replaced = replaceStore(contentInfo, tempKeystorePersistenceInfo, true);

            if (!truststoreExists) {
                //set Domibus properties
                // mirror of the persistence flow's equality guards: an unchanged coordinate is
                // never written back, so a creation whose value agrees with an environment-fed
                // property does not touch that property
                if (!StringUtils.equals(keystorePersistenceInfo.getFileLocation(), tempKeystorePersistenceInfo.getFileLocation())) {
                    keystorePersistenceInfo.updateFileLocation(tempKeystorePersistenceInfo.getFileLocation());
                }
                if (!StringUtils.equals(keystorePersistenceInfo.getType(), contentInfo.getType())) {
                    keystorePersistenceInfo.updateType(contentInfo.getType());
                }
                if (!StringUtils.equals(keystorePersistenceInfo.getPassword(), contentInfo.getPassword())) {
                    keystorePersistenceInfo.updatePassword(contentInfo.getPassword());
                }
            }
        } catch (CryptoException ex) {
            throw new CryptoException(String.format("Error while replacing the store [%s] with content of the file named [%s].", storeName, storeFileName), ex);
        }
        if (!replaced) {
            throw new SameResourceCryptoException(storeName, storeFileName,
                    String.format("Current store [%s] was not replaced with the content of the file [%s] because they are identical.",
                            storeName, storeFileName));
        }
    }

    @Override
    public KeyStore getStore(KeystorePersistenceInfo keystorePersistenceInfo) {
        KeyStoreContentInfo keyStoreInfo = getStoreContent(keystorePersistenceInfo);
        return loadStore(keyStoreInfo);
    }

    @Override
    public List<TrustStoreEntry> getStoreEntries(KeystorePersistenceInfo keystorePersistenceInfo) {
        KeyStoreContentInfo storeInfo = keystorePersistenceService.loadStore(keystorePersistenceInfo);
        KeyStore store = loadStore(storeInfo);

        return getStoreEntries(store);
    }

    @Override
    public boolean addCertificate(KeystorePersistenceInfo persistenceInfo, byte[] certificateContent, String alias, boolean overwrite) {
        X509Certificate certificate = loadCertificate(certificateContent);
        List<CertificateEntry> certificates = Arrays.asList(new CertificateEntry(alias, certificate));

        return doAddCertificatesAndSave(persistenceInfo, certificates, overwrite);
    }

    @Override
    public boolean addCertificates(KeystorePersistenceInfo persistenceInfo, List<CertificateEntry> certificates, boolean overwrite) {
        return doAddCertificatesAndSave(persistenceInfo, certificates, overwrite);
    }

    @Override
    public boolean addCertificates(KeyStore keyStore, List<CertificateEntry> certificates, boolean overwrite) {
        return doAddCertificates(keyStore, certificates, overwrite) > 0;
    }

    @Override
    public boolean removeCertificate(KeystorePersistenceInfo persistenceInfo, String alias) {
        List<String> aliases = Arrays.asList(alias);
        return doRemoveCertificatesAndPersist(persistenceInfo, aliases);
    }

    @Override
    public boolean removeCertificates(KeystorePersistenceInfo persistenceInfo, List<String> aliases) {
        return doRemoveCertificatesAndPersist(persistenceInfo, aliases);
    }

    @Override
    public boolean removeCertificates(KeyStore keyStore, List<String> aliases) {
        return doRemoveCertificates(keyStore, aliases) > 0;
    }

    @Override
    public KeyStoreContentInfo getStoreContent(KeystorePersistenceInfo keystorePersistenceInfo) {
        return keystorePersistenceService.loadStore(keystorePersistenceInfo);
    }

    @Override
    public KeyStoreContentInfo getStoreContent(KeyStore store, String storeName, String password) {
        try (ByteArrayOutputStream byteStream = new ByteArrayOutputStream()) {
            String decryptedPassword = decrypt(storeName, password);
            store.store(byteStream, decryptedPassword.toCharArray());
            byte[] content = byteStream.toByteArray();

            return certificateHelper.createStoreContentInfo(storeName, content, store.getType(), decryptedPassword);
        } catch (Exception e) {
            throw new CryptoException("Could not get content of store:" + storeName, e);
        }
    }

    @Override
    public List<TrustStoreEntry> getStoreEntries(final KeyStore store) {
        try {
            List<TrustStoreEntry> storeEntries = new ArrayList<>();
            final Enumeration<String> aliases = store.aliases();
            while (aliases.hasMoreElements()) {
                final String alias = aliases.nextElement();
                final X509Certificate certificate = (X509Certificate) store.getCertificate(alias);
                TrustStoreEntry storeEntry = createTrustStoreEntry(alias, certificate);
                if (storeEntry != null) {
                    Integer certificateExpiryAlertDays = domibusPropertyProvider.getIntegerProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_ALERT_CERT_IMMINENT_EXPIRATION_DELAY_DAYS);
                    storeEntry.setCertificateExpiryAlertDays(certificateExpiryAlertDays);
                    storeEntries.add(storeEntry);
                } else {
                    LOG.debug("The alias:[{}] does not exist or does not contain a certificate.", alias);
                }
            }

            return storeEntries;
        } catch (KeyStoreException ex) {
            LOG.warn("Could not extract entries from the store", ex);
            return Lists.newArrayList();
        }
    }

    /**
     * The domain is selected first, because the lock row the arbitration takes lives in that
     * domain's database, and the whole migration of that domain then runs inside the platform's
     * store boundary. A domain that fails stops this loop and reaches the caller: reporting the
     * store persisted for all domains after warning that one of them was not would be a completion
     * message for work that did not happen.
     */
    @Override
    public void saveStoresFromDBToDisk(KeystorePersistenceInfo keystorePersistenceInfo, List<Domain> domains) {
        String name = keystorePersistenceInfo.getName();
        LOG.info("Persisting the store [{}] for all domains if not yet exists.", name);
        for (Domain domain : domains) {
            domainTaskExecutor.submit(
                    () -> storeMutationCoordinator.run(
                            () -> keystorePersistenceService.saveStoreFromDBToDisk(keystorePersistenceInfo)),
                    domain);
        }
        LOG.info("Finished persisting the store [{}] for all domains.", name);
    }

    @Override
    public boolean isStoreChangedOnDisk(KeyStore store, KeystorePersistenceInfo persistenceInfo) {
        if (!persistenceInfo.isDownloadable()) {
            LOG.debug("This type of keystore can't be stored on disk - skipping check if it changed on disk");
            return false;
        }
        String storeName = persistenceInfo.getName();

        KeyStore storeOnDisk = getStore(persistenceInfo);

        boolean different = !securityUtil.areKeystoresIdentical(store, storeOnDisk);
        if (different) {
            LOG.info("The store [{}] on disk has different content than the persisted one.", storeName);
        } else {
            LOG.debug("The store [{}] on disk has the same content as the persisted one.", storeName);
        }
        return different;
    }

    @Override
    public KeyStore loadStore(KeyStoreContentInfo storeInfo) {
        if (storeInfo == null) {
            throw new NoKeyStoreContentInformationException("Could not load a null store");
        }
        LOG.debug("Creating a new store [{}] to load content", storeInfo);
        return storeInfo.loadKeyStore();
    }

    private boolean storesAreEqual(KeystorePersistenceInfo persistenceInfo, String storeName, KeyStore uploadedStore) {
        try {
            KeyStore diskStore = getStore(persistenceInfo);
            if (securityUtil.areKeystoresIdentical(uploadedStore, diskStore)) {
                LOG.debug("Current store [{}] with entries [{}] is identical with the new one, so no replacing.", storeName, getStoreEntries(diskStore));
                return true;
            }
            LOG.info("Preparing to replace the current store [{}] having entries [{}].", storeName, getStoreEntries(diskStore));
            return false;
        } catch (Exception ex) {
            LOG.warn("Could not check if store [{}] on disk is identical to the uploaded one; replacing anyway.", storeName, ex);
            return false;
        }
    }

    private boolean sameProperties(KeyStoreContentInfo storeInfo, KeystorePersistenceInfo persistenceInfo) {
        return StringUtils.equalsIgnoreCase(storeInfo.getFileName(), FilenameUtils.getName(persistenceInfo.getFileLocation()))
                && StringUtils.equals(storeInfo.getPassword(), persistenceInfo.getPassword());
    }

    /**
     * A password that will protect destination store material must be printable ASCII, see
     * {@link HarmonyStoreFile#isPrintableAscii}: the raw upload published as the store, the upload
     * password adopted as the store password, or the upload password reused for a copied key entry.
     * A password that only opens the uploaded source is the source provider's business and is not
     * judged here. Raised after the identical-upload check and before any write, so an upload that
     * changes nothing is answered as identical and a refusal leaves the installation exactly as it
     * was. Thrown without a cause so it reaches the caller as itself through the layer that unwraps
     * to the root cause.
     */
    private void requirePrintableAsciiDestinationPassword(String password) {
        if (HarmonyStoreFile.isPrintableAscii(password)) {
            return;
        }
        throw new RequestValidationException("This upload would use its password to protect destination store"
                + " material. Harmony requires printable ASCII for that destination password.");
    }

    /** Asks the same question the copy asks of each entry, so the answer matches what the copy will protect. */
    private boolean holdsKeyEntry(KeyStore store) throws KeyStoreException {
        for (String alias : Collections.list(store.aliases())) {
            if (store.isKeyEntry(alias)) {
                return true;
            }
        }
        return false;
    }

    protected void copyStoreContent(KeyStore srcStore, KeyStore destStore, String srcStorePassword, String destKeyEntryPassword) {
        try {
            final Enumeration<String> aliases = srcStore.aliases();
            KeyStore.ProtectionParameter srcStoreProtection = new KeyStore.PasswordProtection(srcStorePassword.toCharArray());
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                if (srcStore.isKeyEntry(alias)) {
                    KeyStore.ProtectionParameter destKeyEntryProtection = new KeyStore.PasswordProtection(destKeyEntryPassword.toCharArray());
                    KeyStore.Entry entry = srcStore.getEntry(alias, srcStoreProtection);
                    destStore.setEntry(alias, entry, destKeyEntryProtection);
                    LOG.debug("Copied key entry named [{}]", alias);
                } else {
                    final X509Certificate certificate = (X509Certificate) srcStore.getCertificate(alias);
                    destStore.setCertificateEntry(alias, certificate);
                    LOG.debug("Copied certificate [{}] named [{}]", certificate, alias);
                }
            }
        } catch (Exception e) {
            throw new DomibusCertificateException("Error while copying content from source store to destination store", e);
        }
    }

    protected boolean doAddCertificatesAndSave(KeystorePersistenceInfo persistenceInfo, List<CertificateEntry> certificates, boolean overwrite) {
        LOG.info("Adding certificates [{}] to [{}]", certificates.stream().map(certificateEntry -> certificateEntry.getAlias()).collect(Collectors.toList()), persistenceInfo.getFileLocation());
        KeyStore store = getStore(persistenceInfo);

        return doAddCertificatesAndSave(store, persistenceInfo, certificates, overwrite);
    }

    private boolean doAddCertificatesAndSave(KeyStore store, KeystorePersistenceInfo persistenceInfo, List<CertificateEntry> certificates, boolean overwrite) {
        int addedNr = doAddCertificates(store, certificates, overwrite);
        if (addedNr > 0) {
            LOG.debug("Added [{}] certificates so persisting the store.", addedNr);
            keystorePersistenceService.saveStore(store, persistenceInfo);
            auditService.addCertificateAddedAudit(persistenceInfo.getName());
            return true;
        }
        LOG.debug("Added 0 certificates so exiting without persisting the store.");
        return false;
    }

    private int doAddCertificates(KeyStore store, List<CertificateEntry> certificates, boolean overwrite) {
        int addedNr = 0;
        for (CertificateEntry certificateEntry : certificates) {
            boolean added = doAddCertificate(store, certificateEntry.getCertificate(), certificateEntry.getAlias(), overwrite);
            if (added) {
                addedNr++;
            }
        }
        return addedNr;
    }

    protected boolean doRemoveCertificatesAndPersist(KeystorePersistenceInfo persistenceInfo, List<String> aliases) {
        KeyStore store = getStore(persistenceInfo);

        return doRemoveCertificatesAndPersist(store, persistenceInfo, aliases);
    }

    private boolean doRemoveCertificatesAndPersist(KeyStore store, KeystorePersistenceInfo persistenceInfo, List<String> aliases) {
        int removedNr = doRemoveCertificates(store, aliases);
        if (removedNr > 0) {
            LOG.debug("Removed [{}] certificates so persisting the store.", removedNr);
            keystorePersistenceService.saveStore(store, persistenceInfo);
            auditService.addCertificateRemovedAudit(persistenceInfo.getName());
            return true;
        }
        LOG.trace("Removed 0 certificates so exiting without persisting the store.");
        return false;
    }

    private int doRemoveCertificates(KeyStore store, List<String> aliases) {
        int removedNr = 0;
        for (String alias : aliases) {
            boolean removed = doRemoveCertificate(store, alias);
            if (removed) {
                removedNr++;
            }
        }
        return removedNr;
    }

    protected boolean doAddCertificate(KeyStore keystore, X509Certificate certificate, String alias, boolean overwrite) {
        boolean containsAlias;
        try {
            containsAlias = keystore.containsAlias(alias);
        } catch (final KeyStoreException e) {
            throw new CryptoException("Error while trying to get the alias from the store. This should never happen", e);
        }
        if (containsAlias && !overwrite) {
            LOG.info("The store already contains alias [{}] and the overwrite is false so no adding.", alias);
            return false;
        }
        if (!overwrite && certificateHelper.containsAndIdentical(keystore, alias, certificate)) {
            LOG.info("The store already contains alias [{}] and it is identical so no adding.", alias);
            return false;
        }

        try {
            checkDuplicatesCertificatesForAdd(keystore, certificate, alias);

            if (containsAlias) {
                keystore.deleteEntry(alias);
                LOG.info("Deleted certificate with alias [{}]", alias);
            }
            keystore.setCertificateEntry(alias, certificate);
            LOG.info("Added certificate with alias [{}]: [{}]", alias, certificate);
            return true;
        } catch (final KeyStoreException e) {
            throw new ConfigurationException(e);
        }
    }

    protected boolean doRemoveCertificate(KeyStore keystore, String alias) {
        boolean containsAlias;
        try {
            containsAlias = keystore.containsAlias(alias);
        } catch (final KeyStoreException e) {
            throw new CryptoException("Error while trying to get the alias from the store. This should never happen", e);
        }
        if (!containsAlias) {
            LOG.info("The store does not contain alias [{}] so no removing.", alias);
            return false;
        }
        try {
            keystore.deleteEntry(alias);
            LOG.info("Removed certificate with alias [{}]", alias);
            return true;
        } catch (final KeyStoreException e) {
            throw new ConfigurationException(e);
        }
    }

    /**
     * Create or update all keystore certificates in the db.
     *
     * @param trustStore the trust store
     * @param keyStore   the key store
     * @param shouldStop if returns true, stop saving certificate data
     */
    protected void saveCertificateData(KeyStore trustStore, KeyStore keyStore, BooleanSupplier shouldStop) {
        List<eu.domibus.core.certificate.Certificate> certificates = groupAllKeystoreCertificates(trustStore, keyStore);
        certificateDao.removeUnusedCertificates(certificates);
        for (eu.domibus.core.certificate.Certificate certificate : certificates) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Save certificate data needs to stop now.");
                break;
            }
            certificateDao.saveOrUpdate(certificate);
        }
    }

    /**
     * Load expired and soon expired certificates, add a warning of error log, and save a flag saying the system already
     * notified it for the day.
     * @param shouldStop if returns true, stop the loop
     */
    protected void logCertificateRevocationWarning(BooleanSupplier shouldStop) {
        List<eu.domibus.core.certificate.Certificate> unNotifiedSoonRevoked = certificateDao.getUnNotifiedSoonRevoked();
        for (eu.domibus.core.certificate.Certificate certificate : unNotifiedSoonRevoked) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Log certificate revocation warning needs to stop now.");
                break;
            }
            LOG.securityWarn(SEC_CERTIFICATE_SOON_REVOKED, certificate.getCertificateType(), certificate.getAlias(), certificate.getNotAfter());
            certificateDao.updateRevocation(certificate);
        }

        List<eu.domibus.core.certificate.Certificate> unNotifiedRevoked = certificateDao.getUnNotifiedRevoked();
        for (eu.domibus.core.certificate.Certificate certificate : unNotifiedRevoked) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Log certificate revocation warning needs to stop now.");
                break;
            }
            LOG.securityError(SEC_DOMIBUS_CERTIFICATE_REVOKED, certificate.getCertificateType(), certificate.getAlias(), certificate.getNotAfter());
            certificateDao.updateRevocation(certificate);
        }
    }

    /**
     * Group keystore and trustStore certificates in a list.
     *
     * @param trustStore the trust store
     * @param keyStore   the key store
     * @return a list of certificate.
     */
    protected List<eu.domibus.core.certificate.Certificate> groupAllKeystoreCertificates(KeyStore trustStore, KeyStore keyStore) {
        List<eu.domibus.core.certificate.Certificate> allCertificates = new ArrayList<>();
        allCertificates.addAll(loadAndEnrichCertificateFromKeystore(trustStore, CertificateType.PUBLIC));
        allCertificates.addAll(loadAndEnrichCertificateFromKeystore(keyStore, CertificateType.PRIVATE));
        return Collections.unmodifiableList(allCertificates);
    }

    /**
     * Load certificate from a keystore and enrich them with status and type.
     *
     * @param keyStore        the store where to retrieve the certificates.
     * @param certificateType the type of the certificate (Public/Private)
     * @return the list of certificates.
     */
    private List<eu.domibus.core.certificate.Certificate> loadAndEnrichCertificateFromKeystore(KeyStore keyStore, CertificateType certificateType) {
        List<eu.domibus.core.certificate.Certificate> certificates = new ArrayList<>();
        if (keyStore != null) {
            certificates = extractCertificateFromKeyStore(keyStore);
            for (eu.domibus.core.certificate.Certificate certificate : certificates) {
                certificate.setCertificateType(certificateType);
                CertificateStatus certificateStatus = getCertificateStatus(certificate.getNotAfter());
                certificate.setCertificateStatus(certificateStatus);
            }
        }
        return certificates;
    }

    /**
     * Process the certificate status base on its expiration date.
     *
     * @param notAfter the expiration date of the certificate.
     * @return the certificate status.
     */
    protected CertificateStatus getCertificateStatus(Date notAfter) {
        int revocationOffsetInDays = domibusPropertyProvider.getIntegerProperty(REVOCATION_TRIGGER_OFFSET_PROPERTY);
        LOG.debug("Property [{}], value [{}]", REVOCATION_TRIGGER_OFFSET_PROPERTY, revocationOffsetInDays);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime offsetDate = now.plusDays(revocationOffsetInDays);
        LocalDateTime certificateEnd = LocalDateTime.ofInstant(notAfter.toInstant(), ZoneOffset.UTC);

        LOG.debug("Current date[{}], offset date[{}], certificate end date:[{}]", now, offsetDate, certificateEnd);
        if (now.isAfter(certificateEnd)) {
            return CertificateStatus.REVOKED;
        } else if (offsetDate.isAfter(certificateEnd)) {
            return CertificateStatus.SOON_REVOKED;
        }
        return CertificateStatus.OK;
    }

    protected List<eu.domibus.core.certificate.Certificate> extractCertificateFromKeyStore(KeyStore trustStore) {
        List<eu.domibus.core.certificate.Certificate> certificates = new ArrayList<>();
        try {
            final Enumeration<String> aliases = trustStore.aliases();
            while (aliases.hasMoreElements()) {
                final String alias = aliases.nextElement();
                final X509Certificate x509Certificate = (X509Certificate) trustStore.getCertificate(alias);
                eu.domibus.core.certificate.Certificate certificate = new eu.domibus.core.certificate.Certificate();
                certificate.setAlias(alias);
                certificate.setNotAfter(x509Certificate.getNotAfter());
                certificate.setNotBefore(x509Certificate.getNotBefore());
                certificates.add(certificate);
            }
        } catch (KeyStoreException e) {
            LOG.warn(e.getMessage(), e);
        }
        return Collections.unmodifiableList(certificates);
    }

    protected void sendCertificateExpiredAlerts(BooleanSupplier shouldStop) {
        RepetitiveAlertConfiguration configuration = (RepetitiveAlertConfiguration) alertConfigurationService.getConfiguration(AlertType.CERT_EXPIRED);
        final boolean activeModule = configuration.isActive();
        LOG.debug("Certificate expired alert module activated:[{}]", activeModule);
        if (!activeModule) {
            LOG.info("Certificate Expired Module is not active; returning.");
            return;
        }
        final Integer revokedDuration = configuration.getDelay();
        final Integer revokedFrequency = configuration.getFrequency();
        Date endNotification = Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusDays(revokedDuration).toInstant());
        Date notificationDate = Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusDays(revokedFrequency).toInstant());

        LOG.debug("Searching for expired certificate with notification date smaller than:[{}] and expiration date > current date - offset[{}]->[{}]", notificationDate, revokedDuration, endNotification);
        for (Certificate certificate : certificateDao.findExpiredToNotifyAsAlert(notificationDate, endNotification)) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Send certificate expired alerts needs to stop now.");
                break;
            }
            certificate.setAlertExpiredNotificationDate(Date.from(ZonedDateTime.now(ZoneOffset.UTC).withHour(0).withMinute(0).withSecond(0).withNano(0).toInstant()));
            certificateDao.saveOrUpdate(certificate);
            final String alias = certificate.getAlias();
            eventService.enqueueCertificateExpiredEvent(alias, certificate.getNotAfter());
        }
    }

    protected boolean checkValidity(X509Certificate cert) {
        boolean result = false;
        try {
            cert.checkValidity();
            result = true;
        } catch (Exception e) {
            LOG.warn("Certificate is not valid " + cert, e);
        }

        return result;
    }

    /**
     * Send alerts for certificate imminent expiration. It does not take into account certificates which were dynamically discovered.
     * The dynamically discovered certificates are updated periodically from SMP and it doesn't make sense to send alerts for them
     * @param shouldStop if returns true, stop the loop
     */
    protected void sendCertificateImminentExpirationAlerts(BooleanSupplier shouldStop) {
        RepetitiveAlertConfiguration configuration = (RepetitiveAlertConfiguration) alertConfigurationService.getConfiguration(AlertType.CERT_IMMINENT_EXPIRATION);
        final Boolean activeModule = configuration.isActive();
        LOG.debug("Certificate Imminent expiration alert module activated:[{}]", activeModule);
        if (BooleanUtils.isNotTrue(activeModule)) {
            LOG.info("Imminent Expiration Certificate Module is not active; returning.");
            return;
        }
        final Integer imminentExpirationDelay = configuration.getDelay();
        final Integer imminentExpirationFrequency = configuration.getFrequency();

        final Date today = Date.from(ZonedDateTime.now(ZoneOffset.UTC).withHour(0).withMinute(0).withSecond(0).withNano(0).toInstant());
        final Date maxDate = Date.from(ZonedDateTime.now(ZoneOffset.UTC).plusDays(imminentExpirationDelay).toInstant());
        final Date notificationDate = Date.from(ZonedDateTime.now(ZoneOffset.UTC).minusDays(imminentExpirationFrequency).toInstant());

        LOG.debug("Searching for certificate about to expire with notification date smaller than:[{}] and expiration date between current date and current date + offset[{}]->[{}]. Dynamically discovered certificates are not taken into account",
                notificationDate, imminentExpirationDelay, maxDate);
        for (eu.domibus.core.certificate.Certificate certificate : certificateDao.findImminentExpirationToNotifyAsAlert(notificationDate, today, maxDate)) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Send certificate imminent expiration alerts needs to stop now.");
                break;
            }
            certificate.setAlertImminentNotificationDate(today);
            certificateDao.saveOrUpdate(certificate);
            final String alias = certificate.getAlias();
            eventService.enqueueImminentCertificateExpirationEvent(alias, certificate.getNotAfter());
        }
    }

    protected X509Certificate[] getCertificateChain(KeyStore trustStore, String alias) throws KeyStoreException {
        //TODO get the certificate chain manually based on the issued by info from the original certificate
        if (trustStore == null) {
            String currentDomainName = domainContextProvider.getCurrentDomain().getName();
            LOG.error("No valid trust store found in domain:[{}] to process the message.", currentDomainName);
            throw new CryptoException("No valid trust store found in domain:[" + currentDomainName + "] to process the message.");
        }
        final java.security.cert.Certificate[] certificateChain = trustStore.getCertificateChain(alias);
        if (certificateChain == null) {
            X509Certificate certificate = (X509Certificate) trustStore.getCertificate(alias);
            return new X509Certificate[]{certificate};
        }
        return Arrays.copyOf(certificateChain, certificateChain.length, X509Certificate[].class);

    }

    protected boolean isPemFormat(String content) {
        return StringUtils.startsWith(StringUtils.trim(content), "-----BEGIN CERTIFICATE-----");
    }

    private TrustStoreEntry createTrustStoreEntry(String alias, final X509Certificate certificate) {
        if (certificate == null)
            return null;
        TrustStoreEntry entry = new TrustStoreEntry(
                alias,
                certificate.getSubjectDN().getName(),
                certificate.getIssuerDN().getName(),
                certificate.getNotBefore(),
                certificate.getNotAfter());
        entry.setFingerprints(extractFingerprints(certificate));
        return entry;
    }

    @Override
    public String extractFingerprints(final X509Certificate certificate) {
        if (certificate == null) {
            LOG.debug("No fingerprint to extract because no certificate provided");
            return null;
        }

        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new DomibusCertificateException("Could not initialize MessageDigest", e);
        }
        byte[] der;
        try {
            der = certificate.getEncoded();
        } catch (CertificateEncodingException e) {
            throw new DomibusCertificateException("Could not encode certificate", e);
        }
        md.update(der);
        byte[] digest = md.digest();
        String digestHex = DatatypeConverter.printHexBinary(digest);
        return digestHex.toLowerCase();
    }

    /**
     * Extracts all Certificate Policy identifiers the "Certificate policy" extension of X.509.
     * If the certificate policy extension is unavailable, returns an empty list.
     *
     * @param cert a X509 certificate
     * @return the list of CRL urls of certificate policy identifiers
     */
    @Override
    public List<String> getCertificatePolicyIdentifiers(X509Certificate cert) {

        byte[] certPolicyExt = cert.getExtensionValue(Extension.certificatePolicies.getId());
        if (certPolicyExt == null) {
            return new ArrayList<>();
        }

        CertificatePolicies policies;
        try {
            policies = CertificatePolicies.getInstance(JcaX509ExtensionUtils.parseExtensionValue(certPolicyExt));
        } catch (IOException e) {
            throw new DomibusCertificateRevocationCheckException("Error occurred while reading certificate policy object!", e);
        }

        return Arrays.stream(policies.getPolicyInformation())
                .map(PolicyInformation::getPolicyIdentifier)
                .map(ASN1ObjectIdentifier::getId)
                .map(StringUtils::trim)
                .collect(Collectors.toList());
    }

    private String decrypt(String trustName, String password) {
        // encrypted values come from the configuration store, encrypted under the deployment key
        return passwordDecryptionService.decryptPropertyIfEncrypted(null,
                trustName + ".password", password);
    }

    protected void validateAliases(KeyStore uploadedStore) {
        try {
            final Enumeration<String> aliases = uploadedStore.aliases();
            while (aliases.hasMoreElements()) {
                final String alias = aliases.nextElement();
                if (!domibusStringUtil1.isValidString(alias)) {
                    throw new ValidationException("Forbidden character detected in store alias [" + alias + "].");
                }
            }
        } catch (KeyStoreException e) {
            throw new DomibusCertificateException("Error while reading content from source store", e);
        }
    }

    @Override
    public String extractSubjectKeyIdentifier(X509Certificate certificate) {
        if (certificate == null) {
            LOG.debug("No Subject Key Identifier to extract because no certificate provided");
            return null;
        }

        try {
            byte[] extensionValue = certificate.getExtensionValue(Extension.subjectKeyIdentifier.getId());
            if (extensionValue != null) {
                ASN1OctetString oct = ASN1OctetString.getInstance(extensionValue);
                ASN1OctetString ski = ASN1OctetString.getInstance(oct.getOctets());
                return DatatypeConverter.printHexBinary(ski.getOctets());
            }
        } catch (Exception e) {
            LOG.warn("Could not extract Subject Key Identifier from certificate [{}]", certificate.getSubjectDN().getName(), e);
        }
        return null;
    }

    private void checkDuplicatesCertificatesForAdd(KeyStore keystore, X509Certificate newCertificate, String newAlias) throws KeyStoreException {
        // Create a temporary keystore with existing certs plus the new one
        KeyStore tempStore;
        try {
            tempStore = KeyStore.getInstance("JKS");
            tempStore.load(null, null);
        } catch (Exception e) {
            throw new DomibusCertificateException("Error initializing temporary keystore", e);
        }

        // Copy all existing certificates except the one being replaced (if overwrite=true)
        Enumeration<String> existingAliases = keystore.aliases();
        while (existingAliases.hasMoreElements()) {
            String existingAlias = existingAliases.nextElement();
            if (!existingAlias.equals(newAlias)) {
                tempStore.setCertificateEntry(existingAlias, keystore.getCertificate(existingAlias));
            }
        }
        // Add the new certificate
        tempStore.setCertificateEntry(newAlias, newCertificate);

        // Check for duplicates in the combined store
        checkDuplicateCertificates(tempStore);
    }


    @Override
    public List<ValidationIssue> checkDuplicateCertificates(KeyStore store) {
        LOG.debug("checkDuplicateCertificates is called for truststore");
        if (store == null) {
            throw new DomibusCertificateException("KeyStore cannot be null");
        }

        Map<String, List<String>> issuerSnMap = new HashMap<>();
        Map<String, List<String>> skiMap = new HashMap<>();

        Map<String, List<String>> identicalCertificateGroups = groupIdenticalCertificates(store);

        try {
            for (Map.Entry<String, List<String>> certificateGroup : identicalCertificateGroups.entrySet()) {
                String firstAliasOfTheGroup = certificateGroup.getValue().get(0);
                String allAliasesInTheGroup = String.join("/", certificateGroup.getValue());

                // get the certificate for this group and add in the issuerSnMap and skiMap to be able to check for duplicates
                final X509Certificate certificate = (X509Certificate)store.getCertificate(firstAliasOfTheGroup);
                String sn = certificate.getSerialNumber().toString();
                String issuer = certificate.getIssuerDN().getName();
                String issuerSn = issuer + "#" + sn;
                issuerSnMap.computeIfAbsent(issuerSn, k -> new ArrayList<>())
                        .add(allAliasesInTheGroup);

                String subjectKeyIdentifier = extractSubjectKeyIdentifier(certificate);
                if (subjectKeyIdentifier != null) {
                    skiMap.computeIfAbsent(subjectKeyIdentifier, k -> new ArrayList<>())
                            .add(allAliasesInTheGroup);
                }
            }
        } catch (KeyStoreException e) {
            throw new DomibusCertificateException("Error accessing store", e);
        }

        raiseErrorIfDuplicatedCertificatesFound(issuerSnMap, skiMap);
        return List.of();
    }

    /**
     * Checks for duplicate certificates based on Issuer and Serial Number or Subject Key Identifier
     * in the provided maps. If duplicates are found, an exception is thrown with the appropriate
     * error messages.
     *
     * @param issuerSnMap a map where the key represents the Issuer and Serial Number of certificates,
     *                    and the value is a list of associated certificate details.
     * @param skiMap a map where the key represents the Subject Key Identifier of certificates,
     *               and the value is a list of associated certificate details.
     * @throws DomibusCertificateException if duplicate certificates are found in either map.
     */
    private static void raiseErrorIfDuplicatedCertificatesFound(Map<String, List<String>> issuerSnMap, Map<String, List<String>> skiMap) {
        List<String> errorMessages = new ArrayList<>();

        for (Map.Entry<String, List<String>> entry : issuerSnMap.entrySet()) {
            if (entry.getValue().size() > 1) {
                errorMessages.add("Duplicate Issuer and Serial Number found for certificates: " +
                        String.join(", ", entry.getValue()) + ".");
            }
        }

        for (Map.Entry<String, List<String>> entry : skiMap.entrySet()) {
            if (entry.getValue().size() > 1) {
                errorMessages.add("Duplicate Subject Key Identifier found for certificates: " +
                        String.join(", ", entry.getValue()) + ".");
            }
        }

        if (!errorMessages.isEmpty()) {
            throw new DomibusCertificateException(String.join(" ", errorMessages));
        }
    }

    /**
     * Groups certificate aliases in the KeyStore into groups based on
     * the encoded binary representation of their certificates.
     *
     * @param store the KeyStore containing the certificates to group
     * @return a map where the key is the encoded certificate as a hexadecimal string
     *         and the value is a list of aliases that share the same certificate
     * @throws DomibusCertificateException if an error occurs accessing the KeyStore
     *         or encoding a certificate
     */
    private Map<String, List<String>> groupIdenticalCertificates(KeyStore store) {
        Map<String, List<String>> encodedCertAliasMap = new HashMap<>();

        try {
            for (Enumeration<String> aliases = store.aliases(); aliases.hasMoreElements(); ) {
                final String alias = aliases.nextElement();
                java.security.cert.Certificate cert = store.getCertificate(alias);

                if (!(cert instanceof X509Certificate)) {
                    continue;
                }

                final X509Certificate certificate = (X509Certificate) cert;

                // Use certificate encoded bytes as the key for grouping
                String encodedKey;
                try {
                    encodedKey = DatatypeConverter.printHexBinary(certificate.getEncoded());
                } catch (CertificateEncodingException e) {
                    throw new DomibusCertificateException("Error encoding certificate for alias: " + alias, e);
                }

                encodedCertAliasMap.computeIfAbsent(encodedKey, k -> new ArrayList<>())
                        .add(alias);
            }
        } catch (KeyStoreException e) {
            throw new DomibusCertificateException("Error accessing store", e);
        }
        return encodedCertAliasMap;
    }
}
