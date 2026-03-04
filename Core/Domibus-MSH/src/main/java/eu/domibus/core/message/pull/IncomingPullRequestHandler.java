package eu.domibus.core.message.pull;

import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.ebms3.model.Ebms3MessagingWithSecurityProfileMetadata;
import eu.domibus.api.ebms3.model.Ebms3PullRequest;
import eu.domibus.api.message.attempt.MessageAttempt;
import eu.domibus.api.message.attempt.MessageAttemptBuilder;
import eu.domibus.api.message.attempt.MessageAttemptService;
import eu.domibus.api.message.attempt.MessageAttemptStatus;
import eu.domibus.api.model.*;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.*;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.crypto.SecurityProfileHelper;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.ebms3.receiver.handler.IncomingMessageHandler;
import eu.domibus.core.ebms3.sender.EbMS3MessageBuilder;
import eu.domibus.core.ebms3.sender.client.DispatchClientDefaultProvider;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.ebms3.ws.policy.PolicyService;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.MessageExchangeService;
import eu.domibus.core.message.PartInfoDao;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.message.reliability.ReliabilityChecker;
import eu.domibus.core.message.reliability.ReliabilityMatcher;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.security.AuthorizationServiceImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.WebServiceException;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.Validate;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.util.List;

import static eu.domibus.core.message.reliability.ReliabilityChecker.CheckResult.ABORT;
import static eu.domibus.core.message.reliability.ReliabilityChecker.CheckResult.WAITING_FOR_CALLBACK;
import static eu.domibus.logging.DomibusMessageCode.BUS_MESSAGE_PULL_REQUEST_RECEIVED_FAILED;
import static eu.domibus.logging.DomibusMessageCode.BUS_MESSAGE_PULL_REQUEST_RECEIVED_SUCCESS;

/**
 * Handles the incoming AS4 pull request
 *
 * @author Cosmin Baciu
 * @since 4.1
 */
@Service
public class IncomingPullRequestHandler implements IncomingMessageHandler {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(IncomingPullRequestHandler.class);


    @Autowired
    private MessageExchangeService messageExchangeService;

    @Autowired
    private AuthorizationServiceImpl authorizationService;

    @Autowired
    private EbMS3MessageBuilder messageBuilder;

    @Autowired
    private UserMessageDao userMessageDao;

    @Autowired
    private SecurityProfileProviderImpl securityProfileProvider;

    @Autowired
    private PolicyService policyService;

    @Autowired
    private PartInfoDao partInfoDao;

    @Autowired
    private PModeProvider pModeProvider;

    @Autowired
    private ReliabilityMatcher pullRequestMatcher;

    @Autowired
    private MessageAttemptService messageAttemptService;

    @Autowired
    private ReliabilityChecker reliabilityChecker;

    @Autowired
    private PullMessageService pullMessageService;

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    private SecurityProfileHelper securityProfileHelper;

    @Override
    @Timer(clazz = IncomingPullRequestHandler.class, value = "incoming_pull_request")
    @Counter(clazz = IncomingPullRequestHandler.class, value = "incoming_pull_request")
    public SOAPMessage processMessage(SOAPMessage request, Ebms3MessagingWithSecurityProfileMetadata ebms3MessagingWithSecurityProfileMetadata) throws EbMS3Exception {
        Ebms3Messaging messaging = ebms3MessagingWithSecurityProfileMetadata.getEbms3Messaging();
        Ebms3PullRequest pullRequest = messaging.getSignalMessage().getPullRequest();

        String refToMessageId = messaging.getSignalMessage().getMessageInfo() == null ? null :
                messaging.getSignalMessage().getMessageInfo().getMessageId();

        SecurityProfileMetadata securityProfileMetadata = ebms3MessagingWithSecurityProfileMetadata.getSecurityProfileMetadata();
        SecurityProfile securityProfile = securityProfileProvider.determineSecurityProfile(securityProfileMetadata);

        // NOTE: we only need the PullContext at this point;
        // the entire MessageExchangeContext, including the legConfiguration, will be determined after the UserMessage is retrieved from the database

        final PullContext pullContext;
        try {
            pullContext = messageExchangeService.extractPullContextByMpc(pullRequest.getMpc(), securityProfile);
        } catch (PModeException e) {
            LOG.warn("Invalid incoming pull request with mpc [{}] and security profile [{}]", pullRequest.getMpc(), securityProfile, e);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0004)
                    .message("Could not extract pull context for mpc " + pullRequest.getMpc())
                    .refToMessageId(refToMessageId)
                    .build();
        }

