package eu.domibus.core.pmode.validation.validators;

import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.pmode.validation.PModeValidationHelper;
import eu.domibus.core.pmode.validation.PModeValidator;
import org.springframework.core.annotation.Order;
//import org.springframework.scheduling.support.CronExpression;
import org.quartz.CronExpression;
import org.springframework.stereotype.Component;

import java.text.ParseException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MSH_PULL_CRON;
import static org.apache.commons.lang3.StringUtils.isBlank;

/**
 * @author François Gautier
 * @since 5.2
 * <p>
 * Pull job might run too late in comparison to the reception awareness of the leg.
 * A warning is created in case the cron interval between two runs of the pull job is superior to the retryTimout
 * of a pull leg.
 * <p>
 */
@Component
@Order(11)
public class PullJobValidator implements PModeValidator {


    private final PModeValidationHelper pModeValidationHelper;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    public PullJobValidator(PModeValidationHelper pModeValidationHelper, DomibusPropertyProvider domibusPropertyProvider) {
        this.pModeValidationHelper = pModeValidationHelper;
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    @Override
    public List<ValidationIssue> validate(Configuration configuration) {
        List<ValidationIssue> issues = new ArrayList<>();
        String pullCron = domibusPropertyProvider.getProperty(DOMIBUS_MSH_PULL_CRON);

        if (isBlank(pullCron)) {
            return issues;
        }

        long durationBetweenExecutions;
        try {
            durationBetweenExecutions = getDurationBetweenExecutions(pullCron);
        } catch (ParseException e) {
            issues.add(new ValidationIssue(String.format("Cannot parse Pull cron expression %s", pullCron), ValidationIssue.Level.WARNING));
            return issues;
        }

        Map<Long, List<LegConfiguration>> legsByRetryTimeout = new HashMap<>();

        configuration.getBusinessProcesses().getProcesses().stream()
                .filter(pModeValidationHelper::isPullProcess)
                .flatMap(process -> process.getLegs().stream())
                .distinct()
                .filter(leg -> leg.getReceptionAwareness() != null)
                .filter(leg -> durationBetweenExecutions > leg.getReceptionAwareness().getRetryTimeout())
                .forEach(leg -> {
                    long retryTimeout = leg.getReceptionAwareness().getRetryTimeout();
                    legsByRetryTimeout.computeIfAbsent(retryTimeout, k -> new ArrayList<>()).add(leg);
                });

        legsByRetryTimeout.forEach((retryTimeout, legs) -> issues.add(createWarning(durationBetweenExecutions, legs)));
        return Collections.unmodifiableList(issues);
    }

    protected long getDurationBetweenExecutions(String pullCron) throws ParseException {
        CronExpression cronExpression = new CronExpression(pullCron);
        Date now = new Date();
        Date firstRun = getNextRun(cronExpression, now);
        Date secondRun = getNextRun(cronExpression, firstRun);
        long diffInMillis = secondRun.getTime() - firstRun.getTime();
        return diffInMillis / (60 * 1000);
    }

    protected Date getNextRun(CronExpression cronExpression, Date from) {
        Date firstRun = cronExpression.getNextValidTimeAfter(from);
        if (firstRun == null) {
            firstRun = from;
        }
        return firstRun;
    }

    protected ValidationIssue createWarning(long interval, List<LegConfiguration> legs) {
        String legNames = legs.stream()
                .map(LegConfiguration::getName)
                .collect(Collectors.joining(", "));
        long retryTimeout = legs.get(0).getReceptionAwareness().getRetryTimeout();
        String message = String.format("Legs [%s] retryTimeout [%d min] is inferior to Pull cron job interval [%s]: [%d min]",
                legNames,
                retryTimeout,
                DOMIBUS_MSH_PULL_CRON,
                interval);
        return new ValidationIssue(message, ValidationIssue.Level.WARNING);
    }
}
