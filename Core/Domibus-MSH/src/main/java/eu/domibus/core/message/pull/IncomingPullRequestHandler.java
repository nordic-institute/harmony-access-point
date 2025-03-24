package eu.domibus.core.message.pull;

import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.ebms3.model.Ebms3MessagingWithSecurityProfileMetadata;
import eu.domibus.api.ebms3.model.Ebms3PullRequest;
import eu.domibus.api.message.attempt.MessageAttempt;
import eu.domibus.api.message.attempt.MessageAttemptBuilder;
import eu.domibus.api.message.attempt.MessageAttemptService;
import eu.domibus.api.message.attempt.MessageAttemptStatus;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageType;
import eu.domibus.api.model.PartInfo;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.security.ChainCertificateInvalidException;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Party;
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
import org.apache.commons.lang3.Validate;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.xml.soap.SOAPException;
import javax.xml.soap.SOAPMessage;
import javax.xml.ws.WebServiceException;
import java.sql.Timestamp;
import java.util.List;

import static eu.domibus.core.message.reliability.ReliabilityChecker.CheckResult.ABORT;
import static eu.domibus.core.message.reliability.ReliabilityChecker.CheckResult.WAITING_FOR_CALLBACK;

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
    private  PolicyService policyService;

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

    @Override
    @Timer(clazz = IncomingPullRequestHandler.class, value = "incoming_pull_request")
    @Counter(clazz = IncomingPullRequestHandler.class, value = "incoming_pull_request")
    public SOAPMessage processMessage(SOAPMessage request, Ebms3MessagingWithSecurityProfileMetadata ebms3MessagingWithSecurityProfileMetadata) throws EbMS3Exception {
        Ebms3Messaging messaging = ebms3MessagingWithSecurityProfileMetadata.getEbms3Messaging();
        Ebms3PullRequest pullRequest = messaging.getSignalMessage().getPullRequest();

        String refToMessageId = messaging.getSignalMessage().getMessageInfo() == null ? null :
                messaging.getSignalMessage().getMessageInfo().getMessageId();

        final MessageExchangeConfiguration exchangeConfig;
        try {
            String pmodeKey = (String) request.getProperty(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY);
            exchangeConfig = MessageExchangeConfiguration.fromPmodeKey(pmodeKey);
        } catch (SOAPException e) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0004)
                    .message("Invalid incoming pull request.")
                    .refToMessageId(refToMessageId)
                    .build();
        }

        authorizationService.authorizePullRequest(request, pullRequest.getMpc());

        LOG.trace("Incoming pull request with id [{}] and mpc [{}] and message exchange configuration [{}]", refToMessageId, pullRequest.getMpc(), exchangeConfig);

        final SOAPMessage soapMessage = handleIncomingPullRequest(exchangeConfig, pullRequest.getMpc(), refToMessageId);
        LOG.trace("returning pull request message.");
        return soapMessage;
    }

    protected SOAPMessage handleIncomingPullRequest(MessageExchangeConfiguration exchangeConfig, String mpcAttribute, String refToMessageId) {
        Party initiatorParty = pModeProvider.getPartyByName(exchangeConfig.getReceiverParty());

        LOG.debug("Retrieve ready to pull User message for mpc: [{}] and initiator: [{}]", mpcAttribute, initiatorParty);
        String messageId = messageExchangeService.retrieveReadyToPullUserMessageId(mpcAttribute, initiatorParty);
        if (messageId == null) {
            LOG.trace("No message for received pull request [{}] with pull context mpc [{}]", refToMessageId, mpcAttribute);
            return prepareNoMessageResponse(exchangeConfig, refToMessageId);
        }

        LOG.info("Message id [{}] for received pull request [{}] with pull context mpc [{}] and initiator [{}]", messageId, refToMessageId, mpcAttribute, initiatorParty.getName());
        return prepareUserMessageResponse(messageId, exchangeConfig);
    }

    protected SOAPMessage prepareNoMessageResponse(MessageExchangeConfiguration exchangeConfig, String refToMessageId) {
        return messageBuilder.getSoapMessage(EbMS3ExceptionBuilder.getInstance()
                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0006)
                .message("There is no message available for\npulling from this MPC at this moment.")
                .refToMessageId(refToMessageId)
                .build());
    }

    protected SOAPMessage prepareUserMessageResponse(String messageId, MessageExchangeConfiguration exchangeConfig) {
        LegConfiguration leg = null;
        ReliabilityChecker.CheckResult checkResult = ReliabilityChecker.CheckResult.PULL_FAILED;
        MessageAttemptStatus attemptStatus = MessageAttemptStatus.SUCCESS;
        String attemptError = null;
        final Timestamp startDate = new Timestamp(System.currentTimeMillis());
        SOAPMessage soapMessage = null;
        UserMessage userMessage = null;
        try {
            userMessage = userMessageDao.findByMessageId(messageId, MSHRole.SENDING);
            LOG.debug("Found mesage [{}] with SENDING role", userMessage);
            //[EDELIVERY-12876] PULL refactoring the leg should be determined based on the UserMessage
            leg = pModeProvider.getLegConfigurationByName(exchangeConfig.getLeg());
            // TODO: call again pModeProvider.findUserMessageExchangeContext() for the userMessage
            try {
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

                if (policyService.isSecurityPolicySet(securityProfileConfiguration)) {
                    messageExchangeService.verifyReceiverCertificate(securityProfileConfiguration, leg, exchangeConfig.getReceiverParty());
                    messageExchangeService.verifySenderCertificate(securityProfileConfiguration, leg, exchangeConfig.getSenderParty());
                }
                //[EDELIVERY-12876] PULL refactoring - we need the leg for the outgoing usermessage at this point

                final List<PartInfo> partInfoList = partInfoDao.findPartInfoByUserMessageEntityId(userMessage.getEntityId());
                soapMessage = messageBuilder.buildSOAPMessage(userMessage, partInfoList, leg);
                PhaseInterceptorChain.getCurrentMessage().getExchange().put(MSHDispatcher.MESSAGE_TYPE_OUT, MessageType.USER_MESSAGE);
                if (pullRequestMatcher.matchReliableCallBack(leg.getReliability()) &&
                        leg.getReliability().isNonRepudiation()) {
                    PhaseInterceptorChain.getCurrentMessage().getExchange().put(DispatchClientDefaultProvider.MESSAGE_ID, messageId);
                    PhaseInterceptorChain.getCurrentMessage().getExchange()
                            .put(DispatchClientDefaultProvider.MESSAGE_ROLE, userMessage.getMshRole().getRole().name());
                }
                checkResult = WAITING_FOR_CALLBACK;
                LOG.info("Sending message");
                return soapMessage;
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

        } catch (ChainCertificateInvalidException e) {
            checkResult = ABORT;
            LOG.debug("Skipped checking the reliability for message [{}]: message sending has been aborted", messageId);
            LOG.error("Cannot handle pullrequest for message:[{}], Receiver:[{}] certificate is not valid or it has been revoked ", messageId, exchangeConfig.getReceiverParty(), e);
        } catch (EbMS3Exception e) {
            LOG.error("EbMS3 exception occurred when handling pull request for message with ID [{}]", messageId, e);
            attemptError = e.getMessage();
            attemptStatus = MessageAttemptStatus.ERROR;
            reliabilityChecker.handleEbms3Exception(e, userMessage);
            try {
                soapMessage = messageBuilder.buildSOAPFaultMessage(e.getFaultInfoError());
            } catch (EbMS3Exception e1) {
                throw new WebServiceException(e1);
            }
        } catch (Throwable e) { // NOSONAR: This was done on purpose.
            LOG.error("Error occurred when handling pull request for message with ID [{}]", messageId, e);
            attemptError = e.getMessage();
            attemptStatus = MessageAttemptStatus.ERROR;
            throw e;
        } finally {
            LOG.debug("Before updatePullMessageAfterRequest message id[{}] checkResult[{}]", messageId, checkResult);
            pullMessageService.updatePullMessageAfterRequest(userMessage, messageId, leg, checkResult);
            if (checkResult != ABORT) {
                try {
                    final MessageAttempt attempt = MessageAttemptBuilder.create()
                            .setMessageId(messageId)
                            .setAttemptStatus(attemptStatus)
                            .setAttemptError(attemptError)
                            .setStartDate(startDate).build();
                    attempt.setUserMessageEntityId(userMessage.getEntityId());
                    messageAttemptService.create(attempt);
                } catch (Exception e) {
                    LOG.error("Could not create the message attempt", e);
                }
            }
        }
        return soapMessage;
    }

}
