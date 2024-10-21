package eu.domibus.core.util;

import eu.domibus.api.crypto.NoKeyStoreContentInformationException;
import eu.domibus.api.crypto.TLSGenericCertificateManager;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.HashSet;

/**
 * @author idragusa, Ionut Breaz
 * @since 4.1.1
 * <p>
 * X509TrustManager with the TLS Generic Truststore configured in Domibus and optionally the cacerts </p>
 * Use this for all https requests that do not involve communication between access points
 */
@Service
public class TLSGenericTrustManager implements X509TrustManager {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TLSGenericTrustManager.class);

    private final TLSGenericCertificateManager tlsGenericCertificateManager;
    private final DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    public TLSGenericTrustManager(TLSGenericCertificateManager tlsGenericCertificateManager, DomibusPropertyProvider domibusPropertyProvider) {
        this.tlsGenericCertificateManager = tlsGenericCertificateManager;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        try {
            HashSet<X509Certificate> result = new HashSet<>();

            X509TrustManager domibusTLSGenericTrustManager = getX509TrustManager(false);
            if (domibusTLSGenericTrustManager != null) {
                X509Certificate[] truststoreAcceptedIssuers = domibusTLSGenericTrustManager.getAcceptedIssuers();
                result.addAll(Arrays.asList(truststoreAcceptedIssuers));
            }

            if (Boolean.TRUE.equals(domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DOWNLOAD_CACERTS_ENABLED))) {
                X509TrustManager cacertsTm = getX509TrustManager(true);
                X509Certificate[] cacertAcceptedIssuers = cacertsTm.getAcceptedIssuers();
                result.addAll(Arrays.asList(cacertAcceptedIssuers));
            }

            return result.toArray(new X509Certificate[0]);
        } catch (NoSuchAlgorithmException | KeyStoreException exc) {
            LOG.warn("Could not load accepted certificates.");
            return null;
        }
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain,
                                   String authType) throws CertificateException {
        X509TrustManager domibusTLSGenericTrustManager = null;
        int tlsTrustSources = 0;
        try {
            domibusTLSGenericTrustManager = getX509TrustManager(false);
        } catch (NoSuchAlgorithmException | KeyStoreException exc) {
            throw new CertificateException("Could not load TLS generic certificates.", exc);
        }

        try {
            if (domibusTLSGenericTrustManager != null) {
                LOG.debug("Performing validation of server trust against TLS generic certificates.");
                tlsTrustSources++;
                domibusTLSGenericTrustManager.checkServerTrusted(chain, authType);
                LOG.debug("Server trusted check against TLS generic certificates was successful");
                return;
            }
        } catch (CertificateException e) {
            LOG.debug("Could not check the server trusted against TLS generic certificates", e);
        }

        if (Boolean.TRUE.equals(domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DOWNLOAD_CACERTS_ENABLED))) {
            LOG.debug("Validation of server trust against cacerts certificates enabled");
            X509TrustManager cacertsTrustManager;
            try {
                cacertsTrustManager = getX509TrustManager(true);
            } catch (NoSuchAlgorithmException | KeyStoreException exc) {
                throw new CertificateException("Could not load cacerts certificates.", exc);
            }
            tlsTrustSources++;
            cacertsTrustManager.checkServerTrusted(chain, authType);
            LOG.debug("Server trusted check against cacerts certificates was successful");
            return;
        }

        if (tlsTrustSources == 0) {
            LOG.error("No TLS server is trusted. No valid TLS generic truststore was configured and cacerts certificates for generic TLS are not enabled. ");
        }

        throw new CertificateException("Could not perform the validation of the server trust");
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain,
                                   String authType) throws CertificateException {
        X509TrustManager defaultTm;
        try {
            defaultTm = getX509TrustManager(true);
        } catch (NoSuchAlgorithmException | KeyStoreException exc) {
            LOG.warn("Could not load cacerts certificates.");
            throw new CertificateException("Could not load cacerts certificates.", exc);
        }
        defaultTm.checkClientTrusted(chain, authType);
    }

    protected X509TrustManager getX509TrustManager(boolean isDefaultTrust) throws NoSuchAlgorithmException, KeyStoreException {
        KeyStore trustStore;
        if (isDefaultTrust) {
            LOG.debug("Getting cacerts certificates");
            trustStore = null;
        } else {
            LOG.debug("Getting TLS Generic Truststore certificates");
            try {
                trustStore = tlsGenericCertificateManager.getTLSGenericTruststore();
            } catch (NoKeyStoreContentInformationException ex) {
                // TLS generic truststore is optional. If no truststore is configured then use only cacerts (if configured).
                return null;
            }
        }

        X509TrustManager trustManager = null;
        try {
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            // Using null here initialises the TMF with the default trust store (cacerts).
            tmf.init(trustStore);

            for (TrustManager tm : tmf.getTrustManagers()) {
                if (tm instanceof X509TrustManager) {
                    trustManager = (X509TrustManager) tm;
                    break;
                }
            }
        } catch (NoSuchAlgorithmException | KeyStoreException exc) {
            LOG.warn("Could not load trustManager for SSL exchange. ", exc);
            throw exc;
        }

        return trustManager;
    }
}
