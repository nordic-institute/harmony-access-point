package eu.domibus.core.earchive.job;

import com.codahale.metrics.MetricRegistry;
import eu.domibus.api.earchive.EArchiveBatchEntity;
import eu.domibus.api.earchive.EArchiveBatchStatus;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.earchive.EArchiveBatchDao;
import eu.domibus.core.earchive.storage.DomibusEArchiveManagerSpiProviderImpl;
import eu.domibus.core.earchive.storage.EArchiveFileStorageProvider;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.spi.earchive.DomibusEArchiveManagerSpi;
import eu.domibus.core.spi.util.DeleteFolderResult;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.function.BooleanSupplier;

import static com.codahale.metrics.MetricRegistry.name;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
@Service
public class EArchivingRetentionService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EArchivingRetentionService.class);

    private final EArchiveBatchDao eArchiveBatchDao;

    private final DomibusPropertyProvider domibusPropertyProvider;

    protected final EArchiveFileStorageProvider storageProvider;

    protected final DomibusEArchiveManagerSpiProviderImpl domibusEArchiveManagerSpiProvider;

    protected final DomainContextProvider domainContextProvider;

    private final MetricRegistry metricRegistry;

    public EArchivingRetentionService(EArchiveBatchDao eArchiveBatchDao,
                                      DomibusPropertyProvider domibusPropertyProvider,
                                      EArchiveFileStorageProvider storageProvider,
                                      DomibusEArchiveManagerSpiProviderImpl domibusEArchiveManagerSpiProvider,
                                      DomainContextProvider domainContextProvider,
                                      MetricRegistry metricRegistry) {
        this.eArchiveBatchDao = eArchiveBatchDao;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.storageProvider = storageProvider;
        this.domibusEArchiveManagerSpiProvider = domibusEArchiveManagerSpiProvider;
        this.domainContextProvider = domainContextProvider;
        this.metricRegistry = metricRegistry;
    }

    @Transactional(timeout = 120) // 2 minutes
    public void expireBatches() {
        final Integer retentionInDays = domibusPropertyProvider.getIntegerProperty(DOMIBUS_EARCHIVE_RETENTION_DAYS);
        final Date limitDate = Date.from(java.time.ZonedDateTime.now(ZoneOffset.UTC).minusDays(retentionInDays).toInstant());

        LOG.debug("Expiring batches older than [{}]", limitDate);

        eArchiveBatchDao.expireBatches(limitDate);
    }

    @Timer(clazz = EArchivingRetentionService.class, value = "earchive_cleanStoredBatches")
    @Counter(clazz = EArchivingRetentionService.class, value = "earchive_cleanStoredBatches")
    public void cleanStoredBatches(BooleanSupplier shouldStop) {
        final Boolean eArchiveActive = domibusPropertyProvider.getBooleanProperty(DOMIBUS_EARCHIVE_ACTIVE);
        if (!eArchiveActive) {
            LOG.debug("eArchiving is not enabled for current domain, so no storage cleaning.");
            return;
        }

        final Integer maxBatchesToDelete = domibusPropertyProvider.getIntegerProperty(DOMIBUS_EARCHIVE_RETENTION_DELETE_MAX);

        List<EArchiveBatchStatus> eligibleStatuses = Arrays.asList(EArchiveBatchStatus.EXPIRED,
                EArchiveBatchStatus.ARCHIVED,
                EArchiveBatchStatus.ARCHIVE_FAILED,
                EArchiveBatchStatus.FAILED);

        final boolean deleteFromDB = domibusPropertyProvider.getBooleanProperty(DOMIBUS_EARCHIVE_RETENTION_DELETE_DB);
        List<EArchiveBatchEntity> batches;
        if (deleteFromDB) {
            // for getting old, not-deleted batches from db (when deleteFromDB was false)
            batches = eArchiveBatchDao.findByStatusIncludingDeleted(eligibleStatuses, maxBatchesToDelete);
        } else {
            batches = eArchiveBatchDao.findByStatusExcludingDeleted(eligibleStatuses, maxBatchesToDelete);
        }
        LOG.debug("[{}] batches eligible for deletion found", batches.size());

        for (EArchiveBatchEntity batch : batches) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Clean stored batches needs to stop now.");
                break;
            }

            deleteBatch(batch, deleteFromDB);
        }
    }

    public void deleteBatch(EArchiveBatchEntity batch) {
        deleteBatch(batch, domibusPropertyProvider.getBooleanProperty(DOMIBUS_EARCHIVE_RETENTION_DELETE_DB));
    }

    protected void deleteBatch(EArchiveBatchEntity batch, boolean deleteFromDB) {
        metricRegistry.timer(name("earchive_cleanStoredBatches", "delete_one_batch", "timer")).time(
                () -> {
                    LOG.debug("Deleting eArchive structure for batchId [{}]", batch.getBatchId());
                    Path folderToClean = Paths.get(storageProvider.getCurrentStorage().getAbsoluteEArchiveLocation(), batch.getBatchId());
                    LOG.debug("Clean folder [{}]", folderToClean);

                    try {
                        if (batch.getDateDeleted() == null) {
                            LOG.debug("Deleting eArchive files from disk [{}]", folderToClean);

                            DomibusEArchiveManagerSpi domibusPayloadManagerSpiForCurrentDomain = domibusEArchiveManagerSpiProvider.getDomibusEArchiveManagerSpiForCurrentDomain();

                            Domain currentDomain = domainContextProvider.getCurrentDomain();
                            DeleteFolderResult deleteFolderResult = domibusPayloadManagerSpiForCurrentDomain.deleteFolder(currentDomain.getCode(), batch.getBatchId());
                            if (deleteFolderResult.getResult() != DeleteFolderResult.Result.OK) {
                                LOG.error("Error [{}] when deleting folder for batch [{}] DomibusEArchiveManagerSpi : [{}]", deleteFolderResult, batch.getBatchId(), domibusPayloadManagerSpiForCurrentDomain.getIdentifier());
                            }
                        }
                        if (deleteFromDB) {
                            LOG.debug("Deleting physically batch [{}] from the database", batch.getBatchId());
                            eArchiveBatchDao.delete(batch);
                        } else {
                            LOG.debug("Marking as deleted the batch [{}]", batch.getBatchId());
                            eArchiveBatchDao.markAsDeleted(batch);
                        }
                    } catch (Exception e) {
                        LOG.error("Error when deleting batch [{}]", batch.getBatchId(), e);
                    }
                }
        );
    }
}
