package eu.domibus.core.message.retention;

import eu.domibus.api.model.DatabasePartition;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.payload.PartInfoService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DateUtil;
import eu.domibus.api.util.DbSchemaUtil;
import eu.domibus.core.alerts.model.common.EventType;
import eu.domibus.core.alerts.model.service.EventProperties;
import eu.domibus.core.alerts.service.EventService;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.pmode.provider.RetentionPModeHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.core.message.retention.PartitionService.DEFAULT_PARTITION;
import static eu.domibus.core.message.retention.PartitionService.PARTITION_NAME_REGEXP;

/**
 * This service class is responsible for the retention and clean up of Domibus messages.
 * This service uses the technique to drop an entire partitions after checking all messages are expired and archived (if required)
 *
 * @author idragusa
 * @since 4.2.1
 */
@Service
public class MessageRetentionPartitionsService implements MessageRetentionService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessageRetentionPartitionsService.class);

    protected final RetentionPModeHelper retentionPModeHelper;

    protected final UserMessageDao userMessageDao;

    protected final UserMessageLogDao userMessageLogDao;

    protected final DomibusPropertyProvider domibusPropertyProvider;

    protected final EventService eventService;

    protected final DbSchemaUtil dbSchemaUtil;

    protected final DomainContextProvider domainContextProvider;

    protected final DateUtil dateUtil;

    protected final PartitionService partitionService;

    private final PartInfoService partInfoService;

    public MessageRetentionPartitionsService(RetentionPModeHelper retentionPModeHelper,
                                             UserMessageDao userMessageDao,
                                             UserMessageLogDao userMessageLogDao,
                                             DomibusPropertyProvider domibusPropertyProvider,
                                             EventService eventService,
                                             DbSchemaUtil dbSchemaUtil,
                                             DomainContextProvider domainContextProvider,
                                             DateUtil dateUtil,
                                             PartitionService partitionService,
                                             PartInfoService partInfoDao) {
        this.retentionPModeHelper = retentionPModeHelper;
        this.userMessageDao = userMessageDao;
        this.userMessageLogDao = userMessageLogDao;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.eventService = eventService;
        this.dbSchemaUtil = dbSchemaUtil;
        this.domainContextProvider = domainContextProvider;
        this.dateUtil = dateUtil;
        this.partitionService = partitionService;
        this.partInfoService = partInfoDao;
    }

    @Override
    public boolean handlesDeletionStrategy(String retentionStrategy) {
        return DeletionStrategy.PARTITIONS == DeletionStrategy.valueOf(retentionStrategy);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Timer(clazz = MessageRetentionPartitionsService.class, value = "retention_deleteExpiredMessages")
    @Counter(clazz = MessageRetentionPartitionsService.class, value = "retention_deleteExpiredMessages")
    public void deleteExpiredMessages() {
        LOG.debug("Using MessageRetentionPartitionsService to deleteExpiredMessages");
        // A partition may have messages with all statuses, received/sent on any MPC
        // We only consider for deletion those partitions older than the maximum retention over all the MPCs defined in the pMode
        int maxRetention = getMaxRetention();


        List<DatabasePartition> allPartitionNames = getAllPartitionNames();
        LOG.info("Verify if all messages expired for partitions older than [{}] days", maxRetention / 60 / 24);

        int maxPartitionsDrop = domibusPropertyProvider.getIntegerProperty(DOMIBUS_PARTITIONS_DROP_MAX_PARTITIONS);
        if (maxPartitionsDrop <= 0) {
            LOG.warn("Invalid value for [{}] setting limit to 1 partition.", DOMIBUS_PARTITIONS_DROP_MAX_PARTITIONS);
            maxPartitionsDrop = 1;
        }

        if (allPartitionNames.isEmpty()) {
            LOG.info("No partition found");
            return;
        }
        LOG.info("Maximum number of partitions to delete at once is [{}]", maxPartitionsDrop);

        List<DatabasePartition> expiredPartitionNames = getExpiredPartitionNames(allPartitionNames);

        List<DatabasePartition> toDeletePartition = getPartitionsToDelete(expiredPartitionNames, maxPartitionsDrop);

        if (CollectionUtils.isEmpty(toDeletePartition)) {
            LOG.info("There was no partition to delete.");
            return;
        }
        String strPartitions = toDeletePartition.stream().map(DatabasePartition::getPartitionName).collect(Collectors.joining(","));
        LOG.info("Deleting [{}] partitions [{}]", toDeletePartition.size(), strPartitions);
        userMessageDao.dropPartitions(strPartitions);

        partInfoService.deleteAllPayloadFromFileSystem(toDeletePartition);
    }

    private List<DatabasePartition> getPartitionsToDelete(List<DatabasePartition> expiredPartitionNames, int maxPartitionsDrop) {
        List<DatabasePartition> toDeletePartitionNames = new ArrayList<>();

        for (DatabasePartition partition : expiredPartitionNames) {
            String partitionName = partition.getPartitionName();
            LOG.debug("Verify partition [{}]", partitionName);
            // To avoid SQL injection issues, check the partition name used in the next checks, inside native SQL queries
            if (!partitionName.matches(PARTITION_NAME_REGEXP)) {
                LOG.error("Partition [{}] has invalid name", partitionName);
                continue;
            }

            try {
                // Verify if all messages were archived
                boolean toDelete = verifyIfAllMessagesAreArchived(partitionName);
                if (toDelete == false) {
                    LOG.warn("Partition [{}] will not be deleted because not all messages are archived", partitionName);
                    enqueuePartitionCheckEvent(partitionName);
                    continue;
                }

                // TODO We might consider that, if a message was archived it is already expired (in final status and older than the specified retention for its MPC) and skip the next verifications
                // Verify if all messages expired
                toDelete = verifyIfAllMessagesAreExpired(partitionName);
                if (toDelete == false) {
                    LOG.warn("Partition [{}] will not be deleted because there are still ongoing messages", partitionName);
                    enqueuePartitionCheckEvent(partitionName);
                    continue;
                }

                toDeletePartitionNames.add(partition);
                LOG.info("Found expired partition to delete [{}].", partitionName);
                if (toDeletePartitionNames.size() >= maxPartitionsDrop) {
                    LOG.info("Reached maximum number of partitions to delete in one round [{}].", toDeletePartitionNames.size());
                    break;
                }
            } catch (Exception ex) {
                LOG.error("Error while verifying partition [{}]. Skipping it and continuing with the next one.", partitionName, ex);
                enqueuePartitionCheckEvent(partitionName); // continue automatically goes to next partition
            }
        }
        return toDeletePartitionNames;
    }


    protected void enqueuePartitionCheckEvent(String partitionName) {
        eventService.enqueueEvent(EventType.PARTITION_CHECK, partitionName, new EventProperties(partitionName));
    }

    /**
     * @return all partitions names for the table TB_USER_MESSAGE
     */
    protected List<DatabasePartition> getAllPartitionNames() {
        List<DatabasePartition> partitions;
        if (domibusPropertyProvider.isMultiTenantAware()) {
            Domain currentDomain = domainContextProvider.getCurrentDomain();
            partitions = userMessageDao.findAllPartitions(dbSchemaUtil.getDatabaseSchema(currentDomain));
        } else {
            partitions = userMessageDao.findAllPartitions();
        }
        return partitions;
    }

    /**
     * @return the names of the partitions older than this retention, except the DEFAULT_PARTITION and the oldest non default partition
     */
    protected List<DatabasePartition> getExpiredPartitionNames(List<DatabasePartition> partitions) {
        LOG.debug("There are [{}] partitions.", partitions.size());

        // The maximum of all retention values, apart from -1
        // A partition may have messages with all statuses, received/sent on any MPC
        // We only consider for deletion those partitions older than the maximum retention over all the MPCs defined in the pMode
        int maxRetention = getMaxRetention();
        LOG.debug("Max retention time configured in pMode is [{}] minutes", maxRetention);

        LOG.debug("Verify if all messages expired for partitions older than [{}] days", maxRetention / 60 / 24);

        Date newestPartitionToCheckDate = DateUtils.addMinutes(dateUtil.getUtcDate(), maxRetention * -1);
        LOG.debug("Date to check partitions expiration: [{}]", newestPartitionToCheckDate);
        Long expiredHighValue = partitionService.getPartitionHighValueFromDate(newestPartitionToCheckDate);

        //we have to keep the newest non default partition, otherwise the hourly interval partitioning will generate more
        //than the maximum nr of partitions allowed by Oracle (ORA-14300) when we would insert a new message
        DatabasePartition newestNonDefaultPartition = partitionService.getNewestNonDefaultPartition(partitions);

        if (newestNonDefaultPartition == null) {
            LOG.info("No partitions found (except default)");
            return new ArrayList<>();
        }

        List<DatabasePartition> partitionNames =
                partitions.stream()
                        .filter(p -> !DEFAULT_PARTITION.equalsIgnoreCase(p.getPartitionName()))
                        .filter(p -> p.getHighValue() < expiredHighValue)
                        .filter(p -> !p.equals(newestNonDefaultPartition))
                        .collect(Collectors.toList());
        LOG.debug("Found [{}] partitions", partitionNames.size());
        if (LOG.isDebugEnabled()) {
            LOG.debug("Expired Partitions are: ");
            partitionNames.stream().forEach(p -> LOG.debug("[{}] ", p.getPartitionName()));
        }

        return partitionNames;
    }

    protected boolean verifyIfAllMessagesAreArchived(String partitionName) {
        if (!domibusPropertyProvider.getBooleanProperty(DOMIBUS_EARCHIVE_ACTIVE)) {
            LOG.debug("Archiving messages mechanism is disabled.");
            if (!domibusPropertyProvider.getBooleanProperty(DOMIBUS_PARTITIONS_DROP_CHECK_MESSAGES_EARCHIVED)) {
                LOG.debug("The property [{}] is set to false, it is allowed to drop partitions containing unarchived messages.", DOMIBUS_PARTITIONS_DROP_CHECK_MESSAGES_EARCHIVED);
                return true;
            }
            LOG.debug("The property [{}] is set to true, partitions containing unarchived messages will not be dropped.", DOMIBUS_PARTITIONS_DROP_CHECK_MESSAGES_EARCHIVED);
        }
        LOG.debug("Verify if all successful messages are archived on partition [{}]", partitionName);
        int count = userMessageLogDao.countMessagesNotArchivedOnPartition(partitionName);
        if (count != 0) {
            LOG.debug("There are [{}] successful messages not archived on partition [{}]", count, partitionName);
            return false;
        }
        LOG.debug("All successful messages are archived on partition [{}]", partitionName);
        return true;
    }

    protected boolean verifyIfAllMessagesAreExpired(String partitionName) {

        LOG.debug("Verify if all messages expired on partition [{}]", partitionName);
        List<MessageStatus> messageStatuses = MessageStatus.getFinalStatesForDroppingPartition();

        LOG.debug("Counting ongoing messages for partition [{}]", partitionName);
        // check for messages that are not in final status
        int count = userMessageLogDao.countMessagesOnPartitionWithStatusNotInList(messageStatuses, partitionName);
        if (count != 0) {
            LOG.warn("There are still [{}] ongoing messages on partition [{}]", count, partitionName);
            return false;
        }
        LOG.debug("There is no ongoing message on partition [{}]", partitionName);

        // check (not)expired messages based on retention values for each MPC
        final List<String> mpcs = retentionPModeHelper.getMpcURIList();
        for (final String mpc : mpcs) {
            LOG.debug("Verify expired messages for mpc [{}] on partition [{}]", mpc, partitionName);
            boolean allMessagesExpired = checkByMessageStatusAndMpcOnPartition(mpc, MessageStatus.DOWNLOADED, partitionName) &&
                    checkByMessageStatusAndMpcOnPartition(mpc, MessageStatus.ACKNOWLEDGED, partitionName) &&
                    checkByMessageStatusAndMpcOnPartition(mpc, MessageStatus.SEND_FAILURE, partitionName) &&
                    checkByMessageStatusAndMpcOnPartition(mpc, MessageStatus.RECEIVED, partitionName);

            if (!allMessagesExpired) {
                LOG.warn("There are messages that did not yet expired for mpc [{}] on partition [{}]", mpc, partitionName);
                return false;
            }
            LOG.debug("All messages expired for mpc [{}] on partition [{}].", mpc, partitionName);
        }

        LOG.debug("All messages expired on partition [{}]", partitionName);
        return true;
    }

    protected boolean checkByMessageStatusAndMpcOnPartition(String mpc, MessageStatus messageStatus, String partitionName) {
        int retention = getRetention(mpc, messageStatus);
        int count;
        if (retention == -1) {
            LOG.info("getAllMessagesWithStatus [{}]  retention [{}] on partition [{}]", messageStatus, retention, partitionName);
            count = userMessageLogDao.getAllMessagesWithStatus(mpc, messageStatus, partitionName);
        } else {
            LOG.info("getAllMessagesWithStatus [{}]  retention [{}] on partition [{}]", messageStatus, retention, partitionName);
            count = userMessageLogDao.getMessagesNewerThan(
                    DateUtils.addMinutes(new Date(), retention * -1), mpc, messageStatus, partitionName);
        }
        if (count != 0) {
            LOG.warn("[{}] [{}] messages newer than retention [{}] on partition [{}]", messageStatus, count, retention, partitionName);
            return false;
        }
        LOG.debug("All [{}] messages are older than retention [{}] on partition [{}]", messageStatus, retention, partitionName);
        return true;
    }

    protected int getRetention(String mpc, MessageStatus messageStatus) {
        int retention;
        switch (messageStatus) {
            case DOWNLOADED:
                retention = retentionPModeHelper.getRetentionDownloadedByMpcURI(mpc);
                break;
            case RECEIVED:
                retention = retentionPModeHelper.getRetentionUndownloadedByMpcURI(mpc);
                break;
            case ACKNOWLEDGED:
                retention = retentionPModeHelper.getRetentionSentSuccessByMpcURI(mpc);
                break;
            case SEND_FAILURE:
                retention = retentionPModeHelper.getRetentionSentFailureByMpcURI(mpc);
                break;

            default:
                retention = -1;
        }
        LOG.debug("Retention value for MPC [{}] and messageStatus [{}] is [{}]", mpc, messageStatus, retention);
        return retention;
    }


    /**
     * @return maximum retention value configured or -1 if no custom retention is set.
     * If no retention properties are configured in the pmode, the default value -1 will consider as the maximum retention value (Partitions will never get deleted) .
     */
    protected int getMaxRetention() {
        final List<String> mpcs = retentionPModeHelper.getMpcURIList();
        int maxRetention = -1;
        List<Integer> retentionValues = new ArrayList<>();
        for (String mpc : mpcs) {
            int retention = retentionPModeHelper.getRetentionDownloadedByMpcURI(mpc);
            LOG.trace("Retention downloaded [{}] for mpc [{}]", retention, mpc);
            retentionValues.add(retention);

            retention = retentionPModeHelper.getRetentionUndownloadedByMpcURI(mpc);
            LOG.trace("Retention undownloaded [{}] for mpc [{}]", retention, mpc);
            retentionValues.add(retention);

            retention = retentionPModeHelper.getRetentionSentSuccessByMpcURI(mpc);
            LOG.trace("Retention sent success [{}] for mpc [{}]", retention, mpc);
            retentionValues.add(retention);

            retention = retentionPModeHelper.getRetentionSentFailureByMpcURI(mpc);
            LOG.trace("Retention sent failure [{}] for mpc [{}]", retention, mpc);
            retentionValues.add(retention);
        }

        //  Check if -1 is present in the retention Values. If present , -1 will be the maxRetention value
        boolean containsMinusOne = retentionValues.contains(maxRetention);

        maxRetention = containsMinusOne ? -1 : getHigherRetentionValue(retentionValues);

        LOG.debug("Max retention for all MPCs and message statuses is [{}]. If no retention properties are configured in the pmode, the default value -1 will be the max retention  value", maxRetention);
        return maxRetention;
    }

    private static Integer getHigherRetentionValue(List<Integer> retentionValues) {
        return retentionValues.stream().max(Integer::compare).orElse(-1);
    }
}
