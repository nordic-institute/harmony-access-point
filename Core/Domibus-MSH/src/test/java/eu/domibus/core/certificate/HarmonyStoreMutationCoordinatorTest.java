package eu.domibus.core.certificate;

import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.multitenancy.lock.DomibusSynchronizationException;
import jakarta.persistence.LockTimeoutException;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonyStoreMutationCoordinatorTest {

    /** The two synchronization keys the coordinator takes. */
    private static final String DB_SYNC_LOCK_KEY = "keystore-synchronization.lock";

    private static final String JAVA_CHANGE_LOCK = "changeLock";

    @Mock
    DomibusTaskExecutor domainTaskExecutor;

    @Test
    void bothFrontsTakeTheTwoKeysAndRunTheOperationExactlyOnceInsideThem() throws Exception {
        List<String> order = new ArrayList<>();
        when(domainTaskExecutor.executeWithLock(any(), eq(DB_SYNC_LOCK_KEY), eq(JAVA_CHANGE_LOCK)))
                .thenAnswer(invocation -> {
                    order.add("arbitration taken");
                    return invocation.getArgument(0, Callable.class).call();
                });
        HarmonyStoreMutationCoordinator coordinator = new HarmonyStoreMutationCoordinator(domainTaskExecutor);

        String answered = coordinator.execute(() -> {
            order.add("operation ran");
            return "the answer";
        });
        coordinator.run(() -> order.add("operation ran"));

        assertEquals("the answer", answered);
        assertEquals(List.of("arbitration taken", "operation ran", "arbitration taken", "operation ran"), order);
    }

    /**
     * A body that reads the state it is about to change cannot run on a read view opened before the
     * lock, so the caller is refused and nothing reaches the arbitration or a store.
     */
    @Test
    void anOperationArrivingInsideAnOpenTransactionIsRefusedBeforeTheArbitration() {
        HarmonyStoreMutationCoordinator coordinator = new HarmonyStoreMutationCoordinator(domainTaskExecutor);
        List<String> ran = new ArrayList<>();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            IllegalStateException refusal = assertThrows(IllegalStateException.class,
                    () -> coordinator.execute(() -> ran.add("operation ran")));
            assertThrows(IllegalStateException.class, () -> coordinator.run(() -> ran.add("operation ran")));

            assertTrue(refusal.getMessage().contains("open"));
            assertEquals(List.of(), ran);
            verifyNoInteractions(domainTaskExecutor);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    /**
     * The shape a run whose rollback completed leaves behind: two synchronization envelopes over
     * what the operation raised. The caller asked for a store change, so what it receives is the
     * exception of that change, the same object and with its cause still under it. The fixture
     * models a store replacement that ended on a truncated file, whose deepest cause says only
     * that a stream ended early.
     */
    @Test
    void aFailedOperationTravelsBackAsItselfAndKeepsItsCauses() {
        IOException truncated = new IOException("stream ended before the store did");
        IllegalStateException operationFailure = new IllegalStateException("could not replace the store", truncated);
        givenTheArbitrationEndsIn(marked -> new DomibusSynchronizationException(
                new DomibusSynchronizationException("Error executing a callable task with java lock.", marked)));
        HarmonyStoreMutationCoordinator coordinator = new HarmonyStoreMutationCoordinator(domainTaskExecutor);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> coordinator.execute(() -> {
                    throw operationFailure;
                }));

        assertSame(operationFailure, thrown);
        assertSame(truncated, thrown.getCause());
    }

    /**
     * The same failed operation, but the rollback that followed it did not complete. Reaching the
     * operation's exception would answer a question the caller did not ask: whether the store
     * changed is now undecided, and that is what the finalization failure says. So it governs, and
     * the operation's failure is kept wherever the finalization put it.
     *
     * <p>Both places it can be are exercised, because they are genuinely different shapes and only
     * one of them is a cause. Spring's transaction layer keeps the application exception in a field
     * of its own, reachable through getApplicationException and never through getCause, so a
     * component that looked for the operation's failure by walking causes would find nothing there
     * and one that walked past the finalization would answer the wrong question.
     */
    @Test
    void aFailedFinalizationGovernsWhereverItKeptTheOperationsFailure() {
        IllegalStateException operationFailure = new IllegalStateException("could not replace the store");

        TransactionSystemException asACause = new TransactionSystemException("could not roll back");
        givenTheArbitrationEndsIn(marked -> {
            asACause.initCause(marked);
            return new DomibusSynchronizationException(asACause);
        });
        DomibusSynchronizationException thrownOverACause = assertThrows(DomibusSynchronizationException.class,
                () -> new HarmonyStoreMutationCoordinator(domainTaskExecutor).execute(() -> {
                    throw operationFailure;
                }));

        assertSame(asACause, thrownOverACause.getCause());
        assertTrue(ExceptionUtils.indexOfThrowable(thrownOverACause, IllegalStateException.class) > 0,
                "kept as a cause, the operation's failure is reachable through the chain");

        TransactionSystemException asAnApplicationException = new TransactionSystemException(
                "could not roll back", new IllegalStateException("the connection was already gone"));
        givenTheArbitrationEndsIn(marked -> {
            asAnApplicationException.initApplicationException(marked);
            return new DomibusSynchronizationException(asAnApplicationException);
        });
        DomibusSynchronizationException thrownOverAField = assertThrows(DomibusSynchronizationException.class,
                () -> new HarmonyStoreMutationCoordinator(domainTaskExecutor).execute(() -> {
                    throw operationFailure;
                }));

        assertSame(asAnApplicationException, thrownOverAField.getCause());
        assertSame(operationFailure,
                ExceptionUtils.getRootCause(asAnApplicationException.getApplicationException()),
                "kept in its own field, the operation's failure is still there and is not in the chain");
    }

    /**
     * Failing to take the lock and failing after taking it are different answers. Nothing marked
     * this one, because nothing of the operation ran, so it stays what it is and the caller learns
     * that the store was not touched.
     */
    @Test
    void anAcquisitionFailureArrivesAsItselfAndTheOperationNeverRan() {
        DomibusSynchronizationException acquisitionFailure = new DomibusSynchronizationException(
                "keystore-synchronization.lock key lock could not be acquired. It is probably being used by another process.",
                new LockTimeoutException());
        when(domainTaskExecutor.executeWithLock(any(), eq(DB_SYNC_LOCK_KEY), eq(JAVA_CHANGE_LOCK)))
                .thenThrow(acquisitionFailure);
        HarmonyStoreMutationCoordinator coordinator = new HarmonyStoreMutationCoordinator(domainTaskExecutor);
        List<String> ran = new ArrayList<>();

        DomibusSynchronizationException thrown = assertThrows(DomibusSynchronizationException.class,
                () -> coordinator.execute(() -> ran.add("operation ran")));

        assertSame(acquisitionFailure, thrown);
        assertEquals(List.of(), ran);
    }

    /**
     * Drives the real operation through the arbitration and then wraps what it raised the way the
     * layers under this component do, so each case above states the envelope shape it answers for
     * instead of assuming one.
     */
    private void givenTheArbitrationEndsIn(Function<Exception, RuntimeException> envelope) {
        // arranged without when(), which would invoke the answer already registered and consume it
        doAnswer(invocation -> {
            try {
                return invocation.getArgument(0, Callable.class).call();
            } catch (Exception marked) {
                throw envelope.apply(marked);
            }
        }).when(domainTaskExecutor).executeWithLock(any(), eq(DB_SYNC_LOCK_KEY), eq(JAVA_CHANGE_LOCK));
    }
}
