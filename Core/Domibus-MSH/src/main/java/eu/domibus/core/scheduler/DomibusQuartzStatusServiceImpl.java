package eu.domibus.core.scheduler;

import eu.domibus.api.monitoring.domain.MonitoringStatus;
import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.monitoring.domain.QuartzTriggerDetails;
import eu.domibus.api.monitoring.domain.QuartzSchedulerDetails;
import eu.domibus.api.monitoring.domain.SchedulerStatus;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.scheduler.DomibusQuartzStatusService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.quartz.*;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Service for getting status information about Quartz schedulers
 *
 * @author Breaz Ionut
 * @since 5.2
 */
@Service
public class DomibusQuartzStatusServiceImpl implements DomibusQuartzStatusService {

    protected final DomibusPropertyProvider domibusPropertyProvider;

    public DomibusQuartzStatusServiceImpl(DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
    }
    
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusQuartzStatusServiceImpl.class);

    // TODO IB APPLY THIS IN ALL THE JOBS
    /** {@inheritDoc} */
    @Override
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

    /** {@inheritDoc} */
    @Override
    public QuartzInfo getQuartzInfo(Map<Domain, Scheduler> schedulers, List<Scheduler> generalSchedulers) {
        QuartzInfo quartzInfo = new QuartzInfo();
        quartzInfo.setName("Quartz");

        addSchedulerStatuses(quartzInfo, schedulers, generalSchedulers);

        computeStatus(quartzInfo);

        LOG.debug("Quartz Scheduler Info [{}]", quartzInfo);
        return quartzInfo;
    }

    /** {@inheritDoc} */
    @Override
    public QuartzInfo getQuartzInfo(Scheduler scheduler, Domain domain) {
        String domainName = domain != null ? domain.getName() : null;
        QuartzInfo quartzInfo = new QuartzInfo();
        quartzInfo.setName("Quartz");

        List<QuartzSchedulerDetails> schedulerStatuses = new ArrayList<>();
        schedulerStatuses.add(getQuartzSchedulerDetails(scheduler, domainName));
        quartzInfo.setQuartzSchedulerDetails(schedulerStatuses);

        computeStatus(quartzInfo);

        LOG.debug("Quartz Scheduler Info (single) [{}]", quartzInfo);
        return quartzInfo;
    }

    /** {@inheritDoc} */
    @Override
    public boolean hasRunningJobs(QuartzInfo quartzInfo) {
        if (quartzInfo == null) {
            return false;
        }
        List<QuartzSchedulerDetails> details = quartzInfo.getQuartzSchedulerDetails();
        return details != null && details.stream()
                .filter(Objects::nonNull)
                .map(QuartzSchedulerDetails::getQuartzTriggerDetails)
                .filter(Objects::nonNull)
                .anyMatch(list -> !list.isEmpty());
    }

    protected void addSchedulerStatuses(QuartzInfo quartzInfo, Map<Domain, Scheduler> schedulers, List<Scheduler> generalSchedulers) {
        List<QuartzSchedulerDetails> schedulerStatuses = new ArrayList<>();
        for (Scheduler scheduler : generalSchedulers) {
            String domainName = "general";
            schedulerStatuses.add(getQuartzSchedulerDetails(scheduler, domainName));
        }

        for (Map.Entry<Domain, Scheduler> entry : schedulers.entrySet()) {
            Domain domain = entry.getKey();
            Scheduler scheduler = entry.getValue();
            String domainName = domain != null ? domain.getName() : null;
            schedulerStatuses.add(getQuartzSchedulerDetails(scheduler, domainName));
        }
        quartzInfo.setQuartzSchedulerDetails(schedulerStatuses);
    }

    protected QuartzSchedulerDetails getQuartzSchedulerDetails(Scheduler scheduler, String domainName) {
        QuartzSchedulerDetails quartzSchedulerDetails = new QuartzSchedulerDetails();
        quartzSchedulerDetails.setDomainName(domainName);
        quartzSchedulerDetails.setSchedulerName(getSchedulerNameSafe(scheduler));
        List<QuartzTriggerDetails> schedulerTriggerDetails = getSchedulerTriggerDetails(scheduler, domainName);
        quartzSchedulerDetails.setQuartzTriggerDetails(schedulerTriggerDetails);
        SchedulerStatus schedulerStatus = getSchedulerStatus(scheduler);
        // if the triggers could not be retrieved, we mark the scheduler status as ERROR
        if (schedulerTriggerDetails == null) {
            schedulerStatus = SchedulerStatus.ERROR;
        }
        quartzSchedulerDetails.setStatus(schedulerStatus);
        return quartzSchedulerDetails;
    }

    protected List<QuartzTriggerDetails> getSchedulerTriggerDetails(Scheduler scheduler, String domainName) {
        try {
            List<QuartzTriggerDetails> triggers = new ArrayList<>();
            for (String groupName : scheduler.getJobGroupNames()) {
                List<QuartzTriggerDetails> triggerInfoList = getTriggerDetails(scheduler, groupName, domainName);
                triggers.addAll(triggerInfoList);
            }
            return triggers;
        } catch (SchedulerException e) {
            LOG.error("Could not get quartz scheduler info for scheduler [{}]" , scheduler, e);
            return null;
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
        for (JobExecutionContext context : executingJobs) {
            JobKey execJobKey = context.getJobDetail().getKey();
            if (!Objects.equals(execJobKey.getGroup(), groupName)) {
                continue;
            }
            Trigger trigger = context.getTrigger();
            Trigger.TriggerState triggerState = quartzScheduler.getTriggerState(trigger.getKey());
            MonitoringStatus monitoringStatus = getTriggerMonitoringStatus(triggerState, trigger, domainName);
            if (monitoringStatus != MonitoringStatus.NORMAL) {
                QuartzTriggerDetails quartzTriggerDetails = new QuartzTriggerDetails();
                quartzTriggerDetails.setTriggerStatus(monitoringStatus);
                quartzTriggerDetails.setJobName(execJobKey.getName());
                quartzTriggerDetails.setLastFireTime(formatLastFireTime(context.getFireTime()));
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

        // this means the associated job is executing
        if (triggerState.equals(Trigger.TriggerState.BLOCKED)) {
            LOG.warn("Trigger [{}] is BLOCKED for domain [{}]", trigger, domainName);
            return MonitoringStatus.BLOCKED;
        }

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

    protected String getSchedulerNameSafe(Scheduler scheduler) {
        try {
            return scheduler.getSchedulerName();
        } catch (SchedulerException e) {
            LOG.debug("Could not get scheduler name for [{}]", scheduler, e);
            return String.valueOf(scheduler);
        }
    }

    // TODO IB 1 look at this and see if reinit is allowed
    protected void computeStatus(QuartzInfo quartzInfo) {
        boolean shouldMarkStatusAsError = false;
        List<QuartzSchedulerDetails> quartzSchedulerDetailsList = quartzInfo.getQuartzSchedulerDetails();
        if (quartzSchedulerDetailsList == null) {
            shouldMarkStatusAsError = true;
        } else {
            for (QuartzSchedulerDetails schedulerDetails : quartzSchedulerDetailsList) {
                if (schedulerDetails == null) {
                    shouldMarkStatusAsError = true;
                } else {
                    if (schedulerDetails.getStatus() == SchedulerStatus.ERROR) {
                        shouldMarkStatusAsError = true;
                        break;
                    }
                    List<QuartzTriggerDetails> quartzTriggerDetailsList = schedulerDetails.getQuartzTriggerDetails();
                    if (quartzTriggerDetailsList == null) {
                        shouldMarkStatusAsError = true;
                    } else {
                        for (QuartzTriggerDetails triggerDetails : quartzTriggerDetailsList) {
                            if (triggerDetails == null || triggerDetails.getTriggerStatus() == MonitoringStatus.ERROR) {
                                shouldMarkStatusAsError = true;
                                break;
                            }
                        }
                    }
                }
                if (shouldMarkStatusAsError) {
                    break;
                }
            }
        }

        if (shouldMarkStatusAsError) {
            quartzInfo.setStatus(MonitoringStatus.ERROR);
        } else {
            quartzInfo.setStatus(MonitoringStatus.NORMAL);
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
