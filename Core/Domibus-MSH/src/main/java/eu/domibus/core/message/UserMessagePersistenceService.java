package eu.domibus.core.message;

import eu.domibus.api.model.*;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.message.dictionary.MshRoleDao;
import eu.domibus.core.message.nonrepudiation.UserMessageRawEnvelopeDao;
import eu.domibus.core.message.signal.SignalMessageDao;
import eu.domibus.core.message.signal.SignalMessageLogBuilder;
import eu.domibus.core.message.signal.SignalMessageLogDao;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserMessagePersistenceService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessagePersistenceService.class);

    protected MessagingService messagingService;

    protected UserMessageLogDefaultService userMessageLogService;

    protected UserMessageRawEnvelopeDao rawEnvelopeLogDao;

    protected SignalMessageDao signalMessageDao;

    protected SignalMessageLogDao signalMessageLogDao;

    protected MessageStatusDao messageStatusDao;

    protected MshRoleDao mshRoleDao;
    protected ReceiptDao receiptDao;

    public UserMessagePersistenceService(MessagingService messagingService, UserMessageLogDefaultService userMessageLogService, UserMessageRawEnvelopeDao rawEnvelopeLogDao,
                                         SignalMessageDao signalMessageDao, SignalMessageLogDao signalMessageLogDao, MessageStatusDao messageStatusDao,
                                         MshRoleDao mshRoleDao, ReceiptDao receiptDao) {
        this.messagingService = messagingService;
        this.userMessageLogService = userMessageLogService;
        this.rawEnvelopeLogDao = rawEnvelopeLogDao;
        this.signalMessageDao = signalMessageDao;
        this.signalMessageLogDao = signalMessageLogDao;
        this.messageStatusDao = messageStatusDao;
        this.mshRoleDao = mshRoleDao;
        this.receiptDao = receiptDao;
    }

    @Transactional
    public void saveIncomingMessage(LegConfiguration legConfiguration, UserMessage userMessage, ProcessingType processingType,
                                    List<PartInfo> partInfoList, NotificationStatus notificationStatus, String backendName,
                                    UserMessageRaw userMessageRaw, SignalMessageResult signalMessageResult, Runnable notifyBackend) {
        messagingService.saveUserMessageAndPayloads(userMessage, partInfoList);
        LOG.putMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID, String.valueOf(userMessage.getEntityId()));

        userMessageLogService.save(
                legConfiguration,
                userMessage,
                MessageStatus.RECEIVED.toString(),
                notificationStatus.toString(),
                MSHRole.RECEIVING.toString(),
                processingType,
                0,
                backendName);
        userMessageRaw.setUserMessage(userMessage);
        rawEnvelopeLogDao.create(userMessageRaw);

        if(signalMessageResult != null) {
            saveSignalMessage(signalMessageResult, userMessage);
        }

        notifyBackend.run();

        if (!StringUtils.equals(LOG.getMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID), String.valueOf(userMessage.getEntityId()))) {
            // The code executed when notifying the backend might alter the MDC (eg by submitting a new message)
            // We fix it back if it happens, but we log a warning, because this is not normal.
            LOG.warn("Unexpected MDC_MESSAGE_ENTITY_ID value [{}] found in MDC after the backend was notified of an incoming user message. Expected [{}]", LOG.getMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID), userMessage.getEntityId());
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID, String.valueOf(userMessage.getEntityId()));
        }

        LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_PERSISTED);
    }

    private void saveSignalMessage(SignalMessageResult signalMessageResult, UserMessage userMessage) {
        final SignalMessage signalMessage = signalMessageResult.getSignalMessage();
        final ReceiptEntity receiptEntity = signalMessageResult.getReceiptEntity();
        receiptEntity.setSignalMessage(signalMessage);
        signalMessage.setUserMessage(userMessage);

        LOG.debug("Save signalMessage with messageId [{}], refToMessageId [{}]", signalMessage.getSignalMessageId(), signalMessage.getRefToMessageId());
        // Stores the signal message
        signalMessageDao.create(signalMessage);
        //stores the receipt
        receiptDao.create(receiptEntity);

        MessageStatusEntity messageStatus = messageStatusDao.findOrCreate(MessageStatus.ACKNOWLEDGED);
        MSHRoleEntity role = mshRoleDao.findOrCreate(MSHRole.SENDING);

        // Builds the signal message log
        SignalMessageLogBuilder smlBuilder = SignalMessageLogBuilder.create()
                .setSignalMessage(signalMessage)
                .setMessageStatus(messageStatus)
                .setMshRole(role);
        // Saves an entry of the signal message log
        SignalMessageLog signalMessageLog = smlBuilder.build();
        signalMessageLogDao.create(signalMessageLog);
    }
}
