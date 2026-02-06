package eu.domibus.core.message;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.jms.JmsMessage;
import eu.domibus.api.pki.SecurityProfileProvider;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.JPAConstants;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.jms.JMSManagerImpl;
import eu.domibus.core.message.pull.*;
import eu.domibus.core.pulling.PullRequestDao;
import eu.domibus.messaging.MessageConstants;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.test.common.SoapSampleUtil;
import jakarta.jms.JMSException;
import jakarta.jms.Queue;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import org.apache.activemq.command.ActiveMQMessage;
import org.junit.jupiter.api.*;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.xml.sax.SAXException;

import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;

/**
 * @author François Gautier
 * @since 5.1
 */
public class MessageExchangeServiceImplIT extends AbstractTomcatTestIT {

    @Autowired
    private MessageExchangeServiceImpl messageExchangeService;

    @Autowired
    private PullRequestSender sender;
    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected EntityManager em;
    @Autowired
    private PullRequestDao pullRequestDao;

    @Autowired
    private MSHDispatcher mshDispatcher;

    @Autowired
    private PullMessageService pullMessageService;

    @Autowired
    private SoapSampleUtil soapSampleUtil;

    @Autowired
    private PullFrequencyHelper pullFrequencyHelper;
    private Object savedJmsManager;

    @Autowired
    private SecurityProfileProvider securityProfileProvider;

    @BeforeEach
    public void setUp() throws Exception {
        domibusPropertyProvider.setProperty(DOMIBUS_PULL_REQUEST_FREQUENCY_RECOVERY_TIME, "2");
        domibusPropertyProvider.setProperty(DOMIBUS_PULL_REQUEST_FREQUENCY_ERROR_COUNT, "3");
        domibusPropertyProvider.setProperty(DOMIBUS_PULL_REQUEST_SEND_PER_JOB_CYCLE, "2");

        savedJmsManager = ReflectionTestUtils.getField(pullMessageService, "jmsManager");
        ReflectionTestUtils.setField(pullMessageService, "jmsManager", new JMSManagerImpl() {
            @Override
            public void sendMapMessageToQueue(JmsMessage message, Queue destination) {
                ActiveMQMessage mqMessage = new ActiveMQMessage();
                try {
                    for (Map.Entry<String, String> stringStringEntry : message.getProperties().entrySet()) {
                        mqMessage.setStringProperty(stringStringEntry.getKey(), stringStringEntry.getValue());
                    }
                    mqMessage.setStringProperty(MessageConstants.DOMAIN, "default");
                } catch (JMSException e) {
                    throw new RuntimeException(e);
                }
                sender.processPullRequest(mqMessage);
            }
        });

    }

    @AfterEach
    public void tearDown() throws Exception {
        ReflectionTestUtils.setField(pullMessageService, "jmsManager", savedJmsManager);
        domibusPropertyProvider.setProperty(DOMIBUS_PULL_REQUEST_FREQUENCY_RECOVERY_TIME, "0");
        domibusPropertyProvider.setProperty(DOMIBUS_PULL_REQUEST_FREQUENCY_ERROR_COUNT, "10");
        domibusPropertyProvider.setProperty(DOMIBUS_PULL_REQUEST_SEND_PER_JOB_CYCLE, "1");

        uploadPMode();
    }

    @Test
    public void testCorrectPullConfig() throws IOException {
        uploadPMode(null, "dataset/pmode/PModePullProcesses.xml", null);

        List<SecurityProfile> securityProfiles = securityProfileProvider.getDefinedSecurityProfiles();

        PullContext pullContext = messageExchangeService.extractPullContextByMpc("http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/mpcPull", securityProfiles.get(0));
        Assertions.assertEquals("red_gw", pullContext.getInitiator().getName());
        Assertions.assertEquals("blue_gw", pullContext.getResponder().getName());
    }

