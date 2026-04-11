package eu.domibus.core;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.multitenancy.lock.DBClusterSynchronizedRunnable;
import eu.domibus.api.multitenancy.lock.DbClusterSynchronizedRunnableFactory;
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

import jakarta.persistence.NoResultException;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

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
    private TransactionalTestService testService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactionTemplate;

    private final String VALUE_FROM_OWNER_THREAD = "from-owner-thread";

    private final String VALUE_FROM_TASK_1 = "from-task_1-thread";

    private final String VALUE_FROM_TASK_2 = "from-task_2-thread";

    @BeforeEach
    public void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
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

    @Test
    @Transactional
    public void blocksWithTimeout() {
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
        t1.start();

        DBClusterSynchronizedRunnable DBClusterSynchronizedRunnable2 = dbClusterSynchronizedRunnableFactory.synchronizedRunnable(task2, useSameLock ? SYNC_LOCK_KEY : SCHEDULER_SYNCHRONIZATION_LOCK);
        Thread t2 = new Thread(DBClusterSynchronizedRunnable2);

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
