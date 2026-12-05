package eu.domibus.core;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.lock.DBSynchronizationHelper;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyException;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile;
import eu.domibus.core.property.encryption.PasswordEncryptionContextFactory;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class HarmonyEncryptionKeyFileIT extends AbstractTomcatTestIT {

    @Autowired
    HarmonyEncryptionKeyFile harmonyEncryptionKeyFile;

    @Autowired
    DBSynchronizationHelper dbSynchronizationHelper;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    PasswordEncryptionContextFactory passwordEncryptionContextFactory;

    /**
     * The arbitration row belongs to the general schema, so a difference of domain context must not
     * let two callers each settle a key at one path.
     *
     * <p>The shared row is proved positively, in two phases. While a third party holds the creation
     * row, both callers are refused, and each refusal carries the acquisition failure itself as its
     * cause: a caller arbitrating on a different row would have sailed past and settled a key. That
     * is an outcome the callers produce, not a window in which they were observed not to have
     * finished, and the harness bounds around it are abort bounds rather than proof of blocking.
     *
     * <p>Only then does the adoption argument hold. With the row released and the third party gone,
     * both callers run again. The creation path checks the name and then publishes by replacing, so
     * on its own "neither failed and one file remains" would also be satisfied by both checking
     * absence before either published. Serialisation is what excludes that, and phase one is what
     * establishes it: the row both were refused by is the row that orders them here, so the second
     * caller can only reach its check after the first has published, where a second generation would
     * have been refused its taken name. Neither failed, one file exists and both read the same
     * bytes, so exactly one generated and the other adopted.
     */
    @Test
    public void concurrentContextsSerialiseOnTheSameRowAndOnlyOneKeyIsGenerated() throws Exception {
        Path keyFile = freshKeyPath("shared-row");
        List<Throwable> holderFailures = new CopyOnWriteArrayList<>();
        List<Throwable> refusals = new CopyOnWriteArrayList<>();
        List<byte[]> settledWhileHeld = new CopyOnWriteArrayList<>();
        List<Throwable> failures = new CopyOnWriteArrayList<>();
        List<byte[]> observed = new CopyOnWriteArrayList<>();
        CountDownLatch rowHeld = new CountDownLatch(1);
        CountDownLatch releaseRow = new CountDownLatch(1);
        Thread holder = rowHolder(rowHeld, releaseRow, holderFailures);
        // Every worker this case starts, so the teardown reaps them all whatever failed and
        // whenever it failed. A join left in the happy path only reaps when nothing went wrong,
        // which is exactly when reaping matters least.
        List<Thread> workers = new ArrayList<>();

        try {
            holder.start();
            assertTrue(rowHeld.await(60, TimeUnit.SECONDS),
                    "the third party never took the row, so this case could not be prepared");
            assertIterableEquals(List.of(), holderFailures, "the third party must hold the row cleanly");

            // Phase one: the row both callers arbitrate on, proved by their refusal
            CyclicBarrier bothRefusedReady = new CyclicBarrier(2);
            CountDownLatch bothAnswered = new CountDownLatch(2);
            Thread refusedCleared = new Thread(arbitratingCaller(keyFile, null, bothRefusedReady,
                    refusals, settledWhileHeld, bothAnswered));
            Thread refusedInDomain = new Thread(arbitratingCaller(keyFile, DomainService.DEFAULT_DOMAIN.getCode(),
                    bothRefusedReady, refusals, settledWhileHeld, bothAnswered));
            workers.add(refusedCleared);
            workers.add(refusedInDomain);
            refusedCleared.start();
            refusedInDomain.start();

            // The bound is an abort bound. What is asserted afterwards is the answer each caller
            // produced, never that a wait of some length took place.
            assertTrue(bothAnswered.await(120, TimeUnit.SECONDS),
                    "both callers must have answered while the creation row was held");
            assertEquals(2, refusals.size(),
                    "both callers must have been refused while the row was held, refusals were: " + refusals);
            for (Throwable refusal : refusals) {
                assertInstanceOf(HarmonyEncryptionKeyException.class, refusal,
                        "a caller that could not take the row must report a custody failure, was: " + refusal);
                assertTrue(refusal.getMessage().contains("Could not settle the property-encryption key"),
                        "the refusal must name the custody it could not settle: " + refusal.getMessage());
                // the cause, which is what makes this the shared row and not any failure at all
                assertTrue(persistenceFailureIn(refusal),
                        "the refusal must carry the real acquisition failure as its cause, was: " + causeChain(refusal));
            }
            assertIterableEquals(List.of(), settledWhileHeld,
                    "no caller may read a key back while the arbitration is held elsewhere");
            assertEquals(0, regularFilesBeside(keyFile),
                    "no key may be settled while the arbitration is held elsewhere");

            // Phase two: with the row free, one generates and the other adopts
            releaseRow.countDown();
            holder.join(60_000);
            assertFalse(holder.isAlive(), "the third party must be gone before the creation phase starts");

            CyclicBarrier bothReady = new CyclicBarrier(2);
            CountDownLatch bothFinished = new CountDownLatch(2);
            Thread cleared = new Thread(arbitratingCaller(keyFile, null, bothReady, failures, observed, bothFinished));
            Thread inDomain = new Thread(arbitratingCaller(keyFile, DomainService.DEFAULT_DOMAIN.getCode(),
                    bothReady, failures, observed, bothFinished));
            workers.add(cleared);
            workers.add(inDomain);
            cleared.start();
            inDomain.start();

            assertTrue(bothFinished.await(120, TimeUnit.SECONDS), "both callers must have finished");
            assertIterableEquals(List.of(), failures,
                    "neither caller may fail: a second generation would have been refused its taken name");
            assertEquals(2, observed.size(), "both callers must have read a key back");
            assertArrayEquals(observed.get(0), observed.get(1),
                    "both use the same key, so the loser adopted the winner's rather than settling its own");
            assertEquals(1, regularFilesBeside(keyFile), "exactly one key was settled");
            for (Thread worker : workers) {
                assertFalse(worker.isAlive(), "every caller must have ended before this case does");
            }
        } finally {
            // Reaping only. An assertion here would mask whatever sent the case this way.
            releaseRow.countDown();
            holder.join(60_000);
            for (Thread worker : workers) {
                worker.join(60_000);
            }
            deleteQuietly(keyFile);
        }
    }

    /**
     * The creation unit runs in a transaction of its own, and the observation is transactional. A
     * surviving file would prove nothing here, because a database rollback never undoes a file
     * write and that separation holds either way.
     *
     * <p>What distinguishes the two implementations is the row. While the caller's transaction is
     * still open, an independent connection is able to acquire the creation row: the unit took it,
     * committed and released it inside its own transaction. Had the unit joined the caller's, that
     * row would still be held until the caller ended, and the independent acquisition would not
     * have completed.
     */
    @Test
    public void theCreationUnitCommitsAndReleasesItsRowWhileTheCallerIsStillOpen() throws Exception {
        Path keyFile = freshKeyPath("nested-transaction");
        TransactionTemplate outer = new TransactionTemplate(transactionManager);
        outer.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        List<Throwable> observerFailures = new CopyOnWriteArrayList<>();

        try {
            outer.execute(status -> {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive(),
                        "the precondition of this case is an outer transaction that is really open");
                harmonyEncryptionKeyFile.provision(keyFile.toString());
                assertTrue(Files.exists(keyFile), "the unit settled the key");

                // the observation, taken from another connection while this transaction is open
                CountDownLatch acquired = new CountDownLatch(1);
                Thread observer = new Thread(() -> {
                    try {
                        TransactionTemplate independent = new TransactionTemplate(transactionManager);
                        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                        independent.executeWithoutResult(ignored -> {
                            dbSynchronizationHelper.acquireLock(HarmonyEncryptionKeyFile.KEY_CREATION_LOCK_KEY);
                            acquired.countDown();
                        });
                    } catch (Throwable failure) {
                        observerFailures.add(failure);
                    }
                });
                observer.start();
                try {
                    assertTrue(acquired.await(20, TimeUnit.SECONDS),
                            "the creation row is still held while the caller is open, so the unit joined the"
                                    + " caller's transaction instead of opening its own");
                    observer.join(20_000);
                    assertFalse(observer.isAlive(), "the observing connection must have finished");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
                status.setRollbackOnly();
                return null;
            });

            assertIterableEquals(List.of(), observerFailures, "the independent acquisition must succeed cleanly");
            assertTrue(Files.exists(keyFile),
                    "the caller's rollback does not undo a file write, which is why it is not the oracle here");
        } finally {
            deleteQuietly(keyFile);
        }
    }

    /**
     * A lock this unit cannot take is not permission to settle a key uncoordinated. A peer holds
     * the very row the unit needs, in a transaction that stays open across the attempt, so the
     * acquisition genuinely fails against the real database rather than being simulated, and the
     * gate must refuse and leave nothing behind.
     */
    @Test
    public void aLockItCannotAcquireRefusesWithoutSettlingAKey() throws Exception {
        Path keyFile = freshKeyPath("acquisition-failure");
        CountDownLatch rowHeld = new CountDownLatch(1);
        CountDownLatch releaseRow = new CountDownLatch(1);
        List<Throwable> failures = new CopyOnWriteArrayList<>();
        Thread holder = rowHolder(rowHeld, releaseRow, failures);

        try {
            holder.start();
            assertTrue(rowHeld.await(60, TimeUnit.SECONDS),
                    "the peer never took the row, so this case could not be prepared");
            assertIterableEquals(List.of(), failures, "the peer must hold the row cleanly");

            HarmonyEncryptionKeyException refusal = assertThrows(HarmonyEncryptionKeyException.class,
                    () -> harmonyEncryptionKeyFile.provision(keyFile.toString()));
            assertTrue(refusal.getMessage().contains("Could not settle the property-encryption key"),
                    "an arbitration it could not take must be reported as a custody failure: " + refusal.getMessage());

            // the cause, not a message and not the clock: the failure came from the persistence
            // layer failing to take the row. The engine's own code is deliberately not pinned,
            // because MySQL and MariaDB report different codes for the same persistence failure.
            assertTrue(persistenceFailureIn(refusal),
                    "the refusal must carry the real acquisition failure as its cause, was: " + causeChain(refusal));
            assertFalse(Files.exists(keyFile), "no key may be settled when the arbitration was not held");
        } finally {
            releaseRow.countDown();
            holder.join(60_000);
            assertFalse(holder.isAlive(), "the peer holding the row must be gone before this case ends");
            deleteQuietly(keyFile);
        }
    }

    /** Holds the creation row in a transaction of its own until released. */
    private Thread rowHolder(CountDownLatch held, CountDownLatch release, List<Throwable> failures) {
        return new Thread(() -> {
            try {
                TransactionTemplate holding = new TransactionTemplate(transactionManager);
                holding.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                holding.executeWithoutResult(status -> {
                    dbSynchronizationHelper.acquireLock(HarmonyEncryptionKeyFile.KEY_CREATION_LOCK_KEY);
                    held.countDown();
                    try {
                        release.await(120, TimeUnit.SECONDS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                });
            } catch (Throwable failure) {
                failures.add(failure);
                held.countDown();
            }
        });
    }

    private static boolean persistenceFailureIn(Throwable failure) {
        for (Throwable link = failure; link != null && link.getCause() != link; link = link.getCause()) {
            if (link instanceof PersistenceException
                    || link instanceof DataAccessException
                    || link instanceof SQLException) {
                return true;
            }
        }
        return false;
    }

    private static String causeChain(Throwable failure) {
        StringBuilder chain = new StringBuilder();
        for (Throwable link = failure; link != null && link.getCause() != link; link = link.getCause()) {
            chain.append(link.getClass().getSimpleName()).append(" <- ");
        }
        return chain.toString();
    }

    /**
     * The two production callers are the boot initializer's global entry and the per-context one a
     * password encryption context uses. Both must settle a key, so this case makes each of them
     * face a genuine absence rather than letting one meet a key that is already there and call that
     * a caller exercised.
     *
     * <p>The configured key is parked and restored, because it is the deployment's own.
     */
    @Test
    public void bothCreationDoorsSettleAKeyAndTheSecondPassAdopts() throws Exception {
        Path perContext = freshKeyPath("door-per-context");
        Path configured = Path.of(passwordEncryptionContextFactory
                .getPasswordEncryptionContext(null).getEncryptedKeyLocation());
        Path parked = configured.resolveSibling(configured.getFileName() + ".parked-by-doors-it");
        boolean movedAway = false;

        try {
            // first caller, the per-context entry, against a genuine absence
            harmonyEncryptionKeyFile.provision(perContext.toString());
            assertTrue(Files.exists(perContext), "the per-context door must settle a key where none was");
            byte[] settled = Files.readAllBytes(perContext);

            harmonyEncryptionKeyFile.provision(perContext.toString());
            assertArrayEquals(settled, Files.readAllBytes(perContext),
                    "a second pass adopts the settled key and never replaces it");

            // second caller, the initializer entry, also against a genuine absence
            Files.move(configured, parked);
            movedAway = true;
            assertFalse(Files.exists(configured), "the initializer door must face a real absence");

            harmonyEncryptionKeyFile.provisionAtConfiguredLocation();
            assertTrue(Files.exists(configured), "the initializer door must settle a key where none was");
            assertTrue(Files.size(configured) > 0, "the settled key is complete");
        } finally {
            if (movedAway) {
                Files.deleteIfExists(configured);
                Files.move(parked, configured);
            }
            deleteQuietly(perContext);
            assertTrue(Files.exists(configured), "the deployment's own key must be back before this case ends");
        }
    }

    private Runnable arbitratingCaller(Path keyFile, String domainCode, CyclicBarrier bothReady,
                                       List<Throwable> failures, List<byte[]> observed, CountDownLatch finished) {
        return () -> {
            try {
                if (domainCode == null) {
                    domainContextProvider.clearCurrentDomain();
                } else {
                    domainContextProvider.setCurrentDomain(domainCode);
                }
                bothReady.await();
                harmonyEncryptionKeyFile.provision(keyFile.toString());
                observed.add(Files.readAllBytes(keyFile));
            } catch (Throwable failure) {
                failures.add(failure);
            } finally {
                finished.countDown();
            }
        };
    }

    private Path freshKeyPath(String label) throws IOException {
        Path directory = Files.createTempDirectory("harmony-key-" + label + "-");
        return directory.resolve("encrypted.key");
    }

    private long regularFilesBeside(Path keyFile) throws IOException {
        try (var entries = Files.list(keyFile.getParent())) {
            return entries.filter(Files::isRegularFile).count();
        }
    }

    private void deleteQuietly(Path keyFile) throws IOException {
        Files.deleteIfExists(keyFile);
        Files.deleteIfExists(keyFile.getParent());
    }
}
