package eu.domibus.core.earchive;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.earchive.EArchiveBatchEntity;
import eu.domibus.api.earchive.EArchiveBatchFilter;
import eu.domibus.api.earchive.EArchiveBatchStatus;
import eu.domibus.api.earchive.EArchiveRequestType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static eu.domibus.api.earchive.EArchiveBatchStatus.ARCHIVED;
import static eu.domibus.api.earchive.EArchiveBatchStatus.QUEUED;
import static eu.domibus.api.earchive.EArchiveRequestType.CONTINUOUS;
import static eu.domibus.api.earchive.EArchiveRequestType.MANUAL;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The order of the eArchive batch list: the most recent request first and, where the request dates
 * tie or are absent, the oldest identifier first. The fixture holds six batches because the exact
 * sequence these cases assert also says what the filter leaves out, the deleted CONTINUOUS batch
 * and the MANUAL ones.
 */
class HarmonyEArchiveBatchOrderIT extends AbstractTomcatTestIT {

    @Autowired
    private EArchiveBatchDao eArchiveBatchDao;

    private EArchiveBatchEntity firstContinuous;
    private EArchiveBatchEntity secondContinuous;
    private EArchiveBatchEntity firstManual;
    private EArchiveBatchEntity secondManual;
    private EArchiveBatchEntity deletedManual;
    private EArchiveBatchEntity deletedContinuous;

    @BeforeEach
    void createTheBatches() {
        firstContinuous = create(10L, CONTINUOUS, ARCHIVED);
        secondContinuous = create(20L, CONTINUOUS, QUEUED);
        firstManual = create(30L, MANUAL, QUEUED);
        secondManual = create(40L, MANUAL, QUEUED);
        deletedManual = create(51L, MANUAL, QUEUED);
        deletedContinuous = create(52L, CONTINUOUS, QUEUED);
        eArchiveBatchDao.markAsDeleted(deletedManual);
        eArchiveBatchDao.markAsDeleted(deletedContinuous);
    }

    @AfterEach
    void deleteTheBatches() {
        eArchiveBatchDao.deleteAll(Arrays.asList(firstContinuous,
                secondContinuous,
                firstManual,
                secondManual,
                deletedManual,
                deletedContinuous));
    }

    /**
     * The ordering contract of the batch list, on the branch where the request dates are equal.
     * Two batches requested inside the same second share a date on the engines Harmony deploys on,
     * and neither is more recent than the other by the business data, so the identifier completes
     * the order and the oldest of the pair comes first.
     */
    @Test
    void batchesSharingOneRequestDateComeBackOldestIdentifierFirst() {
        Date sharedMoment = new Date();
        setRequestDate(firstContinuous, sharedMoment);
        setRequestDate(secondContinuous, sharedMoment);

        List<EArchiveBatchEntity> result = eArchiveBatchDao.getBatchRequestList(everyContinuousBatch());

        assertEquals(List.of(firstContinuous.getEntityId(), secondContinuous.getEntityId()),
                identifiersOf(result));
    }

    /**
     * The same contract on the branch where no request date was ever set, which is the state every
     * batch starts in. The date orders nothing, so the identifier orders everything.
     */
    @Test
    void batchesWithoutARequestDateComeBackOldestIdentifierFirst() {
        List<EArchiveBatchEntity> result = eArchiveBatchDao.getBatchRequestList(everyContinuousBatch());

        assertEquals(List.of(firstContinuous.getEntityId(), secondContinuous.getEntityId()),
                identifiersOf(result));
    }

    private EArchiveBatchFilter everyContinuousBatch() {
        return new EArchiveBatchFilter(emptyList(), singletonList(CONTINUOUS), null, null, null, null, false, 0, 100, false);
    }

    private void setRequestDate(EArchiveBatchEntity batch, Date dateRequested) {
        batch.setDateRequested(dateRequested);
        eArchiveBatchDao.update(batch);
    }

    private List<Long> identifiersOf(List<EArchiveBatchEntity> batches) {
        return batches.stream().map(EArchiveBatchEntity::getEntityId).toList();
    }

    private EArchiveBatchEntity create(Long lastPkUserMessage, EArchiveRequestType type, EArchiveBatchStatus status) {
        EArchiveBatchEntity batch = new EArchiveBatchEntity();
        batch.setBatchId("HarmonyEArchiveBatchOrderIT_" + UUID.randomUUID());
        batch.setLastPkUserMessage(lastPkUserMessage);
        batch.setRequestType(type);
        batch.setEArchiveBatchStatus(status);
        eArchiveBatchDao.create(batch);
        return batch;
    }
}
