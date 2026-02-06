package eu.domibus.core.message.pull;

import eu.domibus.api.ebms3.model.*;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.message.UserMessageException;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.PartInfo;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.ebms3.mapper.Ebms3Converter;
import eu.domibus.core.ebms3.sender.EbMS3MessageBuilder;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.generator.id.MessageIdGenerator;
import eu.domibus.core.message.*;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.multitenancy.DomibusDomainException;
import eu.domibus.core.plugin.notification.BackendNotificationService;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.pulling.PullRequestDao;
import eu.domibus.core.status.DomibusStatusService;
import eu.domibus.core.util.MessageUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.logging.MDCKey;
import eu.domibus.messaging.MessageConstants;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.Validate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import javax.xml.transform.TransformerException;
import jakarta.xml.ws.WebServiceException;
import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Set;

import static eu.domibus.logging.DomibusLogger.*;
import static eu.domibus.logging.DomibusLogger.MDC_ACTION;
import static eu.domibus.logging.DomibusLogger.MDC_CONVERSATION_ID;
import static eu.domibus.logging.DomibusLogger.MDC_FROM;
import static eu.domibus.logging.DomibusLogger.MDC_SERVICE;
import static eu.domibus.logging.DomibusLogger.MDC_TO;

/**
 * @author Thomas Dussart
 * @since 3.3
 * <p>
 * Jms listener in charge of sending pullrequest.
 */
