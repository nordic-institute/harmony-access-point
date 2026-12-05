package eu.domibus.plugin.ws.backend;

import eu.domibus.ext.services.DateExtService;
import eu.domibus.plugin.ws.AbstractWSPluginTestIT;
import org.hamcrest.CoreMatchers;
import org.hamcrest.core.Is;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static java.time.LocalDateTime.of;
import static org.hamcrest.MatcherAssert.assertThat;

/**
 * @author François Gautier
 * @since 5.0
 */
@Transactional
public class WSBackendMessageLogDaoIT extends AbstractWSPluginTestIT {

    /**
     * How far past the repush window the eligibility clock is placed. One second covers the whole
     * of what dropping the column's fractional part can add, and the second beyond it is what makes
     * the position unambiguous rather than borderline.
     */
    private static final long ELIGIBILITY_MARGIN_MS = 2_000L;

    /** What the column can cost a stored instant, in either direction, and nothing more. */
    private static final long COLUMN_PRECISION_MS = 1_000L;

    @Autowired
    private WSBackendMessageLogDao wsBackendMessageLogDao;

    private WSBackendMessageLogEntity entityFailed2021;
    private WSBackendMessageLogEntity entityFailed2022;

    private WSBackendMessageLogEntity entityRetried1;

    private WSBackendMessageLogEntity entityRetried2;

    @BeforeEach
    public void setUp() {
        entityFailed2021 = create(WSBackendMessageStatus.SEND_FAILURE,
                of(2021, 12, 31, 1, 1),
                "SENDER1",
                "BACKEND1");
        entityFailed2022 = create(WSBackendMessageStatus.SEND_FAILURE,
                of(2022, 5, 10, 1, 1),
                "SENDER2",
                "BACKEND2");
        entityRetried1 = create(WSBackendMessageStatus.WAITING_FOR_RETRY);
        entityRetried2 = create(WSBackendMessageStatus.WAITING_FOR_RETRY);
        createEntityAndFlush(Arrays.asList(entityFailed2021,
                entityFailed2022,
                entityRetried1,
                entityRetried2));
    }

    @Test
    public void retry() {
        int count = wsBackendMessageLogDao.updateForRetry(
                Arrays.asList(entityFailed2021.getMessageId(),
                        entityFailed2022.getMessageId()));
        Assertions.assertEquals(2, count);
    }

    @Test
    public void findByMessageId_notFound() {
        WSBackendMessageLogEntity byMessageId = wsBackendMessageLogDao.findByMessageId("");
        Assertions.assertNull(byMessageId);
    }

    @Test
    public void findByMessageId_findOne() {
        WSBackendMessageLogEntity byMessageId = wsBackendMessageLogDao.findByMessageId(entityFailed2021.getMessageId());
        Assertions.assertNotNull(byMessageId);
    }

    @Test
    public void findRetryMessages() {
        List<WSBackendMessageLogEntity> messages = wsBackendMessageLogDao.findRetryMessages();
        Assertions.assertNotNull(messages);
        Assertions.assertEquals(2, messages.size());
        assertThat(messages, CoreMatchers.hasItems(entityRetried1, entityRetried2));
    }

    @Test
    public void findAllFailedWithFilter() {
        List<WSBackendMessageLogEntity> allFailedWithFilter =
                wsBackendMessageLogDao.findAllFailedWithFilter(null, null, null, null, null, 5);
        assertThat(allFailedWithFilter.size(), Is.is(2));
        assertThat(allFailedWithFilter, CoreMatchers.hasItems(entityFailed2021, entityFailed2022));
    }

    @Test
    public void findAllFailedWithFilter_DateFrom() {
        List<WSBackendMessageLogEntity> allFailedWithFilter =
                wsBackendMessageLogDao.findAllFailedWithFilter(null, null, null, of(2022, 1, 1, 1, 1, 1), null, 5);
        assertThat(allFailedWithFilter.size(), Is.is(1));
        assertThat(allFailedWithFilter, CoreMatchers.hasItems(entityFailed2022));
    }

    @Test
    public void findAllFailedWithFilter_DateTo() {
        List<WSBackendMessageLogEntity> allFailedWithFilter =
                wsBackendMessageLogDao.findAllFailedWithFilter(null, null, null, null, of(2022, 1, 1, 1, 1, 1), 5);
        assertThat(allFailedWithFilter.size(), Is.is(1));
        assertThat(allFailedWithFilter, CoreMatchers.hasItems(entityFailed2021));
    }

    @Test
    public void findAllFailedWithFilter_Sender() {
        List<WSBackendMessageLogEntity> allFailedWithFilter =
                wsBackendMessageLogDao.findAllFailedWithFilter(null, "SENDER1", null, null, null, 5);
        assertThat(allFailedWithFilter.size(), Is.is(1));
        assertThat(allFailedWithFilter, CoreMatchers.hasItems(entityFailed2021));
    }

