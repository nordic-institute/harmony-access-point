package eu.domibus.core.message;

import com.google.common.primitives.Longs;
import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.*;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.messaging.MessagingProcessingException;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.plugin.Submission;
import eu.domibus.plugin.handler.MessageSubmitter;
import eu.domibus.test.ITTestsService;
import eu.domibus.test.common.SubmissionUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static eu.domibus.api.ebms3.model.Ebms3Property.MIME_TYPE;
import static eu.domibus.messaging.MessageConstants.COMPRESSION_PROPERTY_KEY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
public class PartInfoDaoIT extends AbstractTomcatTestIT {
    public static final String MPC = "UserMessageLogDaoITMpc";

    @Autowired
    ITTestsService itTestsService;

    @Autowired
    PartInfoDao partInfoDao;

    @Autowired
    protected SubmissionUtil submissionUtil;

    @Autowired
    MessageSubmitter messageSubmitter;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    @Autowired
    BackendConnectorProvider backendConnectorProvider;

    private UserMessageLog userMessageLog;

    @BeforeEach
    public void before() throws IOException, XmlProcessingException {
        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString()))
                .thenReturn(backendConnectorMock);

        uploadPMode();
    }

    @AfterEach
    void tearDown() {
        if(userMessageLog != null) {
            itTestsService.deleteAllMessages(userMessageLog.getUserMessage().getMessageId());
        }
    }

    @Test
    void findPartInfo() throws MessagingProcessingException {
        userMessageLog = itTestsService.sendMessage(MessageStatus.ACKNOWLEDGED);
        List<PartInfoDto> fileSystemPayloadFilenames = partInfoDao.findPartInfo(
                        userMessageLog.getEntityId());

        assertEquals(1, fileSystemPayloadFilenames.size());
    }

    @Test
    void clearDatabasePayloads() throws MessagingProcessingException {
        userMessageLog = itTestsService.sendMessage(MessageStatus.ACKNOWLEDGED);

        List<PartInfoDto> partInfo = partInfoDao.findPartInfo(userMessageLog.getEntityId());

        partInfoDao.clearDatabasePayloads(
                partInfo.stream().map(PartInfoDto::getEntityId).collect(Collectors.toList()));

        assertEquals(1, partInfoDao.findPartInfo(userMessageLog.getEntityId()).size());
    }

    @Test
    public void testPartInfoWhenSend() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        final String messageId = messageSubmitter.submit(submission, "mybackend");

        final UserMessageLog userMessageLog = userMessageLogDao.findByMessageId(messageId);
        assertNotNull(userMessageLog);

        List<PartInfo> partInfos = partInfoDao.findPartInfoByUserMessageEntityId(userMessageLog.getEntityId());
        assertEquals(1, partInfos.size());
        Set<PartProperty> partProperties = partInfos.get(0).getPartProperties();
        assertEquals(2, partProperties.size());
        List<PartProperty> partPropertiesList = new ArrayList<>(partProperties);
        assertEquals(MIME_TYPE, partPropertiesList.get(0).getName());
        assertEquals(COMPRESSION_PROPERTY_KEY, partPropertiesList.get(1).getName());
    }

    @Test
    public void findUserMessageById() throws Exception {

        itTestsService.receiveMessage("msg1");

        final UserMessageLog userMessageLog = userMessageLogDao.findByMessageId("msg1");
        List<PartInfo> partInfos = partInfoDao.findPartInfoByUserMessageEntityId(userMessageLog.getEntityId());
        assertEquals(1, partInfos.size());
        Set<PartProperty> partProperties = partInfos.get(0).getPartProperties();
        assertEquals(2, partProperties.size());
        List<PartProperty> partPropertiesList = new ArrayList<>(partProperties);
        PartProperty partProperty1 = partPropertiesList.get(0);
        assertEquals("description", partProperty1.getName());
        PartProperty partProperty2 = partPropertiesList.get(1);
        assertEquals(MIME_TYPE, partProperty2.getName());

        messageDaoTestUtil.deleteMessages(Longs.asList(userMessageLog.getEntityId()));
    }

}
