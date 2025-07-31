package eu.domibus.core.ebms3.sender;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.message.SignalMessageSoapEnvelopeSpiDelegate;
import eu.domibus.api.message.UserMessageSoapEnvelopeSpiDelegate;
import eu.domibus.api.message.attempt.MessageAttempt;
import eu.domibus.api.message.attempt.MessageAttemptStatus;
import eu.domibus.api.model.*;
import eu.domibus.api.party.PartyNotReachableException;
import eu.domibus.api.pmode.PModeService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.ChainCertificateInvalidException;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.ebms3.ws.policy.PolicyService;
import eu.domibus.core.error.ErrorLogService;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.MessageExchangeService;
import eu.domibus.core.message.UserMessageServiceHelper;
import eu.domibus.core.message.reliability.ReliabilityChecker;
import eu.domibus.core.message.reliability.ReliabilityDTOBuilder;
import eu.domibus.core.message.reliability.ReliabilityService;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusMessageCode;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Validate;
import org.apache.cxf.interceptor.Fault;
import org.hibernate.loader.plan.build.internal.LoadGraphLoadPlanBuildingStrategy;
import org.springframework.beans.factory.annotation.Autowired;

import javax.xml.soap.SOAPMessage;
import javax.xml.ws.soap.SOAPFaultException;
import java.sql.Timestamp;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_LOOKUP_SOURCE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY;
import static eu.domibus.core.message.reliability.ReliabilityServiceImpl.SUCCESS;
import static eu.domibus.logging.DomibusMessageCode.BUS_MESSAGE_RECEIPT_RECEIVED_FAILED;
import static eu.domibus.logging.DomibusMessageCode.BUS_MESSAGE_RECEIPT_RECEIVED_SUCCESS;

/**
 * Common logic for sending AS4 messages to C3
 *
 * @author Cosmin Baciu
 * @since 4.1
 */
public abstract class AbstractUserMessageSender implements MessageSender {

    @Autowired
    protected UserMessageSoapEnvelopeSpiDelegate userMessageSoapEnvelopeSpiDelegate;

    @Autowired
    protected PModeProvider pModeProvider;

    @Autowired
    protected PModeService pModeService;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected SoapUtil soapUtil;

    @Autowired
    protected MSHDispatcher mshDispatcher;

    @Autowired
    protected EbMS3MessageBuilder messageBuilder;

    @Autowired
    protected ReliabilityChecker reliabilityChecker;

    @Autowired
    protected ResponseHandler responseHandler;

    @Autowired
    protected MessageExchangeService messageExchangeService;

    @Autowired
    protected PolicyService policyService;

    @Autowired
    protected ReliabilityService reliabilityService;

    @Autowired
    private ErrorLogService errorLogService;

    @Autowired
    protected UserMessageServiceHelper userMessageServiceHelper;

    @Autowired
    MessageSenderService messageSenderService;

    @Autowired
    SignalMessageSoapEnvelopeSpiDelegate signalMessageSoapEnvelopeSpiDelegate;

    @Autowired
    SecurityProfileProviderImpl securityProfileProvider;

