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
import eu.domibus.messaging.MessageConstants;
import eu.domibus.test.common.SoapSampleUtil;
import org.apache.activemq.command.ActiveMQTextMessage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;

import jakarta.xml.soap.SOAPMessage;
import java.util.Arrays;
import java.util.UUID;

import static org.apache.commons.lang3.tuple.Pair.of;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;

class PullRequestSenderIT extends AbstractTomcatTestIT {

    @Autowired
    private PullRequestSender sender;

    @Autowired
    private SoapSampleUtil soapSampleUtil;

    @Autowired
    private MSHDispatcher mshDispatcher;

    @Autowired
    private PullRequestDao pullRequestDao;

    @BeforeEach
    public void setup() throws Exception {
        uploadPMode();
    }

    @Test
    void sendPullRequest_noUserMessage() throws Exception {
        String uuid = UUID.randomUUID().toString();
        pullRequestDao.savePullRequest(getPullRequest("mpc", uuid));
        ActiveMQTextMessage map = itTestsService.getActiveMQTextMessage(
                of(MessageConstants.DOMAIN, "default"),
                of(PullContext.MPC, "mpc"),
                of(PullContext.PMODE_KEY, soapSampleUtil.composePModeKey(
                        "blue_gw", "red_gw",
                        "testService1", "tc1Action",
                        "", "pushTestcase1tc1Action")),
                of(PullContext.PULL_REQUEST_ID, uuid)
        );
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
        ActiveMQTextMessage map = new ActiveMQTextMessage();
        map.setStringProperty(MessageConstants.DOMAIN, "default");
        map.setStringProperty(PullContext.MPC, "mpc");
        map.setStringProperty(PullContext.PMODE_KEY, soapSampleUtil.composePModeKey(
                "blue_gw", "red_gw",
                "testService1", "tc1Action",
                "", "pushTestcase1tc1Action"));
        map.setStringProperty(PullContext.PULL_REQUEST_ID, uuid);

        String messageId = UUID.randomUUID().toString();
        final SOAPMessage soapMessageOk = soapSampleUtil.createSOAPMessage("PullrequestResponse_1_message.xml", messageId);
        Mockito.when(mshDispatcher.dispatch(any(SOAPMessage.class), anyString(), Mockito.any(Boolean.class), any(SecurityProfileConfiguration.class), any(LegConfiguration.class), anyString())).thenReturn(soapMessageOk);

        sender.processPullRequest(map);

        Assertions.assertEquals(0, pullRequestDao.countPendingPullRequest());

        Assertions.assertEquals(MessageStatus.RECEIVED, userMessageLogDao.getMessageStatus(messageId, MSHRole.RECEIVING));
        itTestsService.deleteAllMessages(messageId);

    }

    private static PullRequest getPullRequest(String mpc, String uuid) {
        PullRequest pullRequest = new PullRequest();
        pullRequest.setUuid(uuid);
        pullRequest.setMpc(mpc);
        return pullRequest;
    }
}
