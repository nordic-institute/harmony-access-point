package eu.domibus.core.message;

import com.google.common.collect.Sets;
import eu.domibus.api.crypto.CryptoException;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.MessageStatusEntity;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.*;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.pull.PullRequestSenderService;
import eu.domibus.api.security.CertificatePurpose;
import eu.domibus.api.security.ChainCertificateInvalidException;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.model.configuration.Process;
import eu.domibus.common.model.configuration.*;
import eu.domibus.core.ebms3.ws.policy.PolicyService;
import eu.domibus.core.generator.id.MessageIdGenerator;
import eu.domibus.core.message.pull.MpcService;
import eu.domibus.core.message.pull.PullContext;
import eu.domibus.core.message.pull.PullMessageService;
import eu.domibus.core.message.pull.PullProcessValidator;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.status.DomibusStatusService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.PModeMismatchException;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.KeyStoreException;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * @author Thomas Dussart
 * @since 3.3
 * {@inheritDoc}
 */

@Service
public class MessageExchangeServiceImpl implements MessageExchangeService, PullRequestSenderService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessageExchangeServiceImpl.class);

    private final PullProcessValidator pullProcessValidator;

    private final PModeProvider pModeProvider;

    private final PolicyService policyService;

    protected final MultiDomainCryptoService multiDomainCertificateProvider;

    protected final CertificateService certificateService;

    protected final DomainContextProvider domainProvider;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    private final PullMessageService pullMessageService;

    private final MpcService mpcService;

    protected final MessageStatusDao messageStatusDao;

    protected final MessageIdGenerator messageIdGenerator;

    protected final SecurityProfileService securityProfileService;

    protected final SecurityProfileProvider securityProfileProvider;

    private final DomibusStatusService domibusStatusService;

    public MessageExchangeServiceImpl(PModeProvider pModeProvider,
                                      PullProcessValidator pullProcessValidator,
                                      PolicyService policyService,
                                      MultiDomainCryptoService multiDomainCertificateProvider,
                                      CertificateService certificateService,
                                      MessageIdGenerator messageIdGenerator,
                                      DomainContextProvider domainProvider,
                                      DomibusPropertyProvider domibusPropertyProvider,
                                      SecurityProfileService securityProfileService,
                                      PullMessageService pullMessageService,
                                      MpcService mpcService,
                                      MessageStatusDao messageStatusDao,
                                      SecurityProfileProvider securityProfileProvider, DomibusStatusService domibusStatusService) {
        this.pModeProvider = pModeProvider;
        this.pullProcessValidator = pullProcessValidator;
        this.policyService = policyService;
        this.multiDomainCertificateProvider = multiDomainCertificateProvider;
        this.certificateService = certificateService;
        this.messageIdGenerator = messageIdGenerator;
        this.domainProvider = domainProvider;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.securityProfileService = securityProfileService;
        this.pullMessageService = pullMessageService;
        this.mpcService = mpcService;
        this.messageStatusDao = messageStatusDao;
        this.securityProfileProvider = securityProfileProvider;
        this.domibusStatusService = domibusStatusService;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public MessageStatusEntity getMessageStatusForProcessingType(ProcessingType processingType) {
        MessageStatus messageStatus = processingType == ProcessingType.PULL ? MessageStatus.READY_TO_PULL : MessageStatus.SEND_ENQUEUED;
        return messageStatusDao.findOrCreate(messageStatus);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    @Timer(clazz = MessageExchangeServiceImpl.class, value = "initiatePullRequest")
    @Counter(clazz = MessageExchangeServiceImpl.class, value = "initiatePullRequest")
    public int initiatePullRequests(BooleanSupplier shouldStop) {
        return initiatePullRequests(null, shouldStop);
    }

    public void initiatePullRequest(String legName, String responder) {
        if (!pModeProvider.isConfigurationLoaded()) {
            throw new PModeException(DomibusCoreErrorCode.DOM_003, "No pmode configuration found");
        }
        Party initiator = pModeProvider.getGatewayParty();
        final LegConfiguration legConfigurationByLegName = pModeProvider.getLegConfigurationByName(legName);
        if (legConfigurationByLegName == null) {
            throw new PModeException(DomibusCoreErrorCode.DOM_003, "No leg configuration with name [" + legName + "] found ");
        }
        final Party partyByName = pModeProvider.getPartyByName(responder);
        if (partyByName == null) {
            throw new PModeException(DomibusCoreErrorCode.DOM_003, "Could not find responder party with name [" + responder + "] found ");
        }
        sendPullRequestForMpc(initiator, partyByName, legConfigurationByLegName);
    }

    private void sendPullRequestForMpc(Party initiator, Party responder, LegConfiguration legConfiguration) {
        MessageExchangeConfiguration messageExchangeConfiguration = new MessageExchangeConfiguration(null,
                responder.getName(),
                initiator.getName(),
                legConfiguration.getService().getName(),
                legConfiguration.getAction().getName(),
                legConfiguration.getName());
        LOG.debug("sendPullRequestForMpc messageExchangeConfiguration:[{}]", messageExchangeConfiguration);
        String mpcName = legConfiguration.getDefaultMpc().getName();

        String mpcQualifiedName = legConfiguration.getDefaultMpc().getQualifiedName();
        LOG.debug("Sending pull request for mpcFQN:[{}] to mpcName:[{}]", mpcQualifiedName, mpcName);

        pullMessageService.sendPullRequest(legConfiguration, messageExchangeConfiguration);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int initiatePullRequests(final String mpc, BooleanSupplier shouldStop) {
        if (!pModeProvider.isConfigurationLoaded()) {
            LOG.debug("A configuration problem occurred while initiating the pull request. Probably no configuration is loaded.");
            return 0; // 0 pull requests initiated
        }
        if (domibusStatusService.isNotReady()) {
            LOG.warn("Domibus is not ready, skipping sending pull requests");
            return 0;
        }
        if (shouldStop != null && shouldStop.getAsBoolean()) {
            LOG.info("Pull request initiation skipped (scheduler not available)");
            return 0;
        }
        Party initiator = pModeProvider.getGatewayParty();
        List<Process> pullProcesses = pModeProvider.findPullProcessesByInitiator(initiator);
        LOG.trace("Initiating pull requests with initiator [{}]:", initiator.getName());
        if (pullProcesses.isEmpty()) {
            LOG.trace("No pull process configured !");
            return 0; // 0 pull requests initiated
        }

        final List<Process> validPullProcesses = pullProcessValidator.getValidProcesses(pullProcesses);

        pullMessageService.addMpcToFrequencyHelper(validPullProcesses);

        if (pullMessageService.pausePullingSystem()) {
            return 0; // 0 pull requests initiated
        }

        return initiateSendPullRequestForMpc(validPullProcesses, mpc, initiator);
    }

    private int initiateSendPullRequestForMpc(final List<Process> validPullProcesses, String mpc, Party initiator) {
        int totalPullRequests = 0;
        for (Process pullProcess : validPullProcesses) {
            totalPullRequests += initiateSendPullRequestForProcessAndMpc(mpc, initiator, pullProcess);
        }
        return totalPullRequests;
    }

    private int initiateSendPullRequestForProcessAndMpc(String mpc, Party initiator, Process pullProcess) {
        //TODO [EDELIVERY-14841] PULL refactoring mpc is not taken into account when getting the the legs

        Set<LegConfiguration> legConfigurationsForSendingPullRequest = getLegConfigurationsForSendingPullRequest(pullProcess.getLegs());
        if (LOG.isDebugEnabled()) {
            LOG.debug("Preparing pull requests for pull process [{}] - [{}] distinct mpcs found: [{}], chosen legs: [{}]",
                    pullProcess.getName(), legConfigurationsForSendingPullRequest.size(),
                    legConfigurationsForSendingPullRequest.stream().map(LegConfiguration::getDefaultMpc).map(Mpc::getName).collect(Collectors.joining(",")),
                    legConfigurationsForSendingPullRequest.stream().map(LegConfiguration::getName).collect(Collectors.joining(",")));
        }

        int totalPullRequests = 0;
        for (LegConfiguration legConfiguration : legConfigurationsForSendingPullRequest) {
            LOG.debug("Pull request initiated for mpc [{}] and party [{}] having Leg configuration [{}] with default mpc [{}] and security [{}]",
                    mpc, initiator, legConfiguration.getName(), legConfiguration.getDefaultMpc().getName(), legConfiguration.getSecurity().getName());
            totalPullRequests += sendPullRequestsForMpc(mpc, initiator, pullProcess, legConfiguration);
        }
        return totalPullRequests;
    }

    private Set<LegConfiguration> getLegConfigurationsForSendingPullRequest(Set<LegConfiguration> legs) {
        Set<LegConfiguration> result = new HashSet<>();

        final Map<String, List<LegConfiguration>> legConfigurationsToMapByMpcAndSecurityProfile = legConfigurationsToMapByMpcAndSecurityProfile(legs);
        legConfigurationsToMapByMpcAndSecurityProfile.forEach((mpc, legConfigurations) -> {
            if (legConfigurations.isEmpty()) {
                LOG.warn("No leg configuration found for mpc [{}].", mpc);
                return;
            }
            List<LegConfiguration> enabledLegConfigurations = getLegConfigurationsWithEnabledSecProfile(legConfigurations);
            if (enabledLegConfigurations.isEmpty()) {
                LOG.info("No leg configuration found for mpc [{}] with an enabled security profile. All leg configurations: [{}]", mpc, legConfigurations);
                return;
            }
            if (enabledLegConfigurations.size() == 1) {
                final LegConfiguration legConfiguration = enabledLegConfigurations.get(0);
                LOG.debug("Adding leg configuration [{}] to the list of leg configurations to send the pull request.", legConfiguration);
                result.add(legConfiguration);
            } else {
                LOG.info("More than one leg configuration found for mpc [{}] with different security profiles [{}].", mpc, legConfigurations);
                final SecurityProfile securityProfileWithHighestPriority = securityProfileProvider.getSecurityProfileWithHighestPriority(domainProvider.getCurrentDomain());
                final LegConfiguration legConfigurationWithTheHighestSecurityProfilePriority = getLegConfigurationWithTheHighestSecurityProfilePriority(enabledLegConfigurations, securityProfileWithHighestPriority);
                LOG.debug("Adding leg configuration [{}] with the highest security profile [{}] to the list of leg configurations to send the pull request.", legConfigurationWithTheHighestSecurityProfilePriority, securityProfileWithHighestPriority);
                result.add(legConfigurationWithTheHighestSecurityProfilePriority);
            }
        });

        return result;
    }

    private List<LegConfiguration> getLegConfigurationsWithEnabledSecProfile(List<LegConfiguration> legConfigurations) {
        LOG.debug("Filtering leg configurations [{}] with enabled security profiles.", legConfigurations);
        List<String> activeSecurityProfiles = securityProfileProvider.getDefinedSecurityProfiles().stream()
                .map(securityProfile -> securityProfile.getCode().toLowerCase())
                .toList();
        LOG.debug("Active security profiles: [{}].", activeSecurityProfiles);
        List<LegConfiguration> filteredLegs = legConfigurations.stream()
                .filter(legConfiguration -> legConfiguration.getSecurity().getSecurityProfile() == null
                        || activeSecurityProfiles.contains(legConfiguration.getSecurity().getSecurityProfile().toLowerCase()))
                .toList();
        LOG.debug("Filtered leg configurations with enabled security profiles: [{}].", filteredLegs);
        return filteredLegs;
    }

    private LegConfiguration getLegConfigurationWithTheHighestSecurityProfilePriority(List<LegConfiguration> legConfigurations, SecurityProfile securityProfileWithHighestPriority) {
        return legConfigurations.stream()
                .filter(legConfiguration -> StringUtils.equalsIgnoreCase(legConfiguration.getSecurity().getSecurityProfile(), securityProfileWithHighestPriority.getCode()))
                .findFirst().orElse(null);
    }

    /**
     * This method returns a map with the key being the mpcQualifiedName and the value being a list of leg configurations that have the same mpcQualifiedName and security profile.
     */
    private Map<String, List<LegConfiguration>> legConfigurationsToMapByMpcAndSecurityProfile(Set<LegConfiguration> legConfigurations) {
        Map<String, List<LegConfiguration>> result = new HashMap<>();

        for (LegConfiguration legConfiguration : legConfigurations) {
            final String mpcQualifiedName = legConfiguration.getDefaultMpc().getQualifiedName();
            List<LegConfiguration> legConfigurationsPerMpc = result.get(mpcQualifiedName);
            if (CollectionUtils.isEmpty(legConfigurationsPerMpc)) {
                legConfigurationsPerMpc = new ArrayList<>();
                result.put(mpcQualifiedName, legConfigurationsPerMpc);
            }

            boolean isUnique = legConfigurationsPerMpc.stream()
                    .noneMatch(existingLeg ->
                            StringUtils.equalsIgnoreCase(existingLeg.getDefaultMpc().getQualifiedName(), mpcQualifiedName) &&
                                    StringUtils.equalsIgnoreCase(existingLeg.getSecurity().getSecurityProfile(), legConfiguration.getSecurity().getSecurityProfile())
                    );
            if (isUnique) {
                legConfigurationsPerMpc.add(legConfiguration);
            }
        }
        return result;
    }

    /**
     * Returns the number of pull requests sent.
     */
    private int sendPullRequestsForMpc(String mpc, Party initiator, Process pullProcess, LegConfiguration legConfiguration) {
        int totalPullRequests = 0;
        for (Party responder : pullProcess.getResponderParties()) {
            String mpcQualifiedName = legConfiguration.getDefaultMpc().getQualifiedName();
            if (mpc != null && !mpc.equals(mpcQualifiedName)) {
                continue;
            }
            String agreement = getAgreement(pullProcess);
            MessageExchangeConfiguration messageExchangeConfiguration = new MessageExchangeConfiguration(agreement,
                    responder.getName(),
                    initiator.getName(),
                    legConfiguration.getService().getName(),
                    legConfiguration.getAction().getName(),
                    legConfiguration.getName());
            LOG.debug("messageExchangeConfiguration:[{}]", messageExchangeConfiguration);
            String mpcName = legConfiguration.getDefaultMpc().getName();
            Integer pullRequestNumberForResponder = pullMessageService.getPullRequestNumberForMpc(mpcName);
            LOG.debug("Sending:[{}] pull request for mpcFQN:[{}] to mpc:[{}]", pullRequestNumberForResponder, mpcQualifiedName, mpcName);
            for (int i = 0; i < pullRequestNumberForResponder; i++) {
                pullMessageService.sendPullRequest(legConfiguration, messageExchangeConfiguration);
            }
            totalPullRequests += pullRequestNumberForResponder;
        }
        return totalPullRequests;
    }

    private String getAgreement(Process pullProcess) {
        if (pullProcess.getAgreement() != null) {
            return pullProcess.getAgreement().getName();
        }
        return "";
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public String retrieveReadyToPullUserMessageId(final String mpc, final Party initiator) {
        Set<String> partyIds = getPartyIds(mpc, initiator);
        for (String partyId : partyIds) {
            String pullMessageId = pullMessageService.getPullMessageId(partyId, mpc);
            if (pullMessageId != null) {
                return pullMessageId;
            }
        }
        return null;
    }

    protected Set<String> getPartyIds(String mpc, Party initiator) {
        if (initiator != null && CollectionUtils.isNotEmpty(initiator.getIdentifiers())) {
            Set<String> ids = initiator.getIdentifiers().stream().map(Identifier::getPartyId).collect(Collectors.toSet());
            LOG.trace("Retrieving party id(s), initiator list with size:[{}] found", ids.size());
            return ids;
        }
        if (pullProcessValidator.allowDynamicInitiatorInPullProcess()) {
            LOG.debug("Pmode initiator list is empty, extracting partyId from mpc [{}]", mpc);
            return Sets.newHashSet(mpcService.extractInitiator(mpc)); // TODO: refactor EDELIVERY-15131 : we already have extracted the initiatorId from mpc
        }
        return Sets.newHashSet();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PullContext extractPullContextByMpc(final String mpcAttribute, SecurityProfile securityProfile) throws PModeException {
        try {
            // identify mpc - it is sent in the pull request (but maybe suffixed with the party identifier):
            // NOTE: we don't support Pull Requests with no mpc attribute
            final Mpc mpc;
            try {
                mpc = pModeProvider.findMpcWithSplit(mpcAttribute);
            } catch (PModeMismatchException e) {
                LOG.debug("Could not extract mpc from mpc attribute [{}]", mpcAttribute);
                throw new PModeException(e);
            }

            final List<Process> candidateProcesses = pModeProvider.findPullProcessByMpc(mpc.getQualifiedName());
            if (candidateProcesses.isEmpty()) {
                throw new PModeException(DomibusCoreErrorCode.DOM_003, "No pull processes found for mpc " + mpcAttribute);
            }

            // keep only the candidate processes where the gateway party can respond
            final Party responderParty = pModeProvider.getGatewayParty();
            candidateProcesses.removeIf(process -> processResponderMismatch(mpcAttribute, responderParty, process));
            if (candidateProcesses.isEmpty()) {
                throw new PModeException(DomibusCoreErrorCode.DOM_003, "No pull processes found for mpc " + mpcAttribute + " and responder party " + responderParty.getName());
            }

            // keep only candidate processes where the initiatorFromPR (if present) can be an initiator
            final Party initiatorFromPR = findInitiatorPartyFromPullRequest(mpcAttribute, mpc);
            candidateProcesses.removeIf(process -> processInitiatorMismatch(mpcAttribute, initiatorFromPR, process));
            if (candidateProcesses.isEmpty()) {
                throw new PModeException(DomibusCoreErrorCode.DOM_003, "No pull processes initiators found in pmode for mpc " + mpcAttribute);
            }

            // keep only candidate processes that match the security profile
            candidateProcesses.removeIf(process -> processSecurityProfileMismatch(mpcAttribute, securityProfile, process));
            if (candidateProcesses.isEmpty()) {
                throw new PModeException(DomibusCoreErrorCode.DOM_003, "No pull processes found for mpc " + mpcAttribute + " with security profile " + securityProfile.getCode());
            }

            // identify initiator party:
            final Party initiatorParty;
            if (initiatorFromPR != null) { // initiator exists in PR
                initiatorParty = initiatorFromPR;
            } else { // no initiator in PR - we must choose an initiator
                initiatorParty = getInitiatorParty(candidateProcesses, mpcAttribute);
            }

            return new PullContext(responderParty, initiatorParty, mpc.getQualifiedName());

        } catch (IllegalArgumentException e) {
            throw new PModeException(DomibusCoreErrorCode.DOM_003, "No pmode configuration found");
        } catch (Exception e) {
            if (e instanceof PModeException) throw e;
            else
                throw new PModeException(DomibusCoreErrorCode.DOM_003, "Could not extract valid pull process on mpc " + mpcAttribute);
        }
    }

    private Party getInitiatorParty(List<Process> candidateProcesses, String mpcAttribute) {
        // we already made sure candidateProcesses is not empty
        if (candidateProcesses.size() == 1) {
            final Process chosenProcess = candidateProcesses.get(0);
            // we already made sure there is exactly one initiator party in the process
            final Party initiatorParty = chosenProcess.getInitiatorParties().stream().iterator().next();
            return initiatorParty;
        }
        // too many candidates left

        // TODO: EDELIVERY-14841
        // don't throw an exception here if there are exactly 2 matching processes that are different
        // only by their agreement; the agreement from the userMessage will be used to choose between them

        Set<Party> initiatorParties = candidateProcesses.stream()
                .flatMap(process -> process.getInitiatorParties().stream())
                .collect(Collectors.toSet());
        // if all processes have one and the same initiator, we can choose it safely
        if (initiatorParties.size() == 1) {
            return initiatorParties.iterator().next();
        }
        // otherwise, throw an exception
        throw new PModeException(DomibusCoreErrorCode.DOM_003,
                "More than one matching pull process with different initiator parties found for mpc: " + mpcAttribute
                        + ", processes: " + candidateProcesses.stream().map(Process::getName).collect(Collectors.joining(", "))
                        + ", initiators: " + initiatorParties.stream().map(Party::getName).collect(Collectors.joining(", ")));

    }

    private boolean processResponderMismatch(String mpcAttribute, Party responderParty, Process process) {
        // TODO: check if there is any use case where the gateway party is a dynamic responder
        return process.getResponderParties().stream().noneMatch(party -> StringUtils.equalsIgnoreCase(party.getName(), responderParty.getName()));
    }

    private boolean allowDynamicInitiatorOnPullRequests() {
        return BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_PULL_DYNAMIC_INITIATOR));
    }

    private boolean pmodeDiagnosticsEnabled() {
        return BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_PMODE_DIAGNOSTICS_ENABLED));
    }

    private boolean processSecurityProfileMismatch(String mpcAttribute, SecurityProfile securityProfile, Process process) {
        if (securityProfile == null) {
            LOG.warn("No security profile found in the pull request with mpc [{}]", mpcAttribute);
            return false; // no mismatch if no security profile // TODO: is this a valid use case ? EDELIVERY-14841
        }

        // check security profile - the pull process must have at least a leg with this security profile
        boolean noMatch = process.getLegs().stream().noneMatch(leg -> {
            SecurityProfile legSecurityProfile = securityProfileProvider.getSecurityProfileWithRSAAsDefault(leg.getSecurity().getSecurityProfile());
            return legSecurityProfile != null && legSecurityProfile.equals(securityProfile);
        });

        if (noMatch && pmodeDiagnosticsEnabled()) {
            LOG.info("Process [{}] does not have a leg with security profile [{}]", process.getName(), securityProfile.getCode());
            process.getLegs().stream().forEach(leg -> LOG.info("Leg [{}] has security profile [{}] ([{}])", leg.getName(), leg.getSecurity().getSecurityProfile(), securityProfileProvider.getSecurityProfileWithRSAAsDefault(leg.getSecurity().getSecurityProfile())));
        }

        return noMatch;
    }

    private boolean processInitiatorMismatch(String mpcAttribute, Party initiatorFromPR, Process process) {
        if (initiatorFromPR == null) {
            // there was no initiator in the PR - keep the pull process only if it has exactly one initiator and it is not dynamic
            if (CollectionUtils.size(process.getInitiatorParties()) == 1 && !process.isDynamicInitiator()) {
                return false;
            }
        } else {
            // there was an initiator in the PR - keep the pull process only if it supports this initiator
            if (process.getInitiatorParties().stream().anyMatch(p -> p.equals(initiatorFromPR))) {
                LOG.debug("Party [{}] is an initiator in the process [{}]", initiatorFromPR.getName(), process.getName());
                return false;
            }
            // check that the initiator party is allowed in the process
            if (process.isDynamicInitiator() && allowDynamicInitiatorOnPullRequests()) {
                LOG.debug("Party [{}] is a dynamic initiator in the process [{}]", initiatorFromPR.getName(), process.getName());
                return false;
            }
        }

        if (pmodeDiagnosticsEnabled()) {
            LOG.info("Process [{}] is not a match for the incoming pull request with mpc [{}]", process.getName(), mpcAttribute);
        }
        return true;
    }

    private Party findInitiatorPartyFromPullRequest(String mpcAttribute, Mpc mpc) {
        if (StringUtils.isBlank(mpcAttribute)) {
            LOG.trace("No mpc attribute found in the pull request means no initiator party in the pull request");
            return null;
        }
        if (StringUtils.equalsIgnoreCase(mpcAttribute, mpc.getQualifiedName())) {
            // TODO: review this condition - is there any use case where we need to handle the mpc including the initiator party in the responder's pmode? EDELIVERY-14841
            LOG.trace("The mpc attribute in the pull request matches the mpc from the pmode means no initiator party in the pull request");
            return null;
        }
        final String initiatorPartyId = mpcService.extractInitiator(mpcAttribute);
        return pModeProvider.findAllParties().stream()
                .filter(p -> p.getIdentifiers().stream().anyMatch(i -> StringUtils.equalsIgnoreCase(i.getPartyId(), initiatorPartyId)))
                .findFirst()
                .orElse(createParty(mpcAttribute, initiatorPartyId));
    }

    private Party createParty(String mpcAttribute, String initiatorPartyId) {
        LOG.debug("Could not find initiator party with id [{}] in the PMode. Assuming dynamic initiator.", initiatorPartyId);
        return mpcService.createPartyFromMpc(mpcAttribute);
    }

    @Override
    public void verifyReceiverCertificate(SecurityProfileConfiguration securityProfileConfiguration, final LegConfiguration legConfiguration, String receiverName) {
        if (policyService.isNoSecurityPolicy(securityProfileConfiguration) || policyService.isNoEncryptionPolicy(securityProfileConfiguration)) {
            LOG.debug("Validation of the receiver certificate is skipped.");
            return;
        }

        if (!domibusPropertyProvider.getBooleanProperty(DOMIBUS_RECEIVER_CERTIFICATE_VALIDATION_ONSENDING)) {
            LOG.debug("Validation of the receiver certificate is skipped due to property [{}] being false.", DOMIBUS_RECEIVER_CERTIFICATE_VALIDATION_ONSENDING);
            return;
        }

        String alias = securityProfileService.getCertificateAliasForPurpose(receiverName, securityProfileConfiguration, CertificatePurpose.ENCRYPT);

        String chainExceptionMessage = "Cannot send message: receiver certificate is not valid or it has been revoked [" + alias + "]";
        try {
            boolean certificateChainValid = multiDomainCertificateProvider.isCertificateChainValid(domainProvider.getCurrentDomain(), alias);
            if (!certificateChainValid) {
                throw new ChainCertificateInvalidException(DomibusCoreErrorCode.DOM_001, chainExceptionMessage);
            }
            LOG.info("Receiver certificate exists and is valid [{}]", alias);
        } catch (DomibusCertificateException | CryptoException e) {
            throw new ChainCertificateInvalidException(DomibusCoreErrorCode.DOM_001, e.getMessage(), e);
        }
    }

    @Override
    public void verifySenderCertificate(SecurityProfileConfiguration securityProfileConfiguration, final LegConfiguration legConfiguration, String senderName) {
        if (policyService.isNoSecurityPolicy(securityProfileConfiguration)) {
            LOG.debug("Validation of the sender certificate is skipped.");
            return;
        }

        if (!domibusPropertyProvider.getBooleanProperty(DOMIBUS_SENDER_CERTIFICATE_VALIDATION_ONSENDING)) {
            LOG.debug("Validation of the sender certificate is skipped due to property [{}] being false.", DOMIBUS_SENDER_CERTIFICATE_VALIDATION_ONSENDING);
            return;
        }

        String alias = securityProfileService.getCertificateAliasForPurpose(senderName, securityProfileConfiguration, CertificatePurpose.SIGN);

        String chainExceptionMessage = "Cannot send message: sender certificate is not valid or it has been revoked [" + alias + "]";
        try {
            X509Certificate certificate = multiDomainCertificateProvider.getCertificateFromKeystore(domainProvider.getCurrentDomain(), alias);
            if (certificate == null) {
                throw new ChainCertificateInvalidException(DomibusCoreErrorCode.DOM_001, "Cannot send message: " +
                        "sender[" + senderName + "] certificate with alias [" + alias + "] not found in Keystore");
            }
            if (!certificateService.isCertificateValid(certificate)) {
                throw new ChainCertificateInvalidException(DomibusCoreErrorCode.DOM_001, chainExceptionMessage);
            }
            LOG.info("Sender certificate exists and is valid [{}]", alias);
        } catch (DomibusCertificateException | KeyStoreException | CryptoException ex) {
            // Is this an error and we stop the sending or we just log a warning that we were not able to validate the cert?
            // my opinion is that since the option is enabled, we should validate no matter what => this is an error
            throw new ChainCertificateInvalidException(DomibusCoreErrorCode.DOM_001, chainExceptionMessage, ex);
        }
    }
}

