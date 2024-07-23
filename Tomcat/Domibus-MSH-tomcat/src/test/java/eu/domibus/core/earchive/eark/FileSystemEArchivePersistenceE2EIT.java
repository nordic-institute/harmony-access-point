package eu.domibus.core.earchive.eark;

import com.fasterxml.jackson.databind.ObjectMapper;
import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.earchive.BatchEArchiveDTO;
import eu.domibus.core.earchive.BatchEArchiveDTOBuilder;
import eu.domibus.api.earchive.EArchiveBatchUserMessage;
import eu.domibus.core.earchive.storage.EArchiveFileStorage;
import eu.domibus.core.earchive.storage.EArchiveFileStorageFactory;
import eu.domibus.core.earchive.storage.EArchiveFileStorageProvider;
import eu.domibus.core.ebms3.receiver.MSHWebservice;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.payload.persistence.filesystem.PayloadFileStorageProvider;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.BackendConnectorMock;
import eu.domibus.test.common.SoapSampleUtil;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.reflect.FieldUtils;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.VFS;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.roda_project.commons_ip2.model.IPConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_STORAGE_LOCATION;
import static eu.domibus.core.earchive.eark.EArchivingFileService.SOAP_ENVELOPE_XML;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author François Gautier
 * @since 5.0
 */
@Transactional
public class FileSystemEArchivePersistenceE2EIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(FileSystemEArchivePersistenceE2EIT.class);

    @Autowired
    private UserMessageDao userMessageDao;

    @Autowired
    private FileSystemEArchivePersistence fileSystemEArchivePersistence;

    @Autowired
    protected MSHWebservice mshWebserviceTest;

    @Autowired
    protected SoapSampleUtil soapSampleUtil;

    @Autowired
    protected EArchiveFileStorageProvider storageProvider;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected DomainService domainService;

    @Autowired
    protected EArchiveFileStorageFactory storageFactory;

    @Autowired
    private BackendConnectorProvider backendConnectorProvider;

    @Autowired
    private PayloadFileStorageProvider payloadFileStorageProvider;

    @Autowired
    private EArchiveFileStorageProvider eArchiveFileStorageProvider;

    private File temp;

    private BatchEArchiveDTO batchEArchiveDTO;

    private String messageId;
    private String messageId2;
    private String messageId3;
    private String batchId;

    @Transactional
    @BeforeEach
    public void setUp() throws Exception {

        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString()))
                .thenReturn(backendConnectorMock);
        // because we must not use DirtyContext do not use common identifiers!
        //messageId = "43bb6883-77d2-4a41-bac4-52a485d50084@domibus.eu";
        messageId = UUID.randomUUID() + "@domibus.eu";
        messageId2 = UUID.randomUUID() + "@domibus.eu";
        messageId3 = UUID.randomUUID() + "@domibus.eu";

        batchId = UUID.randomUUID().toString();
        batchEArchiveDTO = new BatchEArchiveDTOBuilder()
                .batchId(batchId)
                .messageEndId("")
                .messages(Arrays.asList(messageId, messageId2, messageId3))
                .createBatchEArchiveDTO();
        temp = Files.createTempDirectory(Paths.get("target"), "tmpDirPrefix").toFile();
        LOG.info("temp folder created: [{}]", temp.getAbsolutePath());


        uploadPMode(SERVICE_PORT);

        mshWebserviceTest.invoke(soapSampleUtil.createSOAPMessage("SOAPMessage4.xml", messageId, false));
        mshWebserviceTest.invoke(soapSampleUtil.createSOAPMessage("SOAPMessage4_compressed.xml", messageId2, true));
        mshWebserviceTest.invoke(soapSampleUtil.createSOAPMessage("SOAPMessage4_noPropertyPart.xml", messageId3, false));

        domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_EARCHIVE_STORAGE_LOCATION, temp.getAbsolutePath());
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_STORAGE_LOCATION, temp.getAbsolutePath());
        domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_EARCHIVE_ACTIVE, "true");
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_ACTIVE, "true");

        eArchiveFileStorageProvider.initialize();

        // reset
        EArchiveFileStorage currentStorage = storageProvider.getCurrentStorage();
        FieldUtils.writeField(currentStorage, "storageDirectory", null, true);
        currentStorage.init();
    }

    @AfterEach
