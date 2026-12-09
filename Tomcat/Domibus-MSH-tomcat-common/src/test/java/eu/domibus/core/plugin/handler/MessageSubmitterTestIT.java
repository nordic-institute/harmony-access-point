package eu.domibus.core.plugin.handler;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.*;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.JPAConstants;
import eu.domibus.common.MessageEvent;
import eu.domibus.core.jms.JMSManagerImpl;
import eu.domibus.core.message.dictionary.ActionDao;
import eu.domibus.core.message.dictionary.MessagePropertyDao;
import eu.domibus.core.message.dictionary.MpcDao;
import eu.domibus.core.message.dictionary.NotificationStatusDao;
import eu.domibus.core.message.dictionary.PartyIdDao;
import eu.domibus.core.message.dictionary.PartyRoleDao;
import eu.domibus.core.message.dictionary.ServiceDao;
import eu.domibus.api.jms.JmsMessage;
import eu.domibus.common.MessageSendSuccessEvent;
import eu.domibus.common.NotificationType;
import eu.domibus.common.PayloadSubmittedEvent;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Reliability;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.sender.MessageSenderListener;
import eu.domibus.core.ebms3.sender.ResponseResult;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.api.model.splitandjoin.MessageFragmentEntity;
import eu.domibus.api.model.splitandjoin.MessageGroupEntity;
import eu.domibus.api.model.splitandjoin.MessageHeaderEntity;
import eu.domibus.core.error.ErrorLogDao;
import eu.domibus.core.message.MessageFragmentDao;
import eu.domibus.core.message.MessageStatusDao;
import eu.domibus.core.message.dictionary.MshRoleDao;
import eu.domibus.core.message.splitandjoin.MessageGroupDao;
import eu.domibus.core.message.splitandjoin.SplitAndJoinFragmentMetadata;
import eu.domibus.core.message.splitandjoin.SplitAndJoinHelper;
import eu.domibus.core.message.MessagesLogServiceImpl;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.message.reliability.ReliabilityChecker;
import eu.domibus.core.plugin.BackendConnectorProvider;
import eu.domibus.core.pmode.provider.dynamicdiscovery.DynamicDiscoveryAssertionUtil;
import eu.domibus.core.pmode.provider.dynamicdiscovery.DynamicDiscoveryClientSpecification;
import eu.domibus.messaging.MessageConstants;
import eu.domibus.messaging.MessagingProcessingException;
import eu.domibus.messaging.PModeMismatchException;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.plugin.BackendConnector;
import eu.domibus.plugin.ProcessingType;
import eu.domibus.plugin.Submission;
import eu.domibus.plugin.handler.MessageSubmitResult;
import eu.domibus.plugin.handler.MessageSubmitter;
import eu.domibus.test.common.BackendConnectorMock;
import eu.domibus.test.common.SoapSampleUtil;
import eu.domibus.test.common.SubmissionUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.xml.sax.SAXException;

import javax.xml.parsers.ParserConfigurationException;
import jakarta.jms.Queue;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStoreException;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.stream.Stream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.core.crypto.MultiDomainCryptoServiceImpl.DOMIBUS_KEYSTORE_NAME;
import static eu.domibus.core.crypto.MultiDomainCryptoServiceImpl.DOMIBUS_TRUSTSTORE_NAME;
import static eu.domibus.core.pmode.provider.dynamicdiscovery.DynamicDiscoveryServicePEPPOLConfigurationMockup.DOMAIN;
import static eu.domibus.test.common.SubmissionUtil.DOMIBUS_BLUE;
import static eu.domibus.test.common.SubmissionUtil.DOMIBUS_RED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;

class MessageSubmitterTestIT extends AbstractTomcatTestIT {

    public static final String DOMIBUS_MESSAGE_ID = "MessageSubmitterTestIT" + UUID.randomUUID() + "@domibus.eu";

    @Autowired
    DynamicDiscoveryAssertionUtil dynamicDiscoveryAssertionUtil;

    @Autowired
    protected SubmissionUtil submissionUtil;

    @Autowired
    BackendConnectorProvider backendConnectorProvider;

    @Autowired
    MessageSubmitter messageSubmitter;

    @Autowired
    MessagesLogServiceImpl messagesLogService;

    @Autowired
    UserMessageLogDao userMessageLogDao;

    @Autowired
    UserMessageDao userMessageDao;

    @Autowired
    MessageSenderListener messageSenderListener;

    @Autowired
    MSHDispatcher mshDispatcher;

    @Autowired
    SoapSampleUtil soapSampleUtil;

    @Autowired
    ReliabilityChecker reliabilityChecker;

    @Autowired
    DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    MultiDomainCryptoService multiDomainCryptoService;

    @Autowired
    DomainContextProvider domainContextProvider;

    @Autowired
    ErrorLogDao errorLogDao;

    @Autowired
    protected MessageStatusDao messageStatusDao;

    /** The payload area of the fragment regression case. JUnit creates it and JUnit removes it. */
    @TempDir
    Path payloadArea;

    @Autowired
    SplitAndJoinHelper splitAndJoinHelper;

    @Autowired
    MshRoleDao mshRoleDao;

    @Autowired
    MessageGroupDao messageGroupDao;

    @Autowired
    MessageFragmentDao messageFragmentDao;