        authorizationService.authorizePullRequest(request, pullRequest.getMpc(), securityProfile);

        LOG.trace("Incoming pull request with id [{}] and mpc [{}] and message exchange configuration [{}]", refToMessageId, pullRequest.getMpc(), pullContext);

        final SOAPMessage soapMessage = handleIncomingPullRequest(pullContext, pullRequest.getMpc(), refToMessageId);
        LOG.trace("returning pull request message.");
        return soapMessage;
    }

    protected SOAPMessage handleIncomingPullRequest(PullContext pullContext, String mpcAttribute, String refToMessageId) {
        Party initiatorParty = pullContext.getInitiator();

        LOG.debug("Retrieve ready to pull User message for mpc: [{}] and initiator: [{}]", mpcAttribute, initiatorParty);
        String messageId = messageExchangeService.retrieveReadyToPullUserMessageId(mpcAttribute, initiatorParty);
        if (messageId == null) {
            LOG.trace("No message for received pull request [{}] with pull context mpc [{}]", refToMessageId, mpcAttribute);
            return prepareNoMessageResponse(pullContext, refToMessageId);
        }

        LOG.putMDC(DomibusLogger.MDC_MESSAGE_ID, messageId);
        LOG.info("Message id [{}] for received pull request [{}] with pull context mpc [{}] and initiator [{}]", messageId, refToMessageId, mpcAttribute, initiatorParty.getName());
        return prepareUserMessageResponse(messageId, pullContext);
    }

    protected SOAPMessage prepareNoMessageResponse(PullContext pullContext, String refToMessageId) {
        final Party initiator = pullContext.getInitiator();
        final Party responder = pullContext.getResponder();
        final MessageExchangeConfiguration exchangeConfig = new MessageExchangeConfiguration(null, initiator.getName(), responder.getName(), null, null, null);
        PhaseInterceptorChain.getCurrentMessage().getExchange().put(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY, exchangeConfig.getPmodeKey());

        return messageBuilder.getSoapMessage(EbMS3ExceptionBuilder.getInstance()
                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0006)
                .message("There is no message available for\npulling from this MPC at this moment.")
                .refToMessageId(refToMessageId)
                .build());
    }

    protected SOAPMessage prepareUserMessageResponse(String messageId, PullContext pullContext) {
        LegConfiguration leg = null;
        ReliabilityChecker.CheckResult checkResult = ReliabilityChecker.CheckResult.PULL_FAILED;
        MessageAttemptStatus attemptStatus = MessageAttemptStatus.SUCCESS;
        String attemptError = null;
        final Timestamp startDate = new Timestamp(System.currentTimeMillis());
        SOAPMessage soapMessage = null;
        UserMessage userMessage = null;
        Throwable throwable = null;
        try {
            userMessage = userMessageDao.findByMessageId(messageId, MSHRole.SENDING);
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID, String.valueOf(userMessage.getEntityId()));
            LOG.putMDC(DomibusLogger.MDC_FROM, userMessage.getPartyInfo().getFromParty());
            LOG.putMDC(DomibusLogger.MDC_TO, userMessage.getPartyInfo().getToParty());
            LOG.putMDC(DomibusLogger.MDC_CONVERSATION_ID, userMessage.getConversationId());

            LOG.debug("Found user message [{}] with SENDING role to be sent to [{}]", userMessage, pullContext.getInitiator().getName());

            // Now that we have the UserMessage, we can determine the final message exchange configuration
            final MessageExchangeConfiguration exchangeConfig = pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, ProcessingType.PULL);
            leg = pModeProvider.getLegConfigurationByName(exchangeConfig.getLeg());
            LOG.debug("Found leg [{}] for message exchange configuration [{}]", leg.getName(), exchangeConfig);
            PhaseInterceptorChain.getCurrentMessage().getExchange().put(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY, exchangeConfig.getPmodeKey());

            SecurityProfileConfiguration securityProfileConfiguration;
            try {
                securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(leg.getSecurity().getSecurityProfile());
                Validate.notNull(securityProfileConfiguration, "Security configuration was not found");
            } catch (final SecurityProfileException | NullPointerException e) {
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message("No security configuration found")
                        .mshRole(MSHRole.SENDING)
                        .cause(e)
                        .build();
            }
            verifySecurityPolicy(messageId, pullContext, leg, securityProfileConfiguration);

            PhaseInterceptorChain.getCurrentMessage().getExchange().put(MSHDispatcher.MESSAGE_TYPE_OUT, MessageType.USER_MESSAGE);

            final List<PartInfo> partInfoList = partInfoDao.findPartInfoByUserMessageEntityId(userMessage.getEntityId());
            PhaseInterceptorChain.getCurrentMessage().getExchange().put(MSHDispatcher.MESSAGE_HAS_ATTACHMENTS, CollectionUtils.isNotEmpty(partInfoList));

            validateBodyPayloads(messageId, partInfoList, securityProfileConfiguration);
            soapMessage = messageBuilder.buildSOAPMessage(userMessage, partInfoList, leg);

            if (pullRequestMatcher.matchReliableCallBack(leg.getReliability()) && leg.getReliability().isNonRepudiation()) {
                PhaseInterceptorChain.getCurrentMessage().getExchange().put(DispatchClientDefaultProvider.MESSAGE_ID, messageId);
                PhaseInterceptorChain.getCurrentMessage().getExchange().put(DispatchClientDefaultProvider.MESSAGE_ROLE, userMessage.getMshRole().getRole().name());
            }
            checkResult = WAITING_FOR_CALLBACK;
            LOG.info("Sending message");
            return soapMessage;

        } catch (ChainCertificateInvalidException e) {
            throwable = e;
            checkResult = ABORT;
            LOG.debug("Skipped checking the reliability for message [{}]: message sending has been aborted", messageId);
            LOG.error("Cannot handle pullrequest for message:[{}], Receiver:[{}] certificate is not valid or it has been revoked ", messageId, pullContext.getInitiator().getName(), e);
        } catch (EbMS3Exception e) {
            throwable = e;
            LOG.error("EbMS3 exception occurred when handling pull request for message with ID [{}]", messageId, e);
            attemptError = e.getMessage();
            attemptStatus = MessageAttemptStatus.ERROR;
            reliabilityChecker.handleEbms3Exception(e, userMessage);
            soapMessage = getSOAPFaultMessage(e);
        } catch (Throwable e) { // NOSONAR: This was done on purpose.
            throwable = e;
            LOG.error("Error occurred when handling pull request for message with ID [{}]", messageId, e);
            attemptError = e.getMessage();
            attemptStatus = MessageAttemptStatus.ERROR;

            soapMessage = getSOAPFaultMessage(EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0004)
                    .message("Error occurred when handling pull request")
                    .refToMessageId(messageId)
                    .cause(e)
                    .mshRole(MSHRole.SENDING)
                    .build());
        } finally {
            LOG.debug("Before updatePullMessageAfterRequest message id[{}] checkResult[{}]", messageId, checkResult);
            pullMessageService.updatePullMessageAfterRequest(userMessage, messageId, leg, checkResult);
            if (checkResult != WAITING_FOR_CALLBACK) {
                LOG.businessError(BUS_MESSAGE_PULL_REQUEST_RECEIVED_FAILED, throwable);
            } else {
                LOG.businessInfo(BUS_MESSAGE_PULL_REQUEST_RECEIVED_SUCCESS);
            }
            if (checkResult != ABORT) {
                try {
                    final MessageAttempt attempt = MessageAttemptBuilder.create()
                            .setMessageId(messageId)
                            .setAttemptStatus(attemptStatus)
                            .setAttemptError(attemptError)
                            .setStartDate(startDate)
                            .build();
                    attempt.setUserMessageEntityId(userMessage.getEntityId());
                    messageAttemptService.create(attempt);
                } catch (Exception e) {
                    LOG.error("Could not create the message attempt", e);
                }
            }
        }
        return soapMessage;
    }

    protected void validateBodyPayloads(String messageId, List<PartInfo> partInfoList, SecurityProfileConfiguration securityProfileConfiguration) {
        final Boolean isSoapBodyCheckEnabled = domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED);
        if (BooleanUtils.isFalse(isSoapBodyCheckEnabled)) {
            LOG.debug("SOAP Body validation is disabled, skipping the check");
            return;
        }

        //if soap body encryption is enabled, even if we don't have any payloads, the soap body will still be encrypted and not empty; in this case we block sending the message
        final boolean soapBodyEncryptionEnabled = securityProfileHelper.isSoapBodyEncryptionEnabled(securityProfileConfiguration.getEncryptionInEncryptionParts());
        if (soapBodyEncryptionEnabled) {
            throw new Fault(EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("SOAP Body must be empty according to the AS4 profile; payloads must be carried as separate MIME parts.")
                    .refToMessageId(messageId)
                    .mshRole(MSHRole.RECEIVING)
                    .build());
        }

        if (CollectionUtils.isEmpty(partInfoList)) {
            LOG.debug("No payloads found to validate for payloads in Soap body for the pull request, returning");
            return;
        }
        for (PartInfo partInfo : partInfoList) {
            if (partInfo.isInBody()) {
                LOG.error("Payload [{}] found in SOAP body, which is not allowed according to AS4 profile", partInfo.getHref());
                throw new Fault(EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message("SOAP Body must be empty according to the AS4 profile; payloads must be carried as separate MIME parts.")
                        .refToMessageId(messageId)
                        .mshRole(MSHRole.RECEIVING)
                        .build());
            }
        }

    }

    private SOAPMessage getSOAPFaultMessage(EbMS3Exception build) {
        try {
            return messageBuilder.buildSOAPFaultMessage(build.getFaultInfoError());
        } catch (EbMS3Exception e1) {
            throw new WebServiceException(e1);
        }
    }

    protected void verifySecurityPolicy(String messageId, PullContext pullContext, LegConfiguration leg, SecurityProfileConfiguration securityProfileConfiguration) throws EbMS3Exception {
        try {
            if (policyService.isSecurityPolicySet(securityProfileConfiguration)) {
                messageExchangeService.verifyReceiverCertificate(securityProfileConfiguration, leg, pullContext.getInitiator().getName());
                messageExchangeService.verifySenderCertificate(securityProfileConfiguration, leg, pullContext.getResponder().getName());
            }
        } catch (DomibusCertificateException dcEx) {
            LOG.error(dcEx.getMessage(), dcEx);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0101)
                    .message(dcEx.getMessage())
                    .refToMessageId(messageId)
                    .cause(dcEx)
                    .mshRole(MSHRole.SENDING)
                    .build();
        } catch (ConfigurationException e) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("Policy configuration invalid")
                    .refToMessageId(messageId)
                    .cause(e)
                    .mshRole(MSHRole.SENDING)
                    .build();
        }
    }

}
