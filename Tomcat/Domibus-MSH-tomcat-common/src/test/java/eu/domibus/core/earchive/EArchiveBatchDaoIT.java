package eu.domibus.core.earchive;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.earchive.EArchiveBatchEntity;
import eu.domibus.api.earchive.EArchiveBatchFilter;
import eu.domibus.api.earchive.EArchiveBatchStatus;
import eu.domibus.api.earchive.EArchiveRequestType;
import eu.domibus.common.JPAConstants;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static eu.domibus.api.earchive.EArchiveBatchStatus.ARCHIVED;
import static eu.domibus.api.earchive.EArchiveBatchStatus.QUEUED;
import static eu.domibus.api.earchive.EArchiveRequestType.CONTINUOUS;
import static eu.domibus.api.earchive.EArchiveRequestType.MANUAL;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.hamcrest.CoreMatchers.hasItems;
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author François Gautier
 * @since 5.0
 */
class EArchiveBatchDaoIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(EArchiveBatchDaoIT.class);

    @Autowired
    EArchiveBatchDao eArchiveBatchDao;

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected EntityManager em;
    private EArchiveBatchEntity firstContinuous;
    private EArchiveBatchEntity secondContinuous;
    private EArchiveBatchEntity firstManual;
    private EArchiveBatchEntity deletedBatch1;
    private EArchiveBatchEntity deletedBatch2;
    private EArchiveBatchEntity toMarkAsDeleted;

    @BeforeEach
    public void setup() {
        firstContinuous = create(10L, CONTINUOUS, ARCHIVED);
        secondContinuous = create(20L, CONTINUOUS, QUEUED);
        firstManual = create(30L, MANUAL, QUEUED);
        toMarkAsDeleted = create(40L, MANUAL, QUEUED);
        deletedBatch1 = create(51L, MANUAL, QUEUED);
        deletedBatch2 = create(52L, CONTINUOUS, QUEUED);
        eArchiveBatchDao.markAsDeleted(deletedBatch1);
        eArchiveBatchDao.markAsDeleted(deletedBatch2);
    }

    @AfterEach
    public void tearDown() {
        eArchiveBatchDao.deleteAll(Arrays.asList(firstContinuous,
                secondContinuous,
                firstManual,
                toMarkAsDeleted,
                deletedBatch1,
                deletedBatch2));
    }

    @Test
    void findEArchiveBatchByBatchId() {
        EArchiveBatchEntity first = eArchiveBatchDao.findEArchiveBatchByBatchEntityId(firstContinuous.getEntityId());
        EArchiveBatchEntity second = eArchiveBatchDao.findEArchiveBatchByBatchEntityId(secondContinuous.getEntityId());
        EArchiveBatchEntity third = eArchiveBatchDao.findEArchiveBatchByBatchEntityId(firstManual.getEntityId());

        assertNotNull(first);
        assertNotNull(second);
        assertNotNull(third);
    }

    @Test
    void testMarkAsDeleted() {
        assertNull(toMarkAsDeleted.getDateDeleted());
        EArchiveBatchStatus batchStatus = toMarkAsDeleted.getEArchiveBatchStatus();
        eArchiveBatchDao.markAsDeleted(toMarkAsDeleted);

        assertNotNull(toMarkAsDeleted.getDateDeleted(), "Batch deletion should set the date deleted");
        assertEquals(batchStatus, toMarkAsDeleted.getEArchiveBatchStatus(), "Batch deletion shouldn't change the existing batch status");
    }

    @Test
    void testFindByStatusExcludingDeleted() {
        List<EArchiveBatchEntity> result = eArchiveBatchDao.findByStatusExcludingDeleted(Arrays.asList(QUEUED, ARCHIVED), 100);

        assertThat("The query shouldn't return deleted batches", identifiersOf(result), not(hasItems(deletedBatch1.getEntityId(), deletedBatch2.getEntityId())));
        assertThat("The query should return not deleted batches", identifiersOf(result), hasItems(firstContinuous.getEntityId(), secondContinuous.getEntityId(), firstManual.getEntityId()));
        assertIsOrderedByEntityId(result);
    }

    @Test
    void testFindByStatusIncludingDeleted() {
        List<EArchiveBatchEntity> result = eArchiveBatchDao.findByStatusIncludingDeleted(Arrays.asList(QUEUED, ARCHIVED), 100);

        assertThat("The query should return deleted batches", identifiersOf(result), hasItems(deletedBatch1.getEntityId(), deletedBatch2.getEntityId()));
        assertThat("The query should return not deleted batches", identifiersOf(result), hasItems(firstContinuous.getEntityId(), secondContinuous.getEntityId(), firstManual.getEntityId()));
        assertNotNull(batchIn(result, deletedBatch1).getDateDeleted(), "The returned deleted batch carries its deletion mark");
        assertNotNull(batchIn(result, deletedBatch2).getDateDeleted(), "The returned deleted batch carries its deletion mark");
        assertIsOrderedByEntityId(result);
    }

    @Test
    void testGetBatchRequestListExcludingDeletedBatches() {
        EArchiveBatchFilter eArchiveBatchFilter = new EArchiveBatchFilter(singletonList(QUEUED), singletonList(CONTINUOUS), null, null, null, null, false, 0, 100, false);

        List<EArchiveBatchEntity> result = eArchiveBatchDao.getBatchRequestList(eArchiveBatchFilter);
        assertThat("The query shouldn't return deleted batches", identifiersOf(result), not(hasItems(deletedBatch1.getEntityId(), deletedBatch2.getEntityId())));
        assertThat("The query shouldn't return batches of request type MANUAL", identifiersOf(result), not(hasItems(firstManual.getEntityId())));
        assertThat("The query should return not deleted batches of request type CONTINUOUS and status QUEUED", identifiersOf(result), hasItems(secondContinuous.getEntityId()));
        assertIsOrderedByEntityId(result);
    }

    @Test
    void testGetBatchRequestListExcludingDeletedBatchesIgnoringStatus() {
        EArchiveBatchFilter eArchiveBatchFilter = new EArchiveBatchFilter(emptyList(), singletonList(CONTINUOUS), null, null, null, null, false, 0, 100, false);

        List<EArchiveBatchEntity> result = eArchiveBatchDao.getBatchRequestList(eArchiveBatchFilter);
        assertThat("The query shouldn't return deleted batches", identifiersOf(result), not(hasItems(deletedBatch1.getEntityId(), deletedBatch2.getEntityId())));
        assertThat("The query shouldn't return batches of request type MANUAL", identifiersOf(result), not(hasItems(firstManual.getEntityId())));
        assertThat("The query should return not deleted batches of request type CONTINUOUS", identifiersOf(result), hasItems(firstContinuous.getEntityId(), secondContinuous.getEntityId()));
        assertIsOrderedByEntityId(result);
    }

    @Test
    void testGetBatchRequestListIncludingDeletedBatches() {
        EArchiveBatchFilter eArchiveBatchFilter = new EArchiveBatchFilter(singletonList(QUEUED), singletonList(MANUAL), null, null, null, null, false, 0, 100, true);

        List<EArchiveBatchEntity> result = eArchiveBatchDao.getBatchRequestList(eArchiveBatchFilter);
        assertThat("The query should return deleted batches", identifiersOf(result), hasItems(deletedBatch1.getEntityId()));
        assertThat("The query shouldn't return batches of request type CONTINUOUS", identifiersOf(result), not(hasItems(firstContinuous.getEntityId(), secondContinuous.getEntityId(), deletedBatch2.getEntityId())));
        assertThat("The query should return batches of request type MANUAL", identifiersOf(result), hasItems(firstManual.getEntityId()));
        assertNotNull(batchIn(result, deletedBatch1).getDateDeleted(), "The returned deleted batch carries its deletion mark");
        assertIsOrderedByEntityId(result);
    }

    /**
     * Membership is asserted on the identifier, never on the entity: entity equality compares
     * dateDeleted to the millisecond while a real engine stores it to the second, so an entity
     * match fails a positive assertion on a present row and passes a negative one on a present
     * row too. The deletion mark is asserted on its own.
     */
    private List<Long> identifiersOf(List<EArchiveBatchEntity> batches) {
        return batches.stream().map(EArchiveBatchEntity::getEntityId).toList();
    }

    private EArchiveBatchEntity batchIn(List<EArchiveBatchEntity> batches, EArchiveBatchEntity expected) {
        return batches.stream()
                .filter(batch -> batch.getEntityId() == expected.getEntityId())
                .findFirst()
                .orElseThrow(() -> new AssertionError("The batch [" + expected.getBatchId() + "] is not in the result"));
    }

    private EArchiveBatchEntity create(Long lastPkUserMessage, EArchiveRequestType type, EArchiveBatchStatus status) {
        EArchiveBatchEntity eArchiveBatch = new EArchiveBatchEntity();
        eArchiveBatch.setBatchId("EArchiveBatchDaoIT_" + UUID.randomUUID().toString());
        eArchiveBatch.setLastPkUserMessage(lastPkUserMessage);
        eArchiveBatch.setRequestType(type);
        eArchiveBatch.setEArchiveBatchStatus(status);
        eArchiveBatchDao.create(eArchiveBatch);
        return eArchiveBatch;
    }

    private void assertIsOrderedByEntityId(List<EArchiveBatchEntity> list) {
        if (list == null || list.size() < 2) {
            return;
        }
        boolean isSorted = IntStream.range(0, list.size() - 1)
                .allMatch(i -> list.get(i).getEntityId() < list.get(i + 1).getEntityId());
        assertTrue(isSorted, "Expected the list " + list + " to be sorted by entity id");
    }

}
