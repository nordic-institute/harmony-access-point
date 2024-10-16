package eu.domibus.core.crypto;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.crypto.NoKeyStoreContentInformationException;
import eu.domibus.api.crypto.SameResourceCryptoException;
import eu.domibus.api.crypto.TLSCertificateManager;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.KeystorePersistenceInfo;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.TrustStoreEntry;
import eu.domibus.common.DomibusCacheConstants;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.apache.cxf.configuration.security.FiltersType;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static eu.domibus.api.multitenancy.DomainService.DOMAINS_HOME;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
@Service
public class TLSCertificateManagerImpl implements TLSCertificateManager {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TLSCertificateManagerImpl.class);

    public static final String TLS_CACHE = "tlsCache";

    TlsTrustStorePersistenceInfoImpl tlsTruststorePersistenceInfo = new TlsTrustStorePersistenceInfoImpl();
    TlsKeyStorePersistenceInfoImpl tlsKeystorePersistenceInfo = new TlsKeyStorePersistenceInfoImpl();

    private final CertificateService certificateService;

    private TLSCertificateManagerHelper tlsCertificateManagerHelper;

    private final DomainContextProvider domainProvider;

    private final SignalService signalService;

    private final DomibusConfigurationService domibusConfigurationService;

    protected final DomainService domainService;

    protected final CertificateHelper certificateHelper;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    protected final DomibusRawPropertyProvider domibusRawPropertyProvider;

    protected final DomainContextProvider domainContextProvider;

    public TLSCertificateManagerImpl(CertificateService certificateService,
                                     DomainContextProvider domainProvider,
                                     SignalService signalService,
                                     DomibusConfigurationService domibusConfigurationService,
                                     DomainService domainService,
                                     CertificateHelper certificateHelper,
                                     DomibusPropertyProvider domibusPropertyProvider,
                                     DomibusRawPropertyProvider domibusRawPropertyProvider,
                                     DomainContextProvider domainContextProvider,
                                     DomibusLocalCacheService domibusLocalCacheService,
                                     TLSCertificateManagerHelper tlsCertificateManagerHelper) {
        this.certificateService = certificateService;
        this.domainProvider = domainProvider;
        this.signalService = signalService;
        this.domibusConfigurationService = domibusConfigurationService;
        this.domainService = domainService;
        this.certificateHelper = certificateHelper;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domibusRawPropertyProvider = domibusRawPropertyProvider;
        this.domainContextProvider = domainContextProvider;
        this.tlsCertificateManagerHelper = tlsCertificateManagerHelper;
    }

    @Override
    public synchronized void replaceTrustStore(KeyStoreContentInfo contentInfo) {
        String storeName = contentInfo.getName();
        String storeFileName = contentInfo.getFileName();
        boolean replaced;
        try {
            KeystorePersistenceInfo keystorePersistenceInfo = tlsTruststorePersistenceInfo;
            final boolean truststoreExists = tlsTruststorePersistenceInfo.exists();
            if (!truststoreExists) {
                keystorePersistenceInfo = tlsTruststorePersistenceInfo.createDefault(storeFileName, contentInfo.getPassword());
            }

            replaced = certificateService.replaceStore(contentInfo, keystorePersistenceInfo, true);

            if (!truststoreExists) {
                //set Domibus properties
                tlsTruststorePersistenceInfo.updateFileLocation(keystorePersistenceInfo.getFileLocation());
                tlsTruststorePersistenceInfo.updateType(contentInfo.getType());
                tlsTruststorePersistenceInfo.updatePassword(contentInfo.getPassword());
            }
        } catch (CryptoException ex) {
            throw new CryptoException(String.format("Error while replacing the store [%s] with content of the file named [%s].", storeName, storeFileName), ex);
        }
        if (!replaced) {
            throw new SameResourceCryptoException(storeName, storeFileName,
                    String.format("Current store [%s] was not replaced with the content of the file [%s] because they are identical.",
                            storeName, storeFileName));
        }
        resetTLSTruststore();
    }

    @Override
    public List<TrustStoreEntry> getTrustStoreEntries() {
        try {
            final KeystorePersistenceInfo persistenceInfo = getPersistenceInfo();
            return certificateService.getStoreEntries(persistenceInfo);
        } catch (NoKeyStoreContentInformationException ex) {
            LOG.debug("The TLS truststore is not configured.", ex);
            return new ArrayList<>();
        } catch (CryptoException ex) {
            throw new CryptoException("Error getting the TLS truststore entries", ex);
        }
    }

    @Override
    public KeyStoreContentInfo getTruststoreContent() {
        return certificateService.getStoreContent(getPersistenceInfo());
    }

    @Override
    public synchronized boolean addCertificate(byte[] certificateData, String alias) {
        boolean added = certificateService.addCertificate(getPersistenceInfo(), certificateData, alias, true);
        if (added) {
            LOG.debug("Added certificate [{}] to the tls truststore; resetting it.", alias);
            resetTLSTruststore();
        }

        return added;
    }

    @Override
    public synchronized boolean removeCertificate(String alias) {
        boolean removed = certificateService.removeCertificate(getPersistenceInfo(), alias);
        if (removed) {
            LOG.debug("Removed certificate [{}] from the tls truststore; resetting it.", alias);
            resetTLSTruststore();
        }

        return removed;
    }

    @Override
    public void saveStoresFromDBToDisk() {
        final List<Domain> domains = domainService.getDomains();
        persistStores(domains);
    }

    @Override
    public KeystorePersistenceInfo getPersistenceInfo() {
        return tlsTruststorePersistenceInfo;
    }

    @Override
    public String getStoreFileExtension() {
        return certificateHelper.getStoreFileExtension(getPersistenceInfo().getType());
    }

    @Override
    public void onDomainAdded(final Domain domain) {
        persistStores(Arrays.asList(domain));
    }

    @Override
    public void onDomainRemoved(Domain domain) {
    }

    private void persistStores(List<Domain> domains) {
        certificateService.saveStoresFromDBToDisk(getPersistenceInfo(), domains);
    }

    @Override
    public void resetTLSTruststore() {
        Domain domain = domainProvider.getCurrentDomain();
        String domainCode = domain != null ? domain.getCode() : null;
        tlsCertificateManagerHelper.resetCache(domainCode);
        signalService.signalTLSTrustStoreUpdate(domain);
    }

    private String getDomainCode() {
        final String domainCode;
        if (domibusConfigurationService.isSingleTenantAware()) {
            domainCode = null;
        } else {
            Domain domain = domainProvider.getCurrentDomain();
            domainCode = domain != null ? domain.getCode() : null;
        }
        return domainCode;
    }

    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = TLS_CACHE, key = "#domainCode")
    @Override
    public TLSClientParameters getTlsClientParameters(String domainCode) {
        final TLSClientParameters tlsClientParameters = new TLSClientParameters();

        KeyManager keyManager = null;
        final String tlsKeystoreFileLocation = tlsKeystorePersistenceInfo.getFileLocation();
        if (StringUtils.isNotBlank(tlsKeystoreFileLocation)) {
            LOG.debug("Getting the KeyManager from location [{}] for domain [{}].", tlsKeystoreFileLocation, domainCode);
            keyManager = getKeyManager();
            if (keyManager != null) {
                LOG.debug("Adding the key manager on the TLS client parameters for domain [{}].", domainCode);
                List<KeyManager> keyManagers = new ArrayList<>();
                keyManagers.add(keyManager);
                tlsClientParameters.setKeyManagers(keyManagers.toArray(new KeyManager[0]));
            }
        }

        TrustManager trustManager = null;
        final String tlsTruststoreFileLocation = tlsTruststorePersistenceInfo.getFileLocation();
        if (StringUtils.isNotBlank(tlsTruststoreFileLocation)) {
            LOG.debug("Getting the TrustManager from location [{}] for domain [{}].", tlsTruststoreFileLocation, domainCode);
            trustManager = getTrustManager();
            if (trustManager != null) {
                LOG.debug("Adding the trust manager on the TLS client parameters for domain [{}].", domainCode);
                List<TrustManager> trustManagers = new ArrayList<>();
                trustManagers.add(trustManager);
                tlsClientParameters.setTrustManagers(trustManagers.toArray(new TrustManager[0]));
            }
            List<TrustManager> trustManagers = new ArrayList<>();
            trustManagers.add(trustManager);
            tlsClientParameters.setTrustManagers(trustManagers.toArray(new TrustManager[0]));
        }

        if (keyManager == null && trustManager == null) {
            LOG.debug("No keyManager and trustManager found for domain [{}].", domainCode);
            return null;
        }

        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        boolean disableCNCheck = domibusPropertyProvider.getBooleanProperty(currentDomain, DOMIBUS_SECURITY_TLS_DISABLE_CN_CHECK);
        LOG.debug("Setting disableCNCheck to [{}] for domain [{}].", disableCNCheck, domainCode);
        tlsClientParameters.setDisableCNCheck(disableCNCheck);

        String secureSecureSocketProtocol = domibusPropertyProvider.getProperty(currentDomain, DOMIBUS_SECURITY_TLS_SECURE_SOCKET_PROTOCOL);
        LOG.debug("Setting secureSocketProtocol to [{}] for domain [{}].", secureSecureSocketProtocol, domainCode);
        tlsClientParameters.setSecureSocketProtocol(secureSecureSocketProtocol);

        final List<String> includedCipherSuites = getIncludedCipherSuites();
        final List<String> excludedCipherSuites = getExcludedCipherSuites();
        if (CollectionUtils.isNotEmpty(includedCipherSuites) || CollectionUtils.isNotEmpty(excludedCipherSuites)) {
            FiltersType cipherSuitesFilterType = new FiltersType();

            if (CollectionUtils.isNotEmpty(excludedCipherSuites)) {
                LOG.debug("Setting includedCipherSuites to [{}] for domain [{}].", includedCipherSuites, domainCode);

                cipherSuitesFilterType.getExclude().addAll(excludedCipherSuites);
            }
            if (CollectionUtils.isNotEmpty(includedCipherSuites)) {
                LOG.debug("Setting excludedCipherSuites to [{}] for domain [{}].", excludedCipherSuites, domainCode);
                cipherSuitesFilterType.getInclude().addAll(includedCipherSuites);
            }
            tlsClientParameters.setCipherSuitesFilter(cipherSuitesFilterType);
        }
        return tlsClientParameters;
    }

    protected List<String> getIncludedCipherSuites() {
        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        String cipherSuitesList = domibusPropertyProvider.getProperty(currentDomain, DOMIBUS_SECURITY_TLS_CIPHER_SUITES_INCLUDED);
        return getChiperSuitesAsList(cipherSuitesList);
    }

    protected List<String> getExcludedCipherSuites() {
        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        String cipherSuitesList = domibusPropertyProvider.getProperty(currentDomain, DOMIBUS_SECURITY_TLS_CIPHER_SUITES_EXCLUDED);
        return getChiperSuitesAsList(cipherSuitesList);
    }

    protected List<String> getChiperSuitesAsList(String cipherSuitesList) {
        if (StringUtils.isBlank(cipherSuitesList)) {
            return null;
        }
        return Arrays.asList(cipherSuitesList.split("#"));
    }


    private KeyManager getKeyManager() {
        try {
            KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            KeyStore keyStore = certificateService.getStore(tlsKeystorePersistenceInfo);
            keyManagerFactory.init(keyStore, tlsKeystorePersistenceInfo.getPassword().toCharArray());
            KeyManager[] keyManagers = keyManagerFactory.getKeyManagers();
            return keyManagers.length > 0 ? keyManagers[0] : null;
        } catch (Exception e) {
            throw new ConfigurationException("Error getting the KeyManager", e);
        }
    }

    protected TrustManager getTrustManager() {
        try {
            TrustManagerFactory trustManagerFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            KeyStore trustStore = certificateService.getStore(getPersistenceInfo());
            trustManagerFactory.init(trustStore);
            TrustManager[] trustManagers = trustManagerFactory.getTrustManagers();
            return trustManagers[0];
        } catch (Exception e) {
            throw new ConfigurationException("Error getting the TrustManager", e);
        }
    }


    class TlsTrustStorePersistenceInfoImpl implements KeystorePersistenceInfo {

        public boolean exists() {
            return StringUtils.isNotBlank(getFileLocation());
        }

        public KeystorePersistenceInfo createDefault(String storeFileName, String password) {
            LOG.debug("Creating a default TLS truststore with file name [{}].", storeFileName);

            return new TlsTrustStorePersistenceInfoImpl() {
                @Override
                public String getFileLocation() {
                    if (domibusConfigurationService.isMultiTenantAware()) {
                        final Domain domainCode = getDomainCode();
                        String storeFilePath = DOMAINS_HOME + "/" + domainCode + "/keystores/" + storeFileName;
                        return storeFilePath;
                    }
                    return "keystores/" + storeFileName;
                }

                @Override
                public String getPassword() {
                    return password;
                }

                @Override
                public String getType() {
                    return certificateHelper.getStoreType(storeFileName);
                }
            };
        }

        @Override
        public String getName() {
            return TLS_TRUSTSTORE_NAME;
        }

        @Override
        public String getFileLocation() {
            return domibusPropertyProvider.getProperty(getDomainCode(), DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION);
        }

        @Override
        public boolean isOptional() {
            return true;
        }

        @Override
        public String getType() {
            return domibusPropertyProvider.getProperty(getDomainCode(), DOMIBUS_SECURITY_TLS_TRUSTSTORE_TYPE);
        }

        @Override
        public String getPassword() {
            return domibusRawPropertyProvider.getRawPropertyValue(getDomainCode(), DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD);
        }

        @Override
        public void updatePassword(String password) {
            domibusPropertyProvider.setProperty(getDomainCode(), DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD, password);
        }

        @Override
        public void updateType(String type) {
            domibusPropertyProvider.setProperty(getDomainCode(), DOMIBUS_SECURITY_TLS_TRUSTSTORE_TYPE, type);
        }

        @Override
        public void updateFileLocation(String fileLocation) {
            domibusPropertyProvider.setProperty(getDomainCode(), DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION, fileLocation);
        }

        @Override
        public boolean isDownloadable() {
            return true;
        }

        @Override
        public boolean isReadOnly() {
            return false;
        }

        @Override
        public String toString() {
            return getName() + ":" + getFileLocation() + ":" + getType() + ":" + getPassword();
        }

        protected Domain getDomainCode() {
            return domainContextProvider.getCurrentDomain();
        }
    }


    class TlsKeyStorePersistenceInfoImpl implements KeystorePersistenceInfo {

        @Override
        public String getName() {
            return TLS_KEYSTORE_NAME;
        }

        @Override
        public String getFileLocation() {
            return domibusPropertyProvider.getProperty(getDomainCode(), DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION);
        }

        @Override
        public boolean isOptional() {
            return true;
        }

        @Override
        public String getType() {
            return domibusPropertyProvider.getProperty(getDomainCode(), DOMIBUS_SECURITY_TLS_KEYSTORE_TYPE);
        }

        @Override
        public String getPassword() {
            return domibusRawPropertyProvider.getRawPropertyValue(getDomainCode(), DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD);
        }

        @Override
        public void updatePassword(String password) {
            domibusPropertyProvider.setProperty(getDomainCode(), DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD, password);
        }

        @Override
        public void updateType(String type) {
            domibusPropertyProvider.setProperty(getDomainCode(), DOMIBUS_SECURITY_TLS_KEYSTORE_TYPE, type);
        }

        @Override
        public void updateFileLocation(String fileLocation) {
            domibusPropertyProvider.setProperty(getDomainCode(), DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION, fileLocation);
        }

        @Override
        public boolean isDownloadable() {
            return true;
        }

        @Override
        public boolean isReadOnly() {
            return false;
        }

        @Override
        public String toString() {
            return getName() + ":" + getFileLocation() + ":" + getType() + ":" + getPassword();
        }

        protected Domain getDomainCode() {
            return domainContextProvider.getCurrentDomain();
        }
    }
}