    @Test
    public void findAllFailedWithFilter_FinalRecipient() {
        List<WSBackendMessageLogEntity> allFailedWithFilter =
                wsBackendMessageLogDao.findAllFailedWithFilter(null, null, "BACKEND1", null, null, 5);
        assertThat(allFailedWithFilter.size(), Is.is(1));
        assertThat(allFailedWithFilter, CoreMatchers.hasItems(entityFailed2021));
    }

    /**
     * The eligibility queries run through a DAO instance this case builds for itself, of the same
     * class and running its own real method and real query, differing only in the clock it reads.
     * Nothing in the shared context is substituted, so no global collaborator is left to restore
     * and no other test's context changes. The repush itself stays on the injected bean and the
     * transaction stays the one this test already runs in.
     *
     * <p>The clock is explicit because {@code updateForRetry} schedules the next attempt at the
     * instant it runs, and {@code NEXT_ATTEMPT} is a {@code datetime} with no fractional seconds,
     * so the stored value can be rounded up to a second past that instant. The query then asks for
     * rows strictly before the current time, and against a clock read milliseconds later the
     * rounded value is still in the future: the rows are excluded, correctly, and the case reads it
     * as a repush that did not happen. That is a difference of precision, not of transactional
     * visibility, and a run that passes only because the two moments landed either side of a second
     * boundary is passing by luck.
     */
    @Test
    public void findRetriableAfterRepushed() {
        DateExtService caseClock = Mockito.mock(DateExtService.class);
        WSBackendMessageLogDao eligibility = new WSBackendMessageLogDao(caseClock);
        ReflectionTestUtils.setField(eligibility, "em", em);

        Date beforeRepushMoment = new Date();
        Mockito.when(caseClock.getUtcDate()).thenReturn(beforeRepushMoment);

        List<WSBackendMessageLogEntity> beforeRepush = eligibility.findRetryMessages();
        Assertions.assertEquals(2, beforeRepush.size()); // only 2 are ready for retry and none of them is in send_failure status
        wsBackendMessageLogDao.updateForRetry(
                Arrays.asList(entityFailed2021.getMessageId(),
                        entityFailed2022.getMessageId()));
        em.refresh(entityFailed2021);
        em.refresh(entityFailed2022);

        // What the repush actually scheduled, checked before the clock moves. Moving the clock far
        // enough would make any schedule eligible, including one written arbitrarily far into the
        // future, and the case would then hide exactly the defect it should report. The only
        // tolerance admitted is the column's own: a whole second either way, which is what dropping
        // the fractional part can cost.
        Date repushWindowEnd = new Date();
        assertScheduledWithinTheRepush(entityFailed2021.getNextAttempt(), beforeRepushMoment, repushWindowEnd);
        assertScheduledWithinTheRepush(entityFailed2022.getNextAttempt(), beforeRepushMoment, repushWindowEnd);

        // Placed unambiguously after that window, so the rows are eligible by the clock and not by
        // where a second boundary happened to fall.
        Mockito.when(caseClock.getUtcDate())
                .thenReturn(new Date(repushWindowEnd.getTime() + ELIGIBILITY_MARGIN_MS));

        List<WSBackendMessageLogEntity> afterRepush = eligibility.findRetryMessages();
        // the 2 failed messages have been repushed so now they are added to the list waiting for retry
        Assertions.assertEquals(4, afterRepush.size());

        // check that the failed messages have been moved to backend status WAITING_FOR_RETRY, thus ready to be picked up for pushing again to C4
        Assertions.assertTrue(afterRepush.contains(entityFailed2021));
        Assertions.assertTrue(afterRepush.contains(entityFailed2022));

        Assertions.assertFalse(beforeRepush.contains(entityFailed2021));
        Assertions.assertFalse(beforeRepush.contains(entityFailed2022));
    }

    /**
     * The repush scheduled the next attempt for the moment it ran, so the stored value belongs
     * between the two moments this case took around it, widened by exactly what the column's
     * missing fractional part can cost and by nothing else. A schedule outside that window is a
     * defect of the repush, and it must fail here rather than be absorbed by a clock placed far
     * enough ahead to reach it.
     */
    private void assertScheduledWithinTheRepush(Date scheduled, Date windowStart, Date windowEnd) {
        Assertions.assertNotNull(scheduled, "the repush must schedule a next attempt");
        Assertions.assertTrue(scheduled.getTime() >= windowStart.getTime() - COLUMN_PRECISION_MS
                        && scheduled.getTime() <= windowEnd.getTime() + COLUMN_PRECISION_MS,
                "the repush scheduled [" + scheduled + "] outside the window it ran in, ["
                        + windowStart + "] to [" + windowEnd + "], widened by the column's precision");
    }
}
