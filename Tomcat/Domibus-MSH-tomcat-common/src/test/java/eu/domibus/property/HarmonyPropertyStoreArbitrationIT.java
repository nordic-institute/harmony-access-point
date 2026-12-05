package eu.domibus.property;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.lock.DBSynchronizationHelper;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.property.store.HarmonyStoredPropertyDao;
import eu.domibus.core.property.store.HarmonyStoredPropertyEntity;
import eu.domibus.test.common.HarmonyWitnessDatasource;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.PersistenceUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class HarmonyPropertyStoreArbitrationIT extends AbstractTomcatTestIT {

    private static final String CASE_PROPERTY_PREFIX = "harmony.arbitration.it.";
    private static final long HOLD_MILLIS = 1_000;
    private static final int RAISED_LOCK_TIMEOUT_MILLIS = 30_000;
    private static final int SUITE_LOCK_TIMEOUT_MILLIS = 3_000;

    @Autowired
    HarmonyPropertyStore harmonyPropertyStore;

    @Autowired
    HarmonyStoredPropertyDao harmonyStoredPropertyDao;

    @Autowired
    DBSynchronizationHelper dbSynchronizationHelper;

    @Autowired
    PlatformTransactionManager transactionManager;

    @PersistenceUnit
    EntityManagerFactory entityManagerFactory;

    @AfterEach
    public void removeTheRowsTheCaseCreated() {
        for (HarmonyStoredPropertyEntity row : allRows()) {
            if (row.getPropertyName().startsWith(CASE_PROPERTY_PREFIX)) {
                String domainCode = row.getDomainCode();
                String propertyName = row.getPropertyName();
                inStoreSchema(() -> {
                    ownTransaction().executeWithoutResult(status -> harmonyStoredPropertyDao.deleteByKey(domainCode, propertyName));
                    return null;
                });
            }
        }
        setLockTimeout(SUITE_LOCK_TIMEOUT_MILLIS);
    }

    @Test
    @Timeout(120)
    public void aWriteWaitsForThePeerHoldingTheStoreRowAndThenSeesItsCommit() throws Exception {
        String propertyName = CASE_PROPERTY_PREFIX + "waits";
        // The store keys a row by the property's own metadata, so the peer is placed under the key
        // the store itself chooses rather than under one this case assumes.
        String domainCode = storeKeyOf(propertyName);
        setLockTimeout(RAISED_LOCK_TIMEOUT_MILLIS);
        CountDownLatch holderHasTheRow = new CountDownLatch(1);
        AtomicReference<Throwable> holderFailure = new AtomicReference<>();

        Thread holder = startHolder(holderHasTheRow, holderFailure, () ->
                harmonyStoredPropertyDao.saveOrUpdate(domainCode, propertyName, "one"));
        awaitTheHolder(holderHasTheRow, holderFailure);

        boolean rowPreExisted = harmonyPropertyStore.saveRow(null, propertyName, "two").rowPreExisted();

        holder.join(60_000);
        assertNull(holderFailure.get(), "the holder completed its transaction");
        assertTrue(rowPreExisted, "the waiter's find ran after the holder's commit, so it saw the row");
        assertEquals("two", storedValue(domainCode, propertyName));
    }

    /**
     * The second operation under the row reads what the holder committed: the reset's own read runs
     * after the holder's insert, so it finds the peer's row and removes it, instead of answering
     * from a view opened before the holder was done.
     */
    @Test
    @Timeout(120)
    public void aSecondReaderUnderTheRowSeesThePeersCommittedRow() throws Exception {
        String propertyName = CASE_PROPERTY_PREFIX + "committed";
        String domainCode = storeKeyOf(propertyName);
        setLockTimeout(RAISED_LOCK_TIMEOUT_MILLIS);
        CountDownLatch holderHasTheRow = new CountDownLatch(1);
        AtomicReference<Throwable> holderFailure = new AtomicReference<>();

        Thread holder = startHolder(holderHasTheRow, holderFailure, () ->
                harmonyStoredPropertyDao.saveOrUpdate(domainCode, propertyName, "peer"));
        awaitTheHolder(holderHasTheRow, holderFailure);

        boolean removed = harmonyPropertyStore.deleteRow(null, propertyName).rowPreExisted();

        holder.join(60_000);
        assertNull(holderFailure.get(), "the holder completed its transaction");
        assertTrue(removed, "the reset's read ran after the holder's commit, so it found the peer's row");
        assertNull(storedValue(domainCode, propertyName));
    }

    /**
     * The peer: it takes the store's row, opens the window the waiter must sit in, and only then
     * does its work and commits.
     */
    private Thread startHolder(CountDownLatch holderHasTheRow, AtomicReference<Throwable> holderFailure,
                               Runnable work) {
        Thread holder = new Thread(() -> ownTransaction().executeWithoutResult(status -> {
            dbSynchronizationHelper.acquireLock(HarmonyPropertyStore.STORE_LOCK_KEY);
            holderHasTheRow.countDown();
            sleep(HOLD_MILLIS);
            work.run();
        }));
        holder.setUncaughtExceptionHandler((thread, failure) -> holderFailure.set(failure));
        holder.start();
        return holder;
    }

    /** A latch that never opens means the holder died, so its cause is what the red must name. */
    private void awaitTheHolder(CountDownLatch holderHasTheRow, AtomicReference<Throwable> holderFailure)
            throws InterruptedException {
        if (!holderHasTheRow.await(30, TimeUnit.SECONDS)) {
            throw new AssertionError("the holder never took the store row", holderFailure.get());
        }
    }

    /**
     * The domain code the store keys this property under, learned from the store instead of assumed:
     * the code depends on the property's metadata and on whether the deployment is multi-tenant, and
     * a peer written under a different key would never contend at all.
     */
    private String storeKeyOf(String propertyName) {
        harmonyPropertyStore.saveRow(null, propertyName, "probe");
        String domainCode = allRows().stream()
                .filter(row -> propertyName.equals(row.getPropertyName()))
                .map(HarmonyStoredPropertyEntity::getDomainCode)
                .findFirst()
                .orElseThrow(() -> new AssertionError("the store wrote no row for " + propertyName));
        inStoreSchema(() -> {
            ownTransaction().executeWithoutResult(status -> harmonyStoredPropertyDao.deleteByKey(domainCode, propertyName));
            return null;
        });
        return domainCode;
    }

    private List<HarmonyStoredPropertyEntity> allRows() {
        return inStoreSchema(() -> ownTransaction().execute(status -> harmonyStoredPropertyDao.findAll()));
    }

    /**
     * Runs a direct DAO call the way the store runs its own: with the ambient domain cleared, so
     * the general-schema table is used and not a domain schema's. A peer written under the ambient
     * domain would be invisible to the store.
     */
    private <T> T inStoreSchema(Supplier<T> operation) {
        Domain ambientDomain = domainContextProvider.getCurrentDomainSafely();
        domainContextProvider.clearCurrentDomain();
        try {
            return operation.get();
        } finally {
            if (ambientDomain != null) {
                domainContextProvider.setCurrentDomain(ambientDomain);
            }
        }
    }

    private TransactionTemplate ownTransaction() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private String storedValue(String domainCode, String propertyName) {
        return inStoreSchema(() -> ownTransaction().execute(status ->
                harmonyStoredPropertyDao.find(domainCode, propertyName)
                        .map(HarmonyStoredPropertyEntity::getPropertyValue)
                        .orElse(null)));
    }

    /**
     * The suite's URL gives up on a contended row after three seconds, which is shorter than the
     * hold these cases place, so the waiter would report a failure instead of waiting. The setting
     * is persistent on this shared file database, so it is put back when the case ends: a genuine
     * contention bug elsewhere must still fail fast. The statement runs in the entity manager's own
     * transaction, never inside the store's, so it cannot join the contention it is configuring.
     *
     * <p>The statement is the embedded store's own grammar and no other engine has it. Against a
     * real engine the bound the run starts under already exceeds these holds, so the case needs
     * nothing raised and this does nothing.
     */
    private void setLockTimeout(int millis) {
        if (HarmonyWitnessDatasource.isSelected()) {
            return;
        }
        EntityManager entityManager = entityManagerFactory.createEntityManager();
        try {
            EntityTransaction transaction = entityManager.getTransaction();
            transaction.begin();
            entityManager.createNativeQuery("SET DEFAULT_LOCK_TIMEOUT " + millis).executeUpdate();
            transaction.commit();
        } finally {
            entityManager.close();
        }
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("the hold was interrupted", interrupted);
        }
    }
}
