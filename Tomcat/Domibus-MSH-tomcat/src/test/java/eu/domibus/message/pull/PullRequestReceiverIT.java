package eu.domibus.message.pull;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.UserMessageLog;
import eu.domibus.common.dao.UserMessageLogDaoIT;
import eu.domibus.common.model.configuration.Reliability;
import eu.domibus.core.ebms3.sender.ResponseResult;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.message.pull.PullReceiptMatcher;
import eu.domibus.core.message.reliability.ReliabilityChecker;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.SoapSampleUtil;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;

import jakarta.xml.soap.SOAPMessage;

import static java.util.UUID.randomUUID;

public class PullRequestReceiverIT extends AbstractTomcatTestIT {
    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessageLogDaoIT.class);
    public static final String PULL_MPC = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/pull";
    private UserMessageLog msg1;
    private String messageOneId;

    @Autowired
    protected UserMessageLogDao userMessageLogDao;

    @Autowired
    protected SoapUtil soapUtil;

    @Autowired
    protected SoapSampleUtil soapSampleUtil;

    @Autowired
    protected ReliabilityChecker reliabilityChecker;

    @BeforeEach
    public void setup() throws Exception {
        deleteAllMessages();

        uploadPMode();
        Mockito.when(backendConnectorProvider.getBackendConnector(ArgumentMatchers.anyString())).thenReturn(backendConnectorMock);
        messageOneId = "msg1-" + randomUUID();

        LOG.putMDC(DomibusLogger.MDC_USER, "test_user");
    }

    @Test
    void receivePullRequest() throws Exception {
        //prepare message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        Assertions.assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage());

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            Assertions.assertEquals(MessageStatus.WAITING_FOR_RECEIPT, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

            Mockito.when(reliabilityChecker.check(Mockito.any(SOAPMessage.class), Mockito.any(SOAPMessage.class), Mockito.any(ResponseResult.class), Mockito.any(Reliability.class), Mockito.any(PullReceiptMatcher.class)))
                    .thenReturn(ReliabilityChecker.CheckResult.OK);

            itTestsService.receiveMessage("soapEnvelope-SignalMessage-receipt-pull.xml", messageOneId, false, null);
            Assertions.assertEquals(MessageStatus.ACKNOWLEDGED, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());
        }

        itTestsService.deleteAllMessages(messageOneId);
    }
    @Test
    void sendPullRequest() throws Exception {
        //prepare the message to be pulled
        UserMessageLog userMessageLog = itTestsService.submitMessage(messageOneId, PULL_MPC, true);
        Assertions.assertEquals(MessageStatus.READY_TO_PULL, userMessageLog.getMessageStatus());

        try (MockedStatic<PhaseInterceptorChain> mockedStatic = Mockito.mockStatic(PhaseInterceptorChain.class)) {
            //We mock the PhaseInterceptorChain GetMessage because we are not passing the message into the interceptors
            mockedStatic.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(soapUtil.getSimpleSoapMessage());

            itTestsService.receiveMessage("soapEnvelope-PullRequest-defaultTemplate.xml", null, false, null);
            Assertions.assertEquals(MessageStatus.WAITING_FOR_RECEIPT, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

            Mockito.when(reliabilityChecker.check(Mockito.any(SOAPMessage.class), Mockito.any(SOAPMessage.class), Mockito.any(ResponseResult.class), Mockito.any(Reliability.class), Mockito.any(PullReceiptMatcher.class)))
                    .thenReturn(ReliabilityChecker.CheckResult.OK);

            itTestsService.receiveMessage("soapEnvelope-SignalMessage-receipt-pull.xml", messageOneId, false, null);
            Assertions.assertEquals(MessageStatus.ACKNOWLEDGED, userMessageLogDao.findByEntityId(userMessageLog.getEntityId()).getMessageStatus());

        }
        itTestsService.deleteAllMessages(messageOneId);

    }

}
