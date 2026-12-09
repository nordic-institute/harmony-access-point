package eu.domibus.api.pki;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.security.TrustStoreEntry;

import javax.naming.InvalidNameException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * @author Cosmin Baciu
 * @since 3.2
 */
public interface CertificateService {

    boolean isCertificateValid(X509Certificate cert) throws DomibusCertificateException;

    boolean isCertificateChainValid(KeyStore trustStore, String alias);

    /**
     * Verifies every certificate in the chain if valid and not revoked
     *
     * @param certificateChain the chain of certificates
     * @return true if every certificate in the chain is valid and not revoked
     */
    boolean isCertificateChainValid(List<? extends Certificate> certificateChain);

    String extractCommonName(final X509Certificate certificate) throws InvalidNameException;

    /**
     * Save certificate data in the database, and use this data to display a revocation warning when needed.
     *
     * @param trustStore trustStore entries
     * @param keyStore   keyStore entries
     * @param shouldStop if returns true, stop saving certificates and return
     *
     */
    void saveCertificateAndLogRevocation(final KeyStore trustStore, final KeyStore keyStore, BooleanSupplier shouldStop);

    /**
     * Check if alerts need to be send for expired or soon expired certificate. Send if true.
     *
     * @param shouldStop if returns true, stop sending alerts and return
     */
    void sendCertificateAlerts(BooleanSupplier shouldStop);

    /**
     * Returns the certificate deserialized from a base64 string
     *
     * @param content the certificate serialized as a base64 string
     * @return a certificate
     * @throws CertificateException if the base64 string cannot be deserialized to a certificate
     */
    X509Certificate loadCertificate(String content);

    /**
     * Returns the certificate deserialized from a bytearray
     *
     * @param content the certificate serialized as a bytearray
     * @return a certificate
     * @throws CertificateException if the cannot be deserialized to a certificate
     */
    X509Certificate loadCertificate(byte[] content);

    /**
     * Returns the certificate entry from the trust store given a certificate and an alias
     *
     * @param cert  the certificate itself
     * @param alias the certificate alias
     * @return a certificate entry
     * @throws KeyStoreException if the trust store was not initialized
     */
    TrustStoreEntry createTrustStoreEntry(X509Certificate cert, String alias) throws KeyStoreException;

    /**
     * Given a list of certificates, returns a string containing the certificates in a 64 base encoded format and
     * separated in the Pem style.
     *
     * @param certificates the list of certificates.
     * @return the pem formatted string.
     */
    String serializeCertificateChainIntoPemFormat(List<? extends Certificate> certificates);

    /**
     * Given a pem formatted string containing a list of certificates, the method returns a list of X509 certificates.
     *
     * @param chain    the pem formatted string.
     * @param provider
     * @return the list of certificates.
     */
    List<X509Certificate> deserializeCertificateChainFromPemFormat(String chain, String provider);

    /**
     * Reloads the certificates with the specified provider
     *
     * @param certificates the array of certificates.
     * @param provider     the provider string (e.g. Bouncy Castle)
     * @return the array of certificates loaded with the given provider
     */
    X509Certificate[] getCertificatesWithProvider(X509Certificate[] certificates, String provider);

    /**
     * Given a chain of signing certificates (Trust chain + leaf), extract the leaf one.
     *
     * @param certificates list containing the trust chain and the leaf.
     * @return the leaf certificate.
     */
    Certificate extractLeafCertificateFromChain(List<? extends Certificate> certificates);

    /**
     * Returns a certificate entry converted from a base64 string
     *
     * @param certificateContent the certificate serialized as a base64 string
     * @return a certificate entry
     * @throws CertificateException if the base64 string cannot be converted to a certificate entry
     */
    TrustStoreEntry convertCertificateContent(String certificateContent);

    boolean replaceStore(KeyStoreContentInfo storeInfo, KeystorePersistenceInfo persistenceInfo, boolean checkEqual);

    void createOrReplaceStore(KeyStoreContentInfo contentInfo, KeystorePersistenceInfo keystorePersistenceInfo);

    KeyStore getStore(KeystorePersistenceInfo info);

    /**
     * Returns the store as a list of certificate entries
     *
     * @param store the store
     * @return the list of certificates and their names
     */
    List<TrustStoreEntry> getStoreEntries(KeyStore store);

