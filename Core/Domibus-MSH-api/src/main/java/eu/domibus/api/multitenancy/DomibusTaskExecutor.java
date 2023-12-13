package eu.domibus.api.multitenancy;

import org.springframework.security.core.Authentication;

import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

/**
 * Task executor used to schedule tasks that are issuing queries against the general schema from an already started transaction.
 *
 * @author Cosmin Baciu
 * @since 4.0
 */
public interface DomibusTaskExecutor {

    <T extends Object> T submit(Callable<T> task);

    <T extends Object> T submit(Callable<T> task, Domain domain);

    <T extends Object> T submitCallable(Callable task,
                                        Domain domain,
                                        Authentication authentication,
                                        ExecutorWaitPolicy waitPolicy,
                                        Long timeout,
                                        TimeUnit timeUnit,
                                        ExecutorExceptionHandler errorHandler);

    void submit(Runnable task);

    void submit(Runnable task, Domain domain);

    void submit(Runnable task, Domain domain, ExecutorWaitPolicy waitPolicy, Long timeout, TimeUnit timeUnit);

    <R> R executeWithLock(Callable<R> task, String syncLockKey, String javaLockKey, ExecutorExceptionHandler errorHandler);

    /**
     * Submits a long running task to be executed for a specific domain
     *
     * @param task         The task to be executed
     * @param errorHandler The error handler to be executed in case errors are thrown while running the task
     * @param domain       The domain for which the task is executed
     */
    void submitLongRunningTask(Runnable task, ExecutorExceptionHandler errorHandler, Domain domain);

    /**
     * Submits a long running task to be executed for a specific domain
     *
     * @param task   The task to be executed
     * @param domain The domain for which the task is executed
     */
    void submitLongRunningTask(Runnable task, Domain domain);


}
