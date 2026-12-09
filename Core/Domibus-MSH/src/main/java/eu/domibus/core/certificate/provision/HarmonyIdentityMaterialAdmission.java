package eu.domibus.core.certificate.provision;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.HarmonyAmbientDomain;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException.DeliveryShape;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordDecryptionService;
import eu.domibus.core.certificate.HarmonyStoreFile;
import eu.domibus.core.certificate.HarmonyStoreMutationCoordinator;
import eu.domibus.core.certificate.HarmonyStorePasswordFile;
import eu.domibus.core.certificate.provision.HarmonyCertificateGenerator.CertificateProfile;
import eu.domibus.core.property.GlobalPropertyMetadataManager;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.PropertyProviderHelper;
import eu.domibus.core.property.PropertyRetrieveManager;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.property.store.HarmonyStoredPropertySource.StoredRow;
import eu.domibus.core.property.vault.PropertyVaultHelper;
import eu.domibus.core.util.HarmonyDeliveryDiagnosis;
import eu.domibus.core.util.HarmonyFileWriter;
import eu.domibus.core.util.HarmonyPasswordGenerator;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_PERSISTENCE_TYPE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_TYPE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_PROFILES_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_TYPE;
import static eu.domibus.core.crypto.spi.AbstractCryptoServiceSpi.KEYSTORE_PERSISTENCE_TYPE_PKCS11;

/**
 * Admits the AS4 identity stores of the deployment the platform prepares before their first
 * reader: in single tenancy, for the default domain, at the root context's refresh and inside the
 * store mutation arbitration, it publishes a declared payload whose bytes differ from the
 * effective file, assesses what is there, establishes new material only where no establishment
 * is on record and nothing is on disk, adopts and validates existing material down to the
 * private key the domain signs with, keeps the validated passwords as encrypted rows of the
 * configuration store, confirms the durable copy and the effective resolution separately and
 * fresh, and only then returns. A refusal ends the start and preserves every file and every
 * committed row.
 *
 * <p>Under multitenancy the admission does not run: each domain names its own identity stores
 * and reads them as its configuration declares them, at first use, and the platform publishes,
 * generates, validates and records nothing for any of them. A declared identity payload has no
 * destination there and is reported as not applied.
 *
 * <p>Every effective value is read through the property provider for the domain and every row
 * is written for it, so the root context never stands in for the identity's domain. The body
 * runs inside the arbitration's lock transaction while the store's own writes and the record's
 * units open transactions of their own, the exception
 * {@link eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile} documents, and the only wait
 * is the lock row.
 *
 * <p>The password that opens a store is resolved by one rule, the provider's own answer labelled
 * by where it came from: what a native provider manages, else the operator's declaration while
 * it stands, else the stored row, else the file an earlier install or the 2.x migration left
 * beside the store, read once and copied into the row with a notice. A value a channel carries
 * is the value, the empty string included: it opens what it names or refuses, and never falls
 * back. The private entry's own password follows the same rule under the legacy single-alias
 * selection and, when no channel carries one, takes the store's password, which is what a store
 * established here protects its entry with. When the security profiles are active each profile
 * names its own entry's password, so the global one is neither validated nor kept here.
 *
 * <p>The certificate under the alias is exported beside the stores only by the generation that
 * produced it: an export is a convenience for the operator, never establishment evidence, and a
 * later start neither compares nor repairs it.
 */
