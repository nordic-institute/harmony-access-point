package eu.domibus.core.message;

import eu.domibus.api.model.*;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.TsidUtil;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.payload.persistence.DomibusPayloadManagerSpiProviderImpl;
import eu.domibus.core.payload.persistence.FileSystemPayloadManagerSpi;
import eu.domibus.core.payload.persistence.PayloadPersistenceHelper;
import eu.domibus.core.spi.payload.DeleteFolderResult;
import eu.domibus.core.util.TsidUtilImpl;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.*;

import static eu.domibus.api.multitenancy.DomainService.DEFAULT_DOMAIN;
import static java.util.Arrays.asList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * @author François Gautier
 * @since 5.0
 */
@SuppressWarnings("ResultOfMethodCallIgnored")
@ExtendWith(JMockitExtension.class)
public class PartInfoServiceImplTest {

    @Tested
    private PartInfoServiceImpl partInfoService;

    @Injectable
    DomibusPayloadManagerSpiProviderImpl domibusPayloadManagerSpiProvider;

    @Injectable
    DomainContextProvider domainContextProvider;

    @Injectable
    private DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    private PartInfoDao partInfoDao;

    @Injectable
    private PayloadPersistenceHelper payloadPersistenceHelper;

    @Injectable
    private TsidUtil tsidUtil;

    @Test
    void getPayloadFolder() {
        long databasePartitionHighValue = 717316581557796723L;
        new Expectations() {{
            tsidUtil.getZonedDateTimeFromTsid(databasePartitionHighValue);
            result = new TsidUtilImpl().getZonedDateTimeFromTsid(databasePartitionHighValue);

        }};
        assertThat(partInfoService.getPayloadFolder(databasePartitionHighValue), CoreMatchers.containsString("2025/06/02/09/"));
    }

    @SuppressWarnings("squid:S2699")
    @Test
    void clearPayloadData_empty() {
        new Expectations(partInfoService) {{
            partInfoDao.findPartInfo(1L);
            result = new ArrayList<>();
            times = 1;
        }};

        partInfoService.clearPayloadData(1L);

        new FullVerifications() {
        };
    }

    @SuppressWarnings("squid:S2699")
    @Test
    void test_deleteAllPayloadFromFileSystem_skipped(@Injectable FileSystemPayloadManagerSpi fileSystemPayloadManagerSpi) {

        new Expectations() {{
            domibusPayloadManagerSpiProvider.getDomibusPayloadManagerSpiForCurrentDomain();
            result = fileSystemPayloadManagerSpi;

            fileSystemPayloadManagerSpi.arePayloadsStoredInDomibusDatabase();
            result = true;

        }};
        partInfoService.deleteAllPayloadFromFileSystem(List.of(new DatabasePartition("P123", 230701090000000000L)));

        new FullVerifications() {
        };
    }

    @SuppressWarnings("squid:S2699")
    @Test
    void test_deleteAllPayloadFromFileSystem_ok(@Injectable FileSystemPayloadManagerSpi fileSystemPayloadManagerSpi) {
        DatabasePartition p123 = new DatabasePartition("P123", 689850600652800000L);
        DeleteFolderResult deleteFolderResult = new DeleteFolderResult();
        deleteFolderResult.setResult(DeleteFolderResult.Result.OK);

        new Expectations(partInfoService) {{
            domibusPayloadManagerSpiProvider.getDomibusPayloadManagerSpiForCurrentDomain();
            result = fileSystemPayloadManagerSpi;

            fileSystemPayloadManagerSpi.arePayloadsStoredInDomibusDatabase();
            result = false;

            tsidUtil.getZonedDateTimeFromTsid(p123.getHighValue());
            result = new TsidUtilImpl().getZonedDateTimeFromTsid(p123.getHighValue());

            domainContextProvider.getCurrentDomain();
            result = DEFAULT_DOMAIN;

            fileSystemPayloadManagerSpi.deleteFolder(DEFAULT_DOMAIN.getCode(), "2025/03/18/14/");
            result = deleteFolderResult;
        }};
        partInfoService.deleteAllPayloadFromFileSystem(List.of(p123));

        new FullVerifications() {
        };
    }

    @Test
    void clearPayloadData_find2(@Injectable final PartInfoDto partInfo1,
                                @Injectable final PartInfoDto partInfo2) {
        List<PartInfoDto> partInfos = asList(partInfo1, partInfo2);
        new Expectations(partInfoService) {{
            partInfoDao.findPartInfo(1L);
            result = partInfos;
            times = 1;

            partInfoService.clearDatabasePayloads(partInfos);
            times = 1;
            partInfoService.clearFileSystemPayloads(partInfos);
            times = 1;
        }};

        partInfoService.clearPayloadData(1L);

        new Verifications() {
        };
    }

    @Test
    void testScheduleSourceMessagePayloads(@Injectable final UserMessage userMessage,
                                           @Injectable final Domain domain,
                                           @Injectable final PartInfo partInfo) {


        List<PartInfo> partInfos = new ArrayList<>();
        partInfos.add(partInfo);

        new Expectations() {{
            partInfo.getLength();
            result = 20 * PartInfoServiceImpl.BYTES_IN_MB;

            domibusPropertyProvider.getLongProperty(PartInfoServiceImpl.PROPERTY_PAYLOADS_SCHEDULE_THRESHOLD);
            result = 15;
        }};

        final boolean scheduleSourceMessagePayloads = partInfoService.scheduleSourceMessagePayloads(partInfos);
        Assertions.assertTrue(scheduleSourceMessagePayloads);

        new Verifications() {
        };
    }

    @Test
    void testScheduleSourceMessagePayloads_noParts() {


        final boolean scheduleSourceMessagePayloads = partInfoService.scheduleSourceMessagePayloads(null);
        Assertions.assertFalse(scheduleSourceMessagePayloads);

        new FullVerifications() {
        };
    }

    @Test
    void testCheckCharset_HappyFlow() throws EbMS3Exception {
        UserMessage userMessage = new UserMessage();
        PartInfo partInfo = getPartInfo("MimeType", "text/xml");

        partInfoService.checkPartInfoCharset(userMessage, Collections.singletonList(partInfo));
    }

    @Test
    void testCheckCharset_InvalidCharset() {
        UserMessage userMessage = new UserMessage();
        PartInfo partInfo = getPartInfo("CharacterSet", "!#InvalidCharSet");
        EbMS3Exception e = assertThrows(EbMS3Exception.class, () -> partInfoService.checkPartInfoCharset(userMessage, Collections.singletonList(partInfo)));
        Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0003, e.getEbMS3ErrorCode());

        new Verifications() {
        };
    }

    private PartInfo getPartInfo(String name, String value) {
        return getPartInfo(name, value, null);
    }

    public PartInfo getPartInfo(String name, String value, String href) {
        PartInfo partInfo = new PartInfo();

        Set<PartProperty> partProperties1 = new HashSet<>();
        PartProperty partProperty = new PartProperty();
        partProperty.setName(name);
        partProperty.setValue(value);
        partProperties1.add(partProperty);
        partInfo.setPartProperties(partProperties1);
        partInfo.setHref(href);
        return partInfo;
    }
}
