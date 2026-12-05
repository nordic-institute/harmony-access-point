package eu.domibus.core.certificate;

import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;
import eu.domibus.api.pki.KeyStoreContentInfo;
import eu.domibus.api.pki.KeystorePersistenceInfo;
import eu.domibus.api.pki.KeystorePersistenceService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyChangeException;
import eu.domibus.api.property.encryption.PasswordDecryptionService;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.configuration.spi.DomibusResourceNotFoundException;
import eu.domibus.configuration.spi.DomibusResourceType;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.crypto.TruststoreDao;
import eu.domibus.core.crypto.TruststoreEntity;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.property.HarmonyConfigurationLockResolver;
import eu.domibus.core.spring.DomibusResourceUtil;
import eu.domibus.core.util.backup.BackupService;
import eu.domibus.core.util.backup.BackupService.BackupOutcome;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.util.Arrays;

import static eu.domibus.api.pki.KeystorePersistenceInfo.passwordPresence;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.core.crypto.MultiDomainCryptoServiceImpl.*;

/**
 * @author Ion Perpegel
 * @since 5.1
 */
public class KeyStorePersistenceServiceImpl implements KeystorePersistenceService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(KeyStorePersistenceServiceImpl.class);

    /** Where a store's previous content is copied, relative to the store's own directory. */
    private static final String BACKUP_FOLDER = "backups";

    protected final CertificateHelper certificateHelper;

    protected final TruststoreDao truststoreDao;

    private final PasswordDecryptionService passwordDecryptionService;

    private final DomainContextProvider domainContextProvider;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    protected final DomibusRawPropertyProvider domibusRawPropertyProvider;

    private final BackupService backupService;

    private final HarmonyConfigurationLockResolver harmonyConfigurationLockResolver;

    private final HarmonyTlsResourceAuthority harmonyTlsResourceAuthority;

    public KeyStorePersistenceServiceImpl(CertificateHelper certificateHelper,
                                          TruststoreDao truststoreDao,
                                          PasswordDecryptionService passwordDecryptionService,
                                          DomainContextProvider domainContextProvider,
                                          DomibusPropertyProvider domibusPropertyProvider,
                                          DomibusRawPropertyProvider domibusRawPropertyProvider,
                                          BackupService backupService,
                                          HarmonyConfigurationLockResolver harmonyConfigurationLockResolver,
                                          HarmonyTlsResourceAuthority harmonyTlsResourceAuthority) {
        this.certificateHelper = certificateHelper;
        this.truststoreDao = truststoreDao;
        this.passwordDecryptionService = passwordDecryptionService;
        this.domainContextProvider = domainContextProvider;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domibusRawPropertyProvider = domibusRawPropertyProvider;
        this.backupService = backupService;
        this.harmonyConfigurationLockResolver = harmonyConfigurationLockResolver;
        this.harmonyTlsResourceAuthority = harmonyTlsResourceAuthority;
    }

    @Override
    public KeystorePersistenceInfo getTrustStorePersistenceInfo() {
        return new TrustStorePersistenceInfoImpl();
    }

    @Override
    public KeystorePersistenceInfo getKeyStorePersistenceInfo() {
        return new KeyStorePersistenceInfoImpl();
    }

    @Override
    public KeyStoreContentInfo loadStore(KeystorePersistenceInfo persistenceInfo) {
        String storePath = persistenceInfo.getFileLocation();
        String storeType = persistenceInfo.getType();

        String storeName = persistenceInfo.getName();
        if (StringUtils.isBlank(storePath)) {
            if (persistenceInfo.isOptional()) {
                LOG.debug("The store location of [{}] is missing (and optional) so exiting.", storeName);
                return null;
            }
            throw new DomibusCertificateException(String.format("Store [%s] is missing and is not optional.", storeName));
        }
        certificateHelper.validateStoreType(storeType, storePath);

        byte[] contentOnDisk = getStoreContentFromFile(storePath, persistenceInfo.getName());
        String password = decrypt(storeName, persistenceInfo.getPassword());

        String fileName = FilenameUtils.getName(storePath);

        return certificateHelper.createStoreContentInfo(storeName, fileName, contentOnDisk, password, storeType, false);
    }

    @Override
    public void saveStore(KeyStoreContentInfo contentInfo, KeystorePersistenceInfo persistenceInfo) {
        refuseWhenUploadChangesLockedProperty(contentInfo, persistenceInfo);

        String diskFileLocation = persistenceInfo.getFileLocation();
        String diskFileName = FilenameUtils.getName(diskFileLocation);
        if (!StringUtils.equals(contentInfo.getFileName(), diskFileName)) {
            Path newStoreFileLocation = Paths.get(FilenameUtils.getFullPath(diskFileLocation), contentInfo.getFileName());
            String newFileLocationString = newStoreFileLocation.toString().replace("\\", "/");

            // a renamed upload moves the consumer onto another store: the association is judged
            // before the bytes, as the write funnel judges a location change
            harmonyTlsResourceAuthority.requireCoherentAssociation(domainContextProvider.getCurrentDomainSafely(),
                    persistenceInfo.getFileLocationPropertyName(), newFileLocationString);
            doSaveStore(contentInfo.getContent(),
                    harmonyTlsResourceAuthority.authorizeStoreWrite(newFileLocationString, contentInfo.getContent()),
                    persistenceInfo);
            persistenceInfo.updateFileLocation(newFileLocationString);
        } else {
            doSaveStore(contentInfo.getContent(),
                    harmonyTlsResourceAuthority.authorizeStoreWrite(diskFileLocation, contentInfo.getContent()),
                    persistenceInfo);
        }

        if (!StringUtils.equals(contentInfo.getType(), persistenceInfo.getType())) {
            persistenceInfo.updateType(contentInfo.getType());
        }
        if (!StringUtils.equals(contentInfo.getPassword(), persistenceInfo.getPassword())) {
            recordPublishedStorePassword(contentInfo, persistenceInfo);
        }
    }

    /**
     * The password write after the store was published, answered by the state it leaves. The
     * mechanism cannot tell a failure before the row's commit from one after it, and a thrown
     * exception never proves which, so the one state the funnel does establish is named and
     * everything else is answered as unconfirmed, with no write-back and no backup promised.
     * <p>
     * The answer carries no cause and holds the failure as suppressed: the store pages answer the
     * root cause of what they catch, so a cause would be told to the operator in place of the
     * outcome, while the error log still prints the failure with its stack.
     */
    private void recordPublishedStorePassword(KeyStoreContentInfo contentInfo, KeystorePersistenceInfo persistenceInfo) {
        try {
            persistenceInfo.updatePassword(contentInfo.getPassword());
        } catch (RuntimeException failure) {
            CryptoException outcome = new CryptoException(passwordRecordOutcome(persistenceInfo, failure));
            outcome.addSuppressed(failure);
            throw outcome;
        }
    }

    private static String passwordRecordOutcome(KeystorePersistenceInfo persistenceInfo, RuntimeException failure) {
        if (failure instanceof HarmonyPropertyChangeException rejected
                && rejected.getOutcome() == HarmonyPropertyChangeException.Outcome.RESTORED) {
            return "The store [" + persistenceInfo.getName() + "] was replaced and its password change was rejected,"
                    + " so the previous password is back in place: the store on disk opens with the uploaded password"
                    + " and the configuration still names the previous one.";
        }
        return "The store [" + persistenceInfo.getName() + "] was replaced and its password could not be confirmed as"
                + " recorded. Check which password opens the store on disk before another write.";
    }

    /**
     * {@inheritDoc}
     *
     * <p>Mirrors the change conditions of
     * {@link #saveStore(KeyStoreContentInfo, KeystorePersistenceInfo)}: a coordinate the save
     * would not write back is never refused.
     */
    @Override
    public void refuseWhenUploadChangesLockedProperty(KeyStoreContentInfo contentInfo, KeystorePersistenceInfo persistenceInfo) {
        String diskFileName = FilenameUtils.getName(persistenceInfo.getFileLocation());
        if (!StringUtils.equals(contentInfo.getFileName(), diskFileName)) {
            refuseWhenConfigurationLocked(persistenceInfo.getFileLocationPropertyName());
        }
        if (!StringUtils.equals(contentInfo.getType(), persistenceInfo.getType())) {
            refuseWhenConfigurationLocked(persistenceInfo.getTypePropertyName());
        }
        if (!StringUtils.equals(contentInfo.getPassword(), persistenceInfo.getPassword())) {
            refuseWhenConfigurationLocked(persistenceInfo.getPasswordPropertyName());
        }
    }

    /**
     * Refuses an upload that changes a store coordinate the console may not change. The upload
     * pre-flight calls it before anything is written to disk. Property writes use the admission
     * checks of the property write funnel.
     */
    private void refuseWhenConfigurationLocked(String propertyName) {
        if (propertyName == null) {
            return;
        }
        harmonyConfigurationLockResolver.refuseWhenLocked(domainContextProvider.getCurrentDomainSafely(), propertyName);
    }

    @Override
    public void saveStore(KeyStore store, KeystorePersistenceInfo persistenceInfo) {
        byte[] content = getContent(store, persistenceInfo);
        doSaveStore(content, harmonyTlsResourceAuthority.authorizeStoreWrite(persistenceInfo.getFileLocation(), content),
                persistenceInfo);
    }

    @Override
    public void saveStore(byte[] content, KeystorePersistenceInfo persistenceInfo) {
        doSaveStore(content, harmonyTlsResourceAuthority.authorizeStoreWrite(persistenceInfo.getFileLocation(), content),
                persistenceInfo);
    }

    /**
     * Reconciles a legacy database row with the store that lives on disk, by content. Neither the
     * row's modification time nor the file's takes part: a stored moment carries the engine's own
     * rounding and can represent a write up to a second away from the one it names, so ordering two
     * sources by it decides authority on a value that does not carry it.
     *
     * <p>The row is migration input, never an instruction to override a store that differs. Three
     * states reconcile and the rest refuse: a genuinely absent destination may adopt the row, a
     * destination holding exactly those bytes consumes the row without a write, and a destination
     * holding different bytes is an authority conflict that keeps both versions for an operator to
     * resolve under exclusive maintenance. Anything undetermined keeps the row and reports its
     * cause, because a store this method could not read is not a store it may replace.
     *
     * <p>This object is built by a factory with {@code new}, so no proxy wraps it and a
     * transactional annotation here would open nothing. The transaction belongs to the managed
     * component that delegates here, and this body runs inside it, under the mutation arbitration
     * its caller holds.
     */
    @Override
    public void saveStoreFromDBToDisk(KeystorePersistenceInfo persistenceInfo) {
        String storeName = persistenceInfo.getName();
        String filePath = persistenceInfo.getFileLocation();
        LOG.info("Reconciling the legacy store [{}] with the configuration repository [{}]", storeName, filePath);

        if (filePath == null) {
            if (persistenceInfo.isOptional()) {
                LOG.debug("The store location of [{}] is missing (and optional) so exiting.", storeName);
                return;
            }
            throw new DomibusCertificateException(String.format("Truststore with type [%s] is missing and is not optional.", storeName));
        }

        certificateHelper.validateStoreType(persistenceInfo.getType(), filePath);

        TruststoreEntity persisted = truststoreDao.findByNameSafely(storeName);
        if (persisted == null) {
            LOG.info("Store [{}] is not found in the DB, so there is nothing to reconcile.", storeName);
            return;
        }

        final DomibusConfigurationManagerSpi configurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();

        // Creation is reached only when the acquisition itself reports absence. A resource that
        // opened and then failed to read or to close is a failure of this operation, never an
        // absence, so the acquisition stands in its own statement and the reading cannot reach the
        // branch below it.
        final DomibusResource acquired;
        try {
            acquired = configurationProvider.getResource(filePath, DomibusResourceType.DOMIBUS_TRUSTSTORE);
        } catch (DomibusResourceNotFoundException absent) {
            LOG.info("No store exists at [{}], so the legacy store [{}] may be published there.", filePath, storeName);
            publishLegacyStore(persistenceInfo, persisted, configurationProvider);
            return;
        }

        // try-with-resources rather than the shared reading helper: it closes the resource before
        // the row is consumed, and when the read and the close both fail it keeps the read failure
        // as the principal cause with the close failure suppressed under it, where a close raised
        // from a finally would have replaced the cause that was already travelling.
        final byte[] contentOnDisk;
        try (DomibusResource destination = acquired) {
            contentOnDisk = IOUtils.toByteArray(destination.getInputStream());
        } catch (IOException e) {
            throw new CryptoException(String.format(
                    "Could not read the store [%s] at [%s] while reconciling the legacy store of domain [%s]."
                            + " The legacy row was retained.", storeName, filePath, currentDomainName()), e);
        }

        if (!Arrays.equals(persisted.getContent(), contentOnDisk)) {
            throw new CryptoException(String.format(
                    "Legacy store content conflicts with the store on disk for store [%s] at [%s] in domain [%s]."
                            + " Both versions were retained: the file was not written and the legacy row was not deleted."
                            + " Resolve the authority under an exclusive maintenance procedure, as described in the"
                            + " backup and recovery section of the installation guide.",
                    storeName, filePath, currentDomainName()));
        }

        // Identical bytes still get validated: what consumes the row has to be material the running
        // configuration can actually open, and equality alone does not establish that.
        validateLegacyStoreMaterial(persistenceInfo, persisted);

        LOG.info("The store [{}] on disk already holds the legacy content, so the row is consumed without a write.", storeName);
        truststoreDao.delete(persisted);
        LOG.info("The store [{}] was deleted from the DB.", storeName);
    }

    /** The only branch that writes: the legacy row is published where nothing exists, once its material opens. */
    private void publishLegacyStore(KeystorePersistenceInfo persistenceInfo, TruststoreEntity persisted,
                                    DomibusConfigurationManagerSpi configurationProvider) {
        validateLegacyStoreMaterial(persistenceInfo, persisted);

        String storeName = persistenceInfo.getName();
        String filePath = persistenceInfo.getFileLocation();
        DomibusResource legacyStore = new DomibusResource(storeName, storeName, filePath, null,
                new ByteArrayInputStream(persisted.getContent()), null);

        // A name that appeared since the observation makes this fail and keeps the row: adopting a
        // version this operation never saw would be settling authority on an unread store.
        configurationProvider.createResource(legacyStore);

        LOG.info("The legacy store [{}] was published at [{}].", storeName, filePath);
        truststoreDao.delete(persisted);
        LOG.info("The store [{}] was deleted from the DB.", storeName);
    }

    /**
     * Opens the row's bytes with the effective type and password of the running configuration, which
     * is the only credential that makes the published file usable afterwards. The legacy row carries
     * no credential of its own that may be adopted here.
     */
    private void validateLegacyStoreMaterial(KeystorePersistenceInfo persistenceInfo, TruststoreEntity persisted) {
        String storeName = persistenceInfo.getName();
        String fileName = FilenameUtils.getName(persistenceInfo.getFileLocation());
        String password = decrypt(storeName, persistenceInfo.getPassword());

        KeyStoreContentInfo legacyContent = certificateHelper.createStoreContentInfo(
                storeName, fileName, persisted.getContent(), password, persistenceInfo.getType(), false);
        legacyContent.loadKeyStore();
    }

    private String currentDomainName() {
        Domain domain = domainContextProvider.getCurrentDomainSafely();
        return domain == null ? "none" : domain.getName();
    }

    /**
     * What the backup found decides what may happen next. A copy of the previous content earns the
     * right to replace it, a confirmed absence earns the right to create it, and anything else
     * stops the operation before a byte is written: a store no recoverable copy protects is not
     * overwritten, and a result this method does not recognise is not read as permission either.
     * A backup the delivery itself refuses stops the operation as that refusal. The location is
     * the one the resource authority answered for the write, the store's real file when the
     * destination is a connector store.
     */
    protected void doSaveStore(byte[] storeContent, String storeFileLocation, KeystorePersistenceInfo persistenceInfo) {
        if (storeFileLocation == null) {
            storeFileLocation = persistenceInfo.getFileLocation();
        }
        final BackupOutcome outcome;
        try {
            outcome = backupService.backupFile(storeFileLocation, BACKUP_FOLDER);
        } catch (HarmonyImmutableDeliveryException refusal) {
            // the delivery itself refused the backup, which is the caller's answer and not a
            // backup failure: rethrown as its own type
            throw refusal;
        } catch (DomibusCoreException e) {
            throw new CryptoException("Could not backup store:", e);
        }

        final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();
        DomibusResource domibusResource = new DomibusResource(persistenceInfo.getName(), persistenceInfo.getName(),
                storeFileLocation, null, new ByteArrayInputStream(storeContent), null);

        if (outcome == BackupOutcome.BACKED_UP) {
            LOG.info("The previous [{}] is copied into [{}], replacing it", persistenceInfo.getName(), BACKUP_FOLDER);
            domibusConfigurationProvider.storeResource(domibusResource);
        } else if (outcome == BackupOutcome.NO_ORIGINAL) {
            LOG.info("There is no [{}] at [{}] to protect, creating it", persistenceInfo.getName(), storeFileLocation);
            domibusConfigurationProvider.createResource(domibusResource);
        } else {
            throw new CryptoException(String.format(
                    "Could not back up the store [%s]: the backup answered [%s]", persistenceInfo.getName(), outcome));
        }
    }

    private byte[] getContent(KeyStore store, KeystorePersistenceInfo persistenceInfo) {
        try (ByteArrayOutputStream byteStream = new ByteArrayOutputStream()) {
            String password = persistenceInfo.getPassword();
            String decryptedPassword = decrypt(persistenceInfo.getName(), password);
            store.store(byteStream, decryptedPassword.toCharArray());
            return byteStream.toByteArray();
        } catch (IOException | KeyStoreException | NoSuchAlgorithmException | CertificateException e) {
            throw new CryptoException("Could not persist store:", e);
        }
    }

    protected byte[] getStoreContentFromFile(String location, String name) {
        final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();
        try {
            final DomibusResource resource = domibusConfigurationProvider.getResource(location, name);
            DomibusResourceUtil domibusResourceUtil = new DomibusResourceUtil();
            return domibusResourceUtil.domibusResourceToByteArray(resource);
        } catch (Exception e) {
            throw new DomibusCertificateException("Could not read store from [" + location + "]", e);
        }
    }

    private String decrypt(String trustName, String password) {
        // encrypted values come from the configuration store, encrypted under the deployment key
        return passwordDecryptionService.decryptPropertyIfEncrypted(null,
                trustName + ".password", password);
    }

    class TrustStorePersistenceInfoImpl implements KeystorePersistenceInfo {

        @Override
        public String getName() {
            return DOMIBUS_TRUSTSTORE_NAME;
        }

        @Override
        public boolean isOptional() {
            return false;
        }

        @Override
        public String getFileLocation() {
            return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_TRUSTSTORE_LOCATION);
        }

        @Override
        public String getType() {
            return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_TRUSTSTORE_TYPE);
        }

        @Override
        public String getPassword() {
            return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);
        }

        @Override
        public String toString() {
            return getName() + ":" + getFileLocation() + ":" + getType() + ":" + passwordPresence(getPassword());
        }

        @Override
        public void updatePassword(String password) {
            domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD, password);
        }

        @Override
        public void updateType(String type) {
            domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_TRUSTSTORE_TYPE, type);
        }

        @Override
        public void updateFileLocation(String fileLocation) {
            domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_TRUSTSTORE_LOCATION, fileLocation);
        }

        @Override
        public String getFileLocationPropertyName() {
            return DOMIBUS_SECURITY_TRUSTSTORE_LOCATION;
        }

        @Override
        public String getTypePropertyName() {
            return DOMIBUS_SECURITY_TRUSTSTORE_TYPE;
        }

        @Override
        public String getPasswordPropertyName() {
            return DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD;
        }

        @Override
        public boolean isDownloadable() {
            return true;
        }

        @Override
        public boolean isReadOnly() {
            return false;
        }
    }

    class KeyStorePersistenceInfoImpl implements KeystorePersistenceInfo {

        @Override
        public String getName() {
            return DOMIBUS_KEYSTORE_NAME;
        }

        @Override
        public boolean isOptional() {
            return false;
        }

        @Override
        public String getFileLocation() {
            return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_KEYSTORE_LOCATION);
        }

        @Override
        public String getType() {
            return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_KEYSTORE_TYPE);
        }

        @Override
        public String getPassword() {
            return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_KEYSTORE_PASSWORD);
        }

        @Override
        public String getKeyEntryPassword() {
            return domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD);
        }

        @Override
        public String toString() {
            return getName() + ":" + getFileLocation() + ":" + getType() + ":" + passwordPresence(getPassword());
        }

        @Override
        public void updatePassword(String password) {
            domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_KEYSTORE_PASSWORD, password);
        }

        @Override
        public void updateType(String type) {
            domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_KEYSTORE_TYPE, type);
        }

        @Override
        public void updateFileLocation(String fileLocation) {
            domibusPropertyProvider.setProperty(DOMIBUS_SECURITY_KEYSTORE_LOCATION, fileLocation);
        }

        @Override
        public String getFileLocationPropertyName() {
            return DOMIBUS_SECURITY_KEYSTORE_LOCATION;
        }

        @Override
        public String getTypePropertyName() {
            return DOMIBUS_SECURITY_KEYSTORE_TYPE;
        }

        @Override
        public String getPasswordPropertyName() {
            return DOMIBUS_SECURITY_KEYSTORE_PASSWORD;
        }

        @Override
        public boolean isDownloadable() {
            return true;
        }

        @Override
        public boolean isReadOnly() {
            return false;
        }
    }

}
