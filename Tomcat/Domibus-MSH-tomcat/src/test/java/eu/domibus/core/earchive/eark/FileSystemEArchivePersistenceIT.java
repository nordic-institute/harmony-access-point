package eu.domibus.core.earchive.eark;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.earchive.EArchiveBatchUserMessage;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.core.earchive.BatchEArchiveDTO;
import eu.domibus.core.earchive.BatchEArchiveDTOBuilder;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.roda_project.commons_ip2.model.IPConstants;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_STORAGE_LOCATION;
import static eu.domibus.core.earchive.eark.EArchivingFileService.SOAP_ENVELOPE_XML;
import static java.util.Arrays.asList;
import static org.apache.commons.lang3.StringUtils.contains;
import static org.apache.commons.lang3.StringUtils.equalsIgnoreCase;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author François Gautier
 * @since 5.0
 */
@Disabled("Enable with EDELIVERY-15414")
public class FileSystemEArchivePersistenceIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(FileSystemEArchivePersistenceIT.class);
    public static final String MESSAGE_ATTACHMENT_MSG1 = "message.attachment.txt";
    public static final String MESSAGE_ATTACHMENT_MSG2 = "message.attachment.xml";

    @Autowired
    private FileSystemEArchivePersistence fileSystemEArchivePersistence;

    private File temp;

    private BatchEArchiveDTO batchEArchiveDTO;
    private String batchId;
    private String msg1;
    private String msg2;
    private List<EArchiveBatchUserMessage> userMessageEntityIds;

    @BeforeEach
    public void setUp() throws Exception {
        batchId = UUID.randomUUID().toString();
        msg1 = UUID.randomUUID().toString();
        msg2 = UUID.randomUUID().toString();

        batchEArchiveDTO = new BatchEArchiveDTOBuilder()
                .batchId(batchId)
                .messages(asList(msg1, msg2))
                .createBatchEArchiveDTO();
        Random random = new Random();
        userMessageEntityIds = asList(new EArchiveBatchUserMessage(random.nextLong(), msg1), new EArchiveBatchUserMessage(random.nextLong(), msg2));

        temp = Files.createTempDirectory("tmpDirPrefix").toFile();
        LOG.info("temp folder created: [{}]", temp.getAbsolutePath());

        domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_EARCHIVE_STORAGE_LOCATION, "temp.getAbsolutePath()");
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_STORAGE_LOCATION, temp.getAbsolutePath());
        domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_EARCHIVE_ACTIVE, "true");
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_ACTIVE, "true");
    }

    @AfterEach
    public void tearDown() throws IOException {
        FileUtils.deleteDirectory(temp);
        LOG.info("temp folder deleted: [{}]", temp.getAbsolutePath());

        domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_EARCHIVE_STORAGE_LOCATION, "empty");
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_STORAGE_LOCATION, "empty");
        domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_EARCHIVE_ACTIVE, "false");
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_ACTIVE, "false");
    }

    @SuppressWarnings("ConstantConditions")
    @Test
    void createEArkSipStructure() {
        Map<String, ArchivingFileDTO> messageId1 = new HashMap<>();
        putRaw(messageId1, "test1");
        putFile(messageId1, MESSAGE_ATTACHMENT_MSG1, "attachmentTXT");
        Map<String, ArchivingFileDTO> messageId2 = new HashMap<>();
        putRaw(messageId2, "test2");
        putFile(messageId2, MESSAGE_ATTACHMENT_MSG2, "attachmentXML");
        Date messageStartDate = new Date();
        Date messageEndDate = new Date();

        fileSystemEArchivePersistence.createEArkSipStructure(batchEArchiveDTO, userMessageEntityIds, messageStartDate, messageEndDate);

        File[] files = temp.listFiles();
        File batchFolder = files[0];
        File representation = Arrays.stream(batchFolder.listFiles()).sorted().collect(Collectors.toList()).get(1);
        File mets = Arrays.stream(batchFolder.listFiles()).sorted().collect(Collectors.toList()).get(0);
        File representation1 = representation.listFiles()[0];
        File data = representation1.listFiles()[0];

        assertEquals(batchId, batchFolder.getName());
        assertEquals(IPConstants.METS_FILE, mets.getName());
        assertEquals(IPConstants.REPRESENTATIONS, representation.getName());
        assertEquals(IPConstants.METS_REPRESENTATION_TYPE_PART_1 + "1", representation1.getName());
        assertEquals(IPConstants.DATA, data.getName());

        File[] files1 = data.listFiles();
        for (File file : files1) {
            if (contains(file.getName(), ".json")) {
                assertEquals("batch.json", file.getName());
            }
            if (equalsIgnoreCase(file.getName(), msg1)) {
                List<File> collect = Arrays.stream(file.listFiles()).sorted().collect(Collectors.toList());
                assertEquals(MESSAGE_ATTACHMENT_MSG1, collect.get(0).getName());
                assertEquals(SOAP_ENVELOPE_XML, collect.get(1).getName());
            }
            if (equalsIgnoreCase(file.getName(), msg2)) {
                List<File> collect = Arrays.stream(file.listFiles()).sorted().collect(Collectors.toList());
                assertEquals(MESSAGE_ATTACHMENT_MSG2, collect.get(0).getName());
                assertEquals(SOAP_ENVELOPE_XML, collect.get(1).getName());
            }
        }
    }

    private void putRaw(Map<String, ArchivingFileDTO> messageId1, String test1) {
        putFile(messageId1, SOAP_ENVELOPE_XML, test1);
    }

    private void putFile(Map<String, ArchivingFileDTO> messageId1, String s, String test1) {
        messageId1.put(s, ArchivingFileDTOBuilder.getInstance().setInputStream(new ByteArrayInputStream(test1.getBytes(StandardCharsets.UTF_8))).build());
    }
}
