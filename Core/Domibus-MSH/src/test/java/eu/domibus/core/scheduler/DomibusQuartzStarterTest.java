package eu.domibus.core.scheduler;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.lock.DbClusterSynchronizedRunnableFactory;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.scheduler.DomibusQuartzStatusService;
import eu.domibus.core.plugin.BackendConnectorProvider;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.quartz.*;
import org.quartz.impl.JobDetailImpl;
import org.quartz.impl.matchers.GroupMatcher;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.*;

/**
 * JUnit for {@link DomibusQuartzStarter}
 *
 * @author Catalin Enache, Soumya Chandran
 * @version 1.0
 * @since 3.3.2
 */
@SuppressWarnings("ResultOfMethodCallIgnored")
@ExtendWith(JMockitExtension.class)
public class DomibusQuartzStarterTest {
    private final String groupName = "DEFAULT";
    private final List<String> jobGroups = Collections.singletonList(groupName);
    private final Set<JobKey> jobKeys = new HashSet<>();
    private final JobKey jobKey1 = new JobKey("retryWorkerJob", groupName);
    private final JobKey jobKey2 = new JobKey("retryWorkerJob1", groupName);

    @Tested
    private DomibusQuartzStarter domibusQuartzStarter;

    @Injectable
    protected DomibusSchedulerFactory domibusSchedulerFactory;

    @Injectable
    protected DomainService domainService;

    @Injectable
    protected DomibusConfigurationService domibusConfigurationService;

    @Injectable
    protected Scheduler scheduler;

    @Injectable
    protected Trigger trigger;

    @Injectable
    protected DomainContextProvider domainContextProvider;

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    private PlatformTransactionManager transactionManager;

    @Injectable
    private DbClusterSynchronizedRunnableFactory dbClusterSynchronizedRunnableFactory;

    @Injectable
    BackendConnectorProvider backendConnectorProvider;

    @Injectable
    DomibusQuartzStatusService domibusQuartzStatusService;


    @BeforeEach
    public void setUp() throws Exception {
        jobKeys.add(jobKey1);
    }

    @Test
    public void checkSchedulerJobs_ValidConfig_NoJobDeleted(final @Mocked JobDetailImpl jobDetail) throws Exception {

        new Expectations() {{
            scheduler.getJobGroupNames();
            times = 1;
            result = jobGroups;

            scheduler.getJobKeys(GroupMatcher.jobGroupEquals(groupName));
            times = 1;
            result = jobKeys;

            scheduler.getJobDetail(jobKey1);
            times = 1;
            result = jobDetail;

            jobDetail.getJobClass();
            times = 1;
            result = Class.forName("eu.domibus.core.ebms3.sender.retry.SendRetryWorker");

            scheduler.getSchedulerName();
            times = 1;

        }};

        //tested method
        domibusQuartzStarter.checkSchedulerJobs(scheduler);

        new FullVerifications() {};
    }

    @Test
    public void checkSchedulerJob_InvalidConfig_JobDeleted(final @Mocked JobDetailImpl jobDetail) throws Exception {

        SchedulerException se = new SchedulerException(new ClassNotFoundException("required class was not found: eu.domibus.core.ebms3.sender.retry.SendRetryWorker"));

        new Expectations() {{
            scheduler.getJobDetail(jobKey1);
            times = 1;
            result = jobDetail;

            jobDetail.getJobClass();
            times = 1;
            result = se;
        }};

        //tested method
        domibusQuartzStarter.checkSchedulerJob(scheduler, jobKey1);

        new FullVerifications() {{
            JobKey jobKeyActual;

            domibusQuartzStarter.deleteSchedulerJob(scheduler, jobKey1, se);
            times = 1;

            scheduler.deleteJob(jobKeyActual = withCapture());
            times = 1;
            Assertions.assertEquals(jobKey1, jobKeyActual);
        }};
    }

    @Test
    public void checkJobsAndStartSchedulerTest(@Injectable Domain domain,
                                               @Injectable Scheduler scheduler) throws Exception {
        new Expectations(domibusQuartzStarter) {{
            domibusSchedulerFactory.createScheduler(domain);
            result = scheduler;
            domibusQuartzStarter.checkSchedulerJobs(scheduler);
            times = 1;
        }};

        domibusQuartzStarter.checkJobsAndStartScheduler(domain);
        new Verifications() {{
            scheduler.start();
            times = 1;
        }};
    }

    @Test
    public void checkSchedulerJobsByTriggerGroupTest(@Injectable Scheduler scheduler,
                                                     @Injectable TriggerKey triggerKey,
                                                     @Injectable Trigger trigger,
                                                     @Injectable JobKey jobKey,
                                                     @Mocked JobDetail jobDetail,
                                                     @Injectable Job job) throws Exception {

        String triggerGroup = "retryWorker";
        new Expectations() {{
            scheduler.getTriggerKeys(GroupMatcher.triggerGroupEquals(triggerGroup));
            result = triggerKey;
            scheduler.getTrigger(triggerKey);
            result = trigger;
            trigger.getJobKey();
            result = jobKey;
            scheduler.getJobDetail(jobKey);
            result = withAny(jobDetail);
            jobDetail.getJobClass();
            result = new SchedulerException();
        }};
        domibusQuartzStarter.checkSchedulerJobsByTriggerGroup(scheduler, triggerGroup);
        new Verifications() {{
            scheduler.deleteJob(jobKey);
            times = 0;
        }};
    }

