package eu.domibus.core.certificate;

import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.multitenancy.lock.DomibusSynchronizationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.function.Supplier;

/**
 * The one boundary a store mutation crosses, and the one home of the two keys that arbitrate it: a
 * row of the lock table where the deployment is clustered, a JVM monitor where it is not. Every
 * operation that reads a store, changes it and writes it back enters here for the whole of that
 * sequence, so an operator upload, a certificate being added and a legacy migration never
 * interleave their reads and their writes over one file.
 *
 * <p>What it arbitrates is the writers of this application that share these keys. It excludes
 * neither an editor outside the platform nor a writer in another lock domain whose configured path
 * happens to name the same file, and those cases need exclusive operational ownership instead.
 *
 * <p>An operation may not arrive inside an open transaction. An arbitrated body reads the state it
 * is about to change, and a transaction opened before the lock was taken carries a read view older
 * than the commit the lock exists to wait for, so the body would decide on a state that has
 * already moved. Such a caller is refused here rather than left to publish from a stale read.
 *
 * <p>{@link #executeInCallerTransaction} is the one entry that does not apply this precondition,
 * and documents why.
 *
 * <p>The boundary is transparent to what the operation raises. The arbitration wraps every failure
 * of the body it runs, so without this the caller of an operation would receive a synchronization
 * error where it asked for a store change and would answer its own caller accordingly. What travels
 * back is the operation's own exception, with its identity and its causes, never its deepest cause:
 * an exception that carries another one means what it says and its cause is part of the diagnosis.
 * Only the arbitration's own failures, which are the ones nothing here marked, stay what they are.
 */
@Service
public class HarmonyStoreMutationCoordinator {

    /** The lock row a clustered deployment contends on. */
    private static final String DB_SYNC_LOCK_KEY = "keystore-synchronization.lock";

    /** The monitor a standalone deployment takes instead. The two are alternatives, never both. */
    private static final String JAVA_CHANGE_LOCK = "changeLock";

    private final DomibusTaskExecutor domainTaskExecutor;

    public HarmonyStoreMutationCoordinator(DomibusTaskExecutor domainTaskExecutor) {
        this.domainTaskExecutor = domainTaskExecutor;
    }

    /**
     * Runs the whole operation under the arbitration, on the calling thread, and answers what it
     * answered. The target domain is whatever the caller selected before entering, because the lock
     * row lives in that domain's database.
     */
    public <T> T execute(Supplier<T> operation) {
        requireNoActiveTransaction();
        return arbitrate(operation);
    }

    /** The same boundary for an operation with nothing to answer. */
    public void run(Runnable operation) {
        execute(() -> {
            operation.run();
            return null;
        });
    }

    /**
     * The same boundary for an operation whose caller legitimately arrives inside a transaction of
     * its own. Three callers do. The dynamic discovery adds a certificate it received from an SMP
     * inside the transaction of the message being sent, and the strict entry above would refuse it
     * and break the send instead of protecting anything. A cluster peer's command listener runs the
     * store reload another node signalled inside a transaction of its own, and the strict entry would
     * refuse it and leave that peer serving a stale store until it restarts. A keystore replacement
     * that moves the store to a new file name fires a keystore reload from inside its own arbitrated
     * unit, so that reload arrives already inside this boundary: in a clustered deployment the
     * arbitration joins the transaction that holds the lock and takes the lock again, and on a
     * standalone one the monitor is re-entrant. This entry admits that nested reload and promises
     * nothing about the replacement it is nested in.
     *
     * <p>The refusal above exists for an operation that decides on a database read taken before the
     * lock. These do not: they read the store from the file inside the callback, after the lock is
     * held. That is why the exception is this narrow and why it is not a general relaxation. The
     * migration, the replacements, the removals and the TLS managers stay on {@link #execute}.
     *
     * <p>The price, which is real and is not hidden: in a clustered deployment the lock may stay
     * held until the caller's outer transaction ends, the return of the addition does not prove
     * that transaction's commit, and its rollback does not undo the file that was published. No
     * database-to-file atomicity is promised here.
     *
     * <p>This entry depends on the lock row never being written. A caller that arrives inside a
     * transaction already holding a read view takes the lock row with a locking read that is not its
     * transaction's first statement. On MariaDB under snapshot isolation that read fails at the
     * lock, loudly and never silently, when the peer holding the row commits an update to it after
     * that view opened, and it acquires the lock when the peer leaves the row unchanged. A caller
     * that arrives without a transaction opens its own at the lock and is not exposed, and MySQL
     * performs no such check. Nothing in the application writes the lock row, so a future writer of
     * it would expose every operation entering here from inside a transaction, on that engine.
     *
     * <p>What this entry does not authorize is a callback that decides over rows read by an older
     * transaction. An operation with that dependency does not belong here.
     */
    public <T> T executeInCallerTransaction(Supplier<T> operation) {
        return arbitrate(operation);
    }

    /**
     * The arbitration itself, which is identical for both entries: the same lock keys, the same
     * mark on what the operation raised and the same unwrapping on the way out. The two entries
     * differ in one statement, the precondition, and share everything else rather than carrying two
     * copies of the boundary.
     */
    private <T> T arbitrate(Supplier<T> operation) {
        try {
            return domainTaskExecutor.executeWithLock(() -> executeMarkingFailures(operation),
                    DB_SYNC_LOCK_KEY, JAVA_CHANGE_LOCK);
        } catch (DomibusSynchronizationException arbitrationFailure) {
            throw governingFailure(arbitrationFailure);
        }
    }

    private static void requireNoActiveTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("A store mutation cannot be arbitrated from inside an open"
                    + " transaction: its read view predates the lock, so the operation would decide on a"
                    + " state a peer has already changed");
        }
    }

    /**
     * Marks what the operation raised, on its way out and before any layer of the arbitration sees
     * it, so the two can be told apart afterwards. The failure is rethrown rather than held, so a
     * clustered run rolls its transaction back. An error is not marked: it is not an outcome of the
     * operation this boundary answers for.
     */
    private static <T> T executeMarkingFailures(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (RuntimeException operationFailure) {
            throw new ArbitratedOperationFailure(operationFailure);
        }
    }

    /**
     * Walks the envelopes the arbitration is known to add, and no further. Reaching the mark means
     * the operation is what failed and its exception is the answer. Meeting anything else means the
     * failure happened around the operation rather than inside it, and that failure governs: a
     * rollback that did not complete is not a detail to look past on the way to a nicer exception,
     * because it decides whether the work the operation had already done is still there.
     */
    private static RuntimeException governingFailure(DomibusSynchronizationException arbitrationFailure) {
        Throwable envelope = arbitrationFailure;
        while (envelope instanceof DomibusSynchronizationException) {
            Throwable wrapped = envelope.getCause();
            if (wrapped instanceof ArbitratedOperationFailure) {
                return (RuntimeException) wrapped.getCause();
            }
            envelope = wrapped;
        }
        return arbitrationFailure;
    }

    /**
     * Says of a failure that the operation raised it. It exists to be recognized, never to be seen
     * by a caller, which is why it is private and why nothing reads its message.
     */
    private static final class ArbitratedOperationFailure extends RuntimeException {

        private ArbitratedOperationFailure(RuntimeException operationFailure) {
            super(operationFailure);
        }
    }
}
