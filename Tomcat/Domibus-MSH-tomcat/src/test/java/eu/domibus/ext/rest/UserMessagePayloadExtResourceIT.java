package eu.domibus.ext.rest;


import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.PartInfo;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.payload.PartInfoService;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.common.MessageDaoTestUtil;
import eu.domibus.core.spi.validation.UserMessageValidatorSpi;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static eu.domibus.core.spi.payload.DomibusPayloadManagerSpi.DOMIBUS_DATABASE_SPI;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


public class UserMessagePayloadExtResourceIT extends AbstractTomcatTestIT {

    public static final String TEST_ENDPOINT_DOWNLOAD_PAYLOAD_IDS = "/ext/messages/ids/{messageEntityId}/payloads/{cid}";
    public static final String TEST_ENDPOINT_DOWNLOAD_PAYLOAD_MESSAGE_IDS = "/ext/messages/{messageId}/payloads/{cid}";

    @Autowired
    UserMessageValidatorSpi userMessageValidatorSpi;

    @Autowired
    UserMessagePayloadExtResource payloadExtResource;

    @Autowired
    MessageDaoTestUtil messageDaoTestUtil;

    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webAppContext;

   /* @Autowired
    NotUsedDatabasePayloadPersistence databasePayloadPersistence;*/

    @Autowired
    UserMessageService userMessageService;

    @Autowired
    PartInfoService partInfoService;

    @BeforeEach
    public void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webAppContext)
                .build();
    }

    @Test
    public void testPayloadValidation_ok() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "hello.txt",
                MediaType.TEXT_PLAIN_VALUE,
                "Hello, World!".getBytes()
        );

        mockMvc.perform(multipart("/ext/messages/payloads/validation")
                        .file(file)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
    }

    @Test
    @Transactional
    public void testDownloadPayload_messageIds() throws Exception {
        // when
        String cid = "message";
        String content = "hello world";

        final UserMessageLog userMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog("myMessage", new Date());
        UserMessage userMessage = userMessageService.getByMessageEntityId(userMessageLog.getEntityId());

        PartInfo partInfo = new PartInfo();
        partInfo.setHref("cid:" + cid);
        partInfo.setBinaryData(content.getBytes(StandardCharsets.UTF_8));
        partInfo.setMime("application/text");
        partInfo.setPayloadManagerSPI(DOMIBUS_DATABASE_SPI);
        partInfo.loadBinary();
        partInfoService.create(partInfo, userMessage);


        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_DOWNLOAD_PAYLOAD_MESSAGE_IDS, userMessage.getMessageId(), cid)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String resultContent = result.getResponse().getContentAsString();
        Assertions.assertEquals(content, resultContent);
    }

    @Test
    @Transactional
    public void testDownloadPayload_messageIds_messageNotFound() throws Exception {
        // when
        String cid = "message";

        mockMvc.perform(get(TEST_ENDPOINT_DOWNLOAD_PAYLOAD_MESSAGE_IDS, "notFound", cid)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                )
                .andExpect(status().isNotFound())
                .andReturn();
    }

    @Test
    @Transactional
    public void testDownloadPayload() throws Exception {
        // when
        String cid = "message";
        String content = "hello world";

        final UserMessageLog userMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog("myMessage", new Date());
        UserMessage userMessage = userMessageService.getByMessageEntityId(userMessageLog.getEntityId());

        PartInfo partInfo = new PartInfo();
        partInfo.setHref("cid:" + cid);
        partInfo.setBinaryData(content.getBytes(StandardCharsets.UTF_8));
        partInfo.setMime("application/text");
        partInfo.setPayloadManagerSPI(DOMIBUS_DATABASE_SPI);
        partInfo.loadBinary();
        partInfoService.create(partInfo, userMessage);


        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_DOWNLOAD_PAYLOAD_IDS, userMessage.getEntityId(), cid)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String resultContent = result.getResponse().getContentAsString();
        Assertions.assertEquals(content, resultContent);
    }

    @Test
    @Transactional
    public void testDownloadPayload_messageNotFound() throws Exception {
        // when
        String cid = "message";

        mockMvc.perform(get(TEST_ENDPOINT_DOWNLOAD_PAYLOAD_IDS, 16546546L, cid)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                )
                .andExpect(status().isNotFound())
                .andReturn();
    }

    @Test
    @Transactional
    public void testDownloadPayload_notAllowed() throws Exception {
        // when
        String cid = "message";
        String content = "hello world";

        final UserMessageLog userMessageLog = messageDaoTestUtil.createUserMessageAndUserMessageLog("myMessage", new Date());
        UserMessage userMessage = userMessageService.getByMessageEntityId(userMessageLog.getEntityId());

        PartInfo partInfo = new PartInfo();
        partInfo.setHref("cid:" + cid);
        partInfo.setBinaryData(content.getBytes(StandardCharsets.UTF_8));
        partInfo.setMime("application/text");
        partInfo.loadBinary();
        partInfoService.create(partInfo, userMessage);


        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_DOWNLOAD_PAYLOAD_IDS, userMessage.getEntityId(), cid)
                        .with(httpBasic("user", TEST_ADMIN_PASSWORD))
                )
                .andExpect(status().is4xxClientError())
                .andReturn();
        // then
        String contentResult = result.getResponse().getContentAsString();
        Exception resultList = objectMapper.readValue(contentResult, Exception.class);
        Assertions.assertTrue(resultList.getMessage()
                .contains("You are not allowed to handle this message [myMessage]. You are authorized as [urn:oasis:names:tc:ebcore:partyid-type:unregistered:C1]"));
    }
}
