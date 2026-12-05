package eu.domibus.core.message.pull;

import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.ReceiptEntity;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.sender.EbMS3MessageBuilder;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.ReceiptDao;
import eu.domibus.core.message.nonrepudiation.NonRepudiationService;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.messaging.MessageConstants;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.xml.soap.SOAPMessage;

/**
 * @author idragusa
 * @since 4.1
 */
@SuppressWarnings("ConstantConditions")
@ExtendWith(JMockitExtension.class)
public class PullReceiptListenerTest {

    @Tested
    private PullReceiptListener pullReceiptListener;

    @Injectable
    protected PullReceiptSender pullReceiptSender;

    @Injectable
    SecurityProfileProviderImpl securityProfileProvider;

    @Injectable
    protected PModeProvider pModeProvider;


    @Injectable
    protected DomainContextProvider domainContextProvider;

    @Injectable
    private EbMS3MessageBuilder messageBuilder;

    @Injectable
    private UserMessageService userMessageService;

    @Injectable
    private ReceiptDao receiptDao;

    @Injectable
    SoapUtil soapUtil;

    @Injectable
    NonRepudiationService nonRepudiationService;

    private final String pModeKey = new MessageExchangeConfiguration("agreementName", "senderParty", "receiverParty", "service", "action", "leg").getPmodeKey();

    @Test
    public void onMessageTest_retry(@Injectable Message message, @Injectable ReceiptEntity receiptEntity) throws JMSException, EbMS3Exception {
        new Expectations() {{
            message.getStringProperty(MessageConstants.DOMAIN);
            result = "mydomain";

            message.getStringProperty(UserMessageService.PULL_RECEIPT_REF_TO_MESSAGE_ID);
            result = "refToMessageId";

            message.getStringProperty(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY);
            result = pModeKey;

            receiptDao.findBySignalRefToMessageIdAndRole("refToMessageId", MSHRole.SENDING);
            result = null;

            message.propertyExists(MessageConstants.RETRY_COUNT);
            result = true;

            message.getIntProperty(MessageConstants.RETRY_COUNT);
            result = 1;
        }};

        pullReceiptListener.onMessage(message);

        new Verifications() {{
            pullReceiptSender.sendReceipt((SOAPMessage) any, anyString, (SecurityProfileConfiguration) any,
                    (LegConfiguration) any, (MessageExchangeConfiguration) any, "refToMessageId");
            times = 0;

            userMessageService.scheduleSendingPullReceipt("refToMessageId", anyLong, pModeKey, 2);
            times = 1;
        }};
    }

    @Test
    public void onMessageTest_maxRetry(@Injectable Message message, @Injectable ReceiptEntity receiptEntity) throws JMSException, EbMS3Exception {
        new Expectations() {{
            message.getStringProperty(MessageConstants.DOMAIN);
            result = "mydomain";

            message.getStringProperty(UserMessageService.PULL_RECEIPT_REF_TO_MESSAGE_ID);
            result = "refToMessageId";

            message.getStringProperty(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY);
            result = pModeKey;

            receiptDao.findBySignalRefToMessageIdAndRole("refToMessageId", MSHRole.SENDING);
            result = null;

            message.propertyExists(MessageConstants.RETRY_COUNT);
            result = true;

            message.getIntProperty(MessageConstants.RETRY_COUNT);
            result = 5;
        }};

        pullReceiptListener.onMessage(message);

        new Verifications() {{
            pullReceiptSender.sendReceipt((SOAPMessage) any, anyString, (SecurityProfileConfiguration) any,
                    (LegConfiguration) any, (MessageExchangeConfiguration) any, "refToMessageId");
            times = 0;

            userMessageService.scheduleSendingPullReceipt("refToMessageId", anyLong, pModeKey, 1);
            times = 0;
        }};
    }

    @Test
    public void onMessageTestNoRetry(@Injectable Message message) throws JMSException, EbMS3Exception {

        new Expectations() {{
            message.getStringProperty(MessageConstants.DOMAIN);
            result = "mydomain";
            message.getStringProperty(UserMessageService.PULL_RECEIPT_REF_TO_MESSAGE_ID);
            result = "refToMessageId";
            message.getStringProperty(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY);
            result = pModeKey;

            receiptDao.findBySignalRefToMessageIdAndRole("refToMessageId", MSHRole.SENDING);
            result = null;
        }};

        pullReceiptListener.onMessage(message);

        new Verifications() {{
            userMessageService.scheduleSendingPullReceipt("refToMessageId", anyLong, pModeKey, 1);
            times = 1;
            pullReceiptSender.sendReceipt((SOAPMessage) any, anyString, (SecurityProfileConfiguration) any,
                    (LegConfiguration) any, (MessageExchangeConfiguration) any, "refToMessageId");
            times = 0;
        }};
    }
}
