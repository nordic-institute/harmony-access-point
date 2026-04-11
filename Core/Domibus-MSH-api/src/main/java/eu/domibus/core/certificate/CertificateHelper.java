package eu.domibus.core.certificate;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.HsmKeyStoreContentInfo;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.List;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
@Service
public class CertificateHelper {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CertificateHelper.class);

    public static final String PKCS_12 = "pkcs12";

    public static final String P_12 = "p12";
    public static final String PFX = "pfx";
    public static final String JKS = "jks";

    public KeyStore getNewKeystore(String type) throws KeyStoreException, CertificateException, IOException, NoSuchAlgorithmException {
        KeyStore instance = KeyStore.getInstance(type);
        instance.load(null, null);
        return instance;
    }

    public KeyStore getNewKeystore(String type, String provider) throws KeyStoreException, CertificateException, IOException, NoSuchAlgorithmException {
        KeyStore instance;
        try {
            instance = KeyStore.getInstance(type, provider);
        } catch (Exception ex) {
            LOG.debug("The provider [{}] not available for keystore type [{}], falling back to default provider", provider, type, ex);
            instance = KeyStore.getInstance(type);
        }
        instance.load(null, null);
        return instance;
    }

    /**
     * Validates the truststore type with the file extension
     *
     * @param storeType     the type of the trust: pkcs12, jks
     * @param storeFileName the name of the truststore file
     */
    public void validateStoreType(String storeType, String storeFileName) {
        if (StringUtils.isBlank(storeFileName)) {
            throw new DomibusCertificateException("Store file name is empty");
        }

        LOG.debug("Checking file extension for file named [{}]", storeFileName);
        String fileType = FilenameUtils.getExtension(storeFileName).toLowerCase();
        if (StringUtils.isBlank(fileType)) {
            throw new DomibusCertificateException("Store file extension is empty for the file named [" + storeFileName + "]");
        }

        switch (storeType.toLowerCase()) {
            case PKCS_12:
                if (Arrays.asList(P_12, PFX).contains(fileType)) {
                    return;
                }
                break;
            case JKS:
                if (Arrays.asList(JKS).contains(fileType)) {
                    return;
                }
                break;
            default:
                LOG.warn("Unknown store type: [{}].  Supported store types are: [{}]", storeType, Arrays.asList(PKCS_12, JKS));
        }
        throw new DomibusCertificateException("Store file extension [" + fileType + "] should match the configured truststore type [" + storeType + "].");
    }

    public void validateStoreFileName(String storeFileName) {
        String fileType = FilenameUtils.getExtension(storeFileName);
        List<String> validTypes = Arrays.asList(P_12, PFX, JKS);
        if (validTypes.contains(fileType)) {
            LOG.debug("Valid file type [{}]", fileType);
            return;
        }
        throw new DomibusCertificateException("Keystore file type [" + fileType + "] is not a valid type. Valid types are " + validTypes);
    }

    public String getStoreType(String storeFileName) {
        String fileExtension = FilenameUtils.getExtension(storeFileName).toLowerCase();
        if (Arrays.asList(P_12, PFX).contains(fileExtension)) {
            return PKCS_12;
        }
        if (Arrays.asList(JKS).contains(fileExtension)) {
            return JKS;
        }
        throw new DomibusCertificateException("Invalid store file name:" + storeFileName);
    }

    public String getStoreFileExtension(String storeType) {
        if (StringUtils.equalsIgnoreCase(storeType, PKCS_12)) {
            return P_12;
        } else if (StringUtils.equalsIgnoreCase(storeType, JKS)) {
            return JKS;
        } else {
            throw new DomibusCertificateException("Invalid store type:" + storeType);
        }
    }

    public boolean containsAndIdentical(KeyStore keystore, String alias, X509Certificate certificate) {
        try {
            if (!keystore.containsAlias(alias)) {
                LOG.debug("The store [{}] does not contain alias [{}]", keystore, alias);
                return false;
            }
            X509Certificate cert = (X509Certificate) keystore.getCertificate(alias);
            if (certificateAreEqual(certificate, cert)) {
                LOG.debug("The store [{}] contains a certificate with alias [{}] and it is the same as [{}]", keystore, alias, certificate);
                return true;
            }
            LOG.debug("The store [{}] contains a certificate with alias [{}] but it is different than [{}]", keystore, alias, certificate);
            return false;
        } catch (KeyStoreException e) {
            throw new CryptoException("Error while trying to get the alias from the store. This should never happen", e);
        } catch (CertificateEncodingException e) {
            throw new CryptoException("Error while comparing certificates. This should never happen", e);
        }
    }

    private boolean certificateAreEqual(X509Certificate certificate, X509Certificate cert) throws CertificateEncodingException {
        return Arrays.equals(certificate.getEncoded(), cert.getEncoded());
    }

    public KeyStoreContentInfo createStoreContentInfo(String storeName, byte[] storeContent, String storeType, String storePassword) {
        return createStoreContentInfo(storeName, null, storeContent, storePassword, storeType, false);
    }

    public KeyStoreContentInfo createStoreContentInfo(String storeName, String storeFileName, byte[] storeContent, String storePassword) {
        return createStoreContentInfo(storeName, storeFileName, storeContent, storePassword, false);
    }

    public KeyStoreContentInfo createStoreContentInfo(String storeName, String storeFileName, byte[] storeContent, String storePassword, boolean allowChangingDiskStoreProps) {
        if (StringUtils.isNotEmpty(storeFileName)) {
            validateStoreFileName(storeFileName);
        }
        String storeType = getStoreType(storeFileName);

        return createStoreContentInfo(storeName, storeFileName, storeContent, storePassword, storeType, allowChangingDiskStoreProps);
    }

    public KeyStoreContentInfo createPkcs11KeyStoreContentInfo(String storeName, String storeFileName, KeyStore keyStore,
                                                               String storePassword, String storeType, boolean allowChangingDiskStoreProps) {
        HsmKeyStoreContentInfo storeInfo = new HsmKeyStoreContentInfo();
        storeInfo.setName(storeName);
        storeInfo.setFileName(storeFileName);
        storeInfo.setKeyStore(keyStore);
        storeInfo.setPassword(storePassword);
        storeInfo.setType(storeType);
        storeInfo.setAllowChangingDiskStoreProps(allowChangingDiskStoreProps);

        return storeInfo;
    }

    public KeyStoreContentInfo createStoreContentInfo(String storeName, String storeFileName, byte[] storeContent,
                                                      String storePassword, String storeType, boolean allowChangingDiskStoreProps) {
        KeyStoreContentInfo storeInfo = new KeyStoreContentInfo();
        storeInfo.setName(storeName);
        storeInfo.setFileName(storeFileName);
        storeInfo.setContent(storeContent);
        storeInfo.setPassword(storePassword);
        storeInfo.setType(storeType);
        storeInfo.setAllowChangingDiskStoreProps(allowChangingDiskStoreProps);

        return storeInfo;
    }

}
