package eu.domibus.core;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.lock.DBClusterSynchronizedRunnable;
import eu.domibus.api.multitenancy.lock.DbClusterSynchronizedRunnableFactory;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.certificate.HarmonyStoreMutationCoordinator;
import eu.domibus.core.spring.lock.LockEntity;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.mock.TransactionalTestService;
import org.hamcrest.MatcherAssert;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallbackWithoutResult;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.NoResultException;
import jakarta.persistence.PessimisticLockException;
import jakarta.persistence.Query;
import jakarta.persistence.QueryTimeoutException;
import jakarta.persistence.TypedQuery;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DEPLOYMENT_CLUSTERED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SYNCHRONIZATION_TIMEOUT;
import static eu.domibus.core.spring.DomibusApplicationContextListener.SYNC_LOCK_KEY;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
public class DBClusterSynchronizedRunnableIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(DBClusterSynchronizedRunnableIT.class);
    public static final String SELECT_FROM_TABLE_WHERE_VALUE_IN_LIST = "select e from LockEntity e where lockKey in :TEST_VALUES";
    public static final String DELETE_TEST_DATA = "delete from LockEntity where lockKey in :TEST_VALUES";
    private static final String SCHEDULER_SYNCHRONIZATION_LOCK = "scheduler-synchronization.lock";

    @Autowired
    private DbClusterSynchronizedRunnableFactory dbClusterSynchronizedRunnableFactory;

    @Autowired
    private HarmonyStoreMutationCoordinator storeMutationCoordinator;

    @Autowired
    private TransactionalTestService testService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;

    private TransactionTemplate transactionTemplate;

    private final String VALUE_FROM_OWNER_THREAD = "from-owner-thread";

    private final String VALUE_FROM_TASK_1 = "from-task_1-thread";

    private final String VALUE_FROM_TASK_2 = "from-task_2-thread";

    /**
     * What ended each task's thread, when something did. A task runs inside the synchronized
     * runnable, so a failure to acquire the lock is thrown by the runnable and never reaches the
     * task's own body: the thread is the only place it can be read from.
     */
    private final AtomicReference<Throwable> firstTaskFailure = new AtomicReference<>();

    private final AtomicReference<Throwable> secondTaskFailure = new AtomicReference<>();

    @BeforeEach
    public void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        firstTaskFailure.set(null);
        secondTaskFailure.set(null);
    }

    @AfterEach
    public void cleanup() {
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                cleanDatabase();
                assertDatabaseIsClean();
            }
        });
    }

    /**
     * The waiter gives up on a row another task holds. Task 1 keeps the row for ten seconds, more
     * than three times the bound, so the wait must end in a timeout and task 2's body must never
     * run. What the case pins is both halves: the body did not run, and the reason is a lock wait
     * that expired rather than anything else that could leave a task without work.
     * <p>
     * The bound reaches the waiter by two different routes and both are needed. MariaDB renders
     * the lock timeout the Access Point configures into the statement itself, as a bounded wait,
     * and the server setting never applies to it, so the property below is what bounds the wait
     * there. MySQL renders no bound into the statement at all, so nothing the Access Point
     * configures reaches the waiter and only the server's own lock wait ends it. Neither route
     * covers both engines.
     */
    @Test
    @Transactional
    public void blocksWithTimeout() {
        String previousTimeout = domibusPropertyProvider.getProperty(DOMIBUS_SYNCHRONIZATION_TIMEOUT);
        domibusPropertyProvider.setProperty(DOMIBUS_SYNCHRONIZATION_TIMEOUT, "3000");
        try {
            contendForTheLockAndAssertTheWaiterTimedOut();
        } finally {
            domibusPropertyProvider.setProperty(DOMIBUS_SYNCHRONIZATION_TIMEOUT, previousTimeout);
        }
    }

    private void contendForTheLockAndAssertTheWaiterTimedOut() {
        AtomicInteger atomicInteger = new AtomicInteger();
        runTwoThreads(
                true, () -> {
                    LOG.info("Task 1 enter");
                    try {
                        Thread.sleep(10000);
                    } catch (Exception e) {
                        LOG.error("SynchronizedRunnableIT stopped", e);
                    }
                    atomicInteger.getAndIncrement();
                    LOG.info("Task 1 exit");
                }, () -> {
                    LOG.info("Task 2 enter");
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException e) {
                        LOG.error("SynchronizedRunnableIT stopped", e);
                    }
                    atomicInteger.getAndIncrement();
                    LOG.info("Task 2 exit");
                    Assertions.fail();
                }
        );

        Assertions.assertEquals(1, atomicInteger.get());
        assertEndedOnLockWaitTimeout(secondTaskFailure.get());
    }

    /**
     * A task that ended because the engine stopped waiting for the row, and not because it never
     * reached the row at all. The timeout surfaces as one of the persistence timeout exceptions
     * somewhere in the chain, which is what the synchronized runnable itself catches.
     */
    private void assertEndedOnLockWaitTimeout(Throwable failure) {
        assertNotNull(failure, "the second task ended with a failure");
        Throwable cause = failure;
        while (cause != null) {
            if (cause instanceof LockTimeoutException
                    || cause instanceof QueryTimeoutException
                    || cause instanceof PessimisticLockException) {
                return;
            }
            cause = cause.getCause() == cause ? null : cause.getCause();
        }
        fail("the second task ended on [" + failure + "] instead of on a lock wait timeout");
    }

    @Test
    @Transactional
    public void allTasksSucceed() {
        AtomicInteger i = new AtomicInteger();
        runTwoThreads(
                true, () -> {
                    LOG.info("Task 1 enter");
                    try {
                        Thread.sleep(2000);
                    } catch (Exception e) {
                        LOG.error("SynchronizedRunnableIT stopped", e);
                    }
                    i.getAndIncrement();
                    LOG.info("Task 1 exit");
                }, () -> {
                    LOG.info("Task 2 enter");
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException e) {
                        LOG.error("SynchronizedRunnableIT stopped", e);
                    }
                    i.getAndIncrement();
                    LOG.info("Task 2 exit");
                }
        );
        Assertions.assertEquals(2, i.get());
    }

    @Test
    public void whenOwnerThreadStartsTransactionAndNoExceptionsThenNoRollback() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                LOG.info("Owner thread begins transaction and does a DB change");
                changeDatabase(VALUE_FROM_OWNER_THREAD);
                runTwoThreads(true, () -> {
                            LOG.info("Task 1 enter and does a DB change");
                            changeDatabase(VALUE_FROM_TASK_1);
                            LOG.info("Task 1 exit");
                        }, () -> {
                            LOG.info("Task 2 enter and does a DB change");
                            changeDatabase(VALUE_FROM_TASK_2);
                            LOG.info("Task 2 exit");
                        }
                );
            }
        });
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_OWNER_THREAD, VALUE_FROM_TASK_1, VALUE_FROM_TASK_2);
            }
        });
    }

    @Test
    public void whenOwnerThreadStartsTransactionAndChildNoResultExceptionThenRollbackOnlyThatChild() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                LOG.info("Owner thread begins transaction and does a DB change");
                changeDatabase(VALUE_FROM_OWNER_THREAD);
                runTwoThreads(true, () -> {
                    LOG.info("Task 1 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_1);
                    LOG.info("Task 1 exit");
                }, () -> {
                    LOG.info("Task 2 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_2);
                    LOG.info("Task 2 throws NoResultException");
                    throw new NoResultException("Task 2 exception");
                });
            }
        });
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_OWNER_THREAD, VALUE_FROM_TASK_1);
            }
        });
    }

    @Test
    public void whenOwnerThreadStartsTransactionAndChildExceptionThenNoRollback() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                LOG.info("Owner thread begins transaction and does a DB change");
                changeDatabase(VALUE_FROM_OWNER_THREAD);
                runTwoThreads(true, () -> {
                            LOG.info("Task 1 enter and does a DB change");
                            changeDatabase(VALUE_FROM_TASK_1);
                            LOG.info("Task 1 exit");
                        }, () -> {
                            LOG.info("Task 2 enter and does a DB change");
                            changeDatabase(VALUE_FROM_TASK_2);
                            LOG.info("Task 2 throws RuntimeException");
                            throw new RuntimeException("Task 2 exception");
                        }
                );
            }
        });
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_OWNER_THREAD, VALUE_FROM_TASK_1);
            }
        });
    }

    @Test
    public void whenOwnerThreadStartsTransactionAndChildExceptionFromTransactionalMethodThenRollbackOnlyChild() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                LOG.info("Owner thread begins transaction and does a DB change");
                changeDatabase(VALUE_FROM_OWNER_THREAD);
                runTwoThreads(true, () -> {
                            LOG.info("Task 1 enter and does a DB change");
                            changeDatabase(VALUE_FROM_TASK_1);
                            LOG.info("Task 1 exit");
                        }, () -> {
                            LOG.info("Task 2 enter and does a DB change");
                            changeDatabase(VALUE_FROM_TASK_2);
                            LOG.info("Task 2 throws RuntimeException");
                            testService.doInTransactionalMethod(() -> {
                                throw new RuntimeException("Task 2 exception");
                            });
                        }
                );
            }
        });
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_OWNER_THREAD, VALUE_FROM_TASK_1);
            }
        });
    }

    @Test
    public void whenOwnerThreadStartsTransactionAndOwnerExceptionThenRollbackOnlyOwner() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        try {
            transactionTemplate.execute(new TransactionCallbackWithoutResult() {
                @Override
                protected void doInTransactionWithoutResult(TransactionStatus status) {
                    LOG.info("Owner thread begins transaction and does a DB change");
                    changeDatabase(VALUE_FROM_OWNER_THREAD);
                    runTwoThreads(true, () -> {
                                LOG.info("Task 1 enter and does a DB change");
                                changeDatabase(VALUE_FROM_TASK_1);
                                LOG.info("Task 1 exit");
                            }, () -> {
                                LOG.info("Task 2 enter and does a DB change");
                                changeDatabase(VALUE_FROM_TASK_2);
                                LOG.info("Task 2 exit");
                            }
                    );
                    throw new RuntimeException("Owner throws exception");
                }
            });
        } catch (RuntimeException e) {
            LOG.info("Caught exception: " + e.getMessage());
        }
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_TASK_1, VALUE_FROM_TASK_2);
            }
        });
    }

    @Test
    public void whenChildStartsTransactionAndNoExceptionsThenNoRollback() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        runTwoThreads(true, () -> {
                    LOG.info("Task 1 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_1);
                    LOG.info("Task 1 exit");
                }, () -> {
                    LOG.info("Task 2 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_2);
                    LOG.info("Task 2 exit");
                }
        );
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_TASK_1, VALUE_FROM_TASK_2);
            }
        });
    }

    @Test
    public void whenChildStartsTransactionAndNoResultExceptionThenRollbackOnlyChild() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        runTwoThreads(true, () -> {
                    LOG.info("Task 1 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_1);
                    LOG.info("Task 1 exit");
                }, () -> {
                    LOG.info("Task 2 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_2);
                    LOG.info("Task 2 throws exception");
                    throw new NoResultException("Task 2 exception");
                }
        );
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_TASK_1);
            }
        });
    }

    @Test
    public void whenChildStartsTransactionAndExceptionThenNoRollback() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        runTwoThreads(true, () -> {
                    LOG.info("Task 1 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_1);
                    LOG.info("Task 1 exit");
                }, () -> {
                    LOG.info("Task 2 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_2);
                    LOG.info("Task 2 throws exception");
                    throw new RuntimeException("Task 2 exception");
                }
        );
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_TASK_1);
            }
        });
    }

    @Test
    public void whenChildStartsTransactionAndExceptionFromTransactionalMethodThenRollbackOnlyThatChild() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        runTwoThreads(true, () -> {
                    LOG.info("Task 1 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_1);
                    LOG.info("Task 1 exit");
                }, () -> {
                    LOG.info("Task 2 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_2);
                    LOG.info("Task 2 throws exception");
                    testService.doInTransactionalMethod(() -> {
                        throw new RuntimeException("Task 2 exception");
                    });
                }
        );
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_TASK_1);
            }
        });
    }

    @Test
    public void whenParallelChildStartsTransactionAndExceptionFromTransactionalMethodThenRollbackOnlyThatChild() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        runTwoThreadsInParallel(() -> {
                    LOG.info("Task 1 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_1);
                    LOG.info("Task 1 exit");
                }, () -> {
                    LOG.info("Task 2 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_2);
                    LOG.info("Task 2 throws exception");
                    testService.doInTransactionalMethod(() -> {
                        throw new RuntimeException("Task 2 exception");
                    });
                }
        );
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_TASK_1);
            }
        });
    }

    @Test
    public void whenParallelChildStartsTransactionAndExceptionThenNoRollback() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        runTwoThreadsInParallel(() -> {
                    LOG.info("Task 1 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_1);
                    LOG.info("Task 1 exit");
                }, () -> {
                    LOG.info("Task 2 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_2);
                    LOG.info("Task 2 throws exception");
                    throw new RuntimeException("Task 2 exception");
                }
        );
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_TASK_1);
            }
        });
    }

    @Test
    public void whenParallelChildStartsTransactionAndNoResultExceptionThenRollbackOnlyThatChild() {
        //given
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "This test expects to not be in an active transaction");
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseIsClean();
            }
        });
        //when
        runTwoThreadsInParallel(() -> {
                    LOG.info("Task 1 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_1);
                    LOG.info("Task 1 exit");
                }, () -> {
                    LOG.info("Task 2 enter and does a DB change");
                    changeDatabase(VALUE_FROM_TASK_2);
                    LOG.info("Task 2 throws exception");
                    throw new NoResultException("Task 2 exception");
                }
        );
        //then
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                assertDatabaseContainsOnly(VALUE_FROM_TASK_1);
            }
        });
    }

    /**
     * Runs two threads using SynchronizedRunnable infrastructure
     *
     * @param useSameLock when true, SynchronizedRunnable will wait until the lock is released
     * @param task1
     * @param task2
     */
    private void runTwoThreads(boolean useSameLock, Runnable task1, Runnable task2) {
        DBClusterSynchronizedRunnable DBClusterSynchronizedRunnable = dbClusterSynchronizedRunnableFactory.synchronizedRunnable(task1, SYNC_LOCK_KEY);
        Thread t1 = new Thread(DBClusterSynchronizedRunnable);
        t1.setUncaughtExceptionHandler((thread, failure) -> recordFailure(firstTaskFailure, thread, failure));
        t1.start();

        DBClusterSynchronizedRunnable DBClusterSynchronizedRunnable2 = dbClusterSynchronizedRunnableFactory.synchronizedRunnable(task2, useSameLock ? SYNC_LOCK_KEY : SCHEDULER_SYNCHRONIZATION_LOCK);
        Thread t2 = new Thread(DBClusterSynchronizedRunnable2);
        t2.setUncaughtExceptionHandler((thread, failure) -> recordFailure(secondTaskFailure, thread, failure));

        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            LOG.error("SynchronizedRunnableIT stopped", e);
        }
        LOG.info("Launch task 2");
        t2.start();

        try {
            t1.join();
            t2.join();
        } catch (InterruptedException e) {
            LOG.error("SynchronizedRunnableIT stopped", e);
        }
    }

    /**
     * Keeps the failure for the case to read and still reports it, so a thread death nobody
     * asserts on stays as visible in the log as it was before it was recorded.
     */
    private void recordFailure(AtomicReference<Throwable> slot, Thread thread, Throwable failure) {
        slot.set(failure);
        LOG.info("Thread [{}] ended with [{}]", thread.getName(), failure.toString());
    }

    private void runTwoThreadsInParallel(Runnable task1, Runnable task2) {
        AtomicBoolean isTaskOneStarted = new AtomicBoolean(false);
        AtomicBoolean isTaskTwoStarted = new AtomicBoolean(false);
        Runnable parallelTask1 = () -> {
            LOG.info("Task 1 started");
            isTaskOneStarted.getAndSet(true);
            LOG.info("Task 1 ready and waiting for Task 2");
            await().untilTrue(isTaskTwoStarted);
            task1.run();
        };
        Runnable parallelTask2 = () -> {
            LOG.info("Task 2 started");
            isTaskTwoStarted.getAndSet(true);
            LOG.info("Task 2 ready and waiting for Task 1");
            await().untilTrue(isTaskOneStarted);
            task2.run();
        };
        runTwoThreads(false, parallelTask1, parallelTask2);
    }

    /**
     * The store boundary over the real arbitration, where the two halves of its contract meet on
     * real rows instead of on a chain the test built. The unit controls can show that the
     * operation's exception keeps its identity and its causes, and that a failed finalization
     * governs over it, but none of them can show that the work the operation had already done is
     * gone: only a real transaction rolling back can, and that is what this case adds.
     *
     * <p>The write happens inside the transaction the arbitration opened, never in one of its own,
     * because a write in a separate transaction would prove another component's behaviour. It is
     * flushed before the failure so the row genuinely reached the database and its disappearance
     * is a rollback rather than a statement that never ran. The witness written before, in its own
     * committed transaction, is what shows the rollback took the operation's work and nothing
     * else.
     *
     * <p>One domain governs the whole case, selected before the first transaction opens. The lock
     * row the arbitration takes lives in the domain's schema and not in the general one, so a case
     * that lets the context drift would take its lock, write its row and read its result in
     * different places, and the witness would be foreign to the schema instead of foreign to the
     * transaction. That is why this case does not use the reads the other cases share: those clear
     * the domain on purpose, which those cases need and this one cannot have.
     */
    @Test
    public void aFailedArbitratedOperationRollsBackItsOwnWorkAndArrivesAsItself() {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                "this case runs outside a transaction, which is what the boundary requires of its callers");
        Domain previousDomain = domainContextProvider.getCurrentDomainSafely();
        String previousDeployment = domibusPropertyProvider.getProperty(DOMIBUS_DEPLOYMENT_CLUSTERED);
        domibusPropertyProvider.setProperty(DOMIBUS_DEPLOYMENT_CLUSTERED, "true");
        domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
        try {
            assertEquals("true", domibusPropertyProvider.getProperty(DOMIBUS_DEPLOYMENT_CLUSTERED),
                    "the arbitration only takes the lock row when the deployment is clustered");
            transactionTemplate.execute(new TransactionCallbackWithoutResult() {
                @Override
                protected void doInTransactionWithoutResult(TransactionStatus status) {
                    assertThat("Expecting the table to not contain any data related to this test",
                            valuesFromThisTestOnTheCurrentDomain(), empty());
                    changeDatabase(VALUE_FROM_OWNER_THREAD);
                }
            });

            IOException truncated = new IOException("stream ended before the store did");
            IllegalStateException operationFailure = new IllegalStateException("could not replace the store", truncated);

            IllegalStateException thrown = Assertions.assertThrows(IllegalStateException.class,
                    () -> storeMutationCoordinator.execute(() -> {
                        changeDatabase(VALUE_FROM_TASK_1);
                        em.flush();
                        throw operationFailure;
                    }));

            Assertions.assertSame(operationFailure, thrown);
            Assertions.assertSame(truncated, thrown.getCause());

            transactionTemplate.execute(new TransactionCallbackWithoutResult() {
                @Override
                protected void doInTransactionWithoutResult(TransactionStatus status) {
                    assertThat("the rollback took the operation's own write and left the foreign witness",
                            valuesFromThisTestOnTheCurrentDomain(), containsInAnyOrder(VALUE_FROM_OWNER_THREAD));
                }
            });
        } finally {
            transactionTemplate.execute(new TransactionCallbackWithoutResult() {
                @Override
                protected void doInTransactionWithoutResult(TransactionStatus status) {
                    cleanDatabase();
                }
            });
            domibusPropertyProvider.setProperty(DOMIBUS_DEPLOYMENT_CLUSTERED, previousDeployment);
            restoreDomain(previousDomain);
        }
    }

    /**
     * Puts back what the case found, an absent domain included, because the shared teardown of
     * this class reads on whatever context it inherits and a domain left selected would send it
     * somewhere the other cases never write.
     */
    private void restoreDomain(Domain previousDomain) {
        if (previousDomain == null) {
            domainContextProvider.clearCurrentDomain();
        } else {
            domainContextProvider.setCurrentDomain(previousDomain);
        }
    }

    private void assertDatabaseIsClean() {
        List<String> valuesInDb = getAllValuesFromThisTest();
        assertThat("Expecting the table to not contain any data related to this test", valuesInDb, empty());
    }

    private void assertDatabaseContainsOnly(String... values) {
        List<String> valuesInDb = getAllValuesFromThisTest();
        assertThat(valuesInDb, containsInAnyOrder(values));
    }

    private List<String> getAllValuesFromThisTest() {
        domainContextProvider.clearCurrentDomain();
        return valuesFromThisTestOnTheCurrentDomain();
    }

    /**
     * The same read without the domain reset above it. A case that has to take a lock, write and
     * read back on one schema cannot use a read that moves the context underneath it, and the
     * cases that rely on that reset keep it by keeping the method above.
     */
    private List<String> valuesFromThisTestOnTheCurrentDomain() {
        TypedQuery<LockEntity> query = em.createQuery(SELECT_FROM_TABLE_WHERE_VALUE_IN_LIST, LockEntity.class);
        query.setParameter("TEST_VALUES", Arrays.asList(VALUE_FROM_OWNER_THREAD, VALUE_FROM_TASK_1, VALUE_FROM_TASK_2));
        List<LockEntity> resultList = query.getResultList();
        return resultList.stream().map(LockEntity::getLockKey).collect(Collectors.toList());
    }

    private void changeDatabase(String newValue) {
        LockEntity newEntity = new LockEntity();
        newEntity.setLockKey(newValue);
        newEntity.setCreatedBy(DBClusterSynchronizedRunnableIT.class.getName());
        em.persist(newEntity);
    }

    private void cleanDatabase() {
        Query query = em.createQuery(DELETE_TEST_DATA);
        query.setParameter("TEST_VALUES", Arrays.asList(VALUE_FROM_OWNER_THREAD, VALUE_FROM_TASK_1, VALUE_FROM_TASK_2));
        query.executeUpdate();
    }

}