    @Override
    @Timer(clazz = AbstractUserMessageSender.class, value = "outgoing_user_message")
    @Counter(clazz = AbstractUserMessageSender.class, value = "outgoing_user_message")
    public void sendMessage(final UserMessage userMessage, final UserMessageLog userMessageLog) {
        String messageId = userMessage.getMessageId();

        MessageAttempt attempt = new MessageAttempt();
        attempt.setMessageId(messageId);
        attempt.setStartDate(new Timestamp(System.currentTimeMillis()));
        attempt.setStatus(MessageAttemptStatus.SUCCESS);

        ReliabilityChecker.CheckResult reliabilityCheckResult = ReliabilityChecker.CheckResult.SEND_FAIL;
        ResponseResult responseResult = null;
        SOAPMessage responseSoapMessage = null;
        String requestRawXMLMessage = null;

        LegConfiguration legConfiguration = null;
        final MessageExchangeConfiguration messageExchangeConfiguration;

        ReliabilityDTOBuilder reliabilityDTOBuilder = ReliabilityDTOBuilder.builder()
                .userMessage(userMessage)
                .userMessageLog(userMessageLog);
        try {
            try {
                validateBeforeSending(userMessage);
            } catch (DomibusCoreException e) {
                getLog().error("Validation exception: message [{}] will not be send", messageId, e);
                attempt.setError(e.getMessage());
                attempt.setStatus(MessageAttemptStatus.ABORT);
                // this flag is used in the final clause
                reliabilityCheckResult = ReliabilityChecker.CheckResult.ABORT;
                return;
            }

            final DynamicDiscoveryValueSource dynamicDiscoveryValueSource = getDynamicDiscoveryValueSource(userMessageLog.getDynamicDiscoveryValueSource());
            messageExchangeConfiguration = pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, ProcessingType.PUSH, null, dynamicDiscoveryValueSource);
            getLog().debug("PMode found [{}]", messageExchangeConfiguration);
            legConfiguration = pModeProvider.getLegConfigurationByName(messageExchangeConfiguration.getLeg());

            try {
                smartCheckDestinationParty(userMessage, userMessageLog);
            } catch (PartyNotReachableException e) {
                getLog().debug("Retry attempt for message [{}] skipped because destination party [{}] is not yet reachable. Calculating the next attempt ...", userMessage.getMessageId(), userMessage.getPartyInfo().getToParty());
                attempt.setError("Destination party not reachable");
                attempt.setStatus(MessageAttemptStatus.ERROR);
                // this flag is used in the final clause
                reliabilityCheckResult = ReliabilityChecker.CheckResult.SEND_FAIL;
                return;
            }

            getLog().debug("Message exchange configuration is [{}]", messageExchangeConfiguration);
            Party sendingParty = pModeProvider.getPartyByName(messageExchangeConfiguration.getSenderParty());
            Validate.notNull(sendingParty, "Initiator party was not found");
            Party receiverParty = pModeProvider.getPartyByName(messageExchangeConfiguration.getReceiverParty());
            Validate.notNull(receiverParty, "Responder party was not found");


            SecurityProfileConfiguration securityProfileConfiguration;
            try {
                //get the security profile configured in the receiver party or in the leg configuration
                final String configuredSecurityProfile = getSecurityProfile(legConfiguration, receiverParty);

                //set the security profile in the user message log to be saved in the database
                userMessageLog.setSecurityProfile(configuredSecurityProfile);
                securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(configuredSecurityProfile);
                Validate.notNull(securityProfileConfiguration, "Security Profile configuration was not found for security profile: " + configuredSecurityProfile);
            } catch (final SecurityProfileException | NullPointerException e) {
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message("No security configuration found")
                        .mshRole(MSHRole.SENDING)
                        .cause(e)
                        .build();
            }

            if (!policyService.isNoSecurityPolicy(securityProfileConfiguration)) {
                try {
                    messageExchangeService.verifyReceiverCertificate(securityProfileConfiguration, legConfiguration, receiverParty.getName());
                    messageExchangeService.verifySenderCertificate(securityProfileConfiguration, legConfiguration, sendingParty.getName());
                } catch (ChainCertificateInvalidException cciEx) {
                    getLog().securityError(DomibusMessageCode.SEC_INVALID_X509CERTIFICATE, cciEx);
                    attempt.setError(cciEx.getMessage());
                    attempt.setStatus(MessageAttemptStatus.ERROR);
                    // this flag is used in the finally clause
                    reliabilityCheckResult = ReliabilityChecker.CheckResult.SEND_FAIL;
                    getLog().error("Cannot handle request for message:[{}], Certificate is not valid or it has been revoked ", messageId, cciEx);
                    errorLogService.createErrorLog(messageId, ErrorCode.EBMS_0004, cciEx.getMessage(), MSHRole.SENDING, userMessage);
                    return;
                }
            }

            getLog().debug("PMode found : [{}]", messageExchangeConfiguration);
            SOAPMessage requestSoapMessage = createSOAPMessage(userMessage, legConfiguration);

            String receiverUrl = pModeService.getReceiverPartyEndpoint(receiverParty.getName(), receiverParty.getEndpoint(), userMessageServiceHelper.getFinalRecipientValue(userMessage), dynamicDiscoveryValueSource);
            requestSoapMessage = userMessageSoapEnvelopeSpiDelegate.beforeSigningAndEncryption(requestSoapMessage);
            responseSoapMessage = mshDispatcher.dispatch(requestSoapMessage, receiverUrl, securityProfileConfiguration, legConfiguration, messageExchangeConfiguration.getPmodeKey());
            signalMessageSoapEnvelopeSpiDelegate.afterReceiving(responseSoapMessage);

            requestRawXMLMessage = soapUtil.getRawXMLMessage(requestSoapMessage);
            responseResult = responseHandler.verifyResponse(responseSoapMessage, messageId);

            reliabilityCheckResult = reliabilityChecker.check(requestSoapMessage, responseSoapMessage, responseResult, legConfiguration.getReliability());
        } catch (final SOAPFaultException soapFEx) {
            getLog().error("A SOAP fault occurred when sending message with ID [{}]", messageId, soapFEx);
            if (soapFEx.getCause() instanceof Fault && soapFEx.getCause().getCause() instanceof EbMS3Exception) {
                reliabilityChecker.handleEbms3Exception((EbMS3Exception) soapFEx.getCause().getCause(), userMessage);
            }
            attempt.setError(soapFEx.getMessage());
            attempt.setStatus(MessageAttemptStatus.ERROR);
            reliabilityDTOBuilder.throwable(soapFEx);
        } catch (final EbMS3Exception e) {
            getLog().error("EbMS3 exception occurred when sending message with ID [{}]", messageId, e);
            reliabilityChecker.handleEbms3Exception(e, userMessage);
            attempt.setError(e.getMessage());
            attempt.setStatus(MessageAttemptStatus.ERROR);
            reliabilityDTOBuilder.throwable(e);
        } catch (Throwable t) {
            //NOSONAR: Catching Throwable is done on purpose in order to even catch out of memory exceptions in case large files are sent.
            getLog().error("Error occurred when sending message with ID [{}]", messageId, t);
            attempt.setError(t.getMessage());
            attempt.setStatus(MessageAttemptStatus.ERROR);
            reliabilityDTOBuilder.throwable(t);
        } finally {
            final Boolean isTestMessage = userMessage.isTestMessage();
            if (isTestMessage) {
                String destinationParty = userMessage.getPartyInfo().getToParty();
                if (reliabilityService.isSmartRetryEnabledForParty(destinationParty)) {
                    reliabilityService.updatePartyState(attempt.getStatus().name(), destinationParty);
                }
            }
            reliabilityDTOBuilder
                    .reliabilityCheckStatus(reliabilityCheckResult)
                    .requestRawXMLMessage(requestRawXMLMessage)
                    .responseSoapMessage(responseSoapMessage)
                    .responseResult(responseResult)
                    .legConfiguration(legConfiguration)
                    .attempt(attempt);

            getLog().debug("Finally handle reliability");
            reliabilityService.handleReliability(reliabilityDTOBuilder.build());
            if (ReliabilityChecker.CheckResult.OK == reliabilityCheckResult) {
                getLog().businessInfo(BUS_MESSAGE_RECEIPT_RECEIVED_SUCCESS, ProcessingType.PUSH);
                getLog().businessInfo(isTestMessage ? DomibusMessageCode.BUS_TEST_MESSAGE_SEND_SUCCESS : DomibusMessageCode.BUS_MESSAGE_SEND_SUCCESS,
                        ProcessingType.PUSH,
                        userMessage.getPartyInfo().getFromParty(), userMessage.getPartyInfo().getToParty());
            } else {
                getLog().businessError(BUS_MESSAGE_RECEIPT_RECEIVED_FAILED, null, ProcessingType.PUSH);
            }
        }
    }

    protected DynamicDiscoveryValueSource getDynamicDiscoveryValueSource(DynamicDiscoveryValueSource userProvidedDynamicDiscoveryValueSource) {
        if (BooleanUtils.isFalse(domibusPropertyProvider.getBooleanProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY))) {
            getLog().debug("Dynamic discovery is disabled, no dynamic discovery value source will be retrieved");
            return null;
        }

        DynamicDiscoveryValueSource dynamicDiscoveryValueSource = null;
        //if the user didn't provide a dynamicDiscoveryValueSource from the plugins, we use the default one
        if (userProvidedDynamicDiscoveryValueSource == null) {
            final String dynamicDiscoveryLookupSourceConfigurationValue = domibusPropertyProvider.getProperty(DOMIBUS_DYNAMICDISCOVERY_LOOKUP_SOURCE);
            dynamicDiscoveryValueSource = DynamicDiscoveryValueSource.valueOf(dynamicDiscoveryLookupSourceConfigurationValue);
            getLog().debug("Retrieved the configured dynamic discovery lookup source [{}]", dynamicDiscoveryValueSource);
        }
        getLog().debug("Using dynamic discovery value source [{}] for dynamic discovery", dynamicDiscoveryValueSource);
        return dynamicDiscoveryValueSource;
    }

    /**
     * When dynamic discovery is performed and the receiver party is added dynamically in the PMode, we determine the security profile discovered based on the transport profile from the SMP Document
     * and the configured security profiles in domibus.properties. The determined security profile is saved on the receiver party added dynamically in the PMode.
     *
     * @param legConfiguration The leg configuration used for sending the message
     * @param receiverParty    The receiver party to which the message is sent
     * @return The security profile to be used for sending the message
     */
    protected String getSecurityProfile(LegConfiguration legConfiguration, Party receiverParty) {
        final String receiverPartySecurityProfile = receiverParty.getSecurityProfile();
        if (StringUtils.isNotBlank(receiverPartySecurityProfile)) {
            getLog().info("Using security profile [{}] configured in the receiver party [{}]", receiverPartySecurityProfile, receiverParty.getName());
            return receiverPartySecurityProfile;
        }

        final String securityProfileConfiguredInPmodeLeg = legConfiguration.getSecurity().getSecurityProfile();
        if (StringUtils.isNotBlank(securityProfileConfiguredInPmodeLeg)) {
            getLog().info("Using security profile [{}] configured in the PMode leg [{}]", securityProfileConfiguredInPmodeLeg, legConfiguration.getName());
            return securityProfileConfiguredInPmodeLeg;
        }
        getLog().debug("No security profile configured in the PMode leg [{}] or receiver party [{}]", legConfiguration.getName(), receiverParty.getName());
        return null; // default security profile will be used
    }

    protected void validateBeforeSending(final UserMessage userMessage) {
        //can be overridden by child implementations
    }

    /**
     * If smart retry feature is activated then check the reachability of the destination party and
     * if not reachable avoid sending the user message.
     *
     * @param userMessage
     * @throws PartyNotReachableException if destination party connectivity status is not SUCCESS (set by monitoring feature)
     */
    protected void smartCheckDestinationParty(final UserMessage userMessage, final UserMessageLog userMessageLog) {
        String destinationPartyName = userMessage.getPartyInfo().getToParty();
        if (reliabilityService.isSmartRetryEnabledForParty(destinationPartyName)) {
            MessageStatus messageStatus = messageSenderService.getMessageStatus(userMessageLog);
            if (MessageStatus.WAITING_FOR_RETRY == messageStatus) {
                // check if the destination is available. If not, then don't do the retry (see EDELIVERY-9563, EDELIVERY-9084)
                if (!reliabilityService.isPartyReachable(destinationPartyName)) {
                    getLog().debug("Destination party [{}] is not reachable (connectivity status: [{}])",
                            destinationPartyName, messageStatus.name());
                    throw new PartyNotReachableException(DomibusCoreErrorCode.DOM_010, messageStatus.name());
                } else {
                    getLog().info("Monitored party [{}] connectivity status is: [{}]", destinationPartyName, SUCCESS);
                }
            }
        }
    }

    protected abstract SOAPMessage createSOAPMessage(final UserMessage userMessage, LegConfiguration legConfiguration) throws EbMS3Exception;

    protected abstract DomibusLogger getLog();
}
