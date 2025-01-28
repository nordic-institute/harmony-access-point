package eu.domibus.core.ebms3.receiver;

import eu.domibus.api.ebms3.model.Ebms3Error;
import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.ebms3.model.Ebms3MessagingWithSecurityProfileMetadata;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.SecurityProfileProvider;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.common.Ebms3ErrorExt;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.ErrorHandling;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.crypto.spi.model.AuthenticationException;
import eu.domibus.core.cxf.CxfCurrentMessageService;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.ebms3.mapper.Ebms3Converter;
import eu.domibus.core.ebms3.receiver.leg.LegConfigurationExtractor;
import eu.domibus.core.ebms3.receiver.leg.ServerInMessageLegConfigurationFactory;
import eu.domibus.core.ebms3.sender.EbMS3MessageBuilder;
import eu.domibus.core.ebms3.ws.handler.AbstractFaultHandler;
import eu.domibus.core.error.ErrorLogService;
import eu.domibus.core.message.SoapService;
import eu.domibus.core.message.TestMessageValidator;
import eu.domibus.core.message.UserMessageErrorCreator;
import eu.domibus.core.plugin.notification.BackendNotificationService;
import eu.domibus.core.pmode.NoMatchingPModeFoundException;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.ext.exceptions.UserMessageExceptionTypeEnum;
import eu.domibus.ext.exceptions.UserMessageExtException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.messaging.MessageConstants;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.binding.soap.SoapFault;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.ws.policy.PolicyException;
import org.apache.neethi.builders.converters.ConverterException;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.xml.security.c14n.InvalidCanonicalizerException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.xml.bind.JAXBException;
import javax.xml.namespace.QName;
import javax.xml.soap.SOAPMessage;
import javax.xml.ws.WebServiceException;
import javax.xml.ws.handler.MessageContext;
import javax.xml.ws.handler.soap.SOAPMessageContext;
import java.io.IOException;
import java.security.cert.CertificateException;
import java.util.*;

/**
 * This handler is responsible for creation of ebMS3 conformant error messages
 *
 * @author Christian Koch, Stefan Mueller
 */
@Service
public class FaultInHandler extends AbstractFaultHandler {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(FaultInHandler.class);

    public static final String UNKNOWN_ERROR_OCCURRED = "unknown error occurred";

    @Autowired
    private EbMS3MessageBuilder messageBuilder;

    @Autowired
    private ErrorLogService errorLogService;

    @Autowired
    CxfCurrentMessageService cxfCurrentMessageService;

    @Autowired
    protected TestMessageValidator testMessageValidator;

    @Autowired
    SoapUtil soapUtil;

    @Autowired
    protected Ebms3Converter ebms3Converter;

    @Autowired
    protected BackendNotificationService backendNotificationService;

    @Autowired
    UserMessageErrorCreator userMessageErrorCreator;

    @Autowired
    DomainContextProvider domainContextProvider;

    @Autowired
    ServerInMessageLegConfigurationFactory serverInMessageLegConfigurationFactory;

    @Autowired
    protected SoapService soapService;

    @Autowired
    protected SecurityProfileProvider securityProfileProvider;

    @Autowired
    private PModeProvider pModeProvider;

    @Override
    public Set<QName> getHeaders() {
        return Collections.emptySet();
    }

    @Override
    public boolean handleMessage(final SOAPMessageContext context) {
        //Do nothing as this is a fault handler
        return true;
    }

    @Override
    public void close(final MessageContext context) {
    }

