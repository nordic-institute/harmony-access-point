package eu.domibus.core.multitenancy;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainTaskException;
import eu.domibus.api.multitenancy.ExecutorExceptionHandler;
import eu.domibus.api.multitenancy.lock.DbClusterSynchronizedRunnableFactory;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.core.multitenancy.lock.SynchronizationService;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.scheduling.SchedulingTaskExecutor;

import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * @author Cosmin Baciu
 * @since 4.1
 */
@ExtendWith(JMockitExtension.class)
public class DomainTaskExecutorImplTest {

    @Injectable
    protected DomainContextProvider domainContextProvider;

    @Injectable
    protected SchedulingTaskExecutor taskExecutor;

    @Injectable
    protected SchedulingTaskExecutor quartzTaskExecutor;

    @Injectable
    DbClusterSynchronizedRunnableFactory dbClusterSynchronizedRunnableFactory;

    @Injectable
    DomibusConfigurationService domibusConfigurationService;

    @Injectable
    SynchronizationService synchronizationService;

    @Tested
    DomibusTaskExecutorImpl domainTaskExecutor;

    @Test
    void testSubmitRunnableThreadInterruption(@Injectable Runnable submitRunnable,
                                              @Injectable Future<?> utrFuture) throws Exception {
        new Expectations() {{
            taskExecutor.submit(submitRunnable);
            result = utrFuture;

            utrFuture.get(anyLong, withAny(TimeUnit.SECONDS));
            result = new InterruptedException();
        }};

        Assertions.assertThrows(DomainTaskException.class,
                () -> domainTaskExecutor.submit(submitRunnable));

        new Verifications() {{
            taskExecutor.submit(submitRunnable);
            times = 1;
        }};
    }

    @Test
    public void testSubmitRunnableThreadWithTimeoutExceeded(@Injectable Runnable submitRunnable,
                                                            @Injectable ExecutorExceptionHandler errorHandler,
                                                            @Injectable Future<?> utrFuture) throws Exception {
        new Expectations() {{
            taskExecutor.submit(submitRunnable);
            result = utrFuture;

            utrFuture.get(anyLong, withAny(TimeUnit.SECONDS));
            result = new TimeoutException();
        }};

        domainTaskExecutor.submit(submitRunnable);

        new Verifications() {{
            taskExecutor.submit(submitRunnable);
            times = 1;

            errorHandler.handleException((Throwable) any);
            times = 1;
        }};
    }

}