    @Autowired
    MpcDao mpcDao;

    @Autowired
    ServiceDao serviceDao;

    @Autowired
    ActionDao actionDao;

    @Autowired
    PartyIdDao partyIdDao;

    @Autowired
    PartyRoleDao partyRoleDao;

    @Autowired
    MessagePropertyDao messagePropertyDao;

    @Autowired
    NotificationStatusDao notificationStatusDao;

    @Autowired
    PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    EntityManager entityManager;

    BackendConnector backendConnector = Mockito.mock(BackendConnector.class);

    private Object savedJmsManagerField;

    @BeforeEach
    void before() throws XmlProcessingException, IOException {
        Mockito.when(backendConnectorProvider.getBackendConnector(Mockito.any(String.class))).thenReturn(backendConnector);
        Mockito.when(backendConnector.getRequiredNotifications()).thenReturn(NotificationType.DEFAULT_PUSH_NOTIFICATIONS);
    }

    @AfterEach
    void clean() {
        itTestsService.deleteAllMessages(DOMIBUS_MESSAGE_ID);
    }

    @Test
    void testBrowseMessageForSentMessageWithEntityId() throws Exception {
        Submission submissionToSend = submissionUtil.createSubmission();
        uploadPMode();
        savedJmsManagerField = itTestsService.prepareMocksForSendingMessage("validAS4Response.xml", submissionToSend.getMessageId(), ReliabilityChecker.CheckResult.OK);

        final MessageSubmitResult messageSubmitResult = messageSubmitter.submitMessage(submissionToSend, BackendConnectorMock.BACKEND_CONNECTOR_NAME);
        UserMessageLog byEntityId = userMessageLogDao.findByEntityId(messageSubmitResult.getMessageEntityId());
        byEntityId.setMessageStatus(messageStatusDao.findOrCreate(MessageStatus.SEND_ENQUEUED));
        messageSenderListener.onMessage(itTestsService.getActiveMQTextMessage("default", messageSubmitResult.getMessageEntityId() + "", messageSubmitResult.getAs4MessageId()));

        itTestsService.resetBackJmsManager(savedJmsManagerField);

        itTestsService.deleteAllMessages(messageSubmitResult.getAs4MessageId());
    }

    @Test
    void messageSendSuccessWithStaticDiscovery() throws Exception {
        //we save the JMS manager to restore it later
        savedJmsManagerField = itTestsService.prepareMocksForSendingMessage("validAS4Response.xml", "123", ReliabilityChecker.CheckResult.OK);

        Submission submission = submissionUtil.createSubmission();
        uploadPMode();
        final String messageId = messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME).getAs4MessageId();

        assertUserMessageAndUserMessageLogAfterSubmission(messageId, submission, DOMIBUS_BLUE, DOMIBUS_RED, "rsa");

