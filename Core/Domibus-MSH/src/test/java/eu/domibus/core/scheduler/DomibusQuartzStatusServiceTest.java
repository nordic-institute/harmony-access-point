package eu.domibus.core.scheduler;

import eu.domibus.api.monitoring.domain.MonitoringStatus;
import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.monitoring.domain.QuartzSchedulerDetails;
import eu.domibus.api.monitoring.domain.QuartzTriggerDetails;
import eu.domibus.api.property.DomibusPropertyProvider;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * JUnit for {@link DomibusQuartzStatusServiceImpl}
 *
 * @author Breaz Ionut
 * @since 5.2
 */

@ExtendWith(JMockitExtension.class)
public class DomibusQuartzStatusServiceTest {
    @Tested
    private DomibusQuartzStatusServiceImpl domibusQuartzStatusServiceImpl;

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Test
    public void hasRunningJobs() {
        QuartzInfo quartzInfo = new QuartzInfo();
        QuartzTriggerDetails triggerDetails = new QuartzTriggerDetails();
        triggerDetails.setTriggerStatus(MonitoringStatus.BLOCKED);
        QuartzSchedulerDetails sd = new QuartzSchedulerDetails();
        List<QuartzTriggerDetails> tl = new ArrayList<>();
        tl.add(triggerDetails);
        sd.setQuartzTriggerDetails(tl);
        quartzInfo.setQuartzSchedulerDetails(Collections.singletonList(sd));

        Assertions.assertTrue(domibusQuartzStatusServiceImpl.hasRunningJobs(quartzInfo));

        triggerDetails.setTriggerStatus(MonitoringStatus.NORMAL);

        Assertions.assertFalse(domibusQuartzStatusServiceImpl.hasRunningJobs(quartzInfo));
    }
}
