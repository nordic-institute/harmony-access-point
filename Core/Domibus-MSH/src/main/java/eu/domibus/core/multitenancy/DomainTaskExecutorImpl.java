package eu.domibus.core.multitenancy;

import eu.domibus.api.multitenancy.*;
import eu.domibus.api.multitenancy.lock.DBClusterSynchronizedRunnable;
import eu.domibus.api.multitenancy.lock.DbClusterSynchronizedRunnableFactory;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.core.multitenancy.lock.SynchronizationService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.SchedulingTaskExecutor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.concurrent.*;

import static eu.domibus.common.TaskExecutorConstants.DOMIBUS_LONG_RUNNING_TASK_EXECUTOR_BEAN_NAME;
import static eu.domibus.common.TaskExecutorConstants.DOMIBUS_TASK_EXECUTOR_BEAN_NAME;

/**
 * @author Cosmin Baciu
 * @since 4.0
 */
@Service
public class DomainTaskExecutorImpl implements DomainTaskExecutor {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomainTaskExecutorImpl.class);

    public static final long DEFAULT_WAIT_TIMEOUT_IN_SECONDS = 60L;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Qualifier(DOMIBUS_TASK_EXECUTOR_BEAN_NAME)
    @Autowired
    protected SchedulingTaskExecutor schedulingTaskExecutor;

    @Qualifier(DOMIBUS_LONG_RUNNING_TASK_EXECUTOR_BEAN_NAME)
    @Autowired
    protected SchedulingTaskExecutor schedulingLongTaskExecutor;

    @Autowired
    DbClusterSynchronizedRunnableFactory dbClusterSynchronizedRunnableFactory;

    @Autowired
    DomibusConfigurationService domibusConfigurationService;

    @Autowired
    SynchronizationService synchronizationService;

    @Override
    public <T extends Object> T submit(Callable<T> task) {
        return submitCallable(task,
                null,
                null,
                ExecutorWaitPolicy.WAIT,
                DEFAULT_WAIT_TIMEOUT_IN_SECONDS,
                TimeUnit.SECONDS,
                null);
    }

    @Override
    public <T extends Object> T submit(Callable<T> task, Domain domain) {
        return submitCallable(task,
                domain,
                null,
                ExecutorWaitPolicy.WAIT,
                DEFAULT_WAIT_TIMEOUT_IN_SECONDS,
                TimeUnit.SECONDS,
                null);
    }

    protected <T extends Object> T submitCallable(Callable task,
                                                  Domain domain,
                                                  final Authentication authentication,
                                                  ExecutorWaitPolicy waitPolicy,
                                                  Long timeout,
                                                  TimeUnit timeUnit,
                                                  ExecutorExceptionHandler errorHandler) {
        //use the normal task executor(not the long running one)
        return submitCallable(schedulingTaskExecutor, task, domain, authentication, waitPolicy, timeout, timeUnit, errorHandler);
    }

    protected <T extends Object> T submitCallable(SchedulingTaskExecutor schedulingTaskExecutor,
                                                  Callable task,
                                                  Domain domain,
                                                  final Authentication currentAuthentication,
                                                  ExecutorWaitPolicy waitPolicy,
                                                  Long timeout,
                                                  TimeUnit timeUnit,
                                                  ExecutorExceptionHandler errorHandler) {
        final CompositeCallable compositeRunnable = getCompositeCallable(task, domain, currentAuthentication);

        final Future<T> utrFuture = schedulingTaskExecutor.submit(compositeRunnable);

        if (ExecutorWaitPolicy.WAIT == waitPolicy) {
            LOG.debug("Waiting for task to complete");
            try {
                final T result = utrFuture.get(timeout, timeUnit);
                LOG.debug("Task completed");
                return result;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                handleRunnableError(e, errorHandler);
            } catch (Throwable e) {
                handleRunnableError(e, errorHandler);
            }
        }
        return null;
    }


    protected CompositeCallable getCompositeCallable(Callable task,
                                                     Domain domain,
                                                     Authentication currentAuthentication) {
        CompositeCallable compositeRunnable = new CompositeCallable();
        final EmptyRunnable emptyRunnable = new EmptyRunnable();

        //copy the MDC context
        SetMDCContextTaskRunnable setMDCContextTaskRunnable = new SetMDCContextTaskRunnable();
        compositeRunnable.addRunnable(setMDCContextTaskRunnable);
        LOG.debug("Added SetMDCContextTaskRunnable in the list of pre-run");

        //set or remove domain on thread
        if (domain != null) {
            DomainRunnable domainRunnable = new DomainRunnable(domainContextProvider, domain, emptyRunnable);
            compositeRunnable.addRunnable(domainRunnable);
            LOG.debug("Added DomainRunnable in the list of pre-run with domain [{}]", domain.getCode());
        } else {
            ClearDomainRunnable clearDomainRunnable = new ClearDomainRunnable(domainContextProvider, emptyRunnable);
            compositeRunnable.addRunnable(clearDomainRunnable);
            LOG.debug("Added ClearDomainRunnable in the list of pre-run");
        }

        //set authentication if available
        if (currentAuthentication != null) {
            SetAuthenticationRunnable setAuthenticationRunnable = new SetAuthenticationRunnable(currentAuthentication);
            compositeRunnable.addRunnable(setAuthenticationRunnable);
            LOG.debug("Added SetAuthenticationRunnable in the list of pre-run");
        }

        //finally we add the main task
        compositeRunnable.setMainTask(task);
        return compositeRunnable;
    }

    @Override
    public void submit(Runnable task) {
        LOG.trace("Submitting task");

        submit(task, ExecutorWaitPolicy.WAIT);
    }

    @Override
    public Future<?> submit(Runnable task, ExecutorWaitPolicy waitPolicy) {
        LOG.trace("Submitting task, waitForTask policy [{}]", waitPolicy);
        return submitRunnable(schedulingTaskExecutor, task, null, null, waitPolicy, DEFAULT_WAIT_TIMEOUT_IN_SECONDS, TimeUnit.SECONDS, null);
    }

    @Override
    public void submit(Runnable task, ExecutorExceptionHandler errorHandler, String lockKey) {
        submit(task, errorHandler, lockKey, ExecutorWaitPolicy.WAIT, DEFAULT_WAIT_TIMEOUT_IN_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public void submit(Runnable task, ExecutorExceptionHandler errorHandler, String lockKey, ExecutorWaitPolicy waitPolicy, Long timeout, TimeUnit timeUnit) {
        LOG.trace("Submitting task with lock file [{}], timeout [{}] expressed in unit [{}]", lockKey, timeout, timeUnit);

        DBClusterSynchronizedRunnable dbClusterSynchronizedRunnable = dbClusterSynchronizedRunnableFactory.synchronizedRunnable(task, lockKey);
        submitRunnable(schedulingTaskExecutor, dbClusterSynchronizedRunnable, null, null, waitPolicy, timeout, timeUnit, null);
    }

    @Override
    public void submit(Runnable task, Domain domain) {
        submit(schedulingTaskExecutor, task, domain, ExecutorWaitPolicy.WAIT, DEFAULT_WAIT_TIMEOUT_IN_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public void submit(Runnable task, Domain domain, ExecutorWaitPolicy waitPolicy, Long timeout, TimeUnit timeUnit) {
        submit(schedulingTaskExecutor, task, domain, waitPolicy, timeout, timeUnit);
    }

    @Override
    public void submitLongRunningTask(Runnable task, Domain domain) {
        submitLongRunningTask(task, null, domain);
    }

    @Override
    public void submitLongRunningTask(Runnable task, ExecutorExceptionHandler errorHandler, Domain domain) {
        submitRunnable(schedulingLongTaskExecutor,
                task,
                domain,
                null,
                ExecutorWaitPolicy.NO_WAIT,
                null,
                null,
                errorHandler);
    }

    @Override
    public <T> T executeWithLock(final Callable<T> task, final String dbLockKey, final String javaLockKey, final ExecutorExceptionHandler errorHandler) {
        Callable<T> synchronizedCallable = synchronizationService.getSynchronizedCallable(task, dbLockKey, javaLockKey);

        return submitCallable(
                synchronizedCallable,
                null,
                null,
                ExecutorWaitPolicy.WAIT,
                3L,
                TimeUnit.MINUTES,
                errorHandler);
    }

    protected Future<?> submit(SchedulingTaskExecutor taskExecutor,
                               Runnable task,
                               Domain domain,
                               ExecutorWaitPolicy waitPolicy,
                               Long timeout,
                               TimeUnit timeUnit) {
        return submitRunnable(taskExecutor,
                task,
                domain,
                null,
                waitPolicy,
                timeout,
                timeUnit,
                null);
    }

    protected Future<?> submitRunnable(SchedulingTaskExecutor taskExecutor,
                                       Runnable task,
                                       Domain domain,
                                       final Authentication authentication,
                                       ExecutorWaitPolicy waitPolicy,
                                       Long timeout,
                                       TimeUnit timeUnit,
                                       ExecutorExceptionHandler errorHandler) {


        //transform the Runnable into a Callable to reuse the existing method
        Callable callable = () -> {
            task.run();
            return null;
        };

        return submitCallable(
                taskExecutor,
                callable,
                domain,
                authentication,
                waitPolicy,
                timeout,
                timeUnit,
                errorHandler);
    }

    protected void handleRunnableError(Throwable exception, ExecutorExceptionHandler errorHandler) {
        if (errorHandler != null) {
            LOG.debug("Running the error handler", exception);
            errorHandler.handleException(exception);
            return;
        }

        throw new DomainTaskException("Could not execute task", exception);
    }
}
