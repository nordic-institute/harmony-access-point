package eu.domibus.core.certificate;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.api.property.HarmonyPropertyLockedException.Reason;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.property.HarmonyConfigurationLock;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.env.HarmonyEnvironmentSecret;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_KEYSTORE_TYPE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_TRUSTSTORE_TYPE;

/**
 * Which TLS stores are the platform's and what credential opens them, decided by resource
 * identity for every reader in the application.
 *
 * <p>The Tomcat connector opens the two stores the resolved environment declares through
 * {@code HARMONY_TLS_KEYSTORE_PATH} and {@code HARMONY_TLS_TRUSTSTORE_PATH}, and the platform
 * holds their credentials: the password variable, else its {@code _FILE} companion, else the
 * {@code <store>.password} file the platform wrote beside the store
 * when it generated the material. The connector keystore's key entry opens under
 * {@code HARMONY_TLS_KEY_PASSWORD} the same way, else under the store's credential. The
 * application's TLS consumers, the MSH keystore, the MSH truststore and the generic truststore,
 * share the connector's stores by default and may be pointed elsewhere through their location
 * properties. Whether a consumer's store is the connector's is a question of identity, the
 * effective location compared with both connector paths at every question, never a question of
 * which property or variable named it. A consumer on a connector store is served the platform's
 * credential, a consumer on its own store is served its own property as any other.
 *
 * <p>Three consequences follow from the same identity. The console reports a password property
 * whose store is the connector's as governed by the platform's resource, naming the PATH
 * variable. A write onto a connector store is authorized before any byte: the content must open
 * under the connector's credential, must not also open under the alternative password the check
 * tries, and a keystore must keep its named key entry recoverable under the key credential, so
 * the store the write leaves stays usable by the connector. And a declaration of a password
 * property whose store is the connector's must agree with the platform's credential: an operator
 * declaration that differs refuses, at boot and at every admitted change of a consumer's
 * association, while a stored row is left in place, masked by the resource and reported once
 * without its value.
 *
 * <p>Nothing here is cached. The connector paths come from the boot snapshot and are resolved
 * on disk at every question, so a location moved through the console is judged on its new value.
 */