public void tearDown() throws IOException {
        FileUtils.deleteDirectory(temp);
        LOG.info("temp folder deleted: [{}]", temp.getAbsolutePath());
    }

    @SuppressWarnings("ConstantConditions")
    @Test
    public void createEArkSipStructure() throws IOException {
        UserMessage byMessageId = userMessageDao.findByMessageId(messageId);
        UserMessage byMessageId2 = userMessageDao.findByMessageId(messageId2);
        UserMessage byMessageId3 = userMessageDao.findByMessageId(messageId3);
        Date messageStartDate = new Date();
        Date messageEndDate = new Date();

        DomibusEARKSIPResult fileObject = fileSystemEArchivePersistence.createEArkSipStructure(batchEArchiveDTO,
                Arrays.asList(
                        new EArchiveBatchUserMessage(byMessageId.getEntityId(), messageId),
                        new EArchiveBatchUserMessage(byMessageId2.getEntityId(), messageId2),
                        new EArchiveBatchUserMessage(byMessageId3.getEntityId(), messageId3)), messageStartDate, messageEndDate);
        try (FileObject batchDirectory = VFS.getManager().resolveFile(fileObject.getDirectory().toUri())) {

            // must have more than one subfolder item
            assertTrue(temp.listFiles().length > 0);
            File batchFolder = getFileItem(batchDirectory.getName().getBaseName(), temp.listFiles(), true);
            assertNotNull(batchFolder);
            File representation = getFileItem("representations", batchFolder.listFiles(), true);
            assertNotNull(representation);
            File representation1 = getFileItem("representation1", representation.listFiles(), true);
            assertNotNull(representation1);
            File data = getFileItem(IPConstants.DATA, representation1.listFiles(), true);
            assertNotNull(data);
            File metsData = getFileItem(IPConstants.METS_FILE, batchFolder.listFiles(), false);
            assertNotNull(metsData);

            assertEquals(batchId, batchFolder.getName());
            assertEquals(IPConstants.REPRESENTATIONS, representation.getName());
            assertEquals(IPConstants.METS_REPRESENTATION_TYPE_PART_1 + "1", representation1.getName());

            File[] messageIDFiles = data.listFiles();
            for (File file : messageIDFiles) {
                if (StringUtils.contains(file.getName(), ".json")) {
                    LOG.info("StringUtils.containsAny(file.getName(), \".json\") : [{}]", file.getName());
                    assertEquals("batch.json", file.getName());
                    BatchEArchiveDTO batchEArchiveDTO = new ObjectMapper().readValue(file, BatchEArchiveDTO.class);
                    assertNotNull(batchEArchiveDTO.getManifestChecksum());
                    assertEquals(byMessageId.getMessageId(), batchEArchiveDTO.getMessages().get(0));
                }
                if (StringUtils.equalsIgnoreCase(file.getName(), messageId)) {
                    List<File> collect = Arrays.stream(file.listFiles()).sorted().collect(Collectors.toList());
                    assertEquals("message.attachment.xml", collect.get(0).getName());
                    //TODO check if the attachment is unzipped
                    assertEquals(SOAP_ENVELOPE_XML, collect.get(1).getName());
                }
            }
        }
    }

    public File getFileItem(String name, File[] files, boolean isFolder) {
        return Arrays.stream(files)
                .filter(file -> (isFolder ? file.isDirectory() : file.isFile()) && StringUtils.equals(file.getName(), name))
                .findFirst()
                .orElse(null);

    }
}
