package eu.domibus.core.scheduler;

import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.monitoring.domain.QuartzTriggerDetails;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.lock.DbClusterSynchronizedRunnableFactory;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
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
    private final String domainName = "domain1";
    private final List<String> jobGroups = Collections.singletonList(groupName);
    private final Set<JobKey> jobKeys = new HashSet<>();
    private final JobKey jobKey1 = new JobKey("retryWorkerJob", groupName);
    private final JobKey jobKey2 = new JobKey("retryWorkerJob1", groupName);
    private final List<Scheduler> generalSchedulers = new ArrayList<>();
    private final Map<Domain, Scheduler> schedulers = new HashMap<>();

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

    // TODO IB fix all tests here
//    @Test
//    public void getQuartzInfoMultiTenantAwareTest(@Injectable QuartzTriggerDetails triggerInfo) throws Exception {
//        final List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
//        new Expectations(domibusQuartzStarter) {{
//            domibusPropertyProvider.isMultiTenantAware();
//            result = true;
//            domibusQuartzStarter.getGeneralSchedulersInfo(generalSchedulers);
//            result = triggerInfoList;
//        }};
//
//        domibusQuartzStarter.getQuartzInfo();
//
//        new Verifications() {{
//            domibusQuartzStarter.getGeneralSchedulersInfo(generalSchedulers);
//            times = 1;
//        }};
//
//    }

//    @Test
//    public void getQuartzInfoNonMultiTenantAwareTest(@Injectable QuartzTriggerDetails triggerInfo) throws Exception {
//
//        generalSchedulers.add(scheduler);
//        final List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
//        new Expectations(domibusQuartzStarter) {{
//            domibusQuartzStarter.getSchedulersInfo(schedulers);
//            result = triggerInfoList;
//            times = 1;
//            domibusPropertyProvider.isMultiTenantAware();
//            result = false;
//
//        }};
//
//        QuartzInfo domibusMonitoringInfo = domibusQuartzStarter.getQuartzInfo();
//
//        Assertions.assertNotNull(domibusMonitoringInfo);
//
//    }
//
//    @Test
//    public void getGeneralSchedulersInfoTest(@Injectable QuartzTriggerDetails triggerInfo) throws Exception {
//        generalSchedulers.add(scheduler);
//        final List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
//
//        new Expectations(domibusQuartzStarter) {{
//            scheduler.getJobGroupNames();
//            times = 1;
//            result = jobGroups;
//            domibusQuartzStarter.getTriggerDetails(scheduler, groupName, null);
//            result = triggerInfoList;
//        }};
//
//        domibusQuartzStarter.getGeneralSchedulersInfo(generalSchedulers);
//        new Verifications() {{
//            domibusQuartzStarter.getTriggerDetails(scheduler, groupName, null);
//            times = 1;
//        }};
//
//    }
//
//    @Test
//    public void getSchedulersInfoTest(@Injectable QuartzTriggerDetails triggerInfo) throws Exception {
//        schedulers.put(DomainService.DEFAULT_DOMAIN, scheduler);
//        final List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
//        new Expectations(domibusQuartzStarter) {{
//            scheduler.getJobGroupNames();
//            times = 1;
//            result = jobGroups;
//            domibusQuartzStarter.getTriggerDetails(scheduler, groupName, DomainService.DEFAULT_DOMAIN.getName());
//            result = triggerInfoList;
//        }};
//        domibusQuartzStarter.getSchedulersInfo(schedulers);
//        new Verifications() {{
//            domibusQuartzStarter.getTriggerDetails(scheduler, groupName, DomainService.DEFAULT_DOMAIN.getName());
//            times = 1;
//        }};
//    }
//
//    @Test
//    public void getTriggerDetailsTest(@Injectable Domain domain,
//                                      @Injectable QuartzTriggerDetails triggerInfo) throws Exception {
//        schedulers.put(domain, scheduler);
//        String jobName = "Retry Worker";
//        trigger = TriggerBuilder.newTrigger()
//                .withIdentity("myTrigger", "group1")
//                .build();
//        final List<Trigger> list = new ArrayList<>();
//        list.add(trigger);
//        List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
//        new Expectations() {{
//            scheduler.getJobKeys(GroupMatcher.jobGroupEquals(groupName));
//            times = 1;
//            result = jobKeys;
//            jobKey1.getName();
//            result = jobName;
//            scheduler.getTriggersOfJob(jobKey1);
//            times = 1;
//            result = list;
//        }};
//
//        domibusQuartzStarter.getTriggerDetails(scheduler, groupName, domainName);
//
//        new Verifications() {{
//            domibusQuartzStarter.getTriggersInErrorOrBlockedState(scheduler, domainName, triggerInfoList, jobName, list);
//            times = 1;
//        }};
//    }

//    @Test
//    public void getTriggersInErrorOrBlockedStateTest(@Injectable Domain domain,
//                                                     @Injectable QuartzTriggerDetails quartzTriggerDetails) throws SchedulerException {
//        schedulers.put(domain, scheduler);
//        String jobName = "Retry Worker";
//        final TriggerKey triggerKey = TriggerBuilder.newTrigger()
//                .withIdentity("myTrigger", "group1")
//                .build().getKey();
//        final List<Trigger> triggers = new ArrayList<>();
//        triggers.add(trigger);
//        final Trigger.TriggerState triggerState = Trigger.TriggerState.ERROR;
//        List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
//        new Expectations(domibusQuartzStarter) {{
//            trigger.getKey();
//            result = triggerKey;
//
//            scheduler.getTriggerState(withAny(triggerKey));
//            result = triggerState;
//
//            domibusQuartzStarter.isTriggerInErrorOrBlockedState(withAny(Trigger.TriggerState.ERROR), withAny(trigger), anyString);
//            result = true;
//        }};
//
//        domibusQuartzStarter.getTriggersInErrorOrBlockedState(scheduler, domainName, triggerInfoList, jobName, triggers);
//        new FullVerifications() {{
//            domibusQuartzStarter.isTriggerInErrorOrBlockedState(withAny(Trigger.TriggerState.ERROR), trigger, anyString);
//            times = 1;
//        }};
//    }
//
//    @Test
//    public void isTriggerInErrorOrBlockedStateTest(@Injectable Trigger.TriggerState triggerState,
//                                                   @Injectable Trigger trigger) {
//        new Expectations() {{
//            trigger.getPreviousFireTime();
//            times = 0;
//        }};
//
//        boolean isErrorOrBlockedState = domibusQuartzStarter.isTriggerInErrorOrBlockedState(Trigger.TriggerState.ERROR, trigger, "default");
//        Assertions.assertTrue(isErrorOrBlockedState);
//    }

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