@Service
public class HarmonyIdentityMaterialAdmission {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyIdentityMaterialAdmission.class);

    static final String KEYSTORE_PAYLOAD_VARIABLE = "HARMONY_IDENTITY_KEYSTORE_B64";

    static final String TRUSTSTORE_PAYLOAD_VARIABLE = "HARMONY_IDENTITY_TRUSTSTORE_B64";

    static final String CERTIFICATE_PATH_VARIABLE = "HARMONY_IDENTITY_CERT_PATH";

    static final String CERTIFICATE_SUBJECT_VARIABLE = "HARMONY_IDENTITY_CERT_DN";

    static final String NODE_ID_VARIABLE = "HARMONY_NODE_ID";

    static final String KEYSTORE_DESCRIPTION = "AP identity keystore";

    static final String TRUSTSTORE_DESCRIPTION = "AP identity truststore";

    private final DomainContextProvider domainContextProvider;

    private final DomibusConfigurationService domibusConfigurationService;

    private final HarmonyStoreMutationCoordinator storeMutationCoordinator;

    private final HarmonyPropertyStore harmonyPropertyStore;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final PasswordDecryptionService passwordDecryptionService;

    private final DomibusLocalCacheService domibusLocalCacheService;

    private final HarmonyProvenance harmonyProvenance;

    private final HarmonyPropertyScope harmonyPropertyScope;

    private final GlobalPropertyMetadataManager globalPropertyMetadataManager;

    private final PropertyProviderHelper propertyProviderHelper;

    private final PropertyRetrieveManager propertyRetrieveManager;

    private final PropertyVaultHelper propertyVaultHelper;

    private final HarmonyIdentityEstablishmentRecord establishmentRecord;

    private final UnaryOperator<String> environment;

    /**
     * The container's constructor, marked because the class also offers the one a test binds the
     * environment through.
     */
    @Autowired
    public HarmonyIdentityMaterialAdmission(DomainContextProvider domainContextProvider,
                                            DomibusConfigurationService domibusConfigurationService,
                                            HarmonyStoreMutationCoordinator storeMutationCoordinator,
                                            HarmonyPropertyStore harmonyPropertyStore,
                                            DomibusPropertyProvider domibusPropertyProvider,
                                            PasswordDecryptionService passwordDecryptionService,
                                            DomibusLocalCacheService domibusLocalCacheService,
                                            HarmonyProvenance harmonyProvenance,
                                            HarmonyPropertyScope harmonyPropertyScope,
                                            GlobalPropertyMetadataManager globalPropertyMetadataManager,
                                            PropertyProviderHelper propertyProviderHelper,
                                            PropertyRetrieveManager propertyRetrieveManager,
                                            PropertyVaultHelper propertyVaultHelper,
                                            HarmonyIdentityEstablishmentRecord establishmentRecord) {
        this(domainContextProvider, domibusConfigurationService, storeMutationCoordinator,
                harmonyPropertyStore, domibusPropertyProvider, passwordDecryptionService, domibusLocalCacheService,
                harmonyProvenance, harmonyPropertyScope, globalPropertyMetadataManager, propertyProviderHelper,
                propertyRetrieveManager, propertyVaultHelper, establishmentRecord, System::getenv);
    }

    /**
     * The environment reader covers the process-environment values a decision of this class
     * depends on: the payloads, the certificate's subject and export path, the node id. A test
     * binds them here instead of setting variables for the whole JVM.
     */
    HarmonyIdentityMaterialAdmission(DomainContextProvider domainContextProvider,
                                     DomibusConfigurationService domibusConfigurationService,
                                     HarmonyStoreMutationCoordinator storeMutationCoordinator,
                                     HarmonyPropertyStore harmonyPropertyStore,
                                     DomibusPropertyProvider domibusPropertyProvider,
                                     PasswordDecryptionService passwordDecryptionService,
                                     DomibusLocalCacheService domibusLocalCacheService,
                                     HarmonyProvenance harmonyProvenance,
                                     HarmonyPropertyScope harmonyPropertyScope,
                                     GlobalPropertyMetadataManager globalPropertyMetadataManager,
                                     PropertyProviderHelper propertyProviderHelper,
                                     PropertyRetrieveManager propertyRetrieveManager,
                                     PropertyVaultHelper propertyVaultHelper,
                                     HarmonyIdentityEstablishmentRecord establishmentRecord,
                                     UnaryOperator<String> environment) {
        this.domainContextProvider = domainContextProvider;
        this.domibusConfigurationService = domibusConfigurationService;
        this.storeMutationCoordinator = storeMutationCoordinator;
        this.harmonyPropertyStore = harmonyPropertyStore;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.passwordDecryptionService = passwordDecryptionService;
        this.domibusLocalCacheService = domibusLocalCacheService;
        this.harmonyProvenance = harmonyProvenance;
        this.harmonyPropertyScope = harmonyPropertyScope;
        this.globalPropertyMetadataManager = globalPropertyMetadataManager;
        this.propertyProviderHelper = propertyProviderHelper;
        this.propertyRetrieveManager = propertyRetrieveManager;
        this.propertyVaultHelper = propertyVaultHelper;
        this.establishmentRecord = establishmentRecord;
        this.environment = environment;
    }

    /**
     * Admits the identity stores of the default domain, inside the arbitration and with that
     * domain as the ambient context, restored exactly afterwards, absence included. Under
     * multitenancy nothing runs: the skip is logged and a declared payload is reported.
     */
    public void admit() {
        if (propertyProviderHelper.isMultiTenantAware()) {
            reportUnappliedPayloads();
            LOG.info("Skipping the AS4 identity admission: it serves single tenancy deployments only.");
            return;
        }
        Domain domain = DomainService.DEFAULT_DOMAIN;
        HarmonyAmbientDomain.call(domainContextProvider, () -> {
            domainContextProvider.setCurrentDomain(domain);
            storeMutationCoordinator.run(() -> admit(domain));
            LOG.info("The AS4 identity stores are admitted");
            return null;
        });
    }

    /** A payload declared where it has no destination is said so, once per variable, and never decoded. */
    private void reportUnappliedPayloads() {
        for (String payloadVariable : List.of(KEYSTORE_PAYLOAD_VARIABLE, TRUSTSTORE_PAYLOAD_VARIABLE)) {
            if (StringUtils.isNotBlank(environment.apply(payloadVariable))) {
                LOG.warn("The payload {} is declared but not applied: the AS4 identity admission does not run"
                        + " under multitenancy.", payloadVariable);
            }
        }
    }

    /**
     * The six steps under the protection: fresh state, replay, assess and validate, adopt or
     * write, confirm twice. Establishment writes its rows before its files and the completion
     * row after every artifact, so an interruption anywhere leaves a state the next start
     * completes under the rows it finds.
     */
    private void admit(Domain domain) {
        refreshAndEvict();
        Identity identity = identityOf(domain);

        replay(KEYSTORE_PAYLOAD_VARIABLE, identity.keystore());
        replay(TRUSTSTORE_PAYLOAD_VARIABLE, identity.truststore());

        boolean recorded = !identity.keystoreInHardware() && establishmentRecord.isRecorded();
        boolean keystorePresent = identity.keystoreInHardware() || HarmonyStoreFile.exists(identity.keystore().path());
        boolean truststorePresent = HarmonyStoreFile.exists(identity.truststore().path());
        if (recorded && !(keystorePresent && truststorePresent)) {
            throw new HarmonyProvisionRefusal(HarmonyProvisionRefusal.Reason.IDENTITY_MATERIAL_LOST,
                    lostIdentityRemediation(identity));
        }

        List<Custody> custodies = new ArrayList<>();
        if (!identity.keystoreInHardware()) {
            custodies.addAll(keystorePresent ? validateKeystore(domain, identity) : establishKeystore(domain, identity));
        }
        custodies.add(truststorePresent ? validateTruststore(domain, identity) : establishTruststore(domain, identity));
        if (!identity.keystoreInHardware() && keystorePresent && truststorePresent) {
            LOG.info("AP identity material found on this volume: keystore and truststore present, nothing generated.");
        }

        for (Custody custody : custodies) {
            custody.adopt();
        }
        if (!identity.keystoreInHardware() && !recorded) {
            establishmentRecord.record(environment.apply(NODE_ID_VARIABLE));
        }

        refreshAndEvict();
        for (Custody custody : custodies) {
            custody.confirm();
        }

        if (!identity.keystoreInHardware()) {
            noticeImmutableDelivery(domain, "keystore", identity.keystore().path(), "");
        }
        noticeImmutableDelivery(domain, "truststore", identity.truststore().path(),
                " This includes certificate updates from administration and dynamic discovery.");
    }

    /**
     * Says once per admission when a later change to an admitted store will be refused because its
     * delivery cannot take a complete replacement. The store is served either way, so this writes
     * and refuses nothing: it only spares the operator the discovery at the first change.
     */
    private void noticeImmutableDelivery(Domain domain, String storeLabel, Path store, String consequence) {
        HarmonyDeliveryDiagnosis.deliveryShape(store).ifPresent(shape -> LOG.warn(
                "Changes to the AP identity {} in domain [{}] at [{}] will be refused: the destination is a {}"
                        + " that cannot take a complete replacement.{}",
                storeLabel, domain.getCode(), store,
                shape == DeliveryShape.SINGLE_FILE_MOUNT ? "single-file mount" : "read-only delivery", consequence));
    }

    private void refreshAndEvict() {
        harmonyPropertyStore.refreshSnapshot();
        domibusLocalCacheService.clearCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE);
    }

    // --- What the domain's effective configuration names ----------------------------------------

    /** One store as the domain's effective configuration names it. */
    private record Store(String description, Path path, String type, String locationProperty, String passwordProperty) {
    }

    /**
     * The identity of one domain: its two stores, the key entry's alias, where the keystore lives
     * and whether the security profiles select the private entries, in which case the single alias
     * and the global private password are read by no consumer and each profile validates its own.
     */
    private record Identity(Store keystore, Store truststore, String keyAlias, boolean keystoreInHardware,
                            boolean securityProfilesActive) {
    }

    private Identity identityOf(Domain domain) {
        String persistenceType = domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_KEYSTORE_PERSISTENCE_TYPE);
        boolean inHardware = persistenceType != null && KEYSTORE_PERSISTENCE_TYPE_PKCS11.equalsIgnoreCase(persistenceType.trim());
        return new Identity(
                store(domain, KEYSTORE_DESCRIPTION, DOMIBUS_SECURITY_KEYSTORE_LOCATION, DOMIBUS_SECURITY_KEYSTORE_TYPE,
                        DOMIBUS_SECURITY_KEYSTORE_PASSWORD),
                store(domain, TRUSTSTORE_DESCRIPTION, DOMIBUS_SECURITY_TRUSTSTORE_LOCATION, DOMIBUS_SECURITY_TRUSTSTORE_TYPE,
                        DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD),
                domibusPropertyProvider.getProperty(domain, DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS),
                inHardware,
                BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(domain, DOMIBUS_SECURITY_PROFILES_ACTIVE)));
    }

    private Store store(Domain domain, String description, String locationProperty, String typeProperty,
                        String passwordProperty) {
        String location = domibusPropertyProvider.getProperty(domain, locationProperty);
        if (StringUtils.isBlank(location)) {
            throw new IllegalStateException("The " + description + " has no location: [" + locationProperty
                    + "] resolves to nothing for domain [" + domain.getCode() + "].");
        }
        return new Store(description, HarmonyStoreFile.absolutePath(domibusConfigurationService.getConfigLocation(), location),
                domibusPropertyProvider.getProperty(domain, typeProperty),
                locationProperty, passwordProperty);
    }

    // --- Replay ----------------------------------------------------------------------------------

    /**
     * A declared payload is the store's truth while it stays declared: different bytes are
     * published whole at the effective location, equal bytes change nothing, and a payload that
     * does not decode or a file that cannot be compared refuses with the file as it was.
     */
    private void replay(String payloadVariable, Store store) {
        String payload = environment.apply(payloadVariable);
        if (StringUtils.isBlank(payload)) {
            return;
        }
        byte[] declared;
        try {
            // whitespace is the one freedom a wrapped payload takes: space, tab, line feed, vertical
            // tab, form feed and carriage return are removed before decoding, and any other character
            // outside the alphabet is a corrupt payload and never a store
            declared = Base64.getDecoder().decode(payload.replaceAll("\\s", ""));
        } catch (IllegalArgumentException undecodable) {
            throw new IllegalStateException("The payload " + payloadVariable + " for the " + store.description()
                    + " at [" + store.path() + "] is not valid Base64, so the store was left as it is.", undecodable);
        }
        if (HarmonyStoreFile.exists(store.path())) {
            byte[] current;
            try {
                current = Files.readAllBytes(store.path());
            } catch (IOException unreadable) {
                throw new IllegalStateException("The " + store.description() + " at [" + store.path()
                        + "] could not be compared with the payload " + payloadVariable + ", so it was left as it is.",
                        unreadable);
            }
            if (Arrays.equals(current, declared)) {
                LOG.info("The payload {} equals the {} at [{}]: nothing published.", payloadVariable,
                        store.description(), store.path());
                return;
            }
        }
        try {
            HarmonyFileWriter.writeAtomically(store.path(), declared, HarmonyFileWriter.SERVICE_GROUP_READABLE);
        } catch (IOException writeFailure) {
            throw new IllegalStateException("The payload " + payloadVariable + " could not be published at ["
                    + store.path() + "].", writeFailure);
        }
        LOG.info("The payload {} was published as the {} at [{}].", payloadVariable, store.description(), store.path());
    }

    // --- The credentials: where each comes from and what its row must hold ----------------------

    /** Which channel answered a credential, named in every refusal and deciding what the row does. */
    private enum Origin {
        /** A native provider manages it: used as served, never copied into a row. */
        VAULT,
        /** The operator's declaration governs: used as given, kept in the row after it opened its store. */
        DECLARED,
        /** The stored row serves it. */
        STORED,
        /** The file an earlier install or the 2.x migration left beside the store: read once, moved into the row. */
        FILE,
        /** The configuration serves it from a source that is neither a declaration nor a row. */
        CONFIGURED,
        /** Generated here for material about to be created, and kept in the row before the material exists. */
        GENERATED,
        /**
         * The key entry's password when no channel of its own carries one: the store's password,
         * kept in the key password's own row because its readers resolve that property.
         */
        STORE_PASSWORD,
        /** No channel carries a value. */
        ABSENT
    }

    /**
     * A credential as its channel carries it. Present means a channel carries a value, the empty
     * string included: the literal content is what opens the store or refuses, and nothing here
     * turns an empty value into absence.
     */
    private record Credential(String value, Origin origin, Path file) {

        boolean present() {
            return value != null;
        }

        boolean storedInRow() {
            return origin != Origin.VAULT;
        }
    }

    /**
     * The credential a password property resolves to for the domain: the provider's own answer,
     * labelled by the channel that governs it, except for the handover file, which the provider
     * never reads and which serves only when nothing above it does.
     */
    private Credential resolve(Domain domain, String passwordProperty, Path handoverFile) {
        String effective = domibusPropertyProvider.getProperty(domain, passwordProperty);
        String scope = harmonyPropertyScope.effectiveScope(domain, passwordProperty);
        if (vaultManages(domain, passwordProperty)) {
            return new Credential(effective, Origin.VAULT, handoverFile);
        }
        if (operatorGoverns(scope, passwordProperty)) {
            return new Credential(effective, Origin.DECLARED, handoverFile);
        }
        if (harmonyPropertyStore.storedRow(scope, passwordProperty).isPresent()) {
            return new Credential(effective, Origin.STORED, handoverFile);
        }
        if (HarmonyStorePasswordFile.exists(handoverFile)) {
            String filed = HarmonyStorePasswordFile.read(handoverFile);
            if (filed != null) {
                return new Credential(filed, Origin.FILE, handoverFile);
            }
        }
        return new Credential(effective, effective == null ? Origin.ABSENT : Origin.CONFIGURED, handoverFile);
    }

    private boolean operatorGoverns(String scope, String propertyName) {
        return harmonyProvenance.governingFeed(scope, propertyName)
                .filter(Feed::operatorControlled)
                .isPresent();
    }

    /**
     * Whether the value the provider served for the property came from the Vault: the active flag
     * and the regexes read as the read path reads them, through the environment and never
     * recursively through the Vault, and the classification asked of the property's name, the
     * key the read path classifies in single tenancy.
     */
    private boolean vaultManages(Domain domain, String propertyName) {
        boolean vaultActive = BooleanUtils.toBoolean(
                propertyRetrieveManager.getGlobalOrDomainPropertyFromEnvironment(DOMIBUS_PROPERTY_VAULT_ACTIVE, domain));
        if (!vaultActive) {
            return false;
        }
        DomibusPropertyMetadata metadata = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        return propertyVaultHelper.isPropertyManagedInVault(propertyName, metadata,
                name -> propertyRetrieveManager.getGlobalOrDomainPropertyFromEnvironment(name, domain));
    }

    /** The sentence that names where a rejected credential came from, so the operator can find it. Never its value. */
    private static String channelSentence(String description, Credential credential) {
        return switch (credential.origin()) {
            case VAULT -> credential.present()
                    ? "The " + description + " password came from the Vault."
                    : "The " + description + " password is managed by the Vault, which holds no value for it.";
            case DECLARED -> "The " + description + " password came from the operator environment.";
            case STORED -> "The " + description + " password came from its stored row.";
            case FILE -> "The " + description + " password came from the password file '" + credential.file() + "'.";
            case CONFIGURED -> "The " + description + " password came from the configuration.";
            case GENERATED -> "The " + description + " password was generated by the platform.";
            case STORE_PASSWORD -> "No own " + description + " password is set, so the store's password is used for the entry.";
            case ABSENT -> "No " + description + " password is available: no operator value is set, no row is"
                    + " stored and the password file '" + credential.file() + "' does not exist.";
        };
    }

    /**
     * One validated credential and the row it must leave behind: adopted when the row already
     * holds it, written when it differs or is absent, never written for a credential a native
     * provider manages. Confirmed from the freshly read rows and from the provider's own answer.
     */
    private final class Custody {

        private final Domain domain;

        private final String passwordProperty;

        private final String description;

        private final Credential credential;

        private boolean adopted;

        private Custody(Domain domain, String passwordProperty, String description, Credential credential) {
            this.domain = domain;
            this.passwordProperty = passwordProperty;
            this.description = description;
            this.credential = credential;
        }

        private void adopt() {
            if (adopted || !credential.storedInRow()) {
                return;
            }
            adopted = true;
            if (credential.origin() == Origin.FILE) {
                LOG.info("The {} password was read from the file [{}], which is no longer read: the password is kept"
                        + " in the configuration store from now on.", description, credential.file());
            }
            if (Objects.equals(storedValue(), credential.value())) {
                return;
            }
            harmonyPropertyStore.saveRow(domain, passwordProperty, credential.value());
        }

        private void confirm() {
            if (credential.storedInRow() && !Objects.equals(storedValue(), credential.value())) {
                throw new IllegalStateException("The stored row of [" + passwordProperty + "] for domain ["
                        + domain.getCode() + "] does not hold the " + description
                        + " password that opened the store after it was written.");
            }
            String served = domibusPropertyProvider.getProperty(domain, passwordProperty);
            if (!Objects.equals(served, credential.value())) {
                throw new IllegalStateException("The effective value of [" + passwordProperty + "] for domain ["
                        + domain.getCode() + "] is not the " + description + " password that opened the store.");
            }
        }

        /** The row's value as the installed snapshot holds it, decrypted, or null without a row. */
        private String storedValue() {
            StoredRow row = harmonyPropertyStore.storedRow(
                    harmonyPropertyScope.effectiveScope(domain, passwordProperty), passwordProperty).orElse(null);
            if (row == null) {
                return null;
            }
            return passwordDecryptionService.decryptPropertyIfEncrypted(null, passwordProperty, row.storedValue());
        }
    }

    // --- Existing material ------------------------------------------------------------------------

    /**
     * The keystore opens under its password and, under the legacy single-alias selection, the
     * private entry under the alias opens under the key password before that password becomes a
     * custody candidate. With the security profiles active the global private password serves no
     * consumer, so it is neither validated nor kept and any row it already has is left alone.
     */
    private List<Custody> validateKeystore(Domain domain, Identity identity) {
        Store keystore = identity.keystore();
        Credential storePassword = resolve(domain, keystore.passwordProperty(),
                HarmonyStorePasswordFile.storePasswordFile(keystore.path()));
        KeyStore opened = requireOpens(keystore, storePassword);
        Custody storeCustody = new Custody(domain, keystore.passwordProperty(), keystore.description(), storePassword);
        if (identity.securityProfilesActive()) {
            return List.of(storeCustody);
        }
        String alias = requiredAlias(domain, identity, "validated");
        Credential keyPassword = resolveKeyPassword(domain, identity, storePassword);
        requireKeyEntryOpens(keystore, opened, alias, keyPassword);
        return List.of(storeCustody,
                new Custody(domain, DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, keystore.description() + " key", keyPassword));
    }

    private Custody validateTruststore(Domain domain, Identity identity) {
        Store truststore = identity.truststore();
        Credential password = resolve(domain, truststore.passwordProperty(),
                HarmonyStorePasswordFile.storePasswordFile(truststore.path()));
        requireOpens(truststore, password);
        return new Custody(domain, truststore.passwordProperty(), truststore.description(), password);
    }

    /**
     * The key entry's password: its own channels first, else the store's password, which is what
     * a keystore established here protects its entry with and what an adopted keystore of an
     * earlier install may rely on. The fallback is never taken past a value that exists: a
     * declared, filed, stored or configured key password must open the entry itself, and a
     * Vault-managed one is the Vault's to hold.
     */
    private Credential resolveKeyPassword(Domain domain, Identity identity, Credential storePassword) {
        Credential own = resolve(domain, DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD,
                HarmonyStorePasswordFile.keyEntryPasswordFile(identity.keystore().path()));
        if (own.present() || own.origin() == Origin.VAULT) {
            return own;
        }
        return new Credential(storePassword.value(), Origin.STORE_PASSWORD, own.file());
    }

    /**
     * The store opens under its credential, in one open, or the start refuses naming the channel.
     * A store that cannot be read at all refuses as its own fault, see
     * {@link HarmonyStoreFile#opens}.
     */
    private KeyStore requireOpens(Store store, Credential credential) {
        if (!credential.present()) {
            throw new HarmonyProvisionRefusal(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED,
                    store.description() + " validation failed. [store=" + store.path() + "] "
                            + channelSentence(store.description(), credential));
        }
        try {
            return HarmonyStoreFile.open(store.path(), store.type(), store.description(), credential.value());
        } catch (DomibusCertificateException openFailure) {
            if (HarmonyStoreFile.passwordRejected(openFailure)) {
                throw new HarmonyProvisionRefusal(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED,
                        store.description() + " validation failed. [store=" + store.path() + "] "
                                + channelSentence(store.description(), credential)
                                + HarmonyStoreFile.nonAsciiHint(credential.value()));
            }
            throw new HarmonyProvisionRefusal(HarmonyProvisionRefusal.Reason.STORE_UNREADABLE,
                    "The " + store.description() + " at [" + store.path() + "] exists but cannot be read [cause="
                            + openFailure.getCause() + "]. This is a fault of the file, not of its password: fix the"
                            + " file's permissions, or restore it from your security-directory backup.");
        }
    }

    /**
     * The private entry under the alias opens under the key password or the start refuses. The
     * alias is the legacy single-alias selection's, so a keystore that does not hold it is a
     * configuration fault of the same kind as an alias that resolves to nothing.
     */
    private void requireKeyEntryOpens(Store keystore, KeyStore opened, String alias, Credential keyPassword) {
        if (HarmonyStoreFile.certificateOf(opened, alias) == null) {
            throw new IllegalStateException("The " + keystore.description() + " at [" + keystore.path()
                    + "] holds no entry under the alias [" + alias + "] that [" + DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS
                    + "] names.");
        }
        if (!keyPassword.present() || !HarmonyStoreFile.keyEntryOpens(opened, alias, keyPassword.value())) {
            throw new HarmonyProvisionRefusal(HarmonyProvisionRefusal.Reason.KEY_ENTRY_PASSWORD_REJECTED,
                    "The private key [" + alias + "] of the " + keystore.description()
                            + " does not open with its key password. [store=" + keystore.path() + "] "
                            + channelSentence(keystore.description() + " key", keyPassword));
        }
    }

    // --- New material -------------------------------------------------------------------------------

    /**
     * Rows before the file: the store password's row and, under the legacy selection, the key
     * password's row commit first, then the keystore is created at a name that must still be
     * free, so an interruption anywhere leaves a state the next start completes under the rows it
     * finds. The generated entry is protected under the key password the channels resolve, the
     * store's own when none carries one, and with the security profiles active that password is
     * not kept in the global row no consumer reads. The generation exports its certificate, the
     * one identity the platform publishes.
     */
    private List<Custody> establishKeystore(Domain domain, Identity identity) {
        Store keystore = identity.keystore();
        String subject = requiredSubject(identity);
        String alias = requiredAlias(domain, identity, "created");
        Credential storePassword = settle(domain, keystore);
        Credential keyPassword = resolveKeyPassword(domain, identity, storePassword);
        if (!keyPassword.present()) {
            throw new HarmonyProvisionRefusal(HarmonyProvisionRefusal.Reason.KEY_ENTRY_PASSWORD_REJECTED,
                    "The " + keystore.description() + " cannot be created: "
                            + channelSentence(keystore.description() + " key", keyPassword));
        }
        requireNewMaterialPassword(keyPassword, keystore.description() + " key", keystore.path(),
                HarmonyProvisionRefusal.Reason.KEY_ENTRY_PASSWORD_REJECTED);
        Custody storeCustody = new Custody(domain, keystore.passwordProperty(), keystore.description(), storePassword);
        List<Custody> custodies = identity.securityProfilesActive() ? List.of(storeCustody) : List.of(storeCustody,
                new Custody(domain, DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, keystore.description() + " key", keyPassword));
        for (Custody custody : custodies) {
            custody.adopt();
        }
        noticeDeclaredLocation(domain, keystore);
        LOG.info("Creating new AP identity keystore.");
        KeyPair keyPair = HarmonyCertificateGenerator.generateKeyPair();
        X509Certificate certificate = HarmonyCertificateGenerator.selfSignedCertificate(CertificateProfile.AS4_SIGNING,
                keyPair, subject, null);
        KeyStore created = HarmonyStoreFile.emptyStore(keystore.type(), keystore.description());
        HarmonyStoreFile.putKeyEntry(created, alias, keyPair, certificate, keyPassword.value());
        HarmonyStoreFile.saveNew(keystore.path(), keystore.description(), created, storePassword.value());
        exportGeneratedCertificate(certificate);
        return custodies;
    }

    /** The truststore is born empty: peers are trusted explicitly, never through this node. */
    private Custody establishTruststore(Domain domain, Identity identity) {
        Store truststore = identity.truststore();
        Credential password = settle(domain, truststore);
        Custody custody = new Custody(domain, truststore.passwordProperty(), truststore.description(), password);
        custody.adopt();
        noticeDeclaredLocation(domain, truststore);
        LOG.info("Creating new AP identity truststore.");
        HarmonyStoreFile.saveNew(truststore.path(), truststore.description(),
                HarmonyStoreFile.emptyStore(truststore.type(), truststore.description()), password.value());
        return custody;
    }

    /**
     * The password of a store about to be created: the channels an existing store would resolve
     * win, and only when none carries a value is a fresh one generated. A supplied one must be
     * nonempty and printable ASCII, see {@link HarmonyStoreFile#isPrintableAscii}, and a supplied
     * empty one refuses rather than being replaced by a generated one.
     */
    private Credential settle(Domain domain, Store store) {
        Credential resolved = resolve(domain, store.passwordProperty(),
                HarmonyStorePasswordFile.storePasswordFile(store.path()));
        if (resolved.origin() == Origin.VAULT && !resolved.present()) {
            throw new HarmonyProvisionRefusal(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED,
                    "The " + store.description() + " cannot be created: " + channelSentence(store.description(), resolved));
        }
        if (resolved.present()) {
            requireNewMaterialPassword(resolved, store.description(), store.path(),
                    HarmonyProvisionRefusal.Reason.STORE_PASSWORD_REJECTED);
            return resolved;
        }
        return new Credential(HarmonyPasswordGenerator.generate(), Origin.GENERATED, resolved.file());
    }

    /**
     * What a password may be for material about to be created under it: nonempty, because no
     * channel settles new material under an empty password and nothing falls back to another
     * channel or to a generated one, and printable ASCII, see
     * {@link HarmonyStoreFile#isPrintableAscii}.
     */
    private void requireNewMaterialPassword(Credential credential, String subject, Path storePath,
                                            HarmonyProvisionRefusal.Reason emptyReason) {
        if (credential.value().isEmpty()) {
            throw new HarmonyProvisionRefusal(emptyReason,
                    subject + " validation failed: store material is never created under an empty password,"
                            + " a nonempty password is required to create it. [store=" + storePath + "] "
                            + channelSentence(subject, credential));
        }
        if (HarmonyStoreFile.isPrintableAscii(credential.value())) {
            return;
        }
        throw new HarmonyProvisionRefusal(HarmonyProvisionRefusal.Reason.STORE_PASSWORD_NOT_ASCII,
                subject + " validation failed: store material is never created under a password carrying"
                        + " characters outside printable ASCII. [store=" + storePath + "] "
                        + channelSentence(subject, credential));
    }

    /** A store created at a location the operator declared says so, naming the governing input. */
    private void noticeDeclaredLocation(Domain domain, Store store) {
        String scope = harmonyPropertyScope.effectiveScope(domain, store.locationProperty());
        harmonyProvenance.governingFeed(scope, store.locationProperty())
                .filter(Feed::operatorControlled)
                .ifPresent(feed -> LOG.warn("The {} is being created at [{}], a location declared through {} [{}]:"
                                + " the platform manages the store at the location the operator chose.",
                        store.description(), store.path(), feed.channel(), feed.variableName()));
    }

    private String requiredSubject(Identity identity) {
        String subject = environment.apply(CERTIFICATE_SUBJECT_VARIABLE);
        if (StringUtils.isBlank(subject)) {
            throw new HarmonyProvisionRefusal(HarmonyProvisionRefusal.Reason.CERTIFICATE_SUBJECT_MISSING,
                    "The subject of the AP identity certificate is not declared (" + CERTIFICATE_SUBJECT_VARIABLE
                            + "), so the " + identity.keystore().description() + " cannot be created.");
        }
        return subject;
    }

    /** The legacy selection's alias, which the operation named cannot do without. */
    private String requiredAlias(Domain domain, Identity identity, String operation) {
        if (StringUtils.isBlank(identity.keyAlias())) {
            throw new IllegalStateException("The " + identity.keystore().description() + " cannot be " + operation
                    + " for domain [" + domain.getCode() + "]: [" + DOMIBUS_SECURITY_KEY_PRIVATE_ALIAS
                    + "] resolves to no alias.");
        }
        return identity.keyAlias();
    }

    // --- The exported certificate ---------------------------------------------------------------------

    /**
     * Publishes the certificate a generation produced, beside the stores, for the operator to hand
     * to peers: written by that generation and by nothing else, so a replaced certificate leaves
     * the file stale or absent and the operator takes the current one from the material they
     * supplied or exports it from the effective store.
     */
    private void exportGeneratedCertificate(X509Certificate certificate) {
        String declaredPath = environment.apply(CERTIFICATE_PATH_VARIABLE);
        if (StringUtils.isBlank(declaredPath)) {
            throw new IllegalStateException("The resolved environment carries no " + CERTIFICATE_PATH_VARIABLE
                    + ", without which the AP identity certificate cannot be published.");
        }
        Path published = Paths.get(declaredPath);
        HarmonyStoreFile.writeCertificate(published, certificate);
        LOG.info("Exported the AP identity certificate to [{}].", published);
    }

    private static String lostIdentityRemediation(Identity identity) {
        return "The database records that the AS4 identity material was established for this installation, but it is"
                + " missing from [" + identity.keystore().path().getParent() + "]. Refusing to start rather than"
                + " generating a new identity: a new one is trusted by no peer, and the key that signed earlier"
                + " messages would be gone. Restore the security directory from your backup, re-deliver the store"
                + " payloads if this installation feeds them through the environment, or, when a fresh identity is"
                + " what you intend, delete " + identity.keystore().path().getFileName() + " and "
                + identity.truststore().path().getFileName() + ", then remove the record with:"
                + " " + HarmonyIdentityEstablishmentRecord.REMOVE_GROUP;
    }
}
