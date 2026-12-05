package eu.domibus.api.pki;

import java.security.KeyStore;

/**
 * @author Ion Perpegel
 * @since 5.1
 */
public interface KeystorePersistenceService {
    KeystorePersistenceInfo getTrustStorePersistenceInfo();

    KeystorePersistenceInfo getKeyStorePersistenceInfo();

    KeyStoreContentInfo loadStore(KeystorePersistenceInfo keystorePersistenceInfo);

    void saveStoreFromDBToDisk(KeystorePersistenceInfo keystorePersistenceInfo);

    void saveStore(KeyStoreContentInfo contentInfo, KeystorePersistenceInfo persistenceInfo);

    void saveStore(KeyStore store, KeystorePersistenceInfo persistenceInfo);

    void saveStore(byte[] content, KeystorePersistenceInfo persistenceInfo);

    /**
     * Refuses an upload before any disk write when it would change a store coordinate (file
     * location, type or password) whose property is governed by an environment feed. An
     * unchanged coordinate never refuses, so a content-only upload passes regardless of lock
     * state. {@link #saveStore(KeyStoreContentInfo, KeystorePersistenceInfo)} applies this
     * check itself. Flows that write a first-time store through a surrogate persistence info
     * must call it with the real one, so a refused upload leaves both disk and properties
     * untouched instead of tearing between them.
     */
    void refuseWhenUploadChangesLockedProperty(KeyStoreContentInfo contentInfo, KeystorePersistenceInfo persistenceInfo);
}