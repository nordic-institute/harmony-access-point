package eu.domibus.core.property.encryption;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.HarmonyAmbientDomain;
import eu.domibus.api.multitenancy.lock.DBSynchronizationHelper;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.property.store.HarmonyStoredPropertyDao;
import eu.domibus.core.util.EncryptionUtilImpl;
import eu.domibus.core.util.HarmonyFileWriter;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.persistence.NoResultException;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.ArrayUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * The custody of the property-encryption key file: the boot gate deciding between proceeding,
 * creating a fresh key and refusing to start, and the one creation of the key.
 *
 * <p>The file is named {@code encrypted.key} and holds {@code base64(IV || key)}, the layout the
 * encryption DAO reads. It is created once, owner-only, through a staged file that is published
 * only where the name is still free, so a reader never sees a half-written key and an existing key
 * is never overwritten.
 *
 * <p>The gate is one idempotent {@link #provision} with four arms. A present key proceeds (the
 * first decrypt is the implicit verification). An absent key while the configuration store holds
 * {@code ENC(...)} values refuses with remediation, because a fresh key would leave those values
 * undecryptable. An absent key with no encrypted values gets one. A presence that cannot be
 * determined is none of the three: it refuses, because generating over a key that may be there
 * would destroy it.
 *
 * <p>The rotation's side file marks a pending key change. This fourth arm runs before the others
 * and refuses while that file exists, preserving both keys until the offline tool completes the
 * rotation. Stored values may already use the side key even while the old key is still live.
 *
 * <p>The creation arm arbitrates, and it does so here rather than at any caller, because several
 * callers reach it: the encryption bootstrap, the root context's refresh hook, a domain being added
 * and a plugin context. In a cluster the file lives on the shared security volume, so every node
 * reads the same key and two first boots must settle one between them. The arm therefore takes a
 * row of the lock table as the first statement of a transaction of its own, re-observes the file
 * under it, reads the encrypted-row guard in that same transaction and holds the row through
 * publication. The row lives in the general schema, or in the sole schema in single tenancy,
 * because a per-domain row would not serialize writers of one shared file, and the same row is
 * taken standalone, since this arm needs the database guard anyway.
 *
 * <p>Bootstrap already holds its own lock when it arrives here, so this unit runs while that outer
 * transaction is suspended holding its connection. That is a deliberate exception: this unit takes
 * a different row, never acquires an outer responsibility, and fails custody when a connection or
 * the lock cannot be had rather than creating a key uncoordinated.
 */
@Service
public class HarmonyEncryptionKeyFile {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyEncryptionKeyFile.class);

    private static final String SIDE_FILE_SUFFIX = ".new";

    /** The row that arbitrates the initial creation, in the general schema or the sole one. */
    public static final String KEY_CREATION_LOCK_KEY = "harmony-encryption-key-creation.lock";

    private final ObjectProvider<PasswordEncryptionContextFactory> passwordEncryptionContextFactory;

    private final DomainContextProvider domainContextProvider;

    private final DBSynchronizationHelper dbSynchronizationHelper;

    private final HarmonyStoredPropertyDao harmonyStoredPropertyDao;

    private final TransactionTemplate keyCreation;

    public HarmonyEncryptionKeyFile(ObjectProvider<PasswordEncryptionContextFactory> passwordEncryptionContextFactory,
        @Lazy DomainContextProvider domainContextProvider,
        @Lazy DBSynchronizationHelper dbSynchronizationHelper,
        @Lazy HarmonyStoredPropertyDao harmonyStoredPropertyDao,
        @Lazy PlatformTransactionManager transactionManager
    ) {
        this.passwordEncryptionContextFactory = passwordEncryptionContextFactory;
        this.domainContextProvider = domainContextProvider;
        this.dbSynchronizationHelper = dbSynchronizationHelper;
        this.harmonyStoredPropertyDao = harmonyStoredPropertyDao;
        this.keyCreation = new TransactionTemplate(transactionManager);
        this.keyCreation.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Runs the gate against the globally configured key location. This is the boot initializer's
     * entry point. Encryption contexts of specific domains pass their own location through
     * {@link #provision}.
     */
    public void provisionAtConfiguredLocation() {
        provision(passwordEncryptionContextFactory.getObject()
                .getPasswordEncryptionContext(null)
                .getEncryptedKeyLocation());
    }

    /**
     * The gate over the key file at the given location (the full path of the {@code encrypted.key}
     * file): proceed when present, refuse when the configuration store holds values encrypted under
     * a key that is gone, create under arbitration otherwise.
     *
     * @throws HarmonyEncryptionKeyException when a rotation side file remains,
     *                                       when the key is absent while encrypted store values
     *                                       exist, when its presence cannot be determined, and
     *                                       when the arbitration or the creation itself fails
     */
    public void provision(String encryptedKeyLocation) {
        Path pendingKey = sideFile(Paths.get(encryptedKeyLocation));
        if (keyIsPresent(pendingKey.toString())) {
            throw new HarmonyEncryptionKeyException("An interrupted encryption-key rotation left ["
                    + pendingKey + "] beside the key at [" + encryptedKeyLocation
                    + "]: the stored values may already be encrypted under the new key while the old one"
                    + " is still live. Re-run harmony-rotate-encryption-key to complete the rotation"
                    + " before starting the service.");
        }
        if (keyIsPresent(encryptedKeyLocation)) {
            LOG.debug("The property-encryption key [{}] exists", encryptedKeyLocation);
            return;
        }
        createUnderArbitration(encryptedKeyLocation);
    }

    /**
     * A presence that could not be determined is not an absence. Answering that the key is missing
     * would send this gate on to generate one over whatever the path holds, so the uncertainty is
     * raised as a custody failure instead.
     */
    private boolean keyIsPresent(String encryptedKeyLocation) {
        DomibusConfigurationManagerSpi configurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();
        try {
            return configurationProvider.exists(encryptedKeyLocation);
        } catch (RuntimeException indeterminate) {
            throw new HarmonyEncryptionKeyException(String.format(
                    "Could not inspect the key or rotation side file at [%s]", encryptedKeyLocation), indeterminate);
        }
    }

    /**
     * The creation arm clears the domain so the row and the guard read resolve against the
     * general schema. The original key location is retained for provider checks and diagnostics.
     */
    private void createUnderArbitration(String encryptedKeyLocation) {
        HarmonyAmbientDomain.call(domainContextProvider, () -> {
            domainContextProvider.clearCurrentDomain();
            try {
                keyCreation.executeWithoutResult(status -> createIfStillAbsent(encryptedKeyLocation));
            } catch (HarmonyEncryptionKeyException custodyFailure) {
                throw custodyFailure;
            } catch (RuntimeException arbitrationFailure) {
                // A failed connection, lock or commit is no permission to settle a key uncoordinated.
                throw new HarmonyEncryptionKeyException(String.format(
                        "Could not settle the property-encryption key at [%s]", encryptedKeyLocation), arbitrationFailure);
            }
            return null;
        });
    }

    /**
     * Inside the transaction, with the row taken first. A peer that finished while this node waited
     * is adopted rather than overwritten, and the guard is read on this transaction's own
     * connection, so it sees what that peer committed.
     */
    private void createIfStillAbsent(String encryptedKeyLocation) {
        takeCreationRow();
        if (keyIsPresent(encryptedKeyLocation)) {
            LOG.info("The property-encryption key at [{}] was settled by another node, using it", encryptedKeyLocation);
            return;
        }
        if (harmonyStoredPropertyDao.hasEncryptedRows()) {
            throw new HarmonyEncryptionKeyException(missingKeyRefusal(encryptedKeyLocation));
        }
        create(Paths.get(encryptedKeyLocation));
        LOG.info("Generated the property-encryption key at [{}]", encryptedKeyLocation);
    }

    private void takeCreationRow() {
        try {
            dbSynchronizationHelper.acquireLock(KEY_CREATION_LOCK_KEY);
        } catch (NoResultException missingRow) {
            throw new HarmonyEncryptionKeyException("The property-encryption key creation lock row ["
                    + KEY_CREATION_LOCK_KEY + "] is missing from TB_LOCK, which means this database was not"
                    + " migrated to the schema this version needs.", missingRow);
        }
    }

    /**
     * The initial creation, which refuses a destination that is taken instead of replacing it. The
     * arbitration is what excludes the peers that share it, and this refusal is what keeps a name
     * that appeared anyway from being overwritten.
     */
    private static void create(Path keyFile) {
        try {
            HarmonyFileWriter.writeNew(keyFile,
                    Base64.encodeBase64String(generateContent()).getBytes(StandardCharsets.UTF_8), HarmonyFileWriter.OWNER_ONLY);
        } catch (IOException creationFailure) {
            throw new HarmonyEncryptionKeyException(
                    String.format("Could not write the encryption key [%s]", keyFile), creationFailure);
        }
    }

    public static Path sideFile(Path liveKeyFile) {
        return liveKeyFile.resolveSibling(liveKeyFile.getFileName() + SIDE_FILE_SUFFIX);
    }

    /** The native cipher inputs read from the same layout that initial creation writes. */
    public record KeyMaterial(SecretKey key, GCMParameterSpec spec) {
        public static KeyMaterial readFrom(Path keyFile) throws IOException {
            byte[] content = Base64.decodeBase64(Files.readString(keyFile, StandardCharsets.UTF_8));
            EncryptionUtilImpl encryptionUtil = new EncryptionUtilImpl();
            return new KeyMaterial(
                    encryptionUtil.getSecretKey(ArrayUtils.subarray(content,
                            EncryptionUtilImpl.INIT_VECTOR_LENGTH, content.length)),
                    encryptionUtil.getSecretKeySpec(ArrayUtils.subarray(content,
                            0, EncryptionUtilImpl.INIT_VECTOR_LENGTH)));
        }
    }

    /** A resumed rotation reuses the persisted key that may already protect committed rows. */
    public static KeyMaterial settleRotationKey(Path sideFile) throws IOException {
        if (Files.exists(sideFile)) {
            LOG.info("Resuming an interrupted rotation with the key at [{}].", sideFile);
        } else {
            create(sideFile);
        }
        return KeyMaterial.readFrom(sideFile);
    }

    /** Publication follows the row commit and consumes the pending-rotation mark. */
    public static void publishRotationKey(Path sideFile, Path liveKeyFile) throws IOException {
        Files.move(sideFile, liveKeyFile, StandardCopyOption.ATOMIC_MOVE);
    }

    private static String missingKeyRefusal(String encryptedKeyLocation) {
        return String.format(
                "The property-encryption key is missing at [%s] while the configuration store holds values"
                        + " encrypted under it. Restore the key file from your security-directory backup and"
                        + " start again: a freshly generated key would leave those stored values undecryptable.",
                encryptedKeyLocation);
    }

    /** Fresh random key material in the on-disk layout: the IV first, then the key. */
    private static byte[] generateContent() {
        EncryptionUtilImpl encryptionUtil = new EncryptionUtilImpl();
        return ArrayUtils.addAll(encryptionUtil.generateIV(), encryptionUtil.generateSecretKey().getEncoded());
    }
}
