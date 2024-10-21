package eu.domibus.api.pki;

import java.security.KeyStore;

/**
 * @author Ion Perpegel
 * @since 5.1
 */
public interface KeystorePersistenceService {
    KeystorePersistenceInfo getTrustStorePersistenceInfo();

    KeystorePersistenceInfo getKeyStorePersistenceInfo();

    KeystorePersistenceInfo getTLSGenericTrustStorePersistenceInfo();

    KeyStoreContentInfo loadStore(KeystorePersistenceInfo keystorePersistenceInfo);

    void saveStoreFromDBToDisk(KeystorePersistenceInfo keystorePersistenceInfo);

    void saveStore(KeyStoreContentInfo contentInfo, KeystorePersistenceInfo persistenceInfo);

    void saveStore(KeyStore store, KeystorePersistenceInfo persistenceInfo);

    void saveStore(byte[] content, KeystorePersistenceInfo persistenceInfo);
}