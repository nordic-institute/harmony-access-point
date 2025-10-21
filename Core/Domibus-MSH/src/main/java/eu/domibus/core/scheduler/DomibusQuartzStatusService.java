package eu.domibus.core.scheduler;

import eu.domibus.api.monitoring.domain.MonitoringStatus;
import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.monitoring.domain.QuartzTriggerDetails;
import eu.domibus.api.monitoring.domain.QuartzSchedulerDetails;
import eu.domibus.api.monitoring.domain.SchedulerStatus;
import eu.domibus.api.monitoring.domain.*;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.quartz.*;
import org.quartz.impl.matchers.GroupMatcher;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Service for checking the status of Quartz
 *
 * @author Breaz Ionut
 * @since 5.2
 */
@Service
public class DomibusQuartzStatusService {

    protected final DomibusPropertyProvider domibusPropertyProvider;

    public DomibusQuartzStatusService(DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
    }
    
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusQuartzStatusService.class);

    // TODO IB apply this in all the jobs
    public boolean isSchedulerRunning(final JobExecutionContext context) {
        try {
            final boolean shutdown = context.getScheduler().isShutdown();
            final boolean standby = context.getScheduler().isInStandbyMode();
            final boolean started = context.getScheduler().isStarted();
            if (shutdown || standby || !started) {
                LOG.info("Quartz scheduler no longer running (shutdown=[{}], standby=[{}], started=[{}]) for job [{}]:[{}]",
                        shutdown, standby, started,
                        context.getJobDetail().getKey().getName(),
                        context.getJobDetail().getJobClass());
                return false;
            }
            return true;
        } catch (SchedulerException e) {
            LOG.error("Could not determine scheduler status.", e);
            return false;
        }
    }

    /**
     * Get Quartz Details with jobName, domainName,  trigger status and scheduler status.
     *
     * @throws SchedulerException Quartz scheduler exception
     */
    public QuartzInfo getQuartzInfo(Map<Domain, Scheduler> schedulers, List<Scheduler> generalSchedulers) {
        QuartzInfo quartzInfo = new QuartzInfo();
        quartzInfo.setName("Quartz");

        boolean anyNotStartedScheduler = addSchedulerStatuses(quartzInfo, schedulers, generalSchedulers);

        List<QuartzTriggerDetails> schedulerTriggers = getSchedulersInfo(schedulers);
        if (domibusPropertyProvider.isMultiTenantAware()) {
            List<QuartzTriggerDetails> generalSchedulerTriggers = getGeneralSchedulersInfo(generalSchedulers);
            schedulerTriggers.addAll(generalSchedulerTriggers);
        }
        quartzInfo.setQuartzTriggerDetails(schedulerTriggers);

        // TODO IB test also in multi-tenant environment
        // TODO IB ? should I consider that it's an ERROR if schedulers are paused?
        boolean anyTriggerError = schedulerTriggers.stream().anyMatch(t -> t.getTriggerStatus() == MonitoringStatus.ERROR);
        if (anyTriggerError || anyNotStartedScheduler) {
            quartzInfo.setStatus(MonitoringStatus.ERROR);
        } else {
            quartzInfo.setStatus(MonitoringStatus.NORMAL);
        }

        LOG.debug("Quartz Scheduler Info [{}]", quartzInfo);
        return quartzInfo;
    }

    protected boolean addSchedulerStatuses(QuartzInfo quartzInfo, Map<Domain, Scheduler> schedulers, List<Scheduler> generalSchedulers) {
        List<QuartzSchedulerDetails> schedulerStatuses = new ArrayList<>();
        // general schedulers
        boolean anyNotStartedScheduler = false;
        for (Scheduler scheduler : generalSchedulers) {
            QuartzSchedulerDetails quartzSchedulerDetails = new QuartzSchedulerDetails();
            quartzSchedulerDetails.setDomainName("general");
            quartzSchedulerDetails.setSchedulerName(getSchedulerNameSafe(scheduler));
            SchedulerStatus schedulerStatus = getSchedulerStatus(scheduler);
            if (schedulerStatus != SchedulerStatus.STARTED) {
                anyNotStartedScheduler = true;
            }
            quartzSchedulerDetails.setStatus(schedulerStatus);
            schedulerStatuses.add(quartzSchedulerDetails);
        }
        // domain schedulers
        for (Map.Entry<Domain, Scheduler> entry : schedulers.entrySet()) {
            Domain domain = entry.getKey();
            Scheduler scheduler = entry.getValue();
            QuartzSchedulerDetails squartzSchedulerDetails = new QuartzSchedulerDetails();
            squartzSchedulerDetails.setDomainName(domain != null ? domain.getName() : null);
            squartzSchedulerDetails.setSchedulerName(getSchedulerNameSafe(scheduler));
            SchedulerStatus schedulerStatus = getSchedulerStatus(scheduler);
            if (schedulerStatus != SchedulerStatus.STARTED) {
                anyNotStartedScheduler = true;
            }
            squartzSchedulerDetails.setStatus(schedulerStatus);
            schedulerStatuses.add(squartzSchedulerDetails);
        }
        quartzInfo.setQuartzSchedulerDetails(schedulerStatuses);
        return anyNotStartedScheduler;
    }

    /**
     * Get Quartz Schedulers Info for all the domains, for both single and  multi tenant scenario
     */
    protected List<QuartzTriggerDetails> getSchedulersInfo(Map<Domain, Scheduler> schedulers) {
        try {
            List<QuartzTriggerDetails> triggers = new ArrayList<>();
            for (Map.Entry<Domain, Scheduler> domainSchedulerEntry : schedulers.entrySet()) {
                final Domain domain = domainSchedulerEntry.getKey();
                String domainName = domain.getName();
                Scheduler quartzScheduler = domainSchedulerEntry.getValue();
                LOG.debug("Quartz Scheduler  [{}] for domain [{}]", quartzScheduler, domain);
                for (String groupName : quartzScheduler.getJobGroupNames()) {
                    List<QuartzTriggerDetails> triggerInfoList = getTriggerDetails(quartzScheduler, groupName, domainName);
                    triggers.addAll(triggerInfoList);
                }
            }
            return triggers;
        } catch (SchedulerException e) {
            LOG.error("Could not get quartz scheduler info", e);
            return Collections.emptyList();
        }
    }

    /**
     * Get Quartz Trigger Details with Job Name and Trigger State, for both single and multi tenant scenario for this managed server
     *
     * @throws SchedulerException Quartz scheduler exception
     */
    protected List<QuartzTriggerDetails> getTriggerDetails(Scheduler quartzScheduler, String groupName, String domainName) throws SchedulerException {
        List<QuartzTriggerDetails> triggerInfoList = new ArrayList<>();
        List<JobExecutionContext> executingJobs = quartzScheduler.getCurrentlyExecutingJobs();
        for (JobExecutionContext ctx : executingJobs) {
            JobKey execJobKey = ctx.getJobDetail().getKey();
            if (!Objects.equals(execJobKey.getGroup(), groupName)) {
                continue;
            }
            Trigger trigger = ctx.getTrigger();
            Trigger.TriggerState triggerState = quartzScheduler.getTriggerState(trigger.getKey());
            MonitoringStatus monitoringStatus = getTriggerMonitoringStatus(triggerState, trigger, domainName);
            if (monitoringStatus != MonitoringStatus.NORMAL) {
                QuartzTriggerDetails quartzTriggerDetails = new QuartzTriggerDetails();
                quartzTriggerDetails.setDomainName(domainName);
                quartzTriggerDetails.setTriggerStatus(monitoringStatus);
                quartzTriggerDetails.setJobName(execJobKey.getName());
                // Use the fire time of the currently executing job to compute a human-readable duration
                quartzTriggerDetails.setLastFireTime(formatLastFireTime(ctx.getFireTime()));
                triggerInfoList.add(quartzTriggerDetails);
            }
        }
        return triggerInfoList;
    }

    protected MonitoringStatus getTriggerMonitoringStatus(Trigger.TriggerState triggerState, Trigger trigger, String domainName) {
        if (triggerState == null) {
            LOG.debug("Trigger state is null. Determined the trigger state as ERROR for domain [{}]", domainName);
            return MonitoringStatus.ERROR;
        }
        if (triggerState.equals(Trigger.TriggerState.ERROR)) {
            LOG.warn("Trigger [{}] is in ERROR state for domain [{}]", trigger, domainName);
            return MonitoringStatus.ERROR;
        }

        if (triggerState.equals(Trigger.TriggerState.BLOCKED)) {
            LOG.warn("Trigger [{}] is BLOCKED for domain [{}]", trigger, domainName);
            return MonitoringStatus.BLOCKED;
        }
        // TODO IB do I need to handle also NONE, PAUSED, COMPLETE ?
        return MonitoringStatus.NORMAL;
    }

    protected SchedulerStatus getSchedulerStatus(Scheduler scheduler) {
        try {
            if (scheduler.isShutdown()) {
                return SchedulerStatus.SHUT_DOWN;
            }
            if (scheduler.isInStandbyMode()) {
                return SchedulerStatus.STAND_BY;
            }
            if (scheduler.isStarted()) {
                return SchedulerStatus.STARTED;
            }
            return SchedulerStatus.NOT_STARTED;
        } catch (SchedulerException e) {
            LOG.error("Could not determine scheduler status for [{}]", scheduler, e);
            return SchedulerStatus.ERROR;
        }
    }

    // TODO IB 1  use this in isSchedulerRunning
    protected String getSchedulerNameSafe(Scheduler scheduler) {
        try {
            return scheduler.getSchedulerName();
        } catch (SchedulerException e) {
            LOG.debug("Could not get scheduler name for [{}]", scheduler, e);
            return String.valueOf(scheduler);
        }
    }

    /**
     * Get General Schedulers Info and trigger details
     */
    protected List<QuartzTriggerDetails> getGeneralSchedulersInfo(List<Scheduler> generalSchedulers) {
        try {
            List<QuartzTriggerDetails> triggers = new ArrayList<>();
            for (Scheduler scheduler : generalSchedulers) {
                for (String groupName : scheduler.getJobGroupNames()) {
                    List<QuartzTriggerDetails> triggerInfoList = getTriggerDetails(scheduler, groupName, null);
                    triggers.addAll(triggerInfoList);
                }
            }
            return triggers;
        } catch (SchedulerException e) {
            LOG.error("Could not get general quartz scheduler info", e);
            return Collections.emptyList();
        }
    }

    protected String formatLastFireTime(Date previousFireTime) {
        if (previousFireTime == null) {
            return "never";
        }
        long diffMillis = System.currentTimeMillis() - previousFireTime.getTime();
        if (diffMillis < 0) {
            diffMillis = 0;
        }
        long totalSeconds = diffMillis / 1000;
        long seconds = totalSeconds % 60;
        long totalMinutes = totalSeconds / 60;
        long minutes = totalMinutes % 60;
        long totalHours = totalMinutes / 60;
        long hours = totalHours % 24;
        long days = totalHours / 24;

        StringBuilder sb = new StringBuilder();
        if (days > 0) {
            sb.append(days).append(days == 1 ? " day" : " days");
            if (hours > 0) {
                sb.append(" and ").append(hours).append(hours == 1 ? " hour" : " hours");
            }
        } else if (hours > 0) {
            sb.append(hours).append(hours == 1 ? " hour" : " hours");
            if (minutes > 0) {
                sb.append(" and ").append(minutes).append(minutes == 1 ? " minute" : " minutes");
            }
        } else if (minutes > 0) {
            sb.append(minutes).append(minutes == 1 ? " minute" : " minutes");
            if (seconds > 0) {
                sb.append(" and ").append(seconds).append(seconds == 1 ? " second" : " seconds");
            }
        } else {
            sb.append(seconds).append(seconds == 1 ? " second" : " seconds");
        }
        sb.append(" ago");
        return sb.toString();
    }
}
