package eu.domibus.core.message;

import eu.domibus.api.model.DatabasePartition;
import eu.domibus.api.model.PartInfo;
import eu.domibus.api.model.PartProperty;
import eu.domibus.api.model.UserMessage;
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
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.*;

import static eu.domibus.api.multitenancy.DomainService.DEFAULT_DOMAIN;
import static java.util.Arrays.asList;
import static org.junit.jupiter.api.Assertions.fail;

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
    protected PayloadFileStorageProvider storageProvider;

    @Injectable
    private PayloadPersistenceHelper payloadPersistenceHelper;

    @Injectable
    protected DomainContextProvider domainContextProvider;

    @Injectable
    private TsidUtil tsidUtil;

    @SuppressWarnings("squid:S2699")
    @Test
    void clearPayloadData_empty() {
        new Expectations(partInfoService) {{
            partInfoDao.findPartInfoByUserMessageEntityId(1L);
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
//        DatabasePartition p123 = new DatabasePartition("P123", 689473113292800000L);
        DatabasePartition p123 = new DatabasePartition("P123", 689850600652800000L);
        DeleteFolderResult deleteFolderResult = new DeleteFolderResult();
        deleteFolderResult.setResult(DeleteFolderResult.Result.OK);

        new Expectations(partInfoService) {{
            domibusPayloadManagerSpiProvider.getDomibusPayloadManagerSpiForCurrentDomain();
            result = fileSystemPayloadManagerSpi;

            fileSystemPayloadManagerSpi.arePayloadsStoredInDomibusDatabase();
            result = false;

            tsidUtil.getZonedDateTimeFromTsid(p123.getHighValue() - 1);
            result = new TsidUtilImpl().getZonedDateTimeFromTsid(p123.getHighValue() - 1);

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
    void clearPayloadData_find2(@Injectable final PartInfo partInfo1,
                                @Injectable final PartInfo partInfo2) {
        List<PartInfo> partInfos = asList(partInfo1, partInfo2);
        new Expectations(partInfoService) {{
            partInfoDao.findPartInfoByUserMessageEntityId(1L);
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
        try {
            partInfoService.checkPartInfoCharset(userMessage, Collections.singletonList(partInfo));
            fail("EBMS3Exception was expected!!");
        } catch (EbMS3Exception e) {
            Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0003, e.getEbMS3ErrorCode());
        }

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
