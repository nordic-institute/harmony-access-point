package eu.domibus.api.scheduler;

import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.multitenancy.Domain;
import org.quartz.JobExecutionContext;
import org.quartz.Scheduler;

import java.util.List;
import java.util.Map;

/**
 * Interface for getting status information about Quartz schedulers.
 *
 * @author Breaz Ionut
 * @since 5.2
 */
public interface DomibusQuartzStatusService {

    /**
     * Checks if the scheduler associated with the provided job execution context is currently running.
     *
     * @param context the Quartz job execution context
     * @return true if the scheduler is started and not in standby or shutdown; false otherwise
     */
    boolean isSchedulerRunning(final JobExecutionContext context);

    /**
     * Builds a QuartzInfo object containing status and trigger details for the provided schedulers.
     *
     * @param schedulers         domain specific schedulers map
     * @param generalSchedulers  general (non-domain) schedulers list
     * @return the computed QuartzInfo
     */
    QuartzInfo getQuartzInfo(Map<Domain, Scheduler> schedulers, List<Scheduler> generalSchedulers);

    /**
     * Builds a QuartzInfo object containing status and trigger details for a single scheduler.
     *
     * @param scheduler the Quartz scheduler instance
     * @param domain the domain associated to the scheduler (use a Domain with name "general" or null when not applicable)
     * @return the computed QuartzInfo for the provided scheduler
     */
    QuartzInfo getQuartzInfo(Scheduler scheduler, Domain domain);

    /**
     * Determines if there are any running triggers present in the provided QuartzInfo.
     * A non-empty QuartzTriggerDetails list for any scheduler is considered as an indication of running/problematic jobs.
     *
     * @param quartzInfo the QuartzInfo to inspect
     * @return true if any scheduler contains at least one trigger detail; false otherwise
     */
    boolean hasRunningJobs(QuartzInfo quartzInfo);
}