    /**
     * The {@code handleFault} method is responsible for handling and conversion of exceptions
     * thrown during the processing of incoming ebMS3 messages
     */
    @Override
    public boolean handleFault(final SOAPMessageContext context) {
        if (context == null) {
            LOG.error("Context is null and shouldn't be");
            throw new MissingResourceException("Context is null and shouldn't be", SOAPMessageContext.class.getName(), "context");
        }

        final Message currentMessage = cxfCurrentMessageService.getCurrentMessage();
        final String messageId = (String) currentMessage.getContextualProperty("ebms.messageid");
        final Exception exception = (Exception) context.get(Exception.class.getName());
        EbMS3Exception ebMS3Exception = getEBMS3Exception(exception, messageId);

        if (ebMS3Exception == null) {
            LOG.warn("ebMSException is null on this stage and shouldn't");
            throw new MissingResourceException("ebMSException is null on this stage and shouldn't", EbMS3Exception.class.getName(), "ebMS3Exception");
        }
        final Ebms3Error ebms3Error = ebMS3Exception.getFaultInfoError();

        SOAPMessage soapMessageWithEbMS3Error = getSoapMessage(ebms3Error);
        context.setMessage(soapMessageWithEbMS3Error);

        soapUtil.logRawXmlMessageWhenEbMS3Error(soapMessageWithEbMS3Error);

        final Domain currentDomainSafely = domainContextProvider.getCurrentDomainSafely();
        if (currentDomainSafely != null) {
            updateErrorLog(soapMessageWithEbMS3Error, ebMS3Exception);
            notifyPlugins(ebMS3Exception, context.getMessage());
        }

        return true;
    }

