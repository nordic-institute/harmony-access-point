package eu.domibus.core.message.retention;

import eu.domibus.api.model.DatabasePartition;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.payload.PartInfoService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.DateUtil;
import eu.domibus.api.util.DbSchemaUtil;
import eu.domibus.core.alerts.configuration.common.AlertConfigurationService;
import eu.domibus.core.alerts.service.EventService;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.pmode.provider.RetentionPModeHelper;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.*;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PARTITIONS_DROP_CHECK_MESSAGES_EARCHIVED;
import static eu.domibus.core.message.retention.PartitionService.PARTITION_NAME_REGEXP;
import static eu.domibus.core.message.retention.PartitionServiceTest.*;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * @author idragusa
 * @since 5.0
 */
@ExtendWith(JMockitExtension.class)
public class MessageRetentionPartitionsServiceTest {

    public static final Long NOW_AS_NUMBER = 230702090000000000L;
    public static final long TWO_HOURS = 20000000000L;

    @Tested
    MessageRetentionPartitionsService messageRetentionPartitionsService;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    RetentionPModeHelper retentionPModeHelper;

    @Injectable
    UserMessageDao userMessageDao;

    @Injectable
    UserMessageLogDao userMessageLogDao;

    @Injectable
    EventService eventService;

    @Injectable
    DomibusConfigurationService domibusConfigurationService;

    @Injectable
    DbSchemaUtil dbSchemaUtil;

    @Injectable
    DomainContextProvider domainContextProvider;

    @Injectable
    DateUtil dateUtil;

    @Injectable
    PartitionService partitionService;

    @Injectable
    AlertConfigurationService alertConfigurationService;

    @Injectable
    PartInfoService partInfoService;

    @Test
    public void testPartitionName() {
        String partitionNameOld = "P23032207";
        String partitionNameNew = "SYS_P12345";

        Assertions.assertTrue(partitionNameOld.matches(PARTITION_NAME_REGEXP));
        Assertions.assertTrue(partitionNameNew.matches(PARTITION_NAME_REGEXP));
    }

    @Test
    public void deleteExpiredMessagesTest() {
        List<String> mpcs = new ArrayList<>();
        mpcs.add("mpc1");
        mpcs.add("mpc2");
        new Expectations() {{
            retentionPModeHelper.getRetentionDownloadedByMpcURI("mpc1");
            result = 1200;

            retentionPModeHelper.getRetentionDownloadedByMpcURI("mpc2");
            result = 1440;

            retentionPModeHelper.getRetentionUndownloadedByMpcURI(anyString);
            result = 1300;

            retentionPModeHelper.getRetentionSentFailureByMpcURI(anyString);
            result = 600;

            retentionPModeHelper.getMpcURIList();
            result = mpcs;

            domibusConfigurationService.isMultiTenantAware();
            result = false;

            userMessageDao.findAllPartitions();
            result = Arrays.asList(
                    DB_PARTITION_DEFAULT,
                    DB_PARTITION_MESSAGES_BEFORE_PARTIONING,
                    DB_PARTITION_UNTIL_NOW_MINUS_1H
            );

            partitionService.getPartitionHighValueFromDate(withAny(new Date()));
            result = NOW_AS_NUMBER;
        }};

        messageRetentionPartitionsService.deleteExpiredMessages();

    }

    @Test
    public void verifySafeGuard() {
        new Expectations() {{
            domibusPropertyProvider.getBooleanProperty(DOMIBUS_EARCHIVE_ACTIVE);
            result = false;
            domibusPropertyProvider.getBooleanProperty(DOMIBUS_PARTITIONS_DROP_CHECK_MESSAGES_EARCHIVED);
            result = false;
        }};

        Assertions.assertTrue(messageRetentionPartitionsService.verifyIfAllMessagesAreArchived("mypart"));
    }


    @Test
    public void testGetExpiredPartitionsWithNothingExpired() {
        List<DatabasePartition> partitions = Arrays.asList(
                DB_PARTITION_DEFAULT,
                DB_PARTITION_MESSAGES_BEFORE_PARTIONING
        );
        new Expectations() {{
            partitionService.getNewestNonDefaultPartition(partitions);
            result = DB_PARTITION_MESSAGES_BEFORE_PARTIONING;

            partitionService.getPartitionHighValueFromDate(withAny(new Date()));
            result = NOW_AS_NUMBER - TWO_HOURS;

        }};

        List<DatabasePartition> expiredPartitions = messageRetentionPartitionsService.getExpiredPartitionNames(partitions);

        assertThat(expiredPartitions, empty());
    }

    @Test
    public void testGetExpiredPartitionsWithNoPartitions() {
        List<DatabasePartition> partitions = Collections.singletonList(
                DB_PARTITION_DEFAULT
        );
        new Expectations() {{
            partitionService.getNewestNonDefaultPartition(partitions);
            result = null;

        }};

        List<DatabasePartition> expiredPartitions = messageRetentionPartitionsService.getExpiredPartitionNames(partitions);

        assertThat(expiredPartitions, empty());
    }

    @Test
    public void testGetExpiredPartitionsWithOneExpiredPartition() {
        List<DatabasePartition> partitions = Arrays.asList(
                DB_PARTITION_DEFAULT,
                DB_PARTITION_MESSAGES_BEFORE_PARTIONING,
                DB_PARTITION_UNTIL_NOW_MINUS_1H,
                DB_PARTITION_UNTIL_NOW,
                DB_PARTITION_UNTIL_NOW_PLUS_1H
        );
        new Expectations() {{
            partitionService.getPartitionHighValueFromDate(withAny(new Date()));
            result = NOW_AS_NUMBER;
        }};

        List<DatabasePartition> expiredPartitions = messageRetentionPartitionsService.getExpiredPartitionNames(partitions);
        assertFalse(expiredPartitions.isEmpty());
    }
}
