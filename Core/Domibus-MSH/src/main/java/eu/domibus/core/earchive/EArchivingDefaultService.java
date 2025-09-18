package eu.domibus.core.earchive;

import eu.domibus.api.earchive.*;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.jms.JMSManager;
import eu.domibus.api.jms.JMSMessageBuilder;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DateUtil;
import eu.domibus.core.converter.EArchiveBatchMapper;
import eu.domibus.core.earchive.job.EArchiveBatchDispatcherService;
import eu.domibus.core.earchive.job.EArchivingRetentionService;
import eu.domibus.core.message.UserMessageLogDefaultService;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.jms.spi.InternalJMSConstants;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.messaging.MessageConstants;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.jms.Queue;
import jakarta.validation.constraints.NotNull;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

import static eu.domibus.api.earchive.EArchiveBatchStatus.ARCHIVED;
import static eu.domibus.api.earchive.EArchiveBatchStatus.ARCHIVE_FAILED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_REST_API_RETURN_MESSAGES;
import static eu.domibus.logging.DomibusMessageCode.BUS_ARCHIVE_BATCH_ARCHIVED_NOTIFICATION_RECEIVED;
import static eu.domibus.logging.DomibusMessageCode.BUS_ARCHIVE_BATCH_ERROR_NOTIFICATION_RECEIVED;

/**
 * @author François Gautier
 * @since 5.0
 */
