package eu.domibus.api.util;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;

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
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * @author Ionut Breaz
 * @since 5.2
 * <p>
 * X509TrustManager that combines a TLS Truststore with cacerts
 */

public abstract class AbstractTLSTrustManager implements X509TrustManager {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(AbstractTLSTrustManager.class);

    protected BooleanSupplier cacertsEnabledSupplier;
    protected Supplier<KeyStore> tlsTrustStoreSupplier;
    protected String tlsTruststoreType;

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        try {
            HashSet<X509Certificate> result = new HashSet<>();

            X509TrustManager x509TrustManager = getX509TrustManager(false);
            if (x509TrustManager != null) {
                X509Certificate[] truststoreAcceptedIssuers = x509TrustManager.getAcceptedIssuers();
                result.addAll(Arrays.asList(truststoreAcceptedIssuers));
            }

            if (cacertsEnabledSupplier.getAsBoolean()) {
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
        X509TrustManager truststoreTrustManager = null;
        boolean anyTrustSourceUsed = false;
        try {
            truststoreTrustManager = getX509TrustManager(false);
        } catch (NoSuchAlgorithmException | KeyStoreException exc) {
            throw new CertificateException("Could not load TLS " + tlsTruststoreType + " certificates.", exc);
        }

        try {
            if (truststoreTrustManager != null) {
                LOG.debug("Performing validation of server trust against TLS {} certificates.", tlsTruststoreType);
                anyTrustSourceUsed = true;
                truststoreTrustManager.checkServerTrusted(chain, authType);
                LOG.debug("Server trusted check against TLS {} certificates was successful", tlsTruststoreType);
                return;
            }
        } catch (CertificateException e) {
            LOG.debug("Could not check the server trusted against TLS " + tlsTruststoreType + " certificates", e);
        }

        if (cacertsEnabledSupplier.getAsBoolean()) {
            LOG.debug("Validation of server trust against cacerts certificates enabled");
            X509TrustManager cacertsTrustManager;
            try {
                cacertsTrustManager = getX509TrustManager(true);
            } catch (NoSuchAlgorithmException | KeyStoreException exc) {
                throw new CertificateException("Could not load cacerts certificates.", exc);
            }
            anyTrustSourceUsed = true;
            cacertsTrustManager.checkServerTrusted(chain, authType);
            LOG.debug("Server trusted check against cacerts certificates was successful");
            return;
        }

        if (!anyTrustSourceUsed) {
            LOG.error("No TLS server is trusted. No valid TLS {} truststore was configured and cacerts certificates for {} TLS are not enabled. ", tlsTruststoreType, tlsTruststoreType);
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
            LOG.debug("Getting TLS {} Truststore certificates", tlsTruststoreType);
            trustStore = tlsTrustStoreSupplier.get();
            if (trustStore == null) {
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