    List<TrustStoreEntry> getStoreEntries(KeystorePersistenceInfo keystorePersistenceInfo);

    /**
     * Adds the specified certificate to the truststore pointed by the parameters
     *
     * @param keystorePersistenceInfo          the location of the trust on disc
     * @param certificateContent the content of the certificate
     * @param alias              the name of the certificate
     * @param overwrite          if overwrite an existing certificate
     * @return the id of the store with {@param trustName}
     */
    boolean addCertificate(KeystorePersistenceInfo keystorePersistenceInfo, byte[] certificateContent, String alias, boolean overwrite);

    /**
     * Adds the specified certificates to the truststore pointed by the parameters
     *
     * @param keystorePersistenceInfo    the location of the trust on disc
     * @param certificates the list of certificate entries( name and value)
     * @param overwrite    if overwrite an existing certificate
     *
     * @return true if at least one was added
     */
    boolean addCertificates(KeystorePersistenceInfo keystorePersistenceInfo, List<CertificateEntry> certificates, boolean overwrite);

    boolean addCertificates(KeyStore keyStore, List<CertificateEntry> certificates, boolean overwrite);

    /**
     * Removes the specified certificate from the truststore pointed by the parameters
     *
     * @param keystorePersistenceInfo the location of the trust on disc
     * @param alias     the certificate name
     *
     * @return the id of the store with {@param trustName}.
     */
    boolean removeCertificate(KeystorePersistenceInfo keystorePersistenceInfo, String alias);

    /**
     * Removes the specified certificates from the truststore pointed by the parameters
     *
     * @param keystorePersistenceInfo the location of the trust on disc
     * @param aliases   the list of certificate names
     *
     * @return the id of the store with {@param trustName}.
     */
    boolean removeCertificates(KeystorePersistenceInfo keystorePersistenceInfo, List<String> aliases);

    boolean removeCertificates(KeyStore keyStore, List<String> aliases);

    KeyStoreContentInfo getStoreContent(KeystorePersistenceInfo keystorePersistenceInfo);

    KeyStore loadStore(KeyStoreContentInfo storeInfo);

    KeyStoreContentInfo getStoreContent(KeyStore store, String storeName, String password);

    void saveStoresFromDBToDisk(KeystorePersistenceInfo keystorePersistenceInfo, List<Domain> domains);

    /**
     * Generates and returns a SHA-256 fingerprint hash from the provided certificate.
     *
     * @param certificate the certificate for which to extract the fingerprint
     * @return the fingerprint of the certificate.
     */
    String extractFingerprints(X509Certificate certificate);

    /**
     * Extracts all Certificate Policy identifiers from the "Certificate policy" extension of the X.509Certificate.
     * If the certificate policy extension is unavailable, returns an empty list.
     *
     * @param cert a X509 certificate
     * @return the list of certificate policy identifiers
     */
    List<String> getCertificatePolicyIdentifiers(X509Certificate cert);

    /**
     * Checks if the store on disk is different that the one on used currently
     * @param store the truststore or keystore
     * @param persistenceInfo the store parameters on th disk
     * @return true if they are different
     */
    boolean isStoreChangedOnDisk(KeyStore store, KeystorePersistenceInfo persistenceInfo);

    /**
     * Extracts the Subject Key Identifier (SKI) from the given X509 certificate.
     * The Subject Key Identifier is an optional extension in X.509 certificates
     * that uniquely identifies the certificate's public key.
     *
     * @param certificate the X509 certificate from which to extract the Subject Key Identifier
     * @return the Subject Key Identifier as a String, or null if the extension is not present or cannot be retrieved
     */
    String extractSubjectKeyIdentifier(X509Certificate certificate);

    /**
     * Validates the provided KeyStore for duplicate certificates.
     * Duplicates are identified based on issuer and serial number
     * or subject key identifier. If duplicates are found, an error will be raised.
     * Identical certificates are not considered duplicates.
     *
     * @param store the KeyStore to be checked for duplicate certificates.
     *              Must not be null. If null, a {@link DomibusCertificateException}
     *              is thrown.
     * @throws DomibusCertificateException if the KeyStore is null
     *                                     or there is an error accessing it.
     *                                     Also thrown if duplicate certificates are detected.
     */
    List<ValidationIssue> checkDuplicateCertificates(KeyStore store);
}
