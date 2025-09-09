package eu.domibus.core.crypto.spi;

import eu.domibus.core.crypto.spi.model.KeyStoreContentInfoDTO;
import eu.domibus.ext.domain.SecurityProfileDTO;
import eu.domibus.ext.domain.UserMessageDTO;
import eu.domibus.ext.domain.ValidationIssueDTO;
import org.apache.wss4j.common.crypto.Crypto;
import org.apache.wss4j.common.crypto.CryptoType;
import org.apache.wss4j.common.ext.WSSecurityException;

import javax.security.auth.callback.CallbackHandler;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

/**
 * @author Cosmin Baciu
 * @see org.apache.wss4j.common.crypto.CryptoBase
 * @since 4.0
 * <p>
 * Same methods as CryptoBase defined in the IAM api. Will be used as a delegate by core DomainCryptoService
 */
public interface DomainCryptoServiceSpi {

    X509Certificate[] getX509Certificates(CryptoType cryptoType) throws WSSecurityException;

    String getX509Identifier(X509Certificate cert) throws WSSecurityException;

    PrivateKey getPrivateKey(X509Certificate certificate, CallbackHandler callbackHandler) throws WSSecurityException;

    PrivateKey getPrivateKey(PublicKey publicKey, CallbackHandler callbackHandler) throws WSSecurityException;

    PrivateKey getPrivateKey(String identifier, String password) throws WSSecurityException;

    void verifyTrust(PublicKey publicKey) throws WSSecurityException;

    void verifyTrust(X509Certificate[] certs, boolean enableRevocation, Collection<Pattern> subjectCertConstraints, Collection<Pattern> issuerCertConstraints) throws WSSecurityException;

    //if this method is implemented by the custom implementation, the method eu.domibus.core.crypto.spi.DomainCryptoServiceSpi.verifyTrust(java.security.cert.X509Certificate[], boolean, java.util.Collection<java.util.regex.Pattern>, java.util.Collection<java.util.regex.Pattern>)
    //should not be implemented
    default void verifyTrust(X509Certificate[] certs,
                             boolean enableRevocation,
                             Collection<Pattern> subjectCertConstraints,
                             Collection<Pattern> issuerCertConstraints,
                             UserMessageDTO userMessageDTO,
                             SecurityProfileDTO securityProfileDTO) throws WSSecurityException {
        //to be implemented by the custom implementation
    }

    String getDefaultX509Identifier() throws WSSecurityException;
    /* END - Methods required to be implemented by the org.apache.wss4j.common.crypto.CryptoBase */

    String getPrivateKeyPassword(String alias);

    /**
     * @deprecated use {@link #resetTrustStore()} instead
     */
    void refreshTrustStore();

    void replaceTrustStore(byte[] storeContent, String storeFileName, String storePassword);

    default void replaceTrustStore(KeyStoreContentInfoDTO keyStoreContentInfoDTO) {
        replaceTrustStore(keyStoreContentInfoDTO.getContent(), keyStoreContentInfoDTO.getFileName(), keyStoreContentInfoDTO.getPassword());
    }

    /**
     * Loads the KeyStore specified by the location and password
     *
     * @param storeFileLocation the location of the trust store file
     * @param storePassword   the password of the trust store file
     */
    void replaceTrustStore(String storeFileLocation, String storePassword);

    KeyStore getKeyStore();

    KeyStore getTrustStore();

    Crypto getCrypto();

    X509Certificate getCertificateFromKeyStore(String alias) throws KeyStoreException;

    boolean isCertificateChainValid(String alias) throws DomibusCertificateSpiException;

    boolean addCertificate(X509Certificate certificate, String alias, boolean overwrite);

    void addCertificate(List<CertificateEntrySpi> certificates, boolean overwrite);

    X509Certificate getCertificateFromTrustStore(String alias) throws KeyStoreException;

    boolean removeCertificate(String alias);

    void removeCertificate(List<String> aliases);

    String getIdentifier();

    void setDomain(DomainSpi domain);

    void init();

    /**
     * Replaces the current KeyStore with the provided one with validation of the configured security profiles against the new KeyStore.
     *
     * @param storeContent    the content of the new KeyStore
     * @param storeFileName   the file name of the new KeyStore
     * @param storePassword   the password of the new KeyStore
     */
    void replaceKeyStore(byte[] storeContent, String storeFileName, String storePassword);

    /**
     * Replaces the current KeyStore with the provided one, validates the configured security profiles against the new KeyStore and returns a list of issues.
     *
     * @param storeContent    the content of the new KeyStore
     * @param storeFileName   the file name of the new KeyStore
     * @param storePassword   the password of the new KeyStore
     * @return a list of validation issues found when validating the configured security profiles against the new KeyStore
     */
    List<ValidationIssueDTO> replaceKeyStoreAndGetIssues(byte[] storeContent, String storeFileName, String storePassword);

    /**
     * Replaces the current KeyStore with the provided one with validation of the configured security profiles against the new KeyStore.
     *
     * @param storeContentInfoSpi the content info of the new KeyStore
     */
    default void replaceKeyStore(KeyStoreContentInfoDTO storeContentInfoSpi) {
        replaceKeyStoreAndGetIssues(storeContentInfoSpi);
    }

    /**
     * Replaces the current KeyStore with the provided one, validates the configured security profiles against the new KeyStore and returns a list of issues.
     *
     * @param storeContentInfoSpi the content info of the new KeyStore
     * @return a list of validation issues found when validating the configured security profiles against the new KeyStore
     */
    default List<ValidationIssueDTO> replaceKeyStoreAndGetIssues(KeyStoreContentInfoDTO storeContentInfoSpi) {
        return replaceKeyStoreAndGetIssues(storeContentInfoSpi.getContent(), storeContentInfoSpi.getFileName(), storeContentInfoSpi.getPassword());
    }

    /**
     * Loads the KeyStore specified by the location and password
     *
     * @param storeFileLocation the location of the key store file
     * @param storePassword  the password of the key store file
     */
    void replaceKeyStore(String storeFileLocation, String storePassword);

    /**
     * @deprecated use {@link #resetKeyStore()} instead
     */
    @Deprecated
    void refreshKeyStore();

    void resetKeyStore();

    void resetTrustStore();

    void resetSecurityProfiles();

    default boolean isTrustStoreChanged() {
        return false;
    }

    default boolean isKeyStoreChanged() {
        return false;
    }

    default void refreshTrustedLists() {
        // do nothing
    }
}