    @Test
    public void test_markJobForDeletionByDomain(@Injectable Domain domain) {

        String jobNameToDelete = "job1";

        //tested method
        domibusQuartzStarter.markJobForDeletionByDomain(domain, jobNameToDelete);

        new Verifications() {{
            domibusQuartzStarter.jobsToDelete.add(new DomibusDomainQuartzJob(domain, jobNameToDelete));
        }};
    }


    @Test
    public void test_deleteJobByDomain(@Injectable Domain domain, @Injectable Scheduler scheduler) throws SchedulerException {
        String jobNameToDelete = "job1";

        domibusQuartzStarter.schedulers.put(domain, scheduler);
        new Expectations(domibusQuartzStarter) {{
            domain.getCode();
            result = "domain1";

            domibusQuartzStarter.findJob(scheduler, jobNameToDelete);
            result = jobKey1;
        }};

        //tested method
        domibusQuartzStarter.deleteJobByDomain(domain, jobNameToDelete);

        new FullVerifications(domibusQuartzStarter) {{
            domibusQuartzStarter.deleteSchedulerJob(scheduler, jobKey1, null);
        }};
    }

    @Test
    public void pauseJobTest(@Injectable Domain domain)  {
        String jobName = "job1";
        new Expectations(domibusQuartzStarter) {{
            domibusQuartzStarter.pauseJobs((Domain)any, anyString);
            times = 1;
        }};
        domibusQuartzStarter.pauseJob(domain, jobName);
        new Verifications() {{
            domibusQuartzStarter.pauseJobs(domain, jobName);
            times = 1;
        }};
    }

    @Test
    public void resumeJobTest(@Injectable Domain domain)  {
        String jobName = "job1";
        new Expectations(domibusQuartzStarter) {{
            domibusQuartzStarter.resumeJobs((Domain)any, anyString);
            times = 1;
        }};
        domibusQuartzStarter.resumeJob(domain, jobName);
        new Verifications() {{
            domibusQuartzStarter.resumeJobs(domain, jobName);
            times = 1;
        }};
    }

    @Test
    public void pauseJobsTest(@Injectable Domain domain, @Injectable Scheduler scheduler) throws SchedulerException {
        String jobName01 = "job1";
        String jobName02 = "job2";

        domibusQuartzStarter.schedulers.put(domain, scheduler);
        new Expectations(domibusQuartzStarter) {{
            domibusQuartzStarter.findJob(scheduler, jobName01);
            result = jobKey1;
            domibusQuartzStarter.findJob(scheduler, jobName02);
            result = jobKey2;
        }};

        //tested method
        domibusQuartzStarter.pauseJobs(domain, jobName01, jobName02);

        new FullVerifications(domibusQuartzStarter) {{
            scheduler.pauseJob(jobKey1);
            scheduler.pauseJob(jobKey2);
        }};
    }

    @Test
    public void resumeJobsTest(@Injectable Domain domain, @Injectable Scheduler scheduler) throws SchedulerException {
        String jobName01 = "job1";
        String jobName02 = "job2";

        domibusQuartzStarter.schedulers.put(domain, scheduler);
        new Expectations(domibusQuartzStarter) {{
            domibusQuartzStarter.findJob(scheduler, jobName01);
            result = jobKey1;
            domibusQuartzStarter.findJob(scheduler, jobName02);
            result = jobKey2;
        }};

        //tested method
        domibusQuartzStarter.resumeJobs(domain, jobName01, jobName02);

        new FullVerifications(domibusQuartzStarter) {{
            scheduler.resumeJob(jobKey1);
            scheduler.resumeJob(jobKey2);
        }};
    }

    @Test
    public void resumeJobsNotFoundTest(@Injectable Domain domain, @Injectable Scheduler scheduler) throws SchedulerException {
        String jobName01 = "job1";
        String jobName02 = "job2";

        domibusQuartzStarter.schedulers.put(domain, scheduler);
        new Expectations(domibusQuartzStarter) {{
            domibusQuartzStarter.findJob(scheduler, jobName01);
            result = jobKey1;
            domibusQuartzStarter.findJob(scheduler, jobName02);
            result = null;
        }};

        //tested method
        domibusQuartzStarter.resumeJobs(domain, jobName01, jobName02);

        new FullVerifications(domibusQuartzStarter) {{
            scheduler.resumeJob(jobKey1);
            times = 1;
        }};
    }

    @Test
    public void pauseJobsNotFoundTest(@Injectable Domain domain, @Injectable Scheduler scheduler) throws SchedulerException {
        String jobName01 = "job1";
        String jobName02 = "job2";

        domibusQuartzStarter.schedulers.put(domain, scheduler);
        new Expectations(domibusQuartzStarter) {{
            domibusQuartzStarter.findJob(scheduler, jobName01);
            result = jobKey1;
            domibusQuartzStarter.findJob(scheduler, jobName02);
            result = null;
        }};

        //tested method
        domibusQuartzStarter.pauseJobs(domain, jobName01, jobName02);

        new FullVerifications(domibusQuartzStarter) {{
            scheduler.pauseJob(jobKey1);
            times = 1;
        }};
    }
}
