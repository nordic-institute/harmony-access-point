package eu.domibus.core.earchive;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.earchive.*;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.scheduler.DomibusScheduler;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.earchive.job.EArchivingRetentionService;
import eu.domibus.core.earchive.listener.EArchiveListener;
import eu.domibus.core.earchive.storage.EArchiveFileStorage;
import eu.domibus.core.earchive.storage.EArchiveFileStorageProvider;
import eu.domibus.ext.services.DomibusSchedulerExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.reflect.FieldUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileType;
import org.apache.commons.vfs2.VFS;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

import static eu.domibus.api.earchive.EArchiveBatchStatus.EXPIRED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
public class EArchivingRetentionServiceIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EArchivingRetentionServiceIT.class);

    @Autowired
    EArchivingDefaultService eArchivingService;

    @Autowired
    EArchiveBatchDao eArchiveBatchDao;

    @Autowired
    EArchivingRetentionService eArchivingRetentionService;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    protected EArchiveFileStorageProvider storageProvider;

    @Autowired
    EArchiveListener eArchiveListener;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    EArchiveBatchUserMessageDao eArchiveBatchUserMessageDao;

    EArchiveBatchEntity batch1, batch2, batch3, batch4;
    UserMessageLog uml1, uml2, uml3;
    private File temp;

    @Configuration
    static class ContextConfiguration {

        @Primary
        @Bean
        public DomibusSchedulerExtService domibusSchedulerExt() {
            return Mockito.mock(DomibusSchedulerExtService.class);
        }

        @Primary
        @Bean
        public DomibusScheduler domibusScheduler() {
            return Mockito.mock(DomibusScheduler.class);
        }
    }

    @BeforeEach
    public void setUp() throws Exception {
        temp = Files.createTempDirectory(Paths.get("target"), "tmpDirPrefix").toFile();
        LOG.info("temp folder created: [{}]", temp.getAbsolutePath());

        domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_EARCHIVE_STORAGE_LOCATION, temp.getAbsolutePath());
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_STORAGE_LOCATION, temp.getAbsolutePath());
        domibusPropertyProvider.setProperty(DomainService.DEFAULT_DOMAIN, DOMIBUS_EARCHIVE_ACTIVE, "true");
        domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_ACTIVE, "true");

        storageProvider.initialize();

        // reset
        EArchiveFileStorage currentStorage = storageProvider.getCurrentStorage();
        FieldUtils.writeField(currentStorage, "storageDirectory", null, true);
        currentStorage.init();

        Date currentDate = Calendar.getInstance().getTime();

        batch1 = EArchiveTestUtils.createEArchiveBatchEntity(
                UUID.randomUUID().toString(),
                EArchiveRequestType.CONTINUOUS,
                EArchiveBatchStatus.EXPORTED,
                DateUtils.addDays(currentDate, -31),
                2110100000000011L,
                2110100000000020L,
                1,
                "/tmp/batch");
        eArchiveBatchDao.create(batch1);

        batch2 = EArchiveTestUtils.createEArchiveBatchEntity(
                UUID.randomUUID().toString(),
                EArchiveRequestType.CONTINUOUS,
                EArchiveBatchStatus.STARTED,
                DateUtils.addDays(currentDate, -31),
                2110100000000011L,
                2110100000000020L,
                1,
                "/tmp/batch");
        eArchiveBatchDao.create(batch2);

        batch3 = EArchiveTestUtils.createEArchiveBatchEntity(
                UUID.randomUUID().toString(),
                EArchiveRequestType.CONTINUOUS,
                EArchiveBatchStatus.EXPORTED,
                DateUtils.addDays(currentDate, -29),
                2110100000000021L,
                2110100000000030L,
                1,
                "/tmp/batch");
        eArchiveBatchDao.create(batch3);

        batch4 = EArchiveTestUtils.createEArchiveBatchEntity(
                UUID.randomUUID().toString(),
                EArchiveRequestType.CONTINUOUS,
                EArchiveBatchStatus.QUEUED,
                DateUtils.addDays(currentDate, -29),
                2110100000000021L,
                2110100000000030L,
                1,
                "/tmp/batch");
        eArchiveBatchDao.create(batch4);

        uml1 = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingRetentionServiceIT-" + UUID.randomUUID(), currentDate);
        uml2 = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingRetentionServiceIT-" + UUID.randomUUID(), currentDate);
        uml3 = messageDaoTestUtil.createUserMessageAndUserMessageLog("EArchivingRetentionServiceIT-" + UUID.randomUUID(), currentDate);

        eArchiveBatchUserMessageDao.create(batch4, Arrays.asList(
                new EArchiveBatchUserMessage(uml1.getEntityId(), uml1.getUserMessage().getMessageId()),
                new EArchiveBatchUserMessage(uml2.getEntityId(), uml2.getUserMessage().getMessageId()),
                new EArchiveBatchUserMessage(uml3.getEntityId(), uml3.getUserMessage().getMessageId())));

        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString()))
                .thenReturn(backendConnectorMock);
    }

    @AfterEach
    public void tearDown() throws IOException {
        FileUtils.deleteDirectory(temp);
        itTestsService.deleteAllMessages(uml1.getUserMessage().getMessageId(),
                uml2.getUserMessage().getMessageId(),
                uml3.getUserMessage().getMessageId());

        eArchiveBatchDao.deleteAll(Arrays.asList(batch1, batch2, batch3, batch4));
        LOG.info("temp folder deleted: [{}]", temp.getAbsolutePath());
    }

    @Test
    public void expireBatches() {
        eArchivingRetentionService.expireBatches();

        EArchiveBatchFilter filter = new EArchiveBatchFilter(singletonList(EXPIRED), null, null, null, null, null, null, null, null, false);
        List<EArchiveBatchRequestDTO> batchRequestsCount = eArchivingService.getBatchRequestList(filter);
        // Only one expired
        Assertions.assertEquals(1, batchRequestsCount.size());
    }

    @Test
    public void cleanStoredBatches() throws IOException {
        executeInTransaction(() -> {
            //setup batch and export messages
            EArchiveBatchEntity eArchiveBatch = eArchivingService.getEArchiveBatch(batch4.getEntityId(), true);
            String batchId = eArchiveBatch.getBatchId();
            try {
                Files.createDirectory(Paths.get(temp.getAbsolutePath(), batchId));
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            eArchiveListener.onMessageExportBatch(eArchiveBatch, eArchiveBatch.geteArchiveBatchUserMessages());
            // need to set the status manually now
            eArchiveBatchDao.setStatus(eArchiveBatch, EArchiveBatchStatus.ARCHIVED, null, null);
            // check exported successfully
            try (FileObject batchDirectory = VFS.getManager().resolveFile(new File(storageProvider.getCurrentStorage().getEArchiveLocation()), batch4.getBatchId())) {
                final FileObject[] children = batchDirectory.getChildren();
                Assertions.assertEquals(2, children.length);
                Assertions.assertNotNull(batchDirectory.getChild("METS.xml"));
            } catch (Exception e) {
                LOG.error("Error reading eark structure for batch [{}]", batch4.getBatchId(), e);
            }

            domibusPropertyProvider.setProperty(DOMIBUS_EARCHIVE_RETENTION_DELETE_DB, "false");

            eArchivingRetentionService.cleanStoredBatches(() -> false);
        });


        EArchiveBatchFilter filter = new EArchiveBatchFilter(emptyList(), null, null, null, null, null, null, null, null, true);
        List<EArchiveBatchRequestDTO> batchRequestsCount = eArchivingService.getBatchRequestList(filter);
        for (EArchiveBatchRequestDTO eArchiveBatchRequestDTO : batchRequestsCount) {
            LOG.info("eArchiveBatchRequestDTO [{}]", eArchiveBatchRequestDTO);
        }
        // Only one deleted
        Assertions.assertEquals(1, batchRequestsCount.size());

        // check nothing left
        try (FileObject batchDirectory = VFS.getManager().resolveFile(new File(storageProvider.getCurrentStorage().getEArchiveLocation()), batch4.getBatchId())) {
            Assertions.assertEquals(FileType.IMAGINARY, batchDirectory.getType());
        } catch (Exception e) {
            LOG.error("Error reading eark structure for batch [{}]", batch4.getBatchId(), e);
        }
    }
}