@Component
public class PullRequestSender {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PullRequestSender.class);

    @Autowired
    protected MessageUtil messageUtil;

    @Autowired
    private MSHDispatcher mshDispatcher;

    @Autowired
    protected SoapEnvelopeValidator soapEnvelopeValidator;

    @Autowired
    private EbMS3MessageBuilder messageBuilder;

    @Autowired
    private UserMessageHandlerService userMessageHandlerService;

    @Autowired
    protected TestMessageValidator testMessageValidator;

    @Autowired
    private UserMessageErrorCreator userMessageErrorCreator;

    @Autowired
    private BackendNotificationService backendNotificationService;

    @Autowired
    private PModeProvider pModeProvider;

    @Autowired
    SecurityProfileProviderImpl securityProfileProvider;

    @Autowired
    private DomibusStatusService domibusStatusService;

    @Autowired
    private UserMessageDefaultService userMessageDefaultService;

    @Autowired
    private DomainContextProvider domainContextProvider;

    @Autowired
    protected Ebms3Converter ebms3Converter;

    @Autowired
    private PullFrequencyHelper pullFrequencyHelper;

    @Autowired
    private PullRequestDao pullRequestDao;

    @Autowired
    protected MessageIdGenerator messageIdGenerator;

    @Autowired
    protected UserMessagePayloadService userMessagePayloadService;

    @Timer(clazz = PullRequestSender.class, value = "outgoing_pull_request")
    @Counter(clazz = PullRequestSender.class, value = "outgoing_pull_request")
    @MDCKey({MDC_MESSAGE_ID, MDC_MESSAGE_ROLE, MDC_MESSAGE_ENTITY_ID, MDC_FROM, MDC_TO, MDC_SERVICE, MDC_ACTION, MDC_CONVERSATION_ID})
    public void processPullRequest(final Message map) {
        if (domibusStatusService.isNotReady()) {
            LOG.debug("Domibus is not ready, skipping sending pull request");
            discardOutgoingPullRequest(map);
            return;
        }
        LOG.clearCustomKeys();

        try {
            setDomainFromMessage(map);
        } catch (DomibusDomainException e) {
            LOG.warn("Could not set domain for pull request, jms message discarded", e);
            return;
        }

        LOG.debug("Initiate pull request sending");
        boolean notifyBusinessOnError = false;
        String messageId = null;
        String mpcName = null;
        UserMessage userMessage = null;
        List<PartInfo> partInfos = null;
        String pullRequestId = null;
        LegConfiguration legConfiguration = null;
        try {
            final String mpcQualifiedName = map.getStringProperty(PullContext.MPC);
            final String pModeKey = map.getStringProperty(PullContext.PMODE_KEY);
            final MessageExchangeConfiguration exchangeConfig = MessageExchangeConfiguration.fromPmodeKey(pModeKey);
            LOG.putMDC(DomibusLogger.MDC_FROM, exchangeConfig.getReceiverParty());
            LOG.putMDC(DomibusLogger.MDC_TO, exchangeConfig.getSenderParty());

            pullRequestId = map.getStringProperty(PullContext.PULL_REQUEST_ID);
            notifyBusinessOnError = Boolean.valueOf(map.getStringProperty(PullContext.NOTIFY_BUSINNES_ON_ERROR));
            Ebms3SignalMessage signalMessage = new Ebms3SignalMessage();
            Ebms3PullRequest pullRequest = new Ebms3PullRequest();
            pullRequest.setMpc(mpcQualifiedName);
            signalMessage.setPullRequest(pullRequest);
            Ebms3MessageInfo messageInfo = new Ebms3MessageInfo();
            messageInfo.setMessageId(this.messageIdGenerator.generatePullRequestMessageId());
            messageInfo.setTimestamp(new Date());
            signalMessage.setMessageInfo(messageInfo);

            LOG.debug("Sending pull request [{}] with mpc:[{}]", messageInfo.getMessageId(), mpcQualifiedName);

            legConfiguration = pModeProvider.getLegConfigurationByName(exchangeConfig.getLeg());
            mpcName = legConfiguration.getDefaultMpc().getName();
            Party receiverParty = pModeProvider.getPartyByName(exchangeConfig.getReceiverParty());
            LOG.trace("Build soap message");

            SOAPMessage soapMessage = messageBuilder.buildSOAPMessage(signalMessage, null);
            LOG.trace("Send soap message");

            SecurityProfileConfiguration securityProfileConfiguration;
            try {
                securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(legConfiguration.getSecurity().getSecurityProfile());
                Validate.notNull(securityProfileConfiguration, "Security configuration was not found");
            } catch (final SecurityProfileException | NullPointerException e) {
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message("No security configuration found")
                        .mshRole(MSHRole.RECEIVING)
                        .cause(e)
                        .build();
            }

            final SOAPMessage response = mshDispatcher.dispatch(soapMessage, receiverParty.getEndpoint(), false, securityProfileConfiguration, legConfiguration, pModeKey);
            Ebms3Messaging ebms3Messaging = messageUtil.getMessage(response);

            if (ebms3Messaging.getUserMessage() == null && ebms3Messaging.getSignalMessage() != null) {
                LOG.trace("No message for sent pull request [{}] with mpc:[{}]", signalMessage.getMessageInfo() == null ? null : signalMessage.getMessageInfo().getMessageId(), mpcQualifiedName);
                pullFrequencyHelper.increaseError(mpcName);
                logError(ebms3Messaging.getSignalMessage());
                return;
            }

            userMessage = ebms3Converter.convertFromEbms3(ebms3Messaging.getUserMessage());
            UserMessageDefaultService.setMDCContext(userMessage);
            messageId = userMessage.getMessageId();
            LOG.trace("Message [{}] received in response to pull request [{}] with mpc:[{}]", messageId, signalMessage.getMessageInfo() == null ? null : signalMessage.getMessageInfo().getMessageId(), mpcQualifiedName);

            soapEnvelopeValidator.validateIfSoapBodyIsEmpty(response.getSOAPPart().getEnvelope(), messageId);

            pullFrequencyHelper.success(legConfiguration.getDefaultMpc().getName());

            partInfos = userMessagePayloadService.handlePayloads(response, ebms3Messaging, null);
            handleResponse(response, userMessage, partInfos, securityProfileConfiguration.getSecurityProfile());

            try {
                LOG.debug("Schedule sending pull receipt for message [{}]", messageId);
                userMessageDefaultService.scheduleSendingPullReceipt(messageId, userMessage.getEntityId(), pModeKey);
            } catch (Exception ex) {
                LOG.warn("Message[{}] exception while sending receipt asynchronously.", messageId, ex);
            }
        } catch (TransformerException | SOAPException | IOException | JAXBException | JMSException e) {
            LOG.error(e.getMessage(), e);
            throw new UserMessageException(DomibusCoreErrorCode.DOM_001, "Error handling new UserMessage", e);
        } catch (final EbMS3Exception e) {
            try {
                if (notifyBusinessOnError && userMessage != null) {
                    boolean notifyAsyncLegConfiguration = legConfiguration != null && BooleanUtils.toBoolean(legConfiguration.isAsyncNotification());
                    backendNotificationService.notifyMessageReceivedFailure(userMessage, userMessageErrorCreator.createErrorResult(e), notifyAsyncLegConfiguration);
                }
            } catch (Exception ex) {
                LOG.businessError(DomibusMessageCode.BUS_BACKEND_NOTIFICATION_FAILED, ex, messageId);
            }
            checkConnectionProblem(e, mpcName);
        } finally {
            LOG.trace("Delete pull request with UUID:[{}]", pullRequestId);
            pullRequestDao.deletePullRequest(pullRequestId);
        }
    }

    private void discardOutgoingPullRequest(Message map) {
        // if we receive the jms message before we're ready to send the PR, we need to remove the PR from the db;
        // otherwise Domibus will keep counting it as an ongoing PR and at some point it will reach the max number of ongoing PRs and block all new PRs
        try {
            setDomainFromMessage(map);
        } catch (Exception ex) {
            LOG.warn("Could not set domain for pull request", ex);
        }
        final String pullRequestId;
        try {
            pullRequestId = map.getStringProperty(PullContext.PULL_REQUEST_ID);
        } catch (JMSException e) {
            LOG.error("Could not get pull request id from jms message:", e);
            return;
        }

        LOG.warn("Discarding pull request with UUID:[{}]", pullRequestId);
        pullRequestDao.deletePullRequest(pullRequestId);
    }

    private void setDomainFromMessage(Message map) {
        final String domainCode;
        try {
            domainCode = map.getStringProperty(MessageConstants.DOMAIN);
        } catch (JMSException e) {
            LOG.error("Could not get domain from pull request jms message:", e);
            throw new DomibusDomainException("Could not get domain from pull request jms message", e);
        }
        try {
            domainContextProvider.setCurrentDomainWithValidation(domainCode);
        } catch (DomibusDomainException ex) {
            LOG.error("Invalid domain: [{}]", domainCode, ex);
            throw ex;
        }
    }

    protected void handleResponse(final SOAPMessage response, UserMessage userMessage, List<PartInfo> partInfos, SecurityProfile securityProfile) throws TransformerException, SOAPException, IOException, JAXBException, EbMS3Exception {
        LOG.trace("handle message");

        // Find legConfiguration for the received UserMessage
        MessageExchangeConfiguration exchangeConfig = pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.RECEIVING, ProcessingType.PULL, securityProfile, null);
        LOG.debug("Message exchange configuration for received userMessage is [{}]", exchangeConfig);

        userMessageHandlerService.handleNewUserMessage(exchangeConfig, ProcessingType.PULL, response, userMessage, null, partInfos);

        Boolean testMessage = testMessageValidator.checkTestMessage(userMessage);
        LOG.businessInfo(testMessage ? DomibusMessageCode.BUS_TEST_MESSAGE_RECEIVED : DomibusMessageCode.BUS_MESSAGE_RECEIVED,
                ProcessingType.PULL,
                userMessage.getPartyInfo().getFromParty(),
                userMessage.getPartyInfo().getToParty());
    }

    private void logError(Ebms3SignalMessage signalMessage) {
        Set<Ebms3Error> error = signalMessage.getError();
        for (Ebms3Error error1 : error) {
            LOG.info(error1.getErrorCode() + " " + error1.getShortDescription());
        }
    }

    private void checkConnectionProblem(EbMS3Exception e, String mpcName) {
        if (e.getEbMS3ErrorCode() == ErrorCode.EbMS3ErrorCode.EBMS_0005) {
            LOG.warn("ConnectionFailure ", e);
            pullFrequencyHelper.increaseError(mpcName);
        } else {
            throw new WebServiceException(e);
        }
    }
}
