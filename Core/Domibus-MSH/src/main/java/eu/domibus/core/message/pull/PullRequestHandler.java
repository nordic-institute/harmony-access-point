package eu.domibus.core.message.pull;

import eu.domibus.api.message.attempt.MessageAttempt;
import eu.domibus.api.message.attempt.MessageAttemptBuilder;
import eu.domibus.api.message.attempt.MessageAttemptService;
import eu.domibus.api.message.attempt.MessageAttemptStatus;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageType;
import eu.domibus.api.model.PartInfo;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.api.security.ChainCertificateInvalidException;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.ebms3.sender.EbMS3MessageBuilder;
import eu.domibus.core.ebms3.sender.client.DispatchClientDefaultProvider;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.ebms3.ws.policy.PolicyService;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.message.MessageExchangeService;
import eu.domibus.core.message.PartInfoDao;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.message.reliability.ReliabilityChecker;
import eu.domibus.core.message.reliability.ReliabilityMatcher;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.Validate;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.xml.soap.SOAPMessage;
import javax.xml.ws.WebServiceException;
import java.sql.Timestamp;
import java.util.List;

import static eu.domibus.core.message.reliability.ReliabilityChecker.CheckResult.*;
import static eu.domibus.logging.DomibusMessageCode.BUS_MESSAGE_PULL_REQUEST_RECEIVED_FAILED;
import static eu.domibus.logging.DomibusMessageCode.BUS_MESSAGE_PULL_REQUEST_RECEIVED_SUCCESS;

/**
 * @author Thomas Dussart
 * @since 3.3
 */


@Component
public class PullRequestHandler {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PullRequestHandler.class);

    @Autowired
    private UserMessageDao userMessageDao;

    @Autowired
    PolicyService policyService;

    @Autowired
    private PartInfoDao partInfoDao;

    @Autowired
    private EbMS3MessageBuilder messageBuilder;

    @Autowired
    private ReliabilityMatcher pullRequestMatcher;

    @Autowired
    private MessageAttemptService messageAttemptService;

    @Autowired
    private MessageExchangeService messageExchangeService;

    @Autowired
    private ReliabilityChecker reliabilityChecker;

    @Autowired
    private PullMessageService pullMessageService;

    @Autowired
    DomainContextProvider domainContextProvider;

    @Autowired
    private SecurityProfileProviderImpl securityProfileProvider;

    public SOAPMessage handlePullRequest(String messageId, PullContext pullContext, String refToMessageId) {
        if (messageId != null) {
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ID, messageId);
            LOG.info("Message id [{}] for received pull request [{}] with pull context mpc [{}]", messageId, refToMessageId, pullContext.getMpcQualifiedName());
            return handleRequest(messageId, pullContext);
        } else {
            LOG.trace("No message for received pull request [{}] with pull context mpc [{}]", refToMessageId, pullContext.getMpcQualifiedName());
            return notifyNoMessage(pullContext, refToMessageId);
        }
    }

    SOAPMessage notifyNoMessage(PullContext pullContext, String refToMessageId) {
        return messageBuilder.getSoapMessage(EbMS3ExceptionBuilder.getInstance()
                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0006)
                .message("There is no message available for\npulling from this MPC at this moment.")
                .refToMessageId(refToMessageId)
                .build());
    }

    public SOAPMessage handleRequest(String messageId, PullContext pullContext) {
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

            LOG.debug("Found mesage [{}] with SENDING role", userMessage);
            //[EDELIVERY-12876] PULL refactoring the leg should be determined based on the UserMessage
            leg = pullContext.filterLegOnMpc();
            try {
                String initiatorPartyName = null;
                final String mpc = userMessage.getMpcValue();
                if (pullContext.getInitiator() != null) {
                    LOG.debug("Get initiator from pull context");
                    initiatorPartyName = pullContext.getInitiator().getName();
                } else if (initiatorPartyName == null && messageExchangeService.forcePullOnMpc(mpc)) {
                    LOG.debug("Extract initiator from mpc");
                    initiatorPartyName = messageExchangeService.extractInitiator(mpc);
                }
                LOG.info("Initiator is [{}]", initiatorPartyName);

                SecurityProfileConfiguration securityProfileConfiguration;
                try {
                    securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(domainContextProvider.getCurrentDomain(), leg.getSecurity().getSecurityProfile());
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
                    messageExchangeService.verifyReceiverCertificate(securityProfileConfiguration, leg, initiatorPartyName);
                    messageExchangeService.verifySenderCertificate(securityProfileConfiguration, leg, pullContext.getResponder().getName());
                }
                //[EDELIVERY-12876] PULL refactoring this method was already called above
                leg = pullContext.filterLegOnMpc();

                final List<PartInfo> partInfoList = partInfoDao.findPartInfoByUserMessageEntityId(userMessage.getEntityId());
                soapMessage = messageBuilder.buildSOAPMessage(userMessage, partInfoList, leg);
                PhaseInterceptorChain.getCurrentMessage().getExchange().put(MSHDispatcher.MESSAGE_TYPE_OUT, MessageType.USER_MESSAGE);
                if (pullRequestMatcher.matchReliableCallBack(leg.getReliability()) && leg.getReliability().isNonRepudiation()) {
                    PhaseInterceptorChain.getCurrentMessage().getExchange().put(DispatchClientDefaultProvider.MESSAGE_ID, messageId);
                    PhaseInterceptorChain.getCurrentMessage().getExchange().put(DispatchClientDefaultProvider.MESSAGE_ROLE, userMessage.getMshRole().getRole().name());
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
            try {
                soapMessage = messageBuilder.buildSOAPFaultMessage(e.getFaultInfoError());
            } catch (EbMS3Exception e1) {
                throw new WebServiceException(e1);
            }
        } catch (Throwable e) { // NOSONAR: This was done on purpose.
            throwable = e;
            LOG.error("Error occurred when handling pull request for message with ID [{}]", messageId, e);
            attemptError = e.getMessage();
            attemptStatus = MessageAttemptStatus.ERROR;
            throw e;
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

}
