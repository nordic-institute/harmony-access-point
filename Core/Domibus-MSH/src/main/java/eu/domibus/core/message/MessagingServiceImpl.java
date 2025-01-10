package eu.domibus.core.message;

import eu.domibus.api.ebms3.Ebms3Constants;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.PartInfo;
import eu.domibus.api.model.Property;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.sender.retry.UpdateRetryLoggingService;
import eu.domibus.core.message.compression.CompressionException;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.payload.persistence.PayloadPersistence;
import eu.domibus.core.plugin.transformer.SubmissionAS4Transformer;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.messaging.MessageConstants;
import eu.domibus.plugin.Submission;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.List;

/**
 * @author Ioana Dragusanu
 * @author Cosmin Baciu
 * @since 3.3
 */
@Service
public class MessagingServiceImpl implements MessagingService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessagingServiceImpl.class);

    public static final String MIME_TYPE_APPLICATION_UNKNOWN = "application/unknown";

    private final PartInfoServiceImpl partInfoService;

    private final SubmissionAS4Transformer transformer;

    protected final UserMessageDao userMessageDao;

    protected final PayloadPersistence payloadPersistence;

    protected final DomainContextProvider domainContextProvider;

    protected final DomibusTaskExecutor domainTaskExecutor;

    protected final UserMessageService userMessageService;

    protected final UserMessagePayloadService userMessagePayloadService;

    protected final UpdateRetryLoggingService updateRetryLoggingService;

    public MessagingServiceImpl(PartInfoServiceImpl partInfoService,
                                SubmissionAS4Transformer transformer,
                                UserMessageDao userMessageDao,
                                PayloadPersistence payloadPersistence,
                                DomainContextProvider domainContextProvider,
                                DomibusTaskExecutor domainTaskExecutor,
                                UserMessageService userMessageService,
                                UserMessagePayloadService userMessagePayloadService,
                                UpdateRetryLoggingService updateRetryLoggingService) {
        this.partInfoService = partInfoService;
        this.transformer = transformer;
        this.userMessageDao = userMessageDao;
        this.payloadPersistence = payloadPersistence;
        this.domainContextProvider = domainContextProvider;
        this.domainTaskExecutor = domainTaskExecutor;
        this.userMessageService = userMessageService;
        this.userMessagePayloadService = userMessagePayloadService;
        this.updateRetryLoggingService = updateRetryLoggingService;
    }

    @Override
    @Timer(clazz = MessagingServiceImpl.class, value = "storeMessage")
    @Counter(clazz = MessagingServiceImpl.class, value = "storeMessage")
    public void storeMessagePayloads(UserMessage userMessage, List<PartInfo> partInfoList, MSHRole mshRole, final LegConfiguration legConfiguration, String backendName) throws CompressionException {
        if (userMessage == null) {
            return;
        }

        final Boolean testMessage = checkTestMessage(userMessage.getServiceValue(), userMessage.getActionValue());
        userMessage.setTestMessage(testMessage);

        if (MSHRole.SENDING == mshRole && userMessage.isSourceMessage()) {
            final Domain currentDomain = domainContextProvider.getCurrentDomain();

            if (partInfoService.scheduleSourceMessagePayloads(partInfoList)) {

                partInfoService.validatePayloadSizeBeforeSchedulingSave(legConfiguration, partInfoList);

                //stores the payloads asynchronously
                domainTaskExecutor.submitLongRunningTask(
                        () -> {
                            LOG.debug("Scheduling the SourceMessage saving");
                            storeSourceMessagePayloads(userMessage, partInfoList, mshRole, legConfiguration, backendName, true);
                        },
                        currentDomain,
                        null,
                        exception -> {
                            LOG.error("Error saving SourceMessage", exception);
                            updateRetryLoggingService.setSourceMessageAsFailed(userMessage);
                        });
            } else {
                //stores the payloads synchronously
                storeSourceMessagePayloads(userMessage, partInfoList, mshRole, legConfiguration, backendName, false);
            }
        } else {
            storePayloads(userMessage, partInfoList, mshRole, legConfiguration, backendName, false);
        }

        LOG.debug("Saving Messaging");
    }

    @Transactional
    @Override
    public void saveUserMessageAndPayloads(UserMessage userMessage, List<PartInfo> partInfoList) {
        userMessageDao.create(userMessage);
        //In case the payload files were saved before the userMessage creation, they are located in a temp folder.
        partInfoService.movePayloadTempFiles(partInfoList, userMessage.getEntityId());

        setPayloadsContentType(partInfoList);
        partInfoList.forEach(partInfo -> partInfoService.create(partInfo, userMessage));
    }

    protected void storeSourceMessagePayloads(UserMessage userMessage, List<PartInfo> partInfos, MSHRole mshRole, LegConfiguration legConfiguration, String backendName, boolean async) {
        LOG.debug("Saving the SourceMessage payloads");
        storePayloads(userMessage, partInfos, mshRole, legConfiguration, backendName, async);

        userMessagePayloadService.persistUpdatedPayloads(partInfos);

        final String messageId = userMessage.getMessageId();
        LOG.debug("Scheduling the SourceMessage sending");
        userMessageService.scheduleSourceMessageSending(messageId, userMessage.getEntityId());
    }

    protected void setPayloadsContentType(List<PartInfo> partInfoList) {
        if (CollectionUtils.isEmpty(partInfoList)) {
            return;
        }
        for (PartInfo partInfo : partInfoList) {
            setContentType(partInfo);
        }
    }

    @Override
    @Timer(clazz = MessagingServiceImpl.class, value = "storePayloads")
    @Counter(clazz = MessagingServiceImpl.class, value = "storePayloads")
    public void storePayloads(UserMessage userMessage, List<PartInfo> partInfos, MSHRole mshRole, LegConfiguration legConfiguration, String backendName, boolean async) {
        if (CollectionUtils.isEmpty(partInfos)) {
            LOG.debug("No payloads to store");
            return;
        }

        LOG.debug("Storing payloads");

        for (PartInfo partInfo : partInfos) {
            storePayload(userMessage, mshRole, legConfiguration, backendName, partInfo);
        }
        partInfoService.validatePayloadSize(legConfiguration, partInfos, async);
        LOG.debug("Finished storing payloads");
    }

    @Override
    public Submission getSubmission(UserMessage userMessage) {
        List<PartInfo> partInfos = partInfoService.findPartInfo(userMessage);
        return transformer.transformFromMessaging(userMessage, partInfos);
    }

    protected void storePayload(UserMessage userMessage, MSHRole mshRole, LegConfiguration legConfiguration, String backendName, PartInfo partInfo) {
        try {
            if (MSHRole.RECEIVING.equals(mshRole)) {
                storeIncomingPayload(partInfo, userMessage, legConfiguration);
            } else {
                storeOutgoingPayload(partInfo, userMessage, legConfiguration, backendName);
            }
        } catch (IOException | EbMS3Exception exc) {
            LOG.businessError(DomibusMessageCode.BUS_MESSAGE_PAYLOAD_COMPRESSION_FAILURE, partInfo.getHref());
            throw new CompressionException("Could not store binary data for message " + exc.getMessage(), exc);
        }
    }

    protected void storeIncomingPayload(PartInfo partInfo, UserMessage userMessage, LegConfiguration legConfiguration) throws IOException {
        payloadPersistence.storeIncomingPayload(partInfo, userMessage, legConfiguration);

        // Log Payload size
        String messageId = userMessage.getMessageId();
        LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_RECEIVED_PAYLOAD_SIZE, partInfo.getHref(), messageId, partInfo.getLength());
    }

    protected void storeOutgoingPayload(PartInfo partInfo, UserMessage userMessage, final LegConfiguration legConfiguration, String backendName) throws IOException, EbMS3Exception {
        payloadPersistence.storeOutgoingPayload(partInfo, userMessage, legConfiguration, backendName);

        LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_SENDING_PAYLOAD_SIZE, partInfo.getHref(), userMessage.getMessageId(), partInfo.getLength());

        final boolean hasCompressionProperty = hasCompressionProperty(partInfo);
        if (hasCompressionProperty) {
            LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_PAYLOAD_COMPRESSION, partInfo.getHref());
        } else {
            LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_PAYLOAD_NO_COMPRESSION, partInfo.getHref());
        }
    }


    /**
     * In the case of sent message, the Datahandler ContentType is "application/gzip" if the compression is activated in PMode
     */
    protected void setContentType(PartInfo partInfo) {
        String mimeType = partInfo.getPayloadDatahandler().getContentType();
        if (StringUtils.isBlank(mimeType)) {
            mimeType = MIME_TYPE_APPLICATION_UNKNOWN;
            if (partInfo.getPartProperties() != null) {
                for (final Property property : partInfo.getPartProperties()) {
                    if (Property.MIME_TYPE.equalsIgnoreCase(property.getName())) {
                        LOG.debug("Mime Type from the part property [{}] found: [{}] ", Property.MIME_TYPE, property.getValue());
                        mimeType = property.getValue();
                    }
                }
            }
        }
        LOG.debug("Setting the payload [{}] content type to [{}]", partInfo.getHref(), mimeType);
        partInfo.setMime(mimeType);
    }

    protected boolean hasCompressionProperty(PartInfo partInfo) {
        if (partInfo.getPartProperties() == null) {
            return false;
        }

        for (final Property property : partInfo.getPartProperties()) {
            if (property.getName().equalsIgnoreCase(MessageConstants.COMPRESSION_PROPERTY_KEY)
                    && property.getValue().equalsIgnoreCase(MessageConstants.COMPRESSION_PROPERTY_VALUE)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Checks <code>service</code> and <code>action</code> to determine if it's a TEST message
     *
     * @param service Service
     * @param action  Action
     * @return True, if it's a test message and false otherwise
     */
    protected Boolean checkTestMessage(final String service, final String action) {
        return Ebms3Constants.TEST_SERVICE.equalsIgnoreCase(service)
                && Ebms3Constants.TEST_ACTION.equalsIgnoreCase(action);

    }
}
