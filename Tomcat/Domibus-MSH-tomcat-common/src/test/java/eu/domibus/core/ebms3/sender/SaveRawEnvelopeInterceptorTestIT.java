package eu.domibus.core.ebms3.sender;

import eu.domibus.api.model.MessageType;
import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.MessageType;
import eu.domibus.api.model.RawEnvelopeDto;
import eu.domibus.api.model.SignalMessage;
import eu.domibus.api.model.UserMessage;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.message.nonrepudiation.SaveRawEnvelopeInterceptor;
import eu.domibus.core.message.nonrepudiation.SignalMessageRawEnvelopeDao;
import eu.domibus.test.common.SoapSampleUtil;
import org.apache.cxf.binding.soap.SoapMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.xml.sax.SAXException;

import javax.xml.parsers.ParserConfigurationException;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

public class SaveRawEnvelopeInterceptorTestIT extends AbstractTomcatTestIT {

    @Autowired
    SaveRawEnvelopeInterceptor saveRawEnvelopeInterceptor;

    @Autowired
    SoapSampleUtil soapSampleUtil;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    SignalMessageRawEnvelopeDao signalMessageRawEnvelopeDao;

    /** The ids this fixture minted, recorded as they are minted rather than once a case succeeded. */
    private final List<String> ownMessageIds = new ArrayList<>();

    private String newOwnMessageId() {
        String messageId = UUID.randomUUID() + "@domibus.eu";
        ownMessageIds.add(messageId);
        return messageId;
    }

    /**
     * The fixture commits its messages. {@code createSignalMessageLog} persists a
     * {@code UserMessage} without a {@code UserMessageLog}, so cleanup uses the message id
     * directly instead of relying on a log that does not exist.
     *
     * <p>Each message is resolved by its own id, so a case that failed after creating one still
     * cleans it up, and a case that persisted nothing simply finds nothing.
     *
     * <p>The raw envelope goes first because the schema requires it, not by preference:
     * {@code TB_SIGNAL_MESSAGE_RAW} references {@code TB_SIGNAL_MESSAGE} and that references
     * {@code TB_USER_MESSAGE}, both {@code ON DELETE RESTRICT}, and the envelope this fixture's
     * interceptor writes is the one link the shared helper does not remove. One transaction covers
     * both steps, so a half-removed chain is never committed. One entity id serves every step,
     * because the signal takes the user message's primary key instead of generating its own.
     */
    @AfterEach
    public void deleteOwnMessages() {
        List<Long> ownIds = new ArrayList<>();
        for (String messageId : ownMessageIds) {
            UserMessage persisted = userMessageDao.findByMessageId(messageId);
            if (persisted != null) {
                ownIds.add(persisted.getEntityId());
            }
        }
        if (ownIds.isEmpty()) {
            return;
        }
        executeInTransaction(() -> {
            signalMessageRawEnvelopeDao.deleteMessages(ownIds);
            messageDaoTestUtil.deleteMessages(ownIds);
        });
    }

    //an exception is thrown and caught but the UserMessage exchange is marked as successfully
    @Test
    public void handleMessageWhenTheSignalMessageIsNotSavedInTheDatabase() throws IOException, SOAPException {
        String filename = "MSHAS4Response.xml";
        final String messageId = newOwnMessageId();
        Long userMessageEntityId = 123L;

        SoapMessage cxfSoapMessage = soapSampleUtil.createSoapMessage(filename, messageId);
        SOAPMessage soapMessage = soapSampleUtil.createSOAPMessage(filename, messageId);
        cxfSoapMessage.setContent(SOAPMessage.class, soapMessage);

        cxfSoapMessage.getExchange().put(MSHDispatcher.MESSAGE_TYPE_OUT, MessageType.SIGNAL_MESSAGE);
        cxfSoapMessage.getExchange().put(UserMessage.MESSAGE_ID_CONTEXT_PROPERTY, messageId);
        cxfSoapMessage.getExchange().put(UserMessage.USER_MESSAGE_ID_KEY_CONTEXT_PROPERTY, userMessageEntityId + "");

        saveRawEnvelopeInterceptor.handleMessage(cxfSoapMessage);

        final RawEnvelopeDto rawEnvelopeDto = signalMessageRawEnvelopeDao.findBySignalMessageEntityId(userMessageEntityId);
        Assertions.assertNull(rawEnvelopeDto);
    }

    @Test
    public void handleMessageWithExistingSignalMessage() throws IOException, SOAPException, ParserConfigurationException, SAXException {
        String filename = "MSHAS4Response.xml";
        final String messageId = newOwnMessageId();

        final SignalMessage signalMessage = messageDaoTestUtil.createSignalMessageLog(messageId, new Date());
        Long signalMessageEntityId = signalMessage.getEntityId();

        SoapMessage cxfSoapMessage = soapSampleUtil.createSoapMessage(filename, messageId);
        SOAPMessage soapMessage = soapSampleUtil.createSOAPMessage(filename, messageId);
        cxfSoapMessage.setContent(SOAPMessage.class, soapMessage);

        cxfSoapMessage.getExchange().put(MSHDispatcher.MESSAGE_TYPE_OUT, MessageType.SIGNAL_MESSAGE);
        cxfSoapMessage.getExchange().put(UserMessage.MESSAGE_ID_CONTEXT_PROPERTY, messageId);
        cxfSoapMessage.getExchange().put(UserMessage.USER_MESSAGE_ID_KEY_CONTEXT_PROPERTY, signalMessageEntityId + "");

        saveRawEnvelopeInterceptor.handleMessage(cxfSoapMessage);

        final RawEnvelopeDto rawEnvelopeDto = signalMessageRawEnvelopeDao.findBySignalMessageEntityId(signalMessageEntityId);
        Assertions.assertNotNull(rawEnvelopeDto);
    }
}