@Service
public class EArchivingDefaultService implements DomibusEArchiveService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EArchivingDefaultService.class);

    public static final int CONTINUOUS_ID = 1;

    public static final int SANITY_ID = 2;

    private final EArchiveBatchDao eArchiveBatchDao;

    private final EArchiveBatchUserMessageDao eArchiveBatchUserMessageDao;

    private final EArchiveBatchStartDao eArchiveBatchStartDao;

    private final EArchiveBatchMapper eArchiveBatchMapper;

    private final EArchiveBatchDispatcherService eArchiveBatchDispatcherService;

    private final EArchivingRetentionService eArchivingRetentionService;

    private final EArchiveBatchUtil eArchiveBatchUtil;

    private final DomainContextProvider domainContextProvider;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final UserMessageLogDefaultService userMessageLogDefaultService;

    private final JMSManager jmsManager;

    private final Queue eArchiveNotificationQueue;

    protected DateUtil dateUtil;

    public EArchivingDefaultService(EArchiveBatchStartDao eArchiveBatchStartDao,
                                    @Lazy UserMessageLogDefaultService userMessageLogDefaultService,
                                    EArchiveBatchDao eArchiveBatchDao,
                                    EArchiveBatchUserMessageDao eArchiveBatchUserMessageDao,
                                    JMSManager jmsManager,
                                    @Qualifier(InternalJMSConstants.EARCHIVE_NOTIFICATION_QUEUE) Queue eArchiveNotificationQueue,
                                    EArchiveBatchMapper eArchiveBatchMapper,
                                    EArchiveBatchDispatcherService eArchiveBatchDispatcherService,
                                    EArchivingRetentionService eArchivingRetentionService,
                                    EArchiveBatchUtil eArchiveBatchUtil,
                                    DomainContextProvider domainContextProvider,
                                    DomibusPropertyProvider domibusPropertyProvider,
                                    DateUtil dateUtil) {
        this.eArchiveBatchStartDao = eArchiveBatchStartDao;
        this.eArchiveBatchDao = eArchiveBatchDao;
        this.eArchiveBatchUserMessageDao = eArchiveBatchUserMessageDao;
        this.eArchiveBatchMapper = eArchiveBatchMapper;
        this.eArchiveBatchDispatcherService = eArchiveBatchDispatcherService;
        this.eArchivingRetentionService = eArchivingRetentionService;
        this.eArchiveBatchUtil = eArchiveBatchUtil;
        this.domainContextProvider = domainContextProvider;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.userMessageLogDefaultService = userMessageLogDefaultService;
        this.jmsManager = jmsManager;
        this.eArchiveNotificationQueue = eArchiveNotificationQueue;
        this.dateUtil = dateUtil;
    }

    @Override
    @Transactional
    public void updateStartDateContinuousArchive(Long startMessageDate) {
        updateEArchiveBatchStart(CONTINUOUS_ID, startMessageDate);
    }

    @Override
    @Transactional
    public void updateStartDateSanityArchive(Long startMessageDate) {
        updateEArchiveBatchStart(SANITY_ID, startMessageDate);
    }

    @Override
    @Transactional(readOnly = true)
    public Long getStartDateContinuousArchive() {
        final EArchiveBatchStart eArchiveBatchStart = eArchiveBatchStartDao.read(CONTINUOUS_ID);
        final Long lastPkUserMessage = eArchiveBatchStart.getLastPkUserMessage();
        return primaryKeyToHourDate(lastPkUserMessage);
    }

    @Override
    @Transactional(readOnly = true)
    public Long getStartDateSanityArchive() {
        final EArchiveBatchStart eArchiveBatchStart = eArchiveBatchStartDao.read(SANITY_ID);
        final Long lastPkUserMessage = eArchiveBatchStart.getLastPkUserMessage();
        return primaryKeyToHourDate(lastPkUserMessage);
    }

    protected Long primaryKeyToHourDate(Long primaryKey) {
        final Long dateAsLong = eArchiveBatchUtil.extractDateFromPKUserMessageId(primaryKey);
        final Date date = new Date(dateAsLong);
        return Long.valueOf(dateUtil.getIdPkDateHourPrefix(date));
    }

    private void updateEArchiveBatchStart(int sanityId, Long startMessageDate) {
        EArchiveBatchStart byReference = eArchiveBatchStartDao.findByReference(sanityId);
        long lastPkUserMessage = eArchiveBatchUtil.dateToPKUserMessageId(startMessageDate);
        if (LOG.isDebugEnabled()) {
            LOG.debug("New start date archive [{}] batch lastPkUserMessage : [{}]", byReference.getDescription(), lastPkUserMessage);
        }
        byReference.setLastPkUserMessage(lastPkUserMessage);
        eArchiveBatchStartDao.update(byReference);
    }

    @Override
    @Transactional(readOnly = true)
    public Long getBatchRequestListCount(EArchiveBatchFilter filter) {
        return eArchiveBatchDao.getBatchRequestListCount(filter);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EArchiveBatchRequestDTO> getBatchRequestList(EArchiveBatchFilter filter) {
        Boolean returnMessages = domibusPropertyProvider.getBooleanProperty(DOMIBUS_EARCHIVE_REST_API_RETURN_MESSAGES);
        List<EArchiveBatchEntity> requestDTOList = eArchiveBatchDao.getBatchRequestList(filter);
        if (BooleanUtils.isTrue(returnMessages)) {
            for (EArchiveBatchEntity eArchiveBatchEntity : requestDTOList) {
                eArchiveBatchEntity.seteArchiveBatchUserMessages(eArchiveBatchUserMessageDao.getBatchMessageList(eArchiveBatchEntity.getEntityId(), null, null));
            }
        }
        return requestDTOList.stream()
                .map(eArchiveBatchMapper::eArchiveBatchRequestEntityToDto)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> getExportedBatchUserMessageList(String batchId, Integer pageStart, Integer pageSize) {
        EArchiveBatchEntity batch = eArchiveBatchDao.findEArchiveBatchByBatchId(batchId);
        if (batch == null) {
            throw new DomibusEArchiveException(DomibusCoreErrorCode.DOM_009, "eArchive batch not found batchId: [" + batchId + "]");
        }
        if (batch.getEArchiveBatchStatus() == EArchiveBatchStatus.FAILED
                || batch.getEArchiveBatchStatus() == EArchiveBatchStatus.QUEUED
                || batch.getEArchiveBatchStatus() == EArchiveBatchStatus.STARTED) {
            return Collections.emptyList();
        }
        return eArchiveBatchUtil.getMessageIds(eArchiveBatchUserMessageDao.getBatchMessageList(batch.getEntityId(), pageStart, pageSize));
    }

    @Override
    @Transactional(readOnly = true)
    public Long getExportedBatchUserMessageListCount(String batchId) {
        EArchiveBatchEntity batch = eArchiveBatchDao.findEArchiveBatchByBatchId(batchId);
        if (batch == null) {
            throw new DomibusEArchiveException(DomibusCoreErrorCode.DOM_009, "eArchive batch not found batchId: [" + batchId + "]");
        }
        if (batch.getEArchiveBatchStatus() == EArchiveBatchStatus.FAILED
                || batch.getEArchiveBatchStatus() == EArchiveBatchStatus.QUEUED
                || batch.getEArchiveBatchStatus() == EArchiveBatchStatus.STARTED) {
            return 0L;
        }

        return batch.getBatchSize() != null ? batch.getBatchSize().longValue() : 0L;
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> getNotArchivedMessages(Long startMessageId, Long endMessageId, Integer pageStart, Integer pageSize) {
        if (startMessageId == null) {
            startMessageId = 0L;
        }
        final List<EArchiveBatchUserMessage> notArchivedMessages = eArchiveBatchDao.getNotArchivedMessages(startMessageId, endMessageId, pageStart, pageSize);
        return eArchiveBatchUtil.getMessageIds(notArchivedMessages);
    }

    @Override
    @Transactional(readOnly = true)
    public Long getNotArchivedMessagesCount(Long startMessageId, Long endMessageId) {
        if (startMessageId == null) {
            startMessageId = 0L;
        }
        return eArchiveBatchDao.getNotArchivedMessageCountForPeriod(startMessageId, endMessageId);
    }

    @Override
    public EArchiveBatchRequestDTO reExportBatch(String batchId) {
        LOG.info("Mark the original eArchive batch [{}] as failed", batchId);
        EArchiveBatchEntity originEntity = eArchiveBatchDao.findEArchiveBatchByBatchId(batchId);
        if (originEntity == null) {
            throw new DomibusEArchiveException(DomibusCoreErrorCode.DOM_009, "EArchive batch not found batchId: [" + batchId + "]");
        }
        setStatus(originEntity, EArchiveBatchStatus.FAILED);

        // create a copy of the batch and submit it to JMS
        EArchiveBatchEntity copyBatch = eArchiveBatchDispatcherService.reExportBatchAndEnqueue(batchId, domainContextProvider.getCurrentDomain());
        return eArchiveBatchMapper.eArchiveBatchRequestEntityToDto(copyBatch);
    }

    @Override
    @Transactional(readOnly = true)
    public EArchiveBatchRequestDTO getBatch(String batchId) {
        EArchiveBatchEntity copyBatch = eArchiveBatchDao.findEArchiveBatchByBatchId(batchId);
        return eArchiveBatchMapper.eArchiveBatchRequestEntityToDto(copyBatch);
    }

    @Override
    @Transactional
    public EArchiveBatchRequestDTO setBatchClientStatus(String batchId, @NotNull EArchiveBatchStatus batchStatus, String message) {
        LOG.debug("Got status notification with status: [{}] and message: [{}] for batchId: [{}]", batchStatus, message, batchId);
        EArchiveBatchEntity eArchiveBatchEntity = eArchiveBatchDao.findEArchiveBatchByBatchId(batchId);
        if (eArchiveBatchEntity == null) {
            throw new DomibusEArchiveException(DomibusCoreErrorCode.DOM_009, "eArchive batch not found batchId: [" + batchId + "]");
        }
        DomibusMessageCode messageCode = getDomibusMessageCode(batchStatus, batchId);

        EArchiveBatchEntity result = eArchiveBatchDao.setStatus(eArchiveBatchEntity, batchStatus, message, messageCode.getCode());
        LOG.businessInfo(messageCode, batchId, message);
        if (batchStatus == ARCHIVED) {
            // submit jms message to update batch messages to "archived"
            eArchiveBatchDispatcherService.enqueueEArchive(eArchiveBatchEntity, domainContextProvider.getCurrentDomain(), ARCHIVED.name());
        }
        return eArchiveBatchMapper.eArchiveBatchRequestEntityToDto(result);
    }

    private DomibusMessageCode getDomibusMessageCode(EArchiveBatchStatus batchStatus, String batchId) {
        if (batchStatus == ARCHIVED) {
            return BUS_ARCHIVE_BATCH_ARCHIVED_NOTIFICATION_RECEIVED;
        } else if (batchStatus == ARCHIVE_FAILED) {
            return BUS_ARCHIVE_BATCH_ERROR_NOTIFICATION_RECEIVED;
        }
        throw new DomibusEArchiveException("Client submitted invalid batch status [" + batchStatus + "] for batchId: [" + batchId + "]. " +
                "Only ARCHIVED and ARCHIVE_FAILED are allowed!");
    }

    /**
     * @param entityId
     * @param fetchEarchiveBatchUm
     * @return {@link EArchiveBatchEntity}
     * @throws DomibusEArchiveException if {@link EArchiveBatchEntity} is not found with {@param entityId}
     */
    @Transactional
    @Timer(clazz = EArchivingDefaultService.class, value = "earchive1_getEArchiveBatch")
    @Counter(clazz = EArchivingDefaultService.class, value = "earchive1_getEArchiveBatch")
    public EArchiveBatchEntity getEArchiveBatch(long entityId, boolean fetchEarchiveBatchUm) throws DomibusEArchiveException {
        EArchiveBatchEntity eArchiveBatch = eArchiveBatchDao.findEArchiveBatchByBatchEntityId(entityId);

        if (eArchiveBatch == null) {
            throw new DomibusEArchiveException(DomibusCoreErrorCode.DOM_009, "eArchive batch not found for batchEntityId: [" + entityId + "]");
        }
        if (fetchEarchiveBatchUm) {
            eArchiveBatch.seteArchiveBatchUserMessages(eArchiveBatchUserMessageDao.getBatchMessageList(eArchiveBatch.getEntityId(), null, null));
        }
        return eArchiveBatch;
    }

    public void setStatus(EArchiveBatchEntity eArchiveBatchByBatchId, EArchiveBatchStatus status) {
        eArchiveBatchDao.setStatus(eArchiveBatchByBatchId, status, null, null);
    }

    public void setStatus(EArchiveBatchEntity eArchiveBatchByBatchId, EArchiveBatchStatus status, String message, String code) {
        eArchiveBatchDao.setStatus(eArchiveBatchByBatchId, status, message, code);
    }

    public void sendToNotificationQueue(EArchiveBatchEntity eArchiveBatchByBatchId, EArchiveBatchStatus type) {
        jmsManager.sendMessageToQueue(JMSMessageBuilder
                .create()
                .property(MessageConstants.BATCH_ID, eArchiveBatchByBatchId.getBatchId())
                .property(MessageConstants.BATCH_ENTITY_ID, String.valueOf(eArchiveBatchByBatchId.getEntityId()))
                .property(MessageConstants.NOTIFICATION_TYPE, type.name())
                .build(), eArchiveNotificationQueue);
    }

    @Transactional
    @Timer(clazz = EArchivingDefaultService.class, value = "earchive3_executeBatchIsExported")
    @Counter(clazz = EArchivingDefaultService.class, value = "earchive3_executeBatchIsExported")
    public void executeBatchIsExported(EArchiveBatchEntity eArchiveBatchByBatchId, List<EArchiveBatchUserMessage> userMessageDtos) {
        setStatus(eArchiveBatchByBatchId, EArchiveBatchStatus.EXPORTED);
        LOG.businessInfo(DomibusMessageCode.BUS_ARCHIVE_BATCH_EXPORTED, eArchiveBatchByBatchId.getBatchId(), eArchiveBatchByBatchId.getStorageLocation());
        userMessageLogDefaultService.updateStatusToExported(eArchiveBatchUtil.getEntityIds(userMessageDtos));
        sendToNotificationQueue(eArchiveBatchByBatchId, EArchiveBatchStatus.EXPORTED);
    }

    @Transactional
    public void executeBatchIsArchived(EArchiveBatchEntity eArchiveBatchByBatchId, List<EArchiveBatchUserMessage> userMessageDtos) {
        LOG.debug("Update messages archived date for batch [{}]", eArchiveBatchByBatchId.getBatchId());
        userMessageLogDefaultService.updateUserMessagesArchived(eArchiveBatchUtil.getEntityIds(userMessageDtos));
        if (eArchiveBatchByBatchId.getEArchiveBatchStatus() != ARCHIVED &&
                eArchiveBatchByBatchId.getDateDeleted() == null) {  // batch was already deleted from file system
            LOG.debug("Set batch status ARCHIVED, for batch [{}], previous status [{}]", eArchiveBatchByBatchId.getBatchId(), eArchiveBatchByBatchId.getEArchiveBatchStatus());
            setStatus(eArchiveBatchByBatchId, ARCHIVED); // status has to be set, useful for replacing DELETED  status with a date
        }
        if (!userMessageDtos.isEmpty()) {
            LOG.businessInfo(DomibusMessageCode.BUS_ARCHIVE_BATCH_ARCHIVED,
                    eArchiveBatchByBatchId.getBatchId(),
                    userMessageDtos.get(0),
                    userMessageDtos.get(userMessageDtos.size() - 1),
                    eArchiveBatchByBatchId.getStorageLocation());
        }
    }

    public void executeDeleteBatch(EArchiveBatchEntity eArchiveBatchByBatchId) {
        LOG.debug("Execute delete batch [{}]", eArchiveBatchByBatchId.getBatchId());
        eArchivingRetentionService.deleteBatch(eArchiveBatchByBatchId);
    }
}