        itTestsService.resetBackJmsManager(savedJmsManagerField);
        itTestsService.deleteAllMessages(messageId);

    }

    @Test
    void messageSendSuccessWithStaticDiscoveryAndSecurityProfilesActiveAndNoProfileSetInThePmode() throws Exception {
        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("profile=\"rsa\"", "");
        uploadPMode(null, "dataset/pmode/PModeTemplate.xml", toReplace);

        sendMessageAndAssertSendSuccess(null);
    }

    @Test
    void messageSendSuccessWithStaticDiscoveryAndSecurityProfilesActiveAndCorrectProfileSetInThePmode() throws Exception {
        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("profile=\"rsa\"", "profile=\"rsa_bst\"");
        uploadPMode(null, "dataset/pmode/PModeTemplate.xml", toReplace);

        sendMessageAndAssertSendSuccess("rsa_bst");
    }

    @Test
    void messageSendSuccessWithStaticDiscoveryAndSecurityProfilesActiveAndPkiPathIsUsed() throws Exception {
        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("profile=\"rsa\"", "profile=\"rsa_bst_pkipath\"");
        uploadPMode(null, "dataset/pmode/PModeTemplate.xml", toReplace);

        sendMessageAndAssertSendSuccess("rsa_bst_pkipath");
    }

    @Test
    void messageSendSuccessWithStaticDiscoveryAndSecurityProfilesActiveAndSecurityProfileConfiguredOnReceiverParty() throws Exception {
        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("profile=\"rsa\"", "profile=\"rsa_bst\"");
        toReplace.put("endpoint=\"http://localhost:8892/domibus/services/msh\"", "endpoint=\"http://localhost:8892/domibus/services/msh\" securityProfile=\"rsa\"");
        uploadPMode(null, "dataset/pmode/PModeTemplate.xml", toReplace);

        sendMessageAndAssertSendSuccess("rsa");
    }

    private void sendMessageAndAssertSendSuccess(String expectedSecurityProfile) throws SOAPException, IOException, ParserConfigurationException, SAXException, EbMS3Exception, MessagingProcessingException {
        //we save the JMS manager to restore it later
        savedJmsManagerField = itTestsService.prepareMocksForSendingMessage("validAS4Response.xml", "123", ReliabilityChecker.CheckResult.OK);

        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        String messageId = null;
        try {
            //we enable 2 security profiles before activating the security profiles; this is needed so that the security profiles are correctly initialized
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_ski.enabled", "true");
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_bst.enabled", "true");
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_bst_pkipath.enabled", "true");

            domibusPropertyProvider.setProperty(currentDomain, DOMIBUS_SECURITY_PROFILES_ACTIVE, "true");

            //we save the JMS manager to restore it later
            savedJmsManagerField = itTestsService.prepareMocksForSendingMessage("validAS4Response.xml", "123", ReliabilityChecker.CheckResult.OK);

            Submission submission = submissionUtil.createSubmission();
            messageId = messageSubmitter.submit(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME);

            assertUserMessageAndUserMessageLogAfterSubmission(messageId, submission, DOMIBUS_BLUE, DOMIBUS_RED, expectedSecurityProfile);
        } finally {
            itTestsService.deleteAllMessages(messageId);

            domibusPropertyProvider.setProperty(currentDomain, DOMIBUS_SECURITY_PROFILES_ACTIVE, "false");
            //we disable the 2 security profiles we enabled above
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_ski.enabled", "false");
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_bst.enabled", "false");
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_bst_pkipath.enabled", "false");
            itTestsService.resetBackJmsManager(savedJmsManagerField);
        }
    }

    @Test
    void messageSendSuccessWithStaticDiscoveryAndSecurityProfilesActiveAndWrongSecurityProfileSetInThePmode() throws Exception {
        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("profile=\"rsa\"", "profile=\"rsaProfile_not_configured\"");
        uploadPMode(null, "dataset/pmode/PModeTemplate.xml", toReplace);

        //we save the JMS manager to restore it later
        savedJmsManagerField = itTestsService.prepareMocksForSendingMessage("validAS4Response.xml", "123", ReliabilityChecker.CheckResult.OK);

        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        String messageId = null;
        try {
            //we enable 2 security profiles before activating the security profiles; this is needed so that the security profiles are correctly initialized
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_ski.enabled", "true");
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_bst.enabled", "true");

            domibusPropertyProvider.setProperty(currentDomain, DOMIBUS_SECURITY_PROFILES_ACTIVE, "true");

            //we save the JMS manager to restore it later
            savedJmsManagerField = itTestsService.prepareMocksForSendingMessage("validAS4Response.xml", "123", ReliabilityChecker.CheckResult.OK);

            Submission submission = submissionUtil.createSubmission();
            messageId = messageSubmitter.submit(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME);
            final UserMessageLog userMessageLog = itTestsService.findByMessageId(messageId, MSHRole.SENDING);
            assertEquals(MessageStatus.WAITING_FOR_RETRY, userMessageLog.getMessageStatus());
        } finally {
            itTestsService.deleteAllMessages(messageId);
            domibusPropertyProvider.setProperty(currentDomain, DOMIBUS_SECURITY_PROFILES_ACTIVE, "false");
            //we disable the 2 security profiles we enabled above
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_ski.enabled", "false");
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_bst.enabled", "false");
            itTestsService.resetBackJmsManager(savedJmsManagerField);
        }
    }


    @Test
    void messageSendSuccessWithWildCardPmode() throws Exception {
        //we save the JMS manager to restore it later
        savedJmsManagerField = itTestsService.prepareMocksForSendingMessage("validAS4Response.xml", "123", ReliabilityChecker.CheckResult.OK);

        Submission submission = submissionUtil.createSubmission();
        deleteCurrentPMode();
        HashMap<String, String> toReplace = new HashMap<>();
        toReplace.put("<service name=\"testService1\" value=\"bdx:noprocess\" type=\"tc1\"/>", "<service name=\"testService1\" value=\"bdx:noproc*\" type=\"tc1\"/>");
        toReplace.put("<action name=\"tc1Action\" value=\"TC1Leg1\"/>", "<action name=\"tc1Action\" value=\"TC1Leg*\"/>");
        uploadPMode(null, toReplace);

        final String messageId = messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME).getAs4MessageId();

        assertUserMessageAndUserMessageLogAfterSubmission(messageId, submission, DOMIBUS_BLUE, DOMIBUS_RED, "rsa");

        itTestsService.resetBackJmsManager(savedJmsManagerField);
        itTestsService.deleteAllMessages(messageId);
    }

    @Test
    void messageSendWithWildCardPmodeServiceMismatch() throws Exception {
        //we save the JMS manager to restore it later
        savedJmsManagerField = itTestsService.prepareMocksForSendingMessage("validAS4Response.xml", "123", ReliabilityChecker.CheckResult.OK);

        Submission submission = submissionUtil.createSubmission();
        deleteCurrentPMode();
        HashMap<String, String> toReplace = new HashMap<>();
        toReplace.put("<service name=\"testService1\" value=\"bdx:noprocess\" type=\"tc1\"/>", "<service name=\"testService1\" value=\"bdx:somethingElse\" type=\"tc1\"/>");
        uploadPMode(null, toReplace);

        assertThrowsExactly(PModeMismatchException.class, () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME),
                "Should fail to submit valid message if service value doesn't match");
    }

    @Test
    void messageSendFailWithWildCardPmodeActionMismatch() throws Exception {
        //we save the JMS manager to restore it later
        savedJmsManagerField = itTestsService.prepareMocksForSendingMessage("validAS4Response.xml", "123", ReliabilityChecker.CheckResult.OK);

        Submission submission = submissionUtil.createSubmission();
        deleteCurrentPMode();
        HashMap<String, String> toReplace = new HashMap<>();
        toReplace.put("<action name=\"tc1Action\" value=\"TC1Leg1\"/>", "<action name=\"tc1Action\" value=\"somethingElse\"/>");
        uploadPMode(null, toReplace);

        assertThrowsExactly(PModeMismatchException.class, () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME),
                "Should fail to submit valid message if action value doesn't match");
    }

    private void assertUserMessageAndUserMessageLogAfterSubmission(String messageId,
                                                                   Submission submission,
                                                                   String expectedPartyFrom,
                                                                   String expectedPartyTo,
                                                                   String expectedSecurityProfile) {
        //check that PayloadSubmittedEvent was called
        ArgumentCaptor<PayloadSubmittedEvent> payloadSubmittedEventCaptor = ArgumentCaptor.forClass(PayloadSubmittedEvent.class);
        Mockito.verify(backendConnector, Mockito.times(1)).payloadSubmittedEvent(payloadSubmittedEventCaptor.capture());
        final PayloadSubmittedEvent submittedEvent = payloadSubmittedEventCaptor.getValue();
        assertSubmittedEvent(submittedEvent, messageId, expectedPartyFrom, expectedPartyTo);

        //check that MessageSendSuccessEvent was called
        ArgumentCaptor<MessageSendSuccessEvent> messageSendSuccessEventCaptor = ArgumentCaptor.forClass(MessageSendSuccessEvent.class);
        Mockito.verify(backendConnector, Mockito.times(1)).messageSendSuccess(messageSendSuccessEventCaptor.capture());
        final MessageSendSuccessEvent sendSuccessEvent = messageSendSuccessEventCaptor.getValue();
        assertSubmittedEvent(sendSuccessEvent, messageId, expectedPartyFrom, expectedPartyTo);
        Assertions.assertNotNull(sendSuccessEvent.getMessageEntityId());

        //check the UserMessageLog
        final UserMessageLog userMessageLog = itTestsService.findByMessageId(messageId, MSHRole.SENDING);
        Assertions.assertNotNull(userMessageLog);
        assertEquals(MessageStatus.ACKNOWLEDGED, userMessageLog.getMessageStatus());
        assertEquals(MSHRole.SENDING, userMessageLog.getMshRole().getRole());
        Assertions.assertNotNull(userMessageLog.getAcknowledged());
        Assertions.assertEquals(expectedSecurityProfile, userMessageLog.getSecurityProfile());

        //check the UserMessage
        final UserMessage userMessage = userMessageDao.findByEntityId(userMessageLog.getEntityId());
        Assertions.assertNotNull(userMessage);
        assertEquals(submission.getRefToMessageId(), userMessage.getRefToMessageId());
        assertEquals(submission.getAction(), userMessage.getActionValue());
        assertEquals(submission.getService(), userMessage.getServiceValue());

        //check that we can retrieve the message by simulating the UI
        final HashMap<String, Object> filters = new HashMap<>();
        filters.put("receivedTo", new Date());
        messagesLogService.countAndFindPaged(MessageType.USER_MESSAGE, 0, 10, "received", false, filters, Collections.emptyList());
    }

    protected void assertSubmittedEvent(MessageEvent messageEvent, String expectedMessageId, String expectedPartyFrom, String expectedPartyTo) {
        assertEquals(expectedMessageId, messageEvent.getMessageId());
        assertEquals(expectedPartyFrom, messageEvent.getProps().get(MessageConstants.FROM_PARTY_ID));
        assertEquals(expectedPartyTo, messageEvent.getProps().get(MessageConstants.TO_PARTY_ID));
    }

    /**
     * The regression this case reproduces: a fragment submitted for a receiver the discovery has to
     * look up reaches the truststore mutation while the transaction of the fragment route is open,
     * and the store-mutation boundary must admit that caller.
     *
     * <p>The route is the real one and it is entered through the real proxy:
     * {@code SplitAndJoinHelper.createMessageFragments} is {@code REQUIRES_NEW}, so the transaction
     * under which the discovery runs is the Access Point's own and nothing here opens it.
     *
     * <p>The discovery is made necessary rather than assumed: the truststore this case installs
     * carries no certificate for the receiver, which is checked before the observed call and is one
     * of the three states {@code checkIfDynamicDiscoveryShouldBePerformed} answers by looking the
     * receiver up again. What the case asserts is that the lookup completes, that the certificate is
     * adopted, and that the fragment is persisted.
     *
     * <p>Two couplings with this class are closed deliberately. The source message is prepared, not
     * submitted: an ordinary submission here would travel this class's shared dispatch mocks. And
     * the case installs a JMS collaborator of its own for the duration, because
     * {@code submitMessageFragment} ends in {@code prepareForPushOrPull}, which calls
     * {@code scheduleSending}, and the replacement those mocks install turns that enqueue into a
     * synchronous listener call that would take the fragment out to the transport. The double
     * receives the enqueue and does nothing with it. Nothing else is substituted: not
     * {@code scheduleSending}, not the submitter, not the discovery, not the coordinator and not
     * the persistence. What the case asserts is the fragment's creation and the certificate's
     * adoption, not an AS4 send and its receipt.
     */
    @Test
    void aFragmentForAnUndiscoveredReceiverAdoptsItsCertificateInsideItsOwnTransaction()
            throws IOException, KeyStoreException {
        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        final String discoveredParty = "party1";
        final String finalRecipient = "0208:1111";

        // Every property this case changes is read first and put back as it was found. A factory
        // value assumed here would leave whatever an earlier case had set silently overwritten.
        final String previousDiscovery =
                domibusPropertyProvider.getProperty(DOMAIN, DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY);
        final String previousRolesValidation =
                domibusPropertyProvider.getProperty(DOMAIN, DOMIBUS_PARTYINFO_ROLES_VALIDATION_ENABLED);
        final String previousSpecification = domibusPropertyProvider.getProperty(
                DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_CLIENT_SPECIFICATION);
        final String previousTransportProfile = domibusPropertyProvider.getProperty(
                DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_TRANSPORTPROFILEAS_4);

        uploadPMode(null, "dataset/pmode/PModeDynamicDiscovery.xml", null);
        domibusPropertyProvider.setProperty(DOMAIN, DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");
        domibusPropertyProvider.setProperty(DOMAIN, DOMIBUS_PARTYINFO_ROLES_VALIDATION_ENABLED, "false");
        domibusPropertyProvider.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_CLIENT_SPECIFICATION,
                DynamicDiscoveryClientSpecification.PEPPOL.getName());
        domibusPropertyProvider.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_TRANSPORTPROFILEAS_4,
                "peppol-transport-as4-v2_0");
        createStore(DOMIBUS_TRUSTSTORE_NAME, "keystores/gateway_truststore.jks");
        createStore(DOMIBUS_KEYSTORE_NAME, "keystores/gateway_keystore.jks");

        // split and join reads its fragments from the file system, so this domain resolves the file
        // system payload SPI and the fragment is there to be read. The area is JUnit's own, so its
        // removal is JUnit's too and no cleanup of this case can swallow a failure to tidy up.
        final String fragmentFile = "harmony-d-regression-fragment-1";
        Files.write(payloadArea.resolve(fragmentFile), "harmony-d-regression".getBytes(StandardCharsets.UTF_8));
        final String previousStorage = domibusPropertyProvider.getProperty(currentDomain,
                DomibusPropertyMetadataManagerSPI.DOMIBUS_ATTACHMENT_STORAGE_LOCATION);
        domibusPropertyProvider.setProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_ATTACHMENT_STORAGE_LOCATION,
                payloadArea.toAbsolutePath().toString());

        final String sourceMessageId = "harmony-d-regression-" + UUID.randomUUID() + "@domibus.eu";
        Object installedJmsManager = null;
        try {
            // The collaborator this case owns for its duration, captured before it is replaced and
            // put back in the finally whatever happens. It receives the enqueue and stops there.
            installedJmsManager = itTestsService.getOriginalJmsManager();
            itTestsService.setJmsManager(new JMSManagerImpl() {
                @Override
                public void sendMessageToQueue(JmsMessage message, Queue destination) {
                    // deliberately nothing: the fragment's enqueue must not become a send
                }
            });

            // The condition the route needs, checked and not assumed: the truststore this case
            // installed carries no certificate for the receiver, so the fragment's own exchange
            // lookup has to discover it.
            Assertions.assertNull(multiDomainCryptoService.getCertificateFromTruststore(currentDomain, discoveredParty),
                    "the receiver certificate must be absent for the fragment route to need a lookup");

            final long sourceEntityId = prepareSourceMessage(sourceMessageId, finalRecipient);
            final UserMessage source = initialisedSourceMessage(sourceEntityId);
            final MessageGroupEntity group = new MessageGroupEntity();
            group.setMshRole(mshRoleDao.findOrCreate(MSHRole.SENDING));
            group.setGroupId(source.getMessageId());
            group.setMessageSize(BigInteger.valueOf(16));
            group.setFragmentCount(1L);
            group.setSoapAction("");
            group.setSourceMessage(source);
            MessageHeaderEntity header = new MessageHeaderEntity();
            header.setBoundary("regressionBoundary");
            header.setStart("regressionStart");
            group.setMessageHeaderEntity(header);

            // The one call under observation. Nothing here opens a transaction: the only one is the
            // REQUIRES_NEW the helper's own proxy opens.
            splitAndJoinHelper.createMessageFragments(source, group,
                    List.of(new SplitAndJoinFragmentMetadata(fragmentFile, 16L)));

            Assertions.assertNotNull(multiDomainCryptoService.getCertificateFromTruststore(currentDomain, discoveredParty),
                    "the fragment route must have adopted the certificate the SMP returned");
            Assertions.assertNotNull(userMessageDao.findByMessageId(source.getMessageId() + "_1"),
                    "the fragment must be persisted, so the route ran past the mutation to its end");
        } finally {
            // The fragmentation rows this case created go first and in the order the schema's
            // RESTRICT constraints allow, because none of them cascades: the fragment references
            // both its group and its own user message, the group references the source message and
            // the header, so deleting the messages before those rows cannot succeed at all.
            // Everything it needs is derived from the source message id, which is recorded before
            // the operation that could fail, so a partial run cleans up exactly as a complete one.
            try {
                cleanUpTheFragmentation(sourceMessageId);
                itTestsService.deleteAllMessages(sourceMessageId, sourceMessageId + "_1");
                multiDomainCryptoService.removeCertificate(currentDomain, discoveredParty);

                restoreProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_ATTACHMENT_STORAGE_LOCATION, previousStorage);
                restoreProperty(DOMAIN, DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, previousDiscovery);
                restoreProperty(DOMAIN, DOMIBUS_PARTYINFO_ROLES_VALIDATION_ENABLED, previousRolesValidation);
                restoreProperty(null, DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_CLIENT_SPECIFICATION, previousSpecification);
                restoreProperty(null, DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_TRANSPORTPROFILEAS_4, previousTransportProfile);
            } finally {
                // The collaborator goes back even if the cleanup above failed: leaving this class's
                // own JMS manager replaced would break every case that runs after this one.
                if (installedJmsManager != null) {
                    itTestsService.resetBackJmsManager(installedJmsManager);
                }
            }
        }
    }

    /**
     * The source message and its log, committed before the observed call so the route reads a stored
     * message and the only transaction open during it is the Access Point's own. Its identifiers
     * are this case's own, so nothing it writes can collide with a neighbour's fixture.
     */
    private long prepareSourceMessage(String messageId, String finalRecipient) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            UserMessage userMessage = new UserMessage();
            userMessage.setMessageId(messageId);
            userMessage.setConversationId("conversation-" + messageId);
            userMessage.setMshRole(mshRoleDao.findOrCreate(MSHRole.SENDING));
            userMessage.setMpc(mpcDao.findOrCreateMpc(
                    "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC"));
            userMessage.setService(serviceDao.findOrCreateService("bdx:noprocess", "tc1"));
            userMessage.setAction(actionDao.findOrCreateAction("TC1Leg1"));
            userMessage.setSourceMessage(true);
            userMessage.setTestMessage(false);
            userMessage.setMessageFragment(false);

            Set<MessageProperty> properties = new HashSet<>();
            properties.add(messagePropertyDao.findOrCreateProperty("originalSender", "originalSender1", ""));
            properties.add(messagePropertyDao.findOrCreateProperty("finalRecipient", finalRecipient, ""));
            userMessage.setMessageProperties(properties);

            PartyInfo partyInfo = new PartyInfo();
            From from = new From();
            from.setFromRole(partyRoleDao.findOrCreateRole(
                    "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/sender"));
            from.setFromPartyId(partyIdDao.findOrCreateParty("blue_gw", "urn:fdc:peppol.eu:2017:identifiers:ap"));
            partyInfo.setFrom(from);
            To to = new To();
            to.setToRole(partyRoleDao.findOrCreateRole(
                    "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/receiver"));
            to.setToPartyId(partyIdDao.findOrCreateParty("domibus-red", "urn:fdc:peppol.eu:2017:identifiers:ap"));
            partyInfo.setTo(to);
            userMessage.setPartyInfo(partyInfo);

            userMessageDao.create(userMessage);

            UserMessageLog userMessageLog = new UserMessageLog();
            userMessageLog.setMshRole(mshRoleDao.findOrCreate(MSHRole.SENDING));
            userMessageLog.setMessageStatus(messageStatusDao.findOrCreate(MessageStatus.SEND_ENQUEUED));
            userMessageLog.setNotificationStatus(notificationStatusDao.findOrCreate(NotificationStatus.NOTIFIED));
            userMessageLog.setBackend(BackendConnectorMock.BACKEND_CONNECTOR_NAME);
            userMessageLog.setProcessingType(eu.domibus.api.model.ProcessingType.PUSH);
            itTestsService.setUserMessageLogDates(userMessageLog, new Date(), null);
            userMessageLog.setUserMessage(userMessage);
            userMessageLogDao.create(userMessageLog);

            return userMessage.getEntityId();
        });
    }

    private void restoreProperty(Domain domain, String name, String previousValue) {
        String value = previousValue == null ? "" : previousValue;
        if (domain == null) {
            domibusPropertyProvider.setProperty(name, value);
        } else {
            domibusPropertyProvider.setProperty(domain, name, value);
        }
    }

    /**
     * Removes the fragment row, then the group, then the group's header, in one transaction and in
     * that order, which is the only one the schema's RESTRICT constraints accept. The group is
     * flushed before the header is removed because the header is the group's parent and the
     * persistence context is free to order two removals of different types as it pleases otherwise.
     *
     * <p>It tolerates every partial state: a run that failed before the group was created finds
     * nothing and does nothing, and one that failed between the group and the fragment finds only
     * the group.
     */
    private void cleanUpTheFragmentation(String sourceMessageId) {
        if (sourceMessageId == null) {
            return;
        }
        new TransactionTemplate(transactionManager).execute(status -> {
            MessageGroupEntity group = messageGroupDao.findByGroupIdWithMessageHeader(sourceMessageId);
            if (group == null) {
                return null;
            }
            UserMessage fragmentMessage = userMessageDao.findByMessageId(sourceMessageId + "_1");
            if (fragmentMessage != null) {
                MessageFragmentEntity fragment = messageFragmentDao.read(fragmentMessage.getEntityId());
                if (fragment != null) {
                    messageFragmentDao.delete(fragment);
                }
            }
            MessageHeaderEntity header = group.getMessageHeaderEntity();
            messageGroupDao.delete(group);
            entityManager.flush();
            if (header != null) {
                entityManager.remove(entityManager.contains(header) ? header : entityManager.merge(header));
            }
            return null;
        });
    }

    /**
     * The stored source message is detached once its transaction ends, so the associations the
     * fragment factory copies are loaded before it leaves its session. A fixture concern of a case
     * that starts from a message already committed, not a property of the route.
     */
    private UserMessage initialisedSourceMessage(long entityId) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            UserMessage source = userMessageDao.read(entityId);
            source.getMpcValue();
            source.getActionValue();
            source.getService().getValue();
            source.getService().getType();
            source.getAgreementRef();
            source.getPartyInfo().getFrom().getFromPartyId().getValue();
            source.getPartyInfo().getFrom().getFromRole().getValue();
            source.getPartyInfo().getTo().getToPartyId().getValue();
            source.getPartyInfo().getTo().getToRole().getValue();
            source.getMessageProperties().forEach(MessageProperty::getValue);
            return source;
        });
    }

    @Test
    void messageSendSuccessWithDynamicDiscovery() throws MessagingProcessingException, IOException, EbMS3Exception, SOAPException, KeyStoreException {
        //we save the JMS manager to restore it later

        itTestsService.modifyJmsManagerToSubmitUserMessage();
        final Domain currentDomain = domainContextProvider.getCurrentDomain();

        //we create the SoapResponse following the dispatch to C3
        final SOAPMessage soapMessage = soapSampleUtil.createSOAPMessage("validAS4Response.xml", "123");
        Mockito.when(mshDispatcher.dispatch(Mockito.any(SOAPMessage.class), Mockito.anyString(), Mockito.any(Boolean.class), Mockito.any(SecurityProfileConfiguration.class), Mockito.any(LegConfiguration.class), Mockito.anyString())).thenReturn(soapMessage);

        //reliability is OK
        Mockito.when(reliabilityChecker.check(Mockito.any(SOAPMessage.class), Mockito.any(SOAPMessage.class), Mockito.any(ResponseResult.class), Mockito.any(Reliability.class))).thenReturn(ReliabilityChecker.CheckResult.OK);

        //upload the Pmode for dynamic discovery
        uploadPMode(null, "dataset/pmode/PModeDynamicDiscovery.xml", null);

        //activate dynamic discovery
        domibusPropertyProvider.setProperty(DOMAIN, DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");
        domibusPropertyProvider.setProperty(DOMAIN, DOMIBUS_PARTYINFO_ROLES_VALIDATION_ENABLED, "false");
        domibusPropertyProvider.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_CLIENT_SPECIFICATION, DynamicDiscoveryClientSpecification.PEPPOL.getName());
        domibusPropertyProvider.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_TRANSPORTPROFILEAS_4, "peppol-transport-as4-v2_0");

        //create keystore and truststore
        createStore(DOMIBUS_TRUSTSTORE_NAME, "keystores/gateway_truststore.jks");
        createStore(DOMIBUS_KEYSTORE_NAME, "keystores/gateway_keystore.jks");

        //prepare the submission
        Submission submission = submissionUtil.createSubmission();
        final Submission.TypedProperty finalRecipientProperty = submission.getMessageProperties().stream().filter(typedProperty -> typedProperty.getKey().equals("finalRecipient")).findFirst().orElseThrow(() -> new RuntimeException("Could not find final recipient"));

        final String expectedDiscoveredPartyName = "party1";

        //we set the correct party type according to the Pmode
        submission.getFromParties().clear();
        submission.getFromParties().add(new Submission.Party("blue_gw", "urn:fdc:peppol.eu:2017:identifiers:ap"));
        final String finalRecipient = "0208:1111";
        finalRecipientProperty.setValue(finalRecipient);
        final String messageId = messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME).getAs4MessageId();

        //we check that the discovered certificate was added to the truststore by the dynamic discovery mechanism
        final X509Certificate certificateFromTruststore = multiDomainCryptoService.getCertificateFromTruststore(currentDomain, expectedDiscoveredPartyName);
        Assertions.assertNotNull(certificateFromTruststore);

        //check that the party was added in the Pmode by the dynamic discovery mechanism
        dynamicDiscoveryAssertionUtil.verifyIfPartyIsPresentInTheListOfPartiesFromPmode(2, expectedDiscoveredPartyName);
        dynamicDiscoveryAssertionUtil.verifyIfPartyIsPresentInTheListOfPartiesFromPmode(2, expectedDiscoveredPartyName);

        //check an entry was added in the lookup table by the dynamic discovery mechanism
        dynamicDiscoveryAssertionUtil.verifyThatDynamicDiscoveryLookupWasAddedInTheDatabase(1, finalRecipient, expectedDiscoveredPartyName);

        assertUserMessageAndUserMessageLogAfterSubmission(messageId, submission, "blue_gw", expectedDiscoveredPartyName, "rsa");

        domibusPropertyProvider.setProperty(DOMAIN, DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "false");
        domibusPropertyProvider.setProperty(DOMAIN, DOMIBUS_PARTYINFO_ROLES_VALIDATION_ENABLED, "true");
        domibusPropertyProvider.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_CLIENT_SPECIFICATION, DynamicDiscoveryClientSpecification.OASIS.getName());
        domibusPropertyProvider.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_TRANSPORTPROFILEAS_4, "bdxr-transport-ebms3-as4-v1p0");

        multiDomainCryptoService.removeCertificate(currentDomain, expectedDiscoveredPartyName);
        itTestsService.deleteAllMessages(messageId);

    }

    @Test
    void submitWithNoFromPartyId() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        submission.getFromParties().clear();

        uploadPMode();

        MessagingProcessingException messagingProcessingException = Assertions.assertThrows(MessagingProcessingException.class,
                () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME));
        Assertions.assertTrue(messagingProcessingException.getMessage().contains("Mandatory field From PartyId is not provided"));
    }

    @Test
    void submitWithNoToPartyId() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        submission.setProcessingType(ProcessingType.PUSH);
        submission.getToParties().clear();
        uploadPMode();

        domibusPropertyProvider.setProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "false");
        MessagingProcessingException messagingProcessingException = Assertions.assertThrows(MessagingProcessingException.class,
                () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME));
        Assertions.assertTrue(messagingProcessingException.getMessage().contains("ValueInconsistent detail: Mandatory field To PartyId is not provided"));
    }

    @Test
    void submitWithWrongMPC() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        submission.setProcessingType(ProcessingType.PUSH);
        submission.setMpc("Non existent mpc");

        uploadPMode();
        domibusPropertyProvider.setProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");

        MessagingProcessingException ex = Assertions.assertThrows(MessagingProcessingException.class,
                () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME));
        Assertions.assertTrue(ex.getMessage().contains("ValueNotRecognized detail: No matching mpc found [Non existent mpc]"));
    }

    @Test
    void submitWithWrongAction() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        submission.setProcessingType(ProcessingType.PUSH);
        submission.setAction("Non existent action");

        uploadPMode();
        domibusPropertyProvider.setProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");

        MessagingProcessingException ex = Assertions.assertThrows(MessagingProcessingException.class,
                () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME));
        Assertions.assertTrue(ex.getMessage().contains("ValueNotRecognized detail: No matching action found [Non existent action]"));
    }

    @Test
    void submitWithWrongService() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        submission.setProcessingType(ProcessingType.PUSH);
        submission.setService("Non existent service");

        uploadPMode();
        domibusPropertyProvider.setProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");

        MessagingProcessingException ex = Assertions.assertThrows(MessagingProcessingException.class,
                () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME));
        Assertions.assertTrue(ex.getMessage().contains("ValueNotRecognized detail: No matching service found for type [tc1] and value [Non existent service]"));
    }

    @Test
    void submitWithWrongFromRole() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        submission.setProcessingType(ProcessingType.PUSH);
        submission.setFromRole("Non existent role");

        uploadPMode();
        domibusPropertyProvider.setProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");

        MessagingProcessingException ex = Assertions.assertThrows(MessagingProcessingException.class,
                () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME));
        Assertions.assertTrue(ex.getMessage().contains("ValueInconsistent detail: No matching role found with value: Non existent role"));
    }

    @Test
    void submitWithWrongToRole() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        submission.setProcessingType(ProcessingType.PUSH);
        submission.setToRole("Non existent role");

        uploadPMode();
        domibusPropertyProvider.setProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");

        MessagingProcessingException ex = Assertions.assertThrows(MessagingProcessingException.class,
                () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME));
        Assertions.assertTrue(ex.getMessage().contains("ValueInconsistent detail: No matching role found with value: Non existent role"));
    }

    @Test
    void submitWithWrongAgreement() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        submission.setProcessingType(ProcessingType.PUSH);
        submission.setAgreementRef("Non existent agreement");

        uploadPMode();
        domibusPropertyProvider.setProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");

        MessagingProcessingException ex = Assertions.assertThrows(MessagingProcessingException.class,
                () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME));
        Assertions.assertTrue(ex.getMessage().contains("ValueNotRecognized detail: No matching agreement found for type [null] and value [Non existent agreement]"));
    }

    @Test
    void submitWithWrongToPartyToTriggerDynamicDisc() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        submission.setProcessingType(ProcessingType.PUSH);
        submission.getToParties().clear();
        submission.getToParties().add(new Submission.Party("Non existent party", "urn:fdc:peppol.eu:2017:identifiers:ap"));

        uploadPMode();
        domibusPropertyProvider.setProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");

        MessagingProcessingException messagingProcessingException = Assertions.assertThrows(MessagingProcessingException.class,
                () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME));
        Assertions.assertTrue(messagingProcessingException.getMessage().contains("No matching dynamic discovery processes found for message."));
    }

    @Test
    void submitWithWrongTFromPartyToTriggerDynamicDisc() throws MessagingProcessingException, IOException {
        Submission submission = submissionUtil.createSubmission();
        submission.setProcessingType(ProcessingType.PUSH);
        submission.getFromParties().clear();
        submission.getFromParties().add(new Submission.Party("Non existent party", "urn:fdc:peppol.eu:2017:identifiers:ap"));

        uploadPMode();
        domibusPropertyProvider.setProperty(DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");

        MessagingProcessingException messagingProcessingException = Assertions.assertThrows(MessagingProcessingException.class,
                () -> messageSubmitter.submitMessage(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME));
        Assertions.assertTrue(messagingProcessingException.getMessage().contains("No matching dynamic discovery processes found for message."));
    }
    
}
