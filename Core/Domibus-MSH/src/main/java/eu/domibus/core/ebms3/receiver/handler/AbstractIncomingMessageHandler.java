package eu.domibus.core.ebms3.receiver.handler;

import com.codahale.metrics.MetricRegistry;
import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.ebms3.model.Ebms3MessagingWithSecurityProfileMetadata;
import eu.domibus.api.message.UserMessageException;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileMetadata;
import eu.domibus.api.util.SoapElementsExtractorUtil;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.mapper.Ebms3Converter;
import eu.domibus.core.message.UserMessageErrorCreator;
import eu.domibus.core.message.UserMessageHandlerService;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.plugin.notification.BackendNotificationService;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.util.MessageUtil;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import org.springframework.beans.factory.annotation.Autowired;

import javax.xml.bind.JAXBException;
import javax.xml.soap.SOAPException;
import javax.xml.soap.SOAPMessage;
import javax.xml.transform.TransformerException;
import javax.xml.ws.WebServiceException;
import java.io.IOException;
import java.util.Optional;

import static com.codahale.metrics.MetricRegistry.name;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PMODE_LEG_CONFIGURATION_SUPPORT_MULTIPLE_LEGS_WITH_DIFFERENT_SECURITY_PROFILES;

/**
 * Common behaviour for handling incoming AS4 messages
 *
 * @author Cosmin Baciu
 * @since 4.1
 */
public abstract class AbstractIncomingMessageHandler implements IncomingMessageHandler {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(AbstractIncomingMessageHandler.class);

    private static final String INCOMING_TEST_MESSAGE ="incoming-test-message";

    @Autowired
    protected BackendNotificationService backendNotificationService;

    @Autowired
    UserMessageErrorCreator userMessageErrorCreator;

    @Autowired
    protected UserMessageHandlerService userMessageHandlerService;

    @Autowired
    protected MessageUtil messageUtil;

    @Autowired
    protected PModeProvider pModeProvider;

    @Autowired
    protected Ebms3Converter ebms3Converter;

    @Autowired
    protected MetricRegistry metricRegistry;

    @Autowired
    protected SoapUtil soapUtil;

    @Autowired
    protected SoapElementsExtractorUtil soapElementsExtractorUtil;

    @Autowired
    protected SecurityProfileService securityProfileService;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Override
    @Timer(clazz = AbstractIncomingMessageHandler.class, value = "processMessage")
    @Counter(clazz = AbstractIncomingMessageHandler.class, value = "processMessage")
    public SOAPMessage processMessage(SOAPMessage request, Ebms3MessagingWithSecurityProfileMetadata ebms3MessagingWithSecurityProfileMetadata) {
        String pmodeKey = null;
        try {
            pmodeKey = (String) request.getProperty(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY);
        } catch (final SOAPException soapEx) {
            //this error should never occur because pmode handling is done inside the in-interceptorchain
            LOG.error("Cannot find PModeKey property for incoming Message", soapEx);
            assert false;
        }
        Ebms3Messaging ebms3Messaging = ebms3MessagingWithSecurityProfileMetadata.getEbms3Messaging();
        final UserMessage userMessage = ebms3Converter.convertFromEbms3(ebms3Messaging.getUserMessage());
        boolean testMessage = userMessage.isTestMessage();
        if(testMessage) {
            String finalPmodeKey = pmodeKey;
            try {
                return metricRegistry.timer(name(AbstractIncomingMessageHandler.class, INCOMING_TEST_MESSAGE, "timer")).time(
                        () -> {
                            com.codahale.metrics.Counter testMessageCounter = null;
                            try {
                                testMessageCounter= metricRegistry.counter(name(AbstractIncomingMessageHandler.class, INCOMING_TEST_MESSAGE, "counter"));
                                testMessageCounter.inc();
                                return processMessage(request, ebms3MessagingWithSecurityProfileMetadata, finalPmodeKey, userMessage, true);
                            } finally {
                                Optional.ofNullable(testMessageCounter).ifPresent(com.codahale.metrics.Counter::dec);
                            }
                        }
                );
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e){
                throw new WebServiceException("Unexpected exception", e);    //should never happen
            }
        }
        return processMessage(request, ebms3MessagingWithSecurityProfileMetadata, pmodeKey, userMessage, false);
    }

    private SOAPMessage processMessage(SOAPMessage request, Ebms3MessagingWithSecurityProfileMetadata ebms3MessagingWithSecurityProfileMetadata, String pmodeKey, UserMessage userMessage, Boolean testMessage) {
        SOAPMessage responseMessage;
        LOG.info("Using pmodeKey {}", pmodeKey);

        LegConfiguration legConfiguration;

        final boolean areMultipleLegsSupported = domibusPropertyProvider.getBooleanProperty(DOMIBUS_PMODE_LEG_CONFIGURATION_SUPPORT_MULTIPLE_LEGS_WITH_DIFFERENT_SECURITY_PROFILES);
        if (areMultipleLegsSupported) {
            SecurityProfileMetadata securityProfileMetadata = ebms3MessagingWithSecurityProfileMetadata.getSecurityProfileMetadata();
            //TODO: EDELIVERY-13521: extend getSecurityProfileBasedOnMessageAlgorithms to use all data inside securityProfileMetadata
            SecurityProfile securityProfile = securityProfileService.getSecurityProfileBasedOnMessageAlgorithms(securityProfileMetadata.getSignatureMethod(),
                                                                                                                securityProfileMetadata.getEncryptionMethod());
            legConfiguration = pModeProvider.getLegConfiguration(pmodeKey, securityProfile);
        } else {
            legConfiguration = pModeProvider.getLegConfiguration(pmodeKey);
        }

        Ebms3Messaging ebms3Messaging = ebms3MessagingWithSecurityProfileMetadata.getEbms3Messaging();
        try {
            responseMessage = processMessage(legConfiguration, pmodeKey, request, ebms3Messaging, testMessage);
            LOG.businessInfo(Boolean.TRUE.equals(testMessage) ? DomibusMessageCode.BUS_TEST_MESSAGE_RECEIVED : DomibusMessageCode.BUS_MESSAGE_RECEIVED,
                    ebms3Messaging.getUserMessage().getFromFirstPartyId(), ebms3Messaging.getUserMessage().getToFirstPartyId());

            LOG.debug("Ping message {}", testMessage);
        } catch (TransformerException | SOAPException | JAXBException | IOException e) {
            throw new UserMessageException(e);
        } catch (final EbMS3Exception e) {
            try {
                if (legConfiguration.getErrorHandling().isBusinessErrorNotifyConsumer()) {
                    backendNotificationService.notifyMessageReceivedFailure(userMessage, userMessageErrorCreator.createErrorResult(e));
                }
            } catch (Exception ex) {
                LOG.businessError(DomibusMessageCode.BUS_BACKEND_NOTIFICATION_FAILED, ex, ebms3Messaging.getUserMessage().getMessageInfo().getMessageId());
            }
            throw new WebServiceException(e);
        }
        return responseMessage;
    }

    protected abstract SOAPMessage processMessage(LegConfiguration legConfiguration, String pmodeKey, SOAPMessage request, Ebms3Messaging messaging, boolean testMessage) throws EbMS3Exception, TransformerException, IOException, JAXBException, SOAPException;
}
