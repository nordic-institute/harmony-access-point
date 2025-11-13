package eu.domibus.api.scheduler;

import eu.domibus.api.monitoring.domain.QuartzInfo;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainsAware;
import org.quartz.SchedulerException;

/**
 * @author Ion Perpegel , soumya chandran
 * @since 4.1.1
 *
 * Interface for access to the reschedule feature of the Quartz scheduler.
 */
public interface DomibusScheduler extends DomainsAware {

    /**
     * Initialize Quartz schedulers for all domains and general domain
     */
    void initialize();

    /**
     * Reinitializes the Quartz scheduler for a specific domain.
     * Shuts down existing schedulers and starts them again.
     * @param domain the domain whose scheduler should be reinitialized
     */
    void reinitializeQuartzScheduler(Domain domain);

    /**
     * Reschedules an existing job with a new cron expression
     * @param domain the domain of the job to be rescheduled
     * @param jobNameToReschedule the name of the job to be rescheduled
     * @param newCronExpression the new cron expression
     */
    void rescheduleJob(Domain domain, String jobNameToReschedule, String newCronExpression) throws DomibusSchedulerException;

    /**
     * Reschedules an existing job with a new cron expression
     * @param domain the domain of the job to be rescheduled
     * @param jobNameToReschedule the name of the job to be rescheduled
     * @param newRepeatInterval the new repeat interval
     */
    void rescheduleJob(Domain domain, String jobNameToReschedule, Integer newRepeatInterval) throws DomibusSchedulerException;

    /**
     * If the job exists and it is not already paused, method pauses the job.
     * @param domain the domain of the job to pause
     * @param jobNameToPause the name of the job to pause
     */
    void pauseJob(Domain domain, String jobNameToPause) throws DomibusSchedulerException;

    /**
     * If the job exists and it is not already paused, method pauses the job(s).
     * @param domain the domain of the jobs to pause
     * @param jobNamesToPause array of the names of jobs to pause
     */
    void pauseJobs(Domain domain, String ... jobNamesToPause) throws DomibusSchedulerException;

    /**
     * If the job exists and it is paused, method resumes the job.
     * @param domain the domain of the job to resume
     * @param jobNameToResume the name of the job to resume
     */
    void resumeJob(Domain domain, String jobNameToResume) throws DomibusSchedulerException;

    /**
     * If the job exists and it is paused, method resumes the job(s).
     * @param domain the domain of the jobs to resume
     * @param jobNamesToResume the names of jobs to resume
     */
    void resumeJobs(Domain domain, String ... jobNamesToResume) throws DomibusSchedulerException;

    /**
     * Puts the Quartz scheduler for a specific domain in standby.
     * @param domain the domain whose scheduler should be stopped (standby)
     */
    void stopQuartzScheduler(Domain domain);

    /**
     * Puts all the Quartz schedulers on standby.
     */
    void stopAllQuartzSchedulers();

    /**
     * Get The Quartz Details
     * @return QuartzInfo with all Job Name, Domain Name and trigger State
     */
    QuartzInfo getQuartzInfo();

    /**
     * Get The Quartz Details for a specific domain
     * @return QuartzInfo with all Job Name, Domain Name and trigger State
     */
    QuartzInfo getQuartzInfo(Domain domain);


    /**
     * Deletes job by domain, jobName
     * @param domain
     * @param jobNameToDelete
     */
    void markJobForDeletionByDomain(Domain domain, String jobNameToDelete);

    /**
     * Marks a job to be paused when possible (after the quartz scheduler is started)
     * @param domain the domain of the job to be paused
     * @param jobName the name of the job to be paused
     */
    void markJobForPausingByDomain(Domain domain, String jobName);

    void triggerMessageResendJob() throws SchedulerException;
}
