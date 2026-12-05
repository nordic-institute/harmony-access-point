package eu.domibus.core.property.store;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.HarmonyAmbientDomain;
import eu.domibus.api.multitenancy.lock.DBSynchronizationHelper;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.encryption.PasswordEncryptionService;
import eu.domibus.core.property.GlobalPropertyMetadataManager;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;
import eu.domibus.core.property.store.HarmonyStoredPropertySource.Snapshot;
import eu.domibus.core.property.store.HarmonyStoredPropertySource.StoredRow;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.persistence.NoResultException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * The durable side of the console-owned configuration store: row writes (encrypting secret values
 * on the way in), row deletes, and the snapshot the resolution ladder reads, loaded once by the
 * root context inside its refresh and reloaded here after every write, reset and peer signal. The
 * write funnel delegates here for persistence and keeps orchestration (listeners, broadcast) to
 * itself.
 *
 * <p>The store is a cross-domain subsystem: its table is keyed (domain, property) and its durable
 * home is the general schema. Every database operation therefore runs inside the store's own
 * context, its own transaction with the ambient domain cleared, because inheriting the caller's
 * domain context would scatter rows across tenant schemas and inheriting the caller's transaction
 * would tie configuration rows to unrelated outcomes and lend the caller a general-schema
 * connection it would keep. A write takes the store's own row of the upstream lock table as the
 * first statement of that transaction, so a peer's write or a console edit on another node cannot
 * open its view before this node's write committed, on every supported engine, and reads take no
 * row. A write hands back what it changed, so a rejected change is undone only where the row
 * still holds what that write left.
 *
 * <p>One read builds one snapshot: the entries resolution serves, with the rows of the three
 * deployment-owned properties ({@link HarmonyStoreExclusions}) left out, and the inventory of every
 * physical row. Reads and the swap are serialized by a local lock so two refreshes cannot cross,
 * and the change listeners run outside it. The startup report names, without values, the rows
 * left out and the admitted rows a declaration above the store masks, once at the boot report's
 * call and again only when that situation changes.
 */
