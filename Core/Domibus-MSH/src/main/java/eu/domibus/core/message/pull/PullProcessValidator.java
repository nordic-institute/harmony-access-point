package eu.domibus.core.message.pull;

import com.google.common.collect.HashMultiset;
import com.google.common.collect.Multiset;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Mep;
import eu.domibus.common.model.configuration.Process;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.BackendConnector;
import org.springframework.stereotype.Component;

import java.util.*;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.core.message.pull.PullProcessStatus.*;

/**
 * @author Thomas Dussart
 * @since 3.3
 */
@Component
public class PullProcessValidator {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(PullProcessValidator.class);

    protected final DomibusPropertyProvider domibusPropertyProvider;

    public PullProcessValidator(DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    public List<Process> getValidProcesses(List<Process> pullProcesses) {
        final List<Process> validPullProcesses = new ArrayList<>();
        for (Process pullProcess : pullProcesses) {
            try {
                validatePullProcess(pullProcess);
                validPullProcesses.add(pullProcess);
            } catch (PModeException e) {
                LOG.warn("Invalid pull process configuration found during pull try", e);
            }
        }
        return validPullProcesses;
    }

    /**
     * In the case of pull process some restrictions are applied to the configuration.
     * This method validate that the configuration is in sync with the restrictions.
     *
     * @param pullProcess the list of potential pull processes.
     * @throws PModeException in case of process misconfiguration
     */
    public void validatePullProcess(Process pullProcess) {
        String issues = validatePullProcessAndReturnIssues(pullProcess);
        if (issues != null) {
            throw new PModeException(DomibusCoreErrorCode.DOM_003, issues);
        }
    }

    public String validatePullProcessAndReturnIssues(Process pullProcess) {
        Set<PullProcessStatus> pullProcessStatuses = verifyPullProcessStatus(pullProcess);
        if (correctlyConfiguredPullProcess(pullProcessStatuses)) {
            return null;
        }
        pullProcessStatuses.remove(ONE_MATCHING_PROCESS);
        return createWarningMessage(pullProcess, pullProcessStatuses);
    }

    public boolean allowMultipleLegsInPullProcess() {
        return domibusPropertyProvider.getBooleanProperty(DOMIBUS_PULL_MULTIPLE_LEGS);
    }

    public boolean allowDynamicInitiatorInPullProcess() {
        return domibusPropertyProvider.getBooleanProperty(DOMIBUS_PULL_DYNAMIC_INITIATOR);
    }

    Set<PullProcessStatus> verifyPullProcessStatus(Process process) {
        Set<PullProcessStatus> pullProcessStatuses = new HashSet<>();

        pullProcessStatuses.add(checkMpcConfiguration(process));
        pullProcessStatuses.add(checkLegConfiguration(process));
        pullProcessStatuses.add(checkInitiatorConfiguration(process));
        pullProcessStatuses.add(checkMepConfiguration(process));

        if (pullProcessStatuses.size() > 1) {
            pullProcessStatuses.remove(ONE_MATCHING_PROCESS);
        }
        return pullProcessStatuses;
    }

    private PullProcessStatus checkMepConfiguration(Process process) {
        PullProcessStatus status = INVALID_MEP;
        Mep binding = process.getMep();
        if (binding != null) {
            String name = binding.getName();
            if (name != null) {
                if (BackendConnector.Mep.ONE_WAY.getFileMapping().equalsIgnoreCase(name)) {
                    status = ONE_MATCHING_PROCESS;
                }
            }
        }
        return status;
    }

    protected boolean correctlyConfiguredPullProcess(Set<PullProcessStatus> pullProcessStatuses) {
        return pullProcessStatuses.size() == 1 && pullProcessStatuses.contains(ONE_MATCHING_PROCESS);
    }


    private PullProcessStatus checkAtLeastOnePullProcess(final Set<Process> pullProcesses) {
        PullProcessStatus status = ONE_MATCHING_PROCESS;
        if (pullProcesses.size() == 0) {
            status = NO_PROCESSES;
        }
        return status;
    }

    protected PullProcessStatus checkMpcConfiguration(final Process process) {
        if (allowMultipleLegsInPullProcess()) {
            if (isSecurityProfilesActive()) {
                LOG.debug("Multiple legs with the same mpc and different security profiles are allowed in a pull process when security profiles are enabled.");
                // TODO ONE_MATCHING_PROCESS is actually a placeholder for successful validation but does not reflect the reality anymore
                // TODO We need to refactor the whole validation process because it is difficult to understand and maintain
                // EDELIVERY-15582 Refactor the PullProcessValidator class
                return ONE_MATCHING_PROCESS;
            }
            // If Security Profiles are not defined in the project, this check is done
            return checkMpcConfigurationSameSecurityPolicy(process);
        } else {
            return checkMpcConfigurationOneLegPerMpc(process);
        }
    }

    private Boolean isSecurityProfilesActive() {
        return domibusPropertyProvider.getBooleanProperty(DOMIBUS_SECURITY_PROFILES_ACTIVE);
    }

    /**
     * Verifies the mpc configured in the process's legs
     * Multiple legs configured with the same mpc are allowed as long as they have the same security policy in the case of legacy alias, when there are no Security Profiles defined.
     * If Security Profiles are defined in the project this check is not done
     *
     * @param process the process to be checked.
     * @return the resulted status
     */
    protected PullProcessStatus checkMpcConfigurationSameSecurityPolicy(final Process process) {
        HashMap<String, String> mpcsSecurityMapping = new HashMap<>();
        for (LegConfiguration legConfiguration : process.getLegs()) {
            if (mpcExistsWithDifferentSecurityPolicy(legConfiguration, mpcsSecurityMapping)) {
                LOG.warn("Different security policies configured in legs authorized with the same mpc in a oneway pull process [{}].", process.getName());
                return MULTIPLE_LEGS_DIFFERENT_SECURITY;
            }
        }
        return ONE_MATCHING_PROCESS;
    }

    protected boolean mpcExistsWithDifferentSecurityPolicy(LegConfiguration legConfiguration, HashMap<String, String> mpcsSecurityMapping) {
        String mpc = legConfiguration.getDefaultMpc().getQualifiedName();
        String securityPolicyName = legConfiguration.getSecurity().getName();
        if (mpcsSecurityMapping.containsKey(mpc) && !mpcsSecurityMapping.get(mpc).equals(securityPolicyName)) {
            return true;
        }
        mpcsSecurityMapping.put(mpc, securityPolicyName);
        return false;
    }

    /**
     * Verifies the mpc configured in the process's legs.
     * Multiple legs configured with the same mpc are not allowed.
     *
     * @param process the process to be checked.
     * @return the resulted status
     */
    protected PullProcessStatus checkMpcConfigurationOneLegPerMpc(final Process process) {
        PullProcessStatus status = ONE_MATCHING_PROCESS;
        Multiset<String> mpcs = HashMultiset.create();
        for (LegConfiguration legConfiguration : process.getLegs()) {
            mpcs.add(legConfiguration.getDefaultMpc().getQualifiedName());
        }

        for (String mpc : mpcs) {
            if (mpcs.count(mpc) > 1) {
                LOG.warn("Only one leg authorized with the same mpc in a oneway pull. PMode skipped!");
                status = MORE_THAN_ONE_LEG_FOR_THE_SAME_MPC;
                break;
            }
        }
        return status;
    }

    private PullProcessStatus checkLegConfiguration(final Process process) {
        PullProcessStatus status = ONE_MATCHING_PROCESS;
        if (process.getLegs().size() == 0) {
            LOG.warn("No legs configured. PMode skipped!");
            status = NO_PROCESS_LEG;
        }
        return status;
    }

    private PullProcessStatus checkInitiatorConfiguration(final Process process) {
        PullProcessStatus status = ONE_MATCHING_PROCESS;

        if (allowDynamicInitiatorInPullProcess()) {
            LOG.debug("There is no need for a verification of the number of initiators because the property that allows dynamic initiator in pull process is enabled");
            return status;
        }

        if (process.getInitiatorParties().size() > 1) {
            LOG.warn("Pull process [{}] should only have one initiator party configured. Actual : [{}]", process.getName(), process.getInitiatorParties());
            status = TOO_MANY_INITIATORS;
        }

        if (process.getInitiatorParties().size() == 0) {
            LOG.warn("No initiator party configured for process [{}].", process.getName());
            status = NO_RESPONDER;
        }

        return status;
    }

    private String createWarningMessage(Process process, final Set<PullProcessStatus> statuses) {
        StringBuilder stringBuilder = new StringBuilder("There is a misconfiguration with pull process " + process.getName() + " : ");
        for (PullProcessStatus status : statuses) {
            stringBuilder.append(status);
        }
        return stringBuilder.toString();
    }

}
