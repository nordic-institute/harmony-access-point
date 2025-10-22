package eu.domibus.core.scheduler;

import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.monitoring.domain.QuartzTriggerDetails;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.quartz.*;

import java.util.*;

import static org.quartz.Trigger.TriggerState.NORMAL;

/**
 * JUnit for {@link DomibusQuartzStatusService}
 *
 * @author Breaz Ionut
 * @since 5.2
 */

@ExtendWith(JMockitExtension.class)
public class DomibusQuartzStatusServiceTest {
    private final String groupName = "DEFAULT";
    private final String domainName = "domain1";
    private final List<String> jobGroups = Collections.singletonList(groupName);
    private final List<Scheduler> generalSchedulers = new ArrayList<>();
    private final Map<Domain, Scheduler> schedulers = new HashMap<>();


    @Tested
    private DomibusQuartzStatusService domibusQuartzStatusService;

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    protected Scheduler scheduler;

    @Injectable
    protected Trigger trigger;


// TODO IB fix these tests
//    @Test
//    public void getQuartzInfoMultiTenantAwareTest() {
//        final List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
//        new Expectations(domibusQuartzStatusService) {{
//            domibusPropertyProvider.isMultiTenantAware();
//            result = true;
//            domibusQuartzStatusService.getGeneralSchedulersInfo(generalSchedulers);
//            result = triggerInfoList;
//        }};
//
//        QuartzInfo quartzInfo = domibusQuartzStatusService.getQuartzInfo(schedulers, generalSchedulers);
//
//        new Verifications() {{
//            domibusQuartzStatusService.getGeneralSchedulersInfo(generalSchedulers);
//            times = 1;
//        }};
//
//        Assertions.assertNotNull(quartzInfo);
//    }
//
//    @Test
//    public void getQuartzInfoNonMultiTenantAwareTest() {
//        final List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
//        new Expectations(domibusQuartzStatusService) {{
//            domibusQuartzStatusService.getSchedulersInfo(schedulers);
//            result = triggerInfoList;
//            times = 1;
//            domibusPropertyProvider.isMultiTenantAware();
//            result = false;
//
//        }};
//
//        QuartzInfo quartzInfo = domibusQuartzStatusService.getQuartzInfo(schedulers, generalSchedulers);
//
//        new Verifications() {{
//            domibusQuartzStatusService.getGeneralSchedulersInfo(generalSchedulers);
//            times = 0;
//        }};
//
//        Assertions.assertNotNull(quartzInfo);
//    }
//
//    @Test
//    public void getGeneralSchedulersInfoTest() throws Exception {
//        generalSchedulers.add(scheduler);
//        final List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
//
//        new Expectations(domibusQuartzStatusService) {{
//            scheduler.getJobGroupNames();
//            times = 1;
//            result = jobGroups;
//            domibusQuartzStatusService.getTriggerDetails(scheduler, groupName, null);
//            result = triggerInfoList;
//        }};
//
//        domibusQuartzStatusService.getGeneralSchedulersInfo(generalSchedulers);
//        new Verifications() {{
//            domibusQuartzStatusService.getTriggerDetails(scheduler, groupName, null);
//            times = 1;
//        }};
//
//    }
//
//    @Test
//    public void getSchedulersInfoTest() throws Exception {
//        schedulers.put(DomainService.DEFAULT_DOMAIN, scheduler);
//        final List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
//        new Expectations(domibusQuartzStatusService) {{
//            scheduler.getJobGroupNames();
//            times = 1;
//            result = jobGroups;
//            domibusQuartzStatusService.getTriggerDetails(scheduler, groupName, DomainService.DEFAULT_DOMAIN.getName());
//            result = triggerInfoList;
//        }};
//        domibusQuartzStatusService.getSchedulersInfo(schedulers);
//        new Verifications() {{
//            domibusQuartzStatusService.getTriggerDetails(scheduler, groupName, DomainService.DEFAULT_DOMAIN.getName());
//            times = 1;
//        }};
//    }

    @Test
    public void getTriggerDetailsTest(@Injectable Domain domain,
                                      @Injectable QuartzTriggerDetails triggerInfo,
                                      @Injectable JobExecutionContext jobExecutionContext,
                                      @Injectable JobDetail jobDetail) throws Exception {
        schedulers.put(domain, scheduler);
        String jobName = "Retry Worker";
        Trigger.TriggerState triggerState = NORMAL;
        trigger = TriggerBuilder.newTrigger()
                .withIdentity("myTrigger", "group1")
                .build();

        List<JobExecutionContext> executingJobs = new ArrayList<>();
        executingJobs.add(jobExecutionContext);

        new Expectations() {{
            scheduler.getCurrentlyExecutingJobs();
            result = executingJobs;

            jobExecutionContext.getJobDetail();
            result = jobDetail;

            jobDetail.getKey();
            result = new JobKey(jobName, groupName);

            jobExecutionContext.getTrigger();
            result = trigger;

            scheduler.getTriggerState(trigger.getKey());
            result = triggerState;
        }};

        domibusQuartzStatusService.getTriggerDetails(scheduler, groupName, domainName);

        new Verifications() {{
            domibusQuartzStatusService.getTriggerMonitoringStatus(triggerState, trigger, domainName);
            times = 1;
        }};
    }
}
