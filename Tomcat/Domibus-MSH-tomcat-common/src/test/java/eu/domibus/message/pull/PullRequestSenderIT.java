package eu.domibus.message.pull;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.message.pull.PullContext;
import eu.domibus.core.message.pull.PullRequestSender;
import eu.domibus.core.pulling.PullRequest;
import eu.domibus.core.pulling.PullRequestDao;
import eu.domibus.core.status.DomibusStatusService;
import eu.domibus.messaging.MessageConstants;
import eu.domibus.test.common.SoapSampleUtil;
import org.apache.activemq.command.ActiveMQTextMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

import jakarta.xml.soap.SOAPMessage;
import java.util.UUID;

import static org.apache.commons.lang3.tuple.Pair.of;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class PullRequestSenderIT extends AbstractTomcatTestIT {

    @Autowired
    private PullRequestSender sender;

    @Autowired
    private SoapSampleUtil soapSampleUtil;

    @Autowired
    private MSHDispatcher mshDispatcher;

    @Autowired
    private PullRequestDao pullRequestDao;

    @Autowired
    private DomibusStatusService domibusStatusService;

    private final DomibusStatusService domibusStatusServiceMock = Mockito.mock(DomibusStatusService.class);

    @BeforeEach
    public void setup() throws Exception {
        uploadPMode();

        ReflectionTestUtils.setField(sender, "domibusStatusService", domibusStatusServiceMock);
    }

    @AfterEach
    public void tearDown() {
        ReflectionTestUtils.setField(sender, "domibusStatusService", domibusStatusService);
    }

    @Test
    void sendPullRequest_noUserMessage() throws Exception {
        String uuid = UUID.randomUUID().toString();
        pullRequestDao.savePullRequest(getPullRequest("mpc", uuid));
        ActiveMQTextMessage map = getPullRequestMessageMap(uuid);

        final SOAPMessage soapMessage = soapSampleUtil.createSOAPMessage("validAS4Response.xml", "123");
        Mockito.when(mshDispatcher.dispatch(any(SOAPMessage.class), anyString(), Mockito.any(Boolean.class), any(SecurityProfileConfiguration.class), any(LegConfiguration.class), anyString())).thenReturn(soapMessage);

        sender.processPullRequest(map);

        Assertions.assertEquals(0, pullRequestDao.countPendingPullRequest());
    }

    @Test
    void sendPullRequest_ok() throws Exception {

        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString())).thenReturn(backendConnectorMock);

        String uuid = UUID.randomUUID().toString();
        pullRequestDao.savePullRequest(getPullRequest("mpc", uuid));
        ActiveMQTextMessage map = getPullRequestMessageMap(uuid);

        String messageId = UUID.randomUUID().toString();
        final SOAPMessage soapMessageOk = soapSampleUtil.createSOAPMessage("PullrequestResponse_1_message.xml", messageId);
        Mockito.when(mshDispatcher.dispatch(any(SOAPMessage.class), anyString(), Mockito.any(Boolean.class), any(SecurityProfileConfiguration.class), any(LegConfiguration.class), anyString())).thenReturn(soapMessageOk);

        sender.processPullRequest(map);

        Assertions.assertEquals(0, pullRequestDao.countPendingPullRequest());

        Assertions.assertEquals(MessageStatus.RECEIVED, userMessageLogDao.getMessageStatus(messageId, MSHRole.RECEIVING));
        itTestsService.deleteAllMessages(messageId);
    }

    @Test
    public void sendPullRequest_whenDomibusIsNotReady() {
        String uuid = UUID.randomUUID().toString();
        pullRequestDao.savePullRequest(getPullRequest("mpc", uuid));
        ActiveMQTextMessage map = getPullRequestMessageMap(uuid);

        when(domibusStatusServiceMock.isNotReady()).thenReturn(true);

        sender.processPullRequest(map);

        Assertions.assertEquals(0, pullRequestDao.countPendingPullRequest());
    }

    private ActiveMQTextMessage getPullRequestMessageMap(String uuid) {
        return itTestsService.getActiveMQTextMessage(
                of(MessageConstants.DOMAIN, "default"),
                of(PullContext.MPC, "mpc"),
                of(PullContext.PMODE_KEY, soapSampleUtil.composePModeKey(
                        "blue_gw", "red_gw",
                        "testService1", "tc1Action",
                        "", "pushTestcase1tc1Action")),
                of(PullContext.PULL_REQUEST_ID, uuid)
        );
    }

    private static PullRequest getPullRequest(String mpc, String uuid) {
        PullRequest pullRequest = new PullRequest();
        pullRequest.setUuid(uuid);
        pullRequest.setMpc(mpc);
        return pullRequest;
    }
}