    @Test
    public void testIncorrectPullConfig() throws IOException {
        uploadPMode(null, "dataset/pmode/PModePullProcesses.xml", null);

        List<SecurityProfile> securityProfiles = securityProfileProvider.getDefinedSecurityProfiles();

        try {
            messageExchangeService.extractPullContextByMpc("http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/mpcPullRetDownNull", securityProfiles.get(0));
            Assertions.fail();
        } catch (PModeException ex) {
            Assertions.assertTrue(ex.getMessage().contains("More than one matching pull process with different initiator parties found for mpc"));
            Assertions.assertTrue(ex.getMessage().contains("processes: tc133Process, tc134Process, tc15Process"));
            Assertions.assertTrue(ex.getMessage().contains("initiators: red_gw, blue_gw") || ex.getMessage().contains("initiators: blue_gw, red_gw"));
        }
    }

    /**
     * 2 Initiates Pull request generating 2 call each
     * DOMIBUS_PULL_REQUEST_SEND_PER_JOB_CYCLE = 2
     * <p>
     * All response are without userMessage: no message to be pulled
     * <p>
     * DOMIBUS_PULL_REQUEST_FREQUENCY_ERROR_COUNT = 3
     * <p>
     * On the third call, the system goes to lowFrequency (From 2 call per request to 1)
     * <p>
     * Somehow, the delete PullRequest (eu.domibus.core.pulling.PullRequestDao#deletePullRequest(java.lang.String))
     * is not working so on the third initiate Pull Request: the system goes into pause count PR > frequency
     * I planned for the 5th response to have a message to be pull so the system would go to high frequency
     * todo EDELIVERY-14841 improve this test
     */
    @Test
    @Disabled
    public void processPullRequest() throws XmlProcessingException, IOException, EbMS3Exception, SOAPException, ParserConfigurationException, SAXException {
        uploadPMode(null, "dataset/pmode/PModeTemplatePuller.xml", null);

        final SOAPMessage soapMessage = soapSampleUtil.createSOAPMessage("validAS4Response.xml", "123");
        final SOAPMessage soapMessageOk = soapSampleUtil.createSOAPMessage("PullrequestResponse_1_message.xml", "123");
        Mockito.when(mshDispatcher.dispatch(any(SOAPMessage.class), anyString(), Mockito.any(Boolean.class), any(SecurityProfileConfiguration.class), any(LegConfiguration.class), anyString()))
                .thenReturn(soapMessage, soapMessage,
                        soapMessage, soapMessage/*, soapMessageOk, soapMessage*/);
        HashSet<String> mpcNames = new HashSet<>();
        mpcNames.add("pullMpc");
        pullFrequencyHelper.setMpcNames(mpcNames);
        MpcPullFrequency pullMpc = pullFrequencyHelper.getMpcPullFrequency("pullMpc");
        pullMpc.getFullCapacity().set(true);

        Assertions.assertEquals(0L, pullRequestDao.countPendingPullRequest().longValue());

        messageExchangeService.initiatePullRequests("http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/pull", () -> false);
        Integer pullRequestNumberForMpc = pullFrequencyHelper.getPullRequestNumberForMpc("pullMpc");
        Assertions.assertEquals(2, pullRequestNumberForMpc.intValue());
        Assertions.assertEquals(0L, pullRequestDao.countPendingPullRequest().longValue());

        messageExchangeService.initiatePullRequests("http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/pull", () -> false);
        pullRequestNumberForMpc = pullFrequencyHelper.getPullRequestNumberForMpc("pullMpc");
        Assertions.assertEquals(1, pullRequestNumberForMpc.intValue());
//        Assert.assertEquals(0L, pullRequestDao.countPendingPullRequest().longValue());

//        messageExchangeService.initiatePullRequest("http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/pull");
//        pullRequestNumberForMpc = pullFrequencyHelper.getPullRequestNumberForMpc("pullMpc");
//        Assert.assertEquals(2, pullRequestNumberForMpc.intValue());
//        Assert.assertEquals(0L, pullRequestDao.countPendingPullRequest().longValue());


    }
}
