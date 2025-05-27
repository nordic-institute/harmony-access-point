package eu.domibus.core.message.pull;

import eu.domibus.api.ebms3.model.Ebms3MessageInfo;
import eu.domibus.api.ebms3.model.Ebms3Receipt;
import eu.domibus.api.ebms3.model.Ebms3SignalMessage;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.ReceiptEntity;
import eu.domibus.api.model.SignalMessage;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.ebms3.sender.EbMS3MessageBuilder;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.ReceiptDao;
import eu.domibus.core.message.nonrepudiation.NonRepudiationService;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.multitenancy.DomibusDomainException;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.MDCKey;
import eu.domibus.messaging.MessageConstants;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Validate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.jms.JMSException;
import javax.jms.Message;
import javax.jms.MessageListener;
import javax.xml.soap.SOAPMessage;
import javax.xml.transform.TransformerException;
import java.nio.charset.StandardCharsets;

/**
 * @author idragusa
 * @since 4.1
 */
@Service
public class PullReceiptListener implements MessageListener {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PullReceiptListener.class);

    private static final int MAX_RETRY_COUNT = 3;

    @Autowired
    protected PullReceiptSender pullReceiptSender;

    @Autowired
    protected PModeProvider pModeProvider;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Autowired
    private EbMS3MessageBuilder messageBuilder;

    @Autowired
    SecurityProfileProviderImpl securityProfileProvider;

    @Autowired
    UserMessageService userMessageService;

    @Autowired
    protected ReceiptDao receiptDao;

    @Autowired
    private SoapUtil soapUtil;

    @Autowired
    private NonRepudiationService nonRepudiationService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @MDCKey(cleanOnStart = true, cleanAllCustom = true)
    @Timer(clazz = PullReceiptListener.class, value = "outgoing_pull_receipt")
    @Counter(clazz = PullReceiptListener.class, value = "outgoing_pull_receipt")
    public void onMessage(final Message message) {
        try {
            String domainCode = setCurrentDomain(message);
            if (domainCode == null) {
                return;
            }

            final String refToMessageId = message.getStringProperty(UserMessageService.PULL_RECEIPT_REF_TO_MESSAGE_ID);
            final Long messageEntityId = findMessageEntityId(message);
            LOG.info("Sending pull receipt for pulled UserMessage [{}] with message id [{}] on domain [{}].", messageEntityId, refToMessageId, domainCode);

            final String pModeKey = message.getStringProperty(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY);
            MessageExchangeConfiguration exchangeConfig = MessageExchangeConfiguration.fromPmodeKey(pModeKey);
            LOG.putMDC(DomibusLogger.MDC_FROM, exchangeConfig.getReceiverParty());
            LOG.putMDC(DomibusLogger.MDC_TO, exchangeConfig.getSenderParty());

            final LegConfiguration legConfiguration = pModeProvider.getLegConfigurationByName(exchangeConfig.getLeg());
            LOG.debug("Found leg [{}] for message exchange configuration [{}]", legConfiguration.getName(), exchangeConfig);

            SecurityProfileConfiguration securityProfileConfiguration;
            try {
                securityProfileConfiguration = securityProfileProvider.getSecurityProfileConfigurationWithRSAIssuerSerialAsDefault(legConfiguration.getSecurity().getSecurityProfile());
                Validate.notNull(securityProfileConfiguration, "Security configuration was not found");
            } catch (final SecurityProfileException | NullPointerException e) {
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message("No security configuration found")
                        .mshRole(MSHRole.SENDING)
                        .cause(e)
                        .build();
            }

            final ReceiptEntity receipt = getReceipt(message, refToMessageId, pModeKey);
            if (receipt == null) {
                LOG.trace("Pull receipt for user message [{}] not found", refToMessageId);
                return;
            }

            final Ebms3SignalMessage ebms3SignalMessage = convert(receipt.getSignalMessage(), receipt);
            SOAPMessage soapMessage = messageBuilder.buildSOAPMessage(ebms3SignalMessage, legConfiguration);

            final Party receiverParty = pModeProvider.getPartyByName(exchangeConfig.getReceiverParty());
            pullReceiptSender.sendReceipt(soapMessage, receiverParty.getEndpoint(), securityProfileConfiguration, legConfiguration, exchangeConfig, refToMessageId);

            try {
                String rawReceiptXml = soapUtil.getRawXMLMessage(soapMessage);
                nonRepudiationService.saveSignalMessageRawEnvelope(rawReceiptXml, messageEntityId);
            } catch (TransformerException e) {
                LOG.error("Error while getting the raw XML receipt from the SOAPMessage", e);
            }

        } catch (final JMSException | EbMS3Exception e) {
            LOG.error("Error processing JMS message", e);
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Error processing JMS message", e);
        }

        LOG.trace("[PullReceiptListener] ~~~ The end of onMessage ~~~");
    }

    private ReceiptEntity getReceipt(Message message, String refToMessageId, String pModeKey) {
        final ReceiptEntity receipt = receiptDao.findBySignalRefToMessageIdAndRole(refToMessageId, MSHRole.SENDING);
        LOG.debug("Found receipt [{}]", receipt != null ? receipt.getSignalMessage() : null);
        if (receipt != null) {
            return receipt;
        }

        // If the receipt is not found, we will try to reschedule the sending of the pull receipt
        int retryCount = 0;
        try {
            if (message.propertyExists(MessageConstants.RETRY_COUNT)) {
                retryCount = message.getIntProperty(MessageConstants.RETRY_COUNT);
            }
        } catch (final NumberFormatException nfe) {
            LOG.trace("Error getting message properties", nfe);
            //This is ok, no delay has been set
        } catch (final JMSException e) {
            LOG.error("Error processing JMS message", e);
        }

        if (retryCount >= MAX_RETRY_COUNT) {
            LOG.warn("Pull receipt for [{}] not found for [{}] times and will not be sent", refToMessageId, retryCount);
            return null;
        }

        Long messageEntityId = findMessageEntityId(message);

        userMessageService.scheduleSendingPullReceipt(refToMessageId, messageEntityId, pModeKey, retryCount + 1);
        LOG.warn("Pull receipt not found, retry count is [{}] -> reschedule sending", retryCount);
        return null;
    }

    private Long findMessageEntityId(Message message) {
        try {
            final String messageEntityIdStr = message.getStringProperty(MessageConstants.MESSAGE_ENTITY_ID);
            Long messageEntityId = StringUtils.isBlank(messageEntityIdStr) ? null : Long.valueOf(messageEntityIdStr);
            if (messageEntityId != null) {
                return messageEntityId;
            }

            final String refToMessageId = message.getStringProperty(UserMessageService.PULL_RECEIPT_REF_TO_MESSAGE_ID);
            eu.domibus.api.model.UserMessage userMessage = userMessageService.getByMessageId(refToMessageId, MSHRole.RECEIVING);
            return userMessage == null ? null : userMessage.getEntityId();
        } catch (final JMSException e) {
            LOG.error("Error processing JMS message", e);
            return null;
        }
    }

    protected String setCurrentDomain(final Message message) {
        final String domainCode;
        try {
            domainCode = message.getStringProperty(MessageConstants.DOMAIN);
        } catch (final JMSException e) {
            LOG.error("Error processing JMS message", e);
            return null;
        }
        if (StringUtils.isBlank(domainCode)) {
            LOG.error("Domain is empty: could not handle JMS message");
            return null;
        }
        try {
            domainContextProvider.setCurrentDomainWithValidation(domainCode);
        } catch (DomibusDomainException ex) {
            LOG.error("Invalid domain: [{}]", domainCode, ex);
            return null;
        }
        return domainCode;
    }

    protected Ebms3SignalMessage convert(SignalMessage signalMessage, ReceiptEntity receiptEntity) {
        Ebms3SignalMessage result = new Ebms3SignalMessage();
        Ebms3MessageInfo ebms3MessageInfo = new Ebms3MessageInfo();
        ebms3MessageInfo.setMessageId(signalMessage.getSignalMessageId());
        ebms3MessageInfo.setTimestamp(signalMessage.getTimestamp());
        ebms3MessageInfo.setRefToMessageId(signalMessage.getRefToMessageId());
        result.setMessageInfo(ebms3MessageInfo);
        Ebms3Receipt receipt = new Ebms3Receipt();
        receipt.getAny().add(new String(receiptEntity.getRawXML(), StandardCharsets.UTF_8));
        result.setReceipt(receipt);

        return result;
    }

}