    EbMS3Exception getEBMS3Exception(Exception exception, String messageId) {
        EbMS3Exception ebMS3Exception = null;

        Throwable cause = exception.getCause();

        if (cause != null) {
            //FIXME: use a consistent way of property exchange between JAXWS and CXF message model. This: PhaseInterceptorChain
            if (!(cause instanceof EbMS3Exception)) {
                //do mapping of non ebms exceptions
                if (cause instanceof AuthenticationException) {
                    cause = cause.getCause();
                }
                if (cause instanceof NoMatchingPModeFoundException) {
                    ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                            .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                            .message(cause.getMessage())
                            .refToMessageId(((NoMatchingPModeFoundException) cause).getMessageId())
                            .cause(cause)
                            .mshRole(MSHRole.RECEIVING)
                            .build();
                } else if (cause instanceof WebServiceException) {
                    if (cause.getCause() instanceof EbMS3Exception) {
                        ebMS3Exception = (EbMS3Exception) cause.getCause();
                    } else {
                        Throwable ex = cause.getCause();
                        ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0004)
                                .message(ex.getMessage())
                                .refToMessageId(messageId)
                                .cause(ex)
                                .mshRole(MSHRole.RECEIVING)
                                .build();
                    }
                } else if (cause instanceof CertificateException || cause instanceof InvalidCanonicalizerException) {
                    ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                            .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0101)
                            .message(cause.getMessage())
                            .refToMessageId(messageId)
                            .cause(cause)
                            .mshRole(MSHRole.RECEIVING)
                            .build();
                } else if (cause instanceof UserMessageExtException) {
                    final UserMessageExtException messageExtException = (UserMessageExtException) cause;
                    if (UserMessageExceptionTypeEnum.SOAP_FAULT == messageExtException.getExceptionTypeEnum()) {
                        LOG.debug("Rethrowing exception [{}]", messageExtException);

                        //this will generate a Soap Fault
                        throw messageExtException;
                    }


                    final UserMessageExtException userMessageExtException = messageExtException;
                    Ebms3ErrorExt ebmsError = userMessageExtException.getEbmsError();
                    if (ebmsError == null) {
                        LOG.debug("Creating ebms3 exception with EBMS_0004 code");
                        ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                                .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0004)
                                .message(UNKNOWN_ERROR_OCCURRED)
                                .refToMessageId(messageId)
                                .cause(cause)
                                .mshRole(MSHRole.RECEIVING)
                                .build();
                    } else {
                        LOG.debug("Creating ebms3 exception with [{}] specific code", ebmsError.getErrorCode());

                        ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                                .origin(ebmsError.getOrigin())
                                .errorCode(ebmsError.getErrorCode())
                                .message(ebmsError.getErrorDetail())
                                .severity(ebmsError.getSeverity())
                                .category(ebmsError.getCategory())
                                .shortDescription(ebmsError.getShortDescription())
                                .refToMessageId(messageId)
                                .cause(cause)
                                .mshRole(MSHRole.RECEIVING)
                                .build();
                    }
                } else if (cause instanceof WSSecurityException) {
                    WSSecurityException wsSecurityException = (WSSecurityException) cause;
                    ErrorCode.EbMS3ErrorCode ebMS3ErrorCode;
                    switch (wsSecurityException.getErrorCode()) {
                        case FAILED_CHECK:
                            ebMS3ErrorCode = ErrorCode.EbMS3ErrorCode.EBMS_0102; //The signature or decryption was invalid
                            break;
                        case FAILED_AUTHENTICATION:
                            ebMS3ErrorCode = ErrorCode.EbMS3ErrorCode.EBMS_0101;
                            break;
                        default:
                            ebMS3ErrorCode = ErrorCode.EbMS3ErrorCode.EBMS_0103;
                    }
                    LOG.error("Security exception encountered with ebMS3 error code: [{}]", ebMS3ErrorCode);
                    ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                            .ebMS3ErrorCode(ebMS3ErrorCode)
                            .message(wsSecurityException.getMessage())
                            .refToMessageId(messageId)
                            .cause(cause)
                            .mshRole(MSHRole.RECEIVING)
                            .build();
                } else {
                    ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                            .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0004)
                            .message(UNKNOWN_ERROR_OCCURRED)
                            .refToMessageId(messageId)
                            .cause(cause)
                            .mshRole(MSHRole.RECEIVING)
                            .build();
                }
            } else if (exception instanceof ConverterException) {
                ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0004)
                        .message(cause.getMessage())
                        .cause(cause)
                        .mshRole(MSHRole.RECEIVING)
                        .build();
            } else {
                ebMS3Exception = (EbMS3Exception) cause;
            }
        } else {
            // no cause
            if (exception instanceof PolicyException) {
                //FIXME: use a consistent way of property exchange between JAXWS and CXF message model. This: PhaseInterceptorChain
                ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0103)
                        .message(exception.getMessage())
                        .refToMessageId(messageId)
                        .cause(exception)
                        .mshRole(MSHRole.RECEIVING)
                        .build();
            } else if (exception instanceof SoapFault) {
                SoapFault fault = (SoapFault) exception;
                ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0004)
                        .message(fault.getMessage())
                        .refToMessageId(messageId)
                        .cause(fault)
                        .mshRole(MSHRole.RECEIVING)
                        .build();
            } else {
                ebMS3Exception = EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0004)
                        .message(UNKNOWN_ERROR_OCCURRED)
                        .refToMessageId(messageId)
                        .mshRole(MSHRole.RECEIVING)
                        .build();
            }
        }

        if (ebMS3Exception != null) {
            if (StringUtils.isBlank(ebMS3Exception.getRefToMessageId()) && StringUtils.isNotBlank(messageId)) {
                ebMS3Exception.setRefToMessageId(messageId);
            }
        }

        return ebMS3Exception;
    }

    private SOAPMessage getSoapMessage(Ebms3Error ebms3Error) {
        // at this point an EbMS3Exception is available in any case
        SOAPMessage soapMessageWithEbMS3Error = null;
        try {
            soapMessageWithEbMS3Error = this.messageBuilder.buildSOAPFaultMessage(ebms3Error);
        } catch (final EbMS3Exception e) {
            errorLogService.createErrorLog(e, MSHRole.RECEIVING, null);
        }
        return soapMessageWithEbMS3Error;
    }

    private void updateErrorLog(SOAPMessage soapMessageWithEbMS3Error, EbMS3Exception ebMS3Exception) {
        final Ebms3Messaging ebms3Messaging = this.extractMessaging(soapMessageWithEbMS3Error);
        if (ebms3Messaging == null) {
            LOG.trace("Messaging header is null, error log not created");
            return;
        }
        LOG.debug("Creating error log");

        final String senderParty = LOG.getMDC(DomibusLogger.MDC_FROM);
        final String receiverParty = LOG.getMDC(DomibusLogger.MDC_TO);
        final String service = LOG.getMDC(DomibusLogger.MDC_SERVICE);
        final String action = LOG.getMDC(DomibusLogger.MDC_ACTION);

        final Boolean testMessage = testMessageValidator.checkTestMessage(service, action);
        LOG.businessError(testMessage ? DomibusMessageCode.BUS_TEST_MESSAGE_RECEIVE_FAILED : DomibusMessageCode.BUS_MESSAGE_RECEIVE_FAILED, ebMS3Exception, senderParty, receiverParty, ebms3Messaging.getSignalMessage().getMessageInfo().getMessageId());

        errorLogService.createErrorLog(ebms3Messaging, MSHRole.RECEIVING, null);
    }

    private void notifyPlugins(EbMS3Exception faultCause, SOAPMessage message) {
        LOG.debug("Preparing message details for plugin notification about the receive failure");
        final Message currentMessage = cxfCurrentMessageService.getCurrentMessage();
        Ebms3Messaging ebms3Messaging = (Ebms3Messaging) currentMessage.getExchange().get(MessageConstants.EMBS3_MESSAGING_OBJECT);
        if (ebms3Messaging == null) {
            LOG.warn("Could not notify plugins for receive failure: ebms3Messaging is null");
            return;
        }

        UserMessage userMessage = ebms3Converter.convertFromEbms3(ebms3Messaging.getUserMessage());
        if (userMessage == null) {
            LOG.warn("Could not notify plugins for receive failure: UserMessage is null");
            return;
        }

        final Map<String, String> properties = new HashMap<>();
        final String errorCode = faultCause.getErrorCode();
        properties.put(MessageConstants.ERROR_CODE, errorCode);
        properties.put(MessageConstants.ERROR_DETAIL, faultCause.getErrorDetail());
        backendNotificationService.fillEventProperties(userMessage, properties);
        LegConfiguration legConfiguration = getLegConfiguration(message, ebms3Messaging);
        if (shouldNotifyPlugins(legConfiguration)) {
            boolean notifyAsyncLegConfiguration = legConfiguration != null && BooleanUtils.toBoolean(legConfiguration.isAsyncNotification());
            backendNotificationService.notifyMessageReceivedFailure(userMessage, userMessageErrorCreator.createErrorResult(faultCause), notifyAsyncLegConfiguration);
            LOG.debug("Plugins notified about failure to receive message with id: [{}]",
                    Optional.ofNullable(userMessage)
                            .map(UserMessage::getMessageId)
                            .orElse(null));
        }
    }

    private boolean shouldNotifyPlugins(LegConfiguration legConfiguration) {
        if (legConfiguration == null) {
            LOG.debug("Leg Configuration not found, checking default error handling");
            ErrorHandling defaultErrorHandling = pModeProvider.getDefaultErrorHandling();
            if (defaultErrorHandling == null) {
                LOG.debug("Default Error Handling not found");
                return false;
            }
            LOG.debug("Default Error Handling found [{}]", defaultErrorHandling);
            return defaultErrorHandling.isBusinessErrorNotifyConsumer();
        }
        ErrorHandling errorHandling = legConfiguration.getErrorHandling();
        if (errorHandling == null) {
            LOG.debug("Leg Error Handling not found");
            return false;
        }
        LOG.debug("Leg Error Handling found [{}]", errorHandling);
        return errorHandling.isBusinessErrorNotifyConsumer();
    }

    private LegConfiguration getLegConfiguration(SOAPMessage message, Ebms3Messaging ebms3Messaging) {
        try {
            SoapMessage soapMessage = convertToSoapMessage(message);
            LegConfigurationExtractor legConfigurationExtractor = serverInMessageLegConfigurationFactory.extractMessageConfiguration(soapMessage, ebms3Messaging);
            if (legConfigurationExtractor == null) {
                return null;
            }

            SecurityProfile securityProfile = getSecurityProfile(soapMessage);
            return legConfigurationExtractor.extractMessageConfiguration(securityProfile);
        } catch (Exception e) {
            LOG.info("Could not extract leg configuration for message [{}]", ebms3Messaging.getUserMessage().getMessageInfo().getMessageId(), e);
            return null;
        }
    }

    private SecurityProfile getSecurityProfile(SoapMessage soapMessage) throws IOException, JAXBException, EbMS3Exception {
        Ebms3MessagingWithSecurityProfileMetadata ebms3MessagingWithSecurityProfileMetadata = soapService.getMessageWithSecurityProfileMetadata(soapMessage);
        return securityProfileProvider.determineSecurityProfile(domainContextProvider.getCurrentDomain(), ebms3MessagingWithSecurityProfileMetadata.getSecurityProfileMetadata());
    }

    public SoapMessage convertToSoapMessage(SOAPMessage soapMessage) {
        MessageImpl messageImpl = new MessageImpl();
        messageImpl.setContent(SOAPMessage.class, soapMessage);
        return new SoapMessage(messageImpl);
    }

}