@Service
public class HarmonyTlsResourceAuthority {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyTlsResourceAuthority.class);

    static final String KEY_ALIAS_VARIABLE = "HARMONY_TLS_KEY_ALIAS";

    static final String KEY_PASSWORD_VARIABLE = "HARMONY_TLS_KEY_PASSWORD";

    /** The two stores the connector opens, by the variables that declare them. */
    private enum Family {
        KEYSTORE("HARMONY_TLS_KEYSTORE_PATH", "HARMONY_TLS_KEYSTORE_TYPE", "HARMONY_TLS_KEYSTORE_PASSWORD"),
        TRUSTSTORE("HARMONY_TLS_TRUSTSTORE_PATH", "HARMONY_TLS_TRUSTSTORE_TYPE", "HARMONY_TLS_TRUSTSTORE_PASSWORD");

        private final String pathVariable;
        private final String typeVariable;
        private final String passwordVariable;

        Family(String pathVariable, String typeVariable, String passwordVariable) {
            this.pathVariable = pathVariable;
            this.typeVariable = typeVariable;
            this.passwordVariable = passwordVariable;
        }

        public String pathVariable() {
            return pathVariable;
        }

        public String passwordVariable() {
            return passwordVariable;
        }
    }

    /**
     * One of the connector's stores as the environment declares it and as it is on disk.
     *
     * @param family       which of the two it is
     * @param declaredPath the path as declared, beside which the credential file lives
     * @param realPath     the file itself, which identity and writes use
     * @param type         the store format the connector opens it as
     */
    private record ConnectorStore(Family family, Path declaredPath, Path realPath, String type) {

        String pathVariable() {
            return family.pathVariable();
        }
    }

    /**
     * One application consumer of a TLS store: the properties that name its store and the
     * password properties the store's credentials are read from.
     */
    private record Consumer(String locationProperty, String typeProperty, String passwordProperty,
                            String keyPasswordProperty) {

        boolean names(String property) {
            return locationProperty.equals(property) || typeProperty.equals(property);
        }
    }

    private static final List<Consumer> CONSUMERS = List.of(
            new Consumer(DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION, DOMIBUS_SECURITY_TLS_KEYSTORE_TYPE,
                    DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD, DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD),
            new Consumer(DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION, DOMIBUS_SECURITY_TLS_TRUSTSTORE_TYPE,
                    DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD, null),
            new Consumer(DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_TYPE,
                    DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD, null));

    /** The location property each password property's store is named by. */
    private static final Map<String, String> LOCATION_OF_PASSWORD = Map.of(
            DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD, DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION,
            DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD, DOMIBUS_SECURITY_TLS_KEYSTORE_LOCATION,
            DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD, DOMIBUS_SECURITY_TLS_TRUSTSTORE_LOCATION,
            DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION);

    private final HarmonyProvenance harmonyProvenance;

    private final HarmonyEnvironmentSecret secrets;

    private final DomibusConfigurationService domibusConfigurationService;

    private final HarmonyPropertyScope harmonyPropertyScope;

    private final HarmonyPropertyStore harmonyPropertyStore;

    private final ObjectProvider<DomibusPropertyProvider> domibusPropertyProvider;

    private final ObjectProvider<DomibusRawPropertyProvider> domibusRawPropertyProvider;

    private final ObjectProvider<DomainService> domainService;

    /**
     * The scope and property pairs whose displaced declaration was already reported, once each for
     * the life of this instance. Four properties per scope observed bound it.
     */
    private final Set<String> reportedDisplacements = ConcurrentHashMap.newKeySet();

    /**
     * The property side is reached lazily: the property provider's write funnel consults this
     * authority and the domain service reads properties, so a direct reference to either would
     * close a cycle at construction.
     */
    public HarmonyTlsResourceAuthority(HarmonyProvenance harmonyProvenance,
                                       DomibusConfigurationService domibusConfigurationService,
                                       HarmonyPropertyScope harmonyPropertyScope,
                                       HarmonyPropertyStore harmonyPropertyStore,
                                       ObjectProvider<DomibusPropertyProvider> domibusPropertyProvider,
                                       ObjectProvider<DomibusRawPropertyProvider> domibusRawPropertyProvider,
                                       ObjectProvider<DomainService> domainService) {
        this.harmonyProvenance = harmonyProvenance;
        this.secrets = new HarmonyEnvironmentSecret(harmonyProvenance::environmentVariable);
        this.domibusConfigurationService = domibusConfigurationService;
        this.harmonyPropertyScope = harmonyPropertyScope;
        this.harmonyPropertyStore = harmonyPropertyStore;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domibusRawPropertyProvider = domibusRawPropertyProvider;
        this.domainService = domainService;
    }

    /**
     * The connector store a consumer's effective location identifies, empty when the location
     * is the consumer's own store. A blank location is no consumer at all. A relative location
     * is read under the configuration location, as the configuration provider reads it. An
     * existing file is compared by identity, so a link or a dotted spelling of the connector's
     * file identifies it, and a file that does not exist yet is compared by its directory's
     * identity and its name.
     *
     * @throws IllegalStateException when a connector path of the resolved environment cannot be
     *                               resolved on disk, which is a fault and never an unlock
     */
    private Optional<ConnectorStore> connectorStoreAt(String effectiveLocation) {
        if (effectiveLocation == null || effectiveLocation.isBlank()) {
            return Optional.empty();
        }
        Path candidate = HarmonyStoreFile.absolutePath(domibusConfigurationService.getConfigLocation(), effectiveLocation);
        for (Family family : Family.values()) {
            ConnectorStore store = connectorStore(family);
            if (sameFile(candidate, store.realPath())) {
                return Optional.of(store);
            }
        }
        return Optional.empty();
    }

    /**
     * The credential that opens a connector store: the password variable, else its companion,
     * else the file the platform wrote beside the declared path.
     *
     * @throws IllegalStateException when no channel carries a credential, which the provisioning
     *                               run refuses before the application starts
     */
    private String storeCredential(ConnectorStore store) {
        String declaredPassword = secrets.read(store.family().passwordVariable());
        if (declaredPassword != null) {
            return declaredPassword;
        }
        Path passwordFile = HarmonyStorePasswordFile.storePasswordFile(store.declaredPath());
        if (HarmonyStorePasswordFile.exists(passwordFile)) {
            String filePassword = HarmonyStorePasswordFile.read(passwordFile);
            if (filePassword != null) {
                return filePassword;
            }
        }
        throw new IllegalStateException("No credential opens the connector store at " + store.pathVariable()
                + ": neither " + store.family().passwordVariable() + ", nor its _FILE companion, nor the file ["
                + passwordFile + "] carries one.");
    }

    /** The credential of the connector keystore's key entry: the key variable the same way, else the store's. */
    private String keyCredential() {
        String declaredPassword = secrets.read(KEY_PASSWORD_VARIABLE);
        if (declaredPassword != null) {
            return declaredPassword;
        }
        return storeCredential(connectorStore(Family.KEYSTORE));
    }

    /** The connector's store credential when the location identifies one of its stores. */
    public Optional<String> storeCredentialAt(String location) {
        return connectorStoreAt(location).map(this::storeCredential);
    }

    /** The connector's key credential when the location identifies its keystore. */
    public Optional<String> keyCredentialAt(String location) {
        return connectorStoreAt(location)
                .filter(store -> store.family() == Family.KEYSTORE)
                .map(store -> keyCredential());
    }

    /**
     * The connector store a password property is governed through in a scope, as the PATH
     * variable the lock names, or empty when the property's store is the consumer's own there.
     * The question is asked of the consumer that lives in the scope: the default domain under
     * single tenancy, where every consumer resolves globally, and the domain itself under
     * multitenancy, where the global and super scopes hold no consumer. Any other property
     * answers empty without a read. A declaration or a stored row the resource displaces is
     * reported once.
     */
    public Optional<String> platformResourceOf(String scope, String passwordProperty) {
        String locationProperty = LOCATION_OF_PASSWORD.get(passwordProperty);
        if (locationProperty == null) {
            return Optional.empty();
        }
        Optional<Domain> consumerDomain = consumerDomainOfScope(scope);
        if (consumerDomain.isEmpty()) {
            return Optional.empty();
        }
        String location = domibusPropertyProvider.getObject().getProperty(consumerDomain.get(), locationProperty);
        Optional<ConnectorStore> store = connectorStoreAt(location);
        store.ifPresent(connector -> reportDisplaced(scope, passwordProperty, connector));
        return store.map(ConnectorStore::pathVariable);
    }

    /**
     * Whether the content may be written at the destination, answered as the path the write
     * goes to. A destination that is not a connector store is written where it stands. A
     * connector store takes the content only if it opens under the connector's credential and
     * does not also open under the one alternative password this check tries, and a keystore
     * only if its named key entry opens under the key credential, so the connector can open what
     * the write leaves. The check proves neither a MAC nor any other protection of the content.
     * The write then lands on the store's real path, so a link at the consumer's location
     * survives it.
     *
     * @throws HarmonyPropertyLockedException when the content does not open under the connector's
     *                                        credential, also opens under the alternative password,
     *                                        holds no entry under the key alias, or its named key
     *                                        entry does not open under the key credential
     */
    public String authorizeStoreWrite(String destination, byte[] content) {
        Optional<ConnectorStore> identified = connectorStoreAt(destination);
        if (identified.isEmpty()) {
            return destination;
        }
        ConnectorStore store = identified.get();
        String credential = storeCredential(store);
        KeyStore loaded = openContent(content, store.type(), credential).orElseThrow(
                () -> writeRefusal(destination, store, "the content does not open under the connector's credential"));
        if (openContent(content, store.type(), credential + "x").isPresent()) {
            throw writeRefusal(destination, store, "the content opens under another password as well,"
                    + " so opening it does not depend on the connector's credential");
        }
        if (store.family() == Family.KEYSTORE) {
            String alias = requiredVariable(KEY_ALIAS_VARIABLE);
            if (!HarmonyStoreFile.containsAlias(loaded, alias)) {
                throw writeRefusal(destination, store, "the content holds no entry under the connector's key alias ["
                        + alias + "]");
            }
            if (!HarmonyStoreFile.keyEntryOpens(loaded, alias, keyCredential())) {
                throw writeRefusal(destination, store, "the key entry [" + alias
                        + "] does not open under the connector's key credential");
            }
        }
        return store.realPath().toString();
    }

    /**
     * The boot check: every consumer whose effective store is the connector's must declare no
     * credential that differs from the platform's. The consumers are visited in the contexts
     * they live in, the default domain under single tenancy and each domain under multitenancy.
     *
     * @throws IllegalStateException on a differing operator declaration, which ends the start
     */
    public void requireCoherentDeclarations() {
        for (Domain domain : domainService.getObject().getDomains()) {
            for (Consumer consumer : CONSUMERS) {
                String location = domibusPropertyProvider.getObject().getProperty(domain, consumer.locationProperty());
                coherenceConflict(domain, consumer, location).ifPresent(conflict -> {
                    throw new IllegalStateException(conflict.getValue());
                });
            }
        }
    }

    /**
     * The same check before a consumer's association with a store changes through a property
     * write: a location takes the candidate value, a type keeps the consumer's effective
     * location, and any other property returns at once. The candidate of a reset is the value
     * the caller computed as what the ladder serves without the stored row.
     *
     * @throws HarmonyPropertyLockedException when the association would contradict a declared
     *                                        credential, so the funnel answers a refusal
     */
    public void requireCoherentAssociation(Domain domain, String property, String candidateValue) {
        Optional<Consumer> consumer = CONSUMERS.stream().filter(candidate -> candidate.names(property)).findFirst();
        if (consumer.isEmpty()) {
            return;
        }
        Optional<Domain> consumerDomain = consumerDomainOf(domain);
        if (consumerDomain.isEmpty()) {
            return;
        }
        String location = consumer.get().locationProperty().equals(property) ? candidateValue
                : domibusPropertyProvider.getObject().getProperty(consumerDomain.get(), consumer.get().locationProperty());
        coherenceConflict(consumerDomain.get(), consumer.get(), location).ifPresent(conflict -> {
            throw new HarmonyPropertyLockedException(Reason.PLATFORM_RESOURCE, property,
                    HarmonyConfigurationLock.PLATFORM_CHANNEL, conflict.getKey().pathVariable(),
                    "Property [" + property + "] cannot change: " + conflict.getValue());
        });
    }

    private Optional<Map.Entry<ConnectorStore, String>> coherenceConflict(Domain domain, Consumer consumer, String location) {
        Optional<ConnectorStore> identified = connectorStoreAt(location);
        if (identified.isEmpty()) {
            return Optional.empty();
        }
        ConnectorStore store = identified.get();
        Optional<Map.Entry<ConnectorStore, String>> conflict =
                credentialConflict(domain, consumer.passwordProperty(), store, storeCredential(store));
        if (conflict.isPresent()) {
            return conflict;
        }
        if (consumer.keyPasswordProperty() != null && store.family() == Family.KEYSTORE) {
            return credentialConflict(domain, consumer.keyPasswordProperty(), store, keyCredential());
        }
        return Optional.empty();
    }

    /**
     * One password property against the credential the platform serves for the store: a feed
     * the operator controls must carry the same value, a platform-computed feed and a stored row
     * are the resource's own or displaced by it, and never a conflict.
     */
    private Optional<Map.Entry<ConnectorStore, String>> credentialConflict(
            Domain domain, String passwordProperty, ConnectorStore store, String platformCredential) {
        String scope = harmonyPropertyScope.effectiveScope(domain, passwordProperty);
        Optional<Feed> feed = harmonyProvenance.governingFeed(scope, passwordProperty)
                .filter(Feed::operatorControlled);
        if (feed.isEmpty()) {
            reportDisplaced(scope, passwordProperty, store);
            return Optional.empty();
        }
        String declared = domibusRawPropertyProvider.getObject().getRawPropertyValue(domain, passwordProperty);
        if (Objects.equals(declared, platformCredential)) {
            return Optional.empty();
        }
        String conflict = "The credential of [" + passwordProperty + "] declared through " + feed.get().channel()
                + " [" + feed.get().variableName() + "] in scope [" + scope
                + "] does not match the platform's credential of the connector store at [" + store.pathVariable()
                + "]. The platform serves that credential to every consumer of the store, so the declaration"
                + " must equal it or leave.";
        return Optional.of(Map.entry(store, conflict));
    }

    /**
     * One line, the first time, for an operator declaration or a stored row of a password
     * property whose store is the connector's: it does not govern the consumer, the resource
     * does. A platform-computed feed is the resource's own channel and is not reported. Names only.
     */
    private void reportDisplaced(String scope, String passwordProperty, ConnectorStore store) {
        Optional<Feed> feed = harmonyProvenance.governingFeed(scope, passwordProperty)
                .filter(Feed::operatorControlled);
        String origin;
        if (feed.isPresent()) {
            origin = feed.get().channel() + " [" + feed.get().variableName() + "]";
        } else if (harmonyPropertyStore.storedRow(scope, passwordProperty).isPresent()) {
            origin = "its stored row";
        } else {
            return;
        }
        if (!reportedDisplacements.add(scope + " " + passwordProperty)) {
            return;
        }
        LOG.info("Property [{}] declared through {} in scope [{}] does not govern: its store is the connector's"
                + " resource at [{}], whose credential the platform serves", passwordProperty, origin, scope,
                store.pathVariable());
    }

    private ConnectorStore connectorStore(Family family) {
        String declared = requiredVariable(family.pathVariable());
        Path declaredPath = Paths.get(declared);
        Path realPath;
        try {
            realPath = declaredPath.toRealPath();
        } catch (IOException unresolvable) {
            throw new IllegalStateException("The connector store declared by " + family.pathVariable() + " at ["
                    + declared + "] cannot be resolved on disk.", unresolvable);
        }
        return new ConnectorStore(family, declaredPath, realPath, requiredVariable(family.typeVariable));
    }

    private String requiredVariable(String variable) {
        String value = harmonyProvenance.environmentVariable(variable);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("The resolved environment carries no " + variable
                    + ", without which the connector's stores cannot be identified.");
        }
        return value;
    }

    private static boolean sameFile(Path candidate, Path connectorRealPath) {
        try {
            if (Files.exists(candidate)) {
                return Files.isSameFile(candidate, connectorRealPath);
            }
            Path parent = candidate.toAbsolutePath().getParent();
            if (parent == null || !Files.isDirectory(parent)) {
                return false;
            }
            return parent.toRealPath().resolve(candidate.getFileName()).equals(connectorRealPath);
        } catch (IOException comparisonFailure) {
            throw new IllegalStateException("The store location [" + candidate
                    + "] cannot be compared with the connector's stores.", comparisonFailure);
        }
    }

    /** The domain a scope's consumer lives in, empty for a scope without one. */
    private Optional<Domain> consumerDomainOfScope(String scope) {
        if (HarmonyPropertyScope.GLOBAL_SENTINEL.equals(scope)) {
            return consumerDomainOf(null);
        }
        if (HarmonyPropertyScope.SUPER_SENTINEL.equals(scope)) {
            return Optional.empty();
        }
        return Optional.ofNullable(domainService.getObject().getDomain(scope));
    }

    /** The domain an operation's consumer lives in: the operation's own, else the default one under single tenancy. */
    private Optional<Domain> consumerDomainOf(Domain operationDomain) {
        if (operationDomain != null) {
            return Optional.of(operationDomain);
        }
        return domibusConfigurationService.isMultiTenantAware() ? Optional.empty() : Optional.of(DomainService.DEFAULT_DOMAIN);
    }

    private static Optional<KeyStore> openContent(byte[] content, String type, String password) {
        try {
            KeyStore keyStore = KeyStore.getInstance(type);
            keyStore.load(new ByteArrayInputStream(content), password.toCharArray());
            return Optional.of(keyStore);
        } catch (IOException | GeneralSecurityException loadFailure) {
            return Optional.empty();
        }
    }

    private static HarmonyPropertyLockedException writeRefusal(String destination, ConnectorStore store, String cause) {
        return new HarmonyPropertyLockedException(Reason.PLATFORM_RESOURCE, destination,
                HarmonyConfigurationLock.PLATFORM_CHANNEL, store.pathVariable(),
                "Store content at [" + destination + "] is governed by the platform through the connector store at ["
                        + store.pathVariable() + "]: " + cause + ".");
    }
}