@Service
public class HarmonyPropertyStore {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyPropertyStore.class);

    /** The store's own row of the upstream lock table, taken first by every write. */
    public static final String STORE_LOCK_KEY = "harmony-config-store.lock";

    static final String EXCLUDED_PREFIX = "Saved settings not applied because they are managed in deployment";
    static final String EXCLUDED_ACTION = "Change them in the deployment configuration.";
    static final String MASKED_PREFIX = "Saved settings overridden by deployment configuration";
    static final String MASKED_ACTION = "The saved values are retained. Review the deployment configuration to change which values apply.";

    private final HarmonyStoredPropertyDao harmonyStoredPropertyDao;

    private final DBSynchronizationHelper dbSynchronizationHelper;

    private final GlobalPropertyMetadataManager globalPropertyMetadataManager;

    private final HarmonyPropertyScope harmonyPropertyScope;

    private final PasswordEncryptionService passwordEncryptionService;

    private final ConfigurableEnvironment environment;

    private final DomainContextProvider domainContextProvider;

    private final HarmonyProvenance harmonyProvenance;

    private final TransactionTemplate storeTransaction;

    /** Serializes a read with the swap that publishes it. The change listeners never run under it. */
    private final ReentrantLock refreshLock = new ReentrantLock();

    /** Reporting starts at the boot report's explicit call. Guarded by {@link #refreshLock}. */
    private boolean reportingStarted;

    private Set<String> lastReportedExcluded = Set.of();

    private Set<String> lastReportedMasked = Set.of();

    public HarmonyPropertyStore(
        @Lazy HarmonyStoredPropertyDao harmonyStoredPropertyDao,
        @Lazy DBSynchronizationHelper dbSynchronizationHelper,
        GlobalPropertyMetadataManager globalPropertyMetadataManager,
        HarmonyPropertyScope harmonyPropertyScope,
        @Lazy PasswordEncryptionService passwordEncryptionService,
        ConfigurableEnvironment environment,
        @Lazy DomainContextProvider domainContextProvider,
        @Lazy PlatformTransactionManager transactionManager,
        HarmonyProvenance harmonyProvenance
    ) {
        this.harmonyStoredPropertyDao = harmonyStoredPropertyDao;
        this.dbSynchronizationHelper = dbSynchronizationHelper;
        this.globalPropertyMetadataManager = globalPropertyMetadataManager;
        this.harmonyPropertyScope = harmonyPropertyScope;
        this.passwordEncryptionService = passwordEncryptionService;
        this.environment = environment;
        this.domainContextProvider = domainContextProvider;
        this.harmonyProvenance = harmonyProvenance;
        this.storeTransaction = new TransactionTemplate(transactionManager);
        this.storeTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * What one write left in the store, captured inside its own lock-first transaction: whether a
     * row existed before, the representation it held (null when absent), and the representation
     * the write left (null when the write deleted the row). A compensation compares the row against
     * {@code resultStored} before touching it, so it only ever undoes the write it was given.
     */
    public record StoredChange(boolean rowPreExisted, String predecessorStored, String resultStored) {
    }

    /** The outcome of a compensation that found the row as the write left it, or found it moved. */
    public enum Restoration {
        RESTORED,
        SKIPPED
    }

    /**
     * Upserts the row for one property, encrypting the value when its metadata says
     * {@code encrypted=true} so no secret rests in cleartext. Returns the durable change, with the
     * representation the row held before: the funnel's compensation restores exactly that, or
     * deletes a row that never pre-existed, when a listener rejects the change.
     */
    public StoredChange saveRow(Domain domain, String propertyName, String propertyValue) {
        return inStoreWriteContext(() -> {
            String domainCode = harmonyPropertyScope.effectiveScope(domain, propertyName);
            String stored = valueForStore(propertyName, propertyValue);
            Optional<String> predecessor = storedRepresentation(domainCode, propertyName);
            harmonyStoredPropertyDao.saveOrUpdate(domainCode, propertyName, stored);
            LOG.info("Stored property [{}] for domain [{}] in the config store.", propertyName, domainCode);
            return new StoredChange(predecessor.isPresent(), predecessor.orElse(null), stored);
        });
    }

    /**
     * Deletes the row for one property (the reset primitive, with an Envers DEL revision as the
     * audit trail). A missing row is a no-op: the property already resolves from the environment
     * and the defaults. Returns the durable change, with the representation the deleted row held.
     */
    public StoredChange deleteRow(Domain domain, String propertyName) {
        return inStoreWriteContext(() -> {
            String domainCode = harmonyPropertyScope.effectiveScope(domain, propertyName);
            Optional<String> predecessor = storedRepresentation(domainCode, propertyName);
            harmonyStoredPropertyDao.deleteByKey(domainCode, propertyName);
            if (predecessor.isPresent()) {
                LOG.info("Reset property [{}] for domain [{}]: removed the stored row, the property falls to the resolution order.", propertyName, domainCode);
            } else {
                LOG.info("Reset property [{}] for domain [{}]: no stored row existed, the property already resolves without one.", propertyName, domainCode);
            }
            return new StoredChange(predecessor.isPresent(), predecessor.orElse(null), null);
        });
    }

    /**
     * Compensates a write whose listeners rejected it: in one lock-first transaction the row is
     * read again and, only when it still holds what the write left (presence and representation
     * alike), the predecessor is put back as it was stored, or the row is deleted when none
     * pre-existed. A row a later write moved is left alone, because undoing it would undo someone
     * else's change. A value that came back to the written one in between is restored all the
     * same, an accepted ambiguity. A failure propagates: the caller reports it as unconfirmed.
     */
    public Restoration restoreIfUnchanged(Domain domain, String propertyName, StoredChange change) {
        return inStoreWriteContext(() -> {
            String domainCode = harmonyPropertyScope.effectiveScope(domain, propertyName);
            String current = storedRepresentation(domainCode, propertyName).orElse(null);
            if (!Objects.equals(current, change.resultStored())) {
                LOG.warn("Property [{}] for domain [{}] was changed again after the rejected change, nothing restored.",
                        propertyName, domainCode);
                return Restoration.SKIPPED;
            }
            if (change.rowPreExisted()) {
                harmonyStoredPropertyDao.saveOrUpdate(domainCode, propertyName, change.predecessorStored());
            } else {
                harmonyStoredPropertyDao.deleteByKey(domainCode, propertyName);
            }
            LOG.info("Property [{}] for domain [{}]: the rejected change was undone, the previous stored state is back.",
                    propertyName, domainCode);
            return Restoration.RESTORED;
        });
    }

    private Optional<String> storedRepresentation(String domainCode, String propertyName) {
        return harmonyStoredPropertyDao.find(domainCode, propertyName).map(HarmonyStoredPropertyEntity::getPropertyValue);
    }

    /**
     * Reads the store once and publishes the result whole: the root context's initial load, then
     * every local write or reset and every peer change signal. Every scope serves under its
     * served key, so domain rows survive restart. The read is the first statement of its own
     * transaction and takes no row. A failed read propagates: a boot that cannot read its
     * configuration store must not come up silently serving defaults. A context that registered
     * no store source has nothing to refresh.
     */
    public void refreshSnapshot() {
        Optional<HarmonyStoredPropertySource> source = storeSource();
        if (source.isEmpty()) {
            LOG.debug("Property store source not present, skipping refresh");
            return;
        }
        refreshLock.lock();
        try {
            Snapshot fresh = inStoreContext(this::readSnapshot);
            source.get().install(fresh);
            LOG.debug("Refreshed the property store snapshot: [{}] rows, [{}] applied",
                    fresh.storedRows().size(), fresh.effectiveValues().size());
            if (reportingStarted) {
                reportWhenChanged(fresh);
            }
        } finally {
            refreshLock.unlock();
        }
    }

    private Snapshot readSnapshot() {
        Map<String, Object> effectiveValues = new LinkedHashMap<>();
        Map<String, StoredRow> storedRows = new LinkedHashMap<>();
        for (HarmonyStoredPropertyEntity row : harmonyStoredPropertyDao.findAll()) {
            String key = HarmonyPropertyScope.servedKey(row.getDomainCode(), row.getPropertyName());
            storedRows.put(key, new StoredRow(row.getDomainCode(), row.getPropertyName(), row.getPropertyValue()));
            if (!HarmonyStoreExclusions.excludes(row.getPropertyName())) {
                effectiveValues.put(key, row.getPropertyValue());
            }
        }
        return new Snapshot(effectiveValues, storedRows);
    }

    /** The snapshot the ladder serves right now, without a query. Empty where no source is registered. */
    public Snapshot currentSnapshot() {
        return storeSource().map(HarmonyStoredPropertySource::snapshot).orElse(Snapshot.empty());
    }

    /**
     * The boot's report over the installed snapshot, names only and never values: the rows left
     * out because the deployment owns their property, and the admitted rows a declaration above
     * the store masks on this node, each as one bounded INFO line when there is something to
     * report. From this call on, a later refresh reports again only when that situation changes.
     */
    public void reportCurrentSnapshot() {
        refreshLock.lock();
        try {
            reportingStarted = true;
            Snapshot snapshot = currentSnapshot();
            report(excludedRows(snapshot), maskedRows(snapshot));
        } finally {
            refreshLock.unlock();
        }
    }

    private void reportWhenChanged(Snapshot snapshot) {
        Set<String> excluded = excludedRows(snapshot);
        Set<String> masked = maskedRows(snapshot);
        if (excluded.equals(lastReportedExcluded) && masked.equals(lastReportedMasked)) {
            return;
        }
        report(excluded, masked);
    }

    private void report(Set<String> excluded, Set<String> masked) {
        if (!excluded.isEmpty()) {
            LOG.info(HarmonyStoredPropertySource.boundedSummary(EXCLUDED_PREFIX, excluded, EXCLUDED_ACTION));
            LOG.debug("Saved settings not applied, all [{}]: {}", excluded.size(), excluded);
        }
        if (!masked.isEmpty()) {
            LOG.info(HarmonyStoredPropertySource.boundedSummary(MASKED_PREFIX, masked, MASKED_ACTION));
            LOG.debug("Saved settings overridden by deployment configuration, all [{}]: {}", masked.size(), masked);
        }
        lastReportedExcluded = excluded;
        lastReportedMasked = masked;
    }

    /** The scope-qualified names of the physical rows the store does not apply. */
    private static Set<String> excludedRows(Snapshot snapshot) {
        Set<String> excluded = new TreeSet<>();
        for (StoredRow row : snapshot.storedRows().values()) {
            if (HarmonyStoreExclusions.excludes(row.propertyName())) {
                excluded.add(row.scopedName());
            }
        }
        return excluded;
    }

    /**
     * The scope-qualified names of the admitted rows a feed above the store governs on this node,
     * each checked in the row's own scope, so a declaration of another scope counts for nothing.
     * Masked while the feed stands, retained underneath it.
     */
    private Set<String> maskedRows(Snapshot snapshot) {
        Set<String> masked = new TreeSet<>();
        for (String key : snapshot.effectiveValues().keySet()) {
            StoredRow row = snapshot.storedRows().get(key);
            if (harmonyProvenance.governingFeed(row.domainCode(), row.propertyName()).filter(Feed::aboveStore).isPresent()) {
                masked.add(row.scopedName());
            }
        }
        return masked;
    }

    /**
     * Whether a physical row exists for the property in the caller's scope, answered from the
     * installed inventory (zero queries), applied or not. The console disables Reset when there is
     * nothing to reset, so the probe asks under the same key the caller's read resolves through: a
     * row of another domain is not this caller's row.
     */
    public boolean hasRow(String propertyName) {
        return storedRow(
                harmonyPropertyScope.effectiveScope(domainContextProvider.getCurrentDomainSafely(), propertyName),
                propertyName).isPresent();
    }

    /**
     * Runs a read with the property's row of the operation's scope masked, so the caller sees what
     * the ladder serves without it: the value a reset of that row leaves behind, judged before the
     * row goes. Without an installed source there is nothing to mask and the read runs as it is.
     */
    public <T> T withRowMasked(Domain domain, String propertyName, Supplier<T> read) {
        String key = HarmonyPropertyScope.servedKey(harmonyPropertyScope.effectiveScope(domain, propertyName), propertyName);
        return storeSource().map(source -> source.withRowMasked(key, read)).orElseGet(read);
    }

    /**
     * The value a physical row holds for the property in the caller's scope, as stored (a secret
     * in its encrypted representation), from the installed inventory, under the same key the
     * caller's read resolves through. Empty without a row. The administrative save compares the
     * submitted value against this, never against the effective value, so a choice equal to a
     * lower source still creates its row.
     */
    public Optional<String> storedValue(String propertyName) {
        return storedRow(
                harmonyPropertyScope.effectiveScope(domainContextProvider.getCurrentDomainSafely(), propertyName),
                propertyName).map(StoredRow::storedValue);
    }

    /** One physical row from the installed inventory, including rows excluded from resolution. */
    public Optional<StoredRow> storedRow(String scope, String propertyName) {
        String key = HarmonyPropertyScope.servedKey(scope, propertyName);
        return Optional.ofNullable(currentSnapshot().storedRows().get(key));
    }

    /**
     * Runs one store write in the store's context with the store's lock row taken first, so writers
     * across the cluster take turns.
     *
     * <p>The row is taken as the first statement of the transaction: a locking read issued after a
     * consistent read fails on MariaDB with snapshot isolation when the row moved, and one issued
     * first waits for the holder and then reads what it committed. A wait that exceeds the engine's
     * lock wait bound fails the write loudly.
     */
    private <T> T inStoreWriteContext(Supplier<T> operation) {
        return inStoreContext(() -> {
            takeStoreRow();
            return operation.get();
        });
    }

    private void takeStoreRow() {
        try {
            dbSynchronizationHelper.acquireLock(STORE_LOCK_KEY);
        } catch (NoResultException missingRow) {
            throw new IllegalStateException("The configuration store lock row [" + STORE_LOCK_KEY
                    + "] is missing from TB_LOCK, which means this database was not migrated to the schema this version needs.", missingRow);
        }
    }

    /**
     * Runs one store operation in the store's own context: a fresh transaction with the ambient
     * domain cleared and restored after, so the operation reads and writes the store's general
     * schema home and never borrows the caller's connection or transaction.
     */
    private <T> T inStoreContext(Supplier<T> operation) {
        return HarmonyAmbientDomain.call(domainContextProvider, () -> {
            domainContextProvider.clearCurrentDomain();
            return storeTransaction.execute(status -> operation.get());
        });
    }

    private Optional<HarmonyStoredPropertySource> storeSource() {
        PropertySource<?> source = environment.getPropertySources().get(HarmonyStoredPropertySource.NAME);
        return source instanceof HarmonyStoredPropertySource store ? Optional.of(store) : Optional.empty();
    }

    private String valueForStore(String propertyName, String propertyValue) {
        DomibusPropertyMetadata propMeta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        if (!propMeta.isEncrypted()
                || StringUtils.isBlank(propertyValue)
                || passwordEncryptionService.isValueEncrypted(propertyValue)) {
            return propertyValue;
        }
        // Store rows encrypt under the deployment key, the one the boot gate ensures, because
        // the store is a deployment-scoped subsystem and rows must decrypt on every domain.
        return passwordEncryptionService.encryptForConfigStore(null, propertyName, propertyValue)
                .getFormattedBase64EncryptedValue();
    }
}
