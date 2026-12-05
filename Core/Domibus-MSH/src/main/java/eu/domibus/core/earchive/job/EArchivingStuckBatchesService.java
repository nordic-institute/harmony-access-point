package eu.domibus.core.earchive.job;

import eu.domibus.api.earchive.EArchiveBatchFilter;
import eu.domibus.api.earchive.EArchiveBatchRequestDTO;
import eu.domibus.api.earchive.EArchiveBatchStatus;
import eu.domibus.api.exceptions.DomibusDateTimeException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.earchive.EArchivingDefaultService;
import eu.domibus.core.util.DateUtilImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BooleanSupplier;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_STUCK_IGNORE_RECENT_MINUTES;

/**
 * @since 5.0.7
 * @author Sebastian-Ion TINCU
 */
@Service
public class EArchivingStuckBatchesService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EArchivingStuckBatchesService.class);

    private final EArchivingDefaultService eArchivingDefaultService;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final DateUtilImpl dateUtil;

    public EArchivingStuckBatchesService(EArchivingDefaultService eArchivingDefaultService,
                                         DomibusPropertyProvider domibusPropertyProvider, DateUtilImpl dateUtil) {
        this.eArchivingDefaultService = eArchivingDefaultService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.dateUtil = dateUtil;
    }

    public void reExportStuckBatches(BooleanSupplier shouldStop) {
        final String eArchiveActive = domibusPropertyProvider.getProperty(DOMIBUS_EARCHIVE_ACTIVE);
        if (BooleanUtils.isNotTrue(BooleanUtils.toBooleanObject(eArchiveActive))) {
            LOG.debug("eArchiving is not enabled");
            return;
        }
        final Integer ignoreMinutes = domibusPropertyProvider.getIntegerProperty(DOMIBUS_EARCHIVE_STUCK_IGNORE_RECENT_MINUTES);
        Date minutesAgo;
        try {
            minutesAgo = dateUtil.getDateMinutesAgo(ignoreMinutes);
        } catch (DomibusDateTimeException e) {
            LOG.error("Please use only positive values greater than 0 for the [{}] property", DOMIBUS_EARCHIVE_STUCK_IGNORE_RECENT_MINUTES, e);
            return;
        }

        EArchiveBatchFilter filter = new EArchiveBatchFilter();
        filter.getStatusList().addAll(EnumSet.of(EArchiveBatchStatus.STARTED, EArchiveBatchStatus.QUEUED));
        filter.setEndDate(minutesAgo);

        List<EArchiveBatchRequestDTO> stuckBatches = eArchivingDefaultService.getBatchRequestList(filter);

        for (EArchiveBatchRequestDTO stuckBatch : stuckBatches) {
            if (shouldStop != null && shouldStop.getAsBoolean()) {
                LOG.info("Re-export stuck batches needs to stop now.");
                break;
            }

            eArchivingDefaultService.reExportBatch(stuckBatch.getBatchId());
        }
    }
}
