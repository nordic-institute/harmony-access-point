package eu.domibus.test;

import eu.domibus.api.earchive.EArchiveBatchEntity;
import eu.domibus.api.jms.JmsMessage;
import eu.domibus.api.model.*;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.api.user.plugin.AuthenticationEntity;
import eu.domibus.common.JPAConstants;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Mpc;
import eu.domibus.common.model.configuration.ReceptionAwareness;
import eu.domibus.common.model.configuration.Reliability;
import eu.domibus.core.earchive.EArchiveBatchDao;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.receiver.MSHWebservice;
import eu.domibus.core.ebms3.sender.MessageSenderListener;
import eu.domibus.core.ebms3.sender.ResponseResult;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.jms.JMSManagerImpl;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.message.UserMessageDefaultService;
import eu.domibus.core.message.UserMessageDefaultServiceHelper;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.message.dictionary.*;
import eu.domibus.core.message.nonrepudiation.UserMessageRawEnvelopeDao;
import eu.domibus.core.message.reliability.ReliabilityChecker;
import eu.domibus.core.message.retention.UserMessageDeletionService;
import eu.domibus.core.plugin.handler.MessageSubmitterImpl;
import eu.domibus.core.pmode.multitenancy.MultiDomainPModeProvider;
import eu.domibus.core.pmode.provider.CachingPModeProvider;
import eu.domibus.core.user.plugin.PluginUserServiceImpl;
import eu.domibus.core.util.DateUtilImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.MDCKey;
import eu.domibus.messaging.MessageConstants;
import eu.domibus.messaging.MessagingProcessingException;
import eu.domibus.plugin.Submission;
import eu.domibus.plugin.notification.AsyncNotificationConfiguration;
import eu.domibus.test.common.*;
import org.apache.activemq.command.ActiveMQTextMessage;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import org.xml.sax.SAXException;

import jakarta.jms.JMSException;
import jakarta.jms.Queue;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import javax.xml.parsers.ParserConfigurationException;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static eu.domibus.logging.DomibusLogger.*;
import static org.infinispan.commons.jdkspecific.CallerId.getCallerClass;

/**
 * @author François Gautier
 * @since 5.0
 */
@Service
public class ITTestsService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ITTestsService.class);
    public static final String JMS_MANAGER = "jmsManager";
    private static final Logger log = LoggerFactory.getLogger(ITTestsService.class);

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected EntityManager em;

    @Autowired(required = false)
    @Lazy
    //Lazy loading of AsyncNotificationConfiguration to avoid the circular dependency triggered by loading the BackendConnectors(SPIs) at startup
    protected List<AsyncNotificationConfiguration> asyncNotificationConfigurations;


    @Autowired
    protected UserMessageDefaultServiceHelper userMessageDefaultServiceHelper;

    @Autowired
    protected UserMessageRawEnvelopeDao userMessageRawEnvelopeDao;

    @Autowired
    PluginUserServiceImpl pluginUserService;

    @Autowired
    EArchiveBatchDao eArchiveBatchDao;

    @Autowired
    protected UserMessageDefaultService userMessageDefaultService;

    @Autowired
    protected UserMessageDeletionService deletionService;

    @Autowired
    protected UserMessageLogDao userMessageLogDao;

    @Autowired
    protected SubmissionUtil submissionUtil;

    @Autowired
    SoapMessageSecurityUtil soapMessageSecurityUtil;

    @Autowired
    ReliabilityChecker reliabilityChecker;

    @Autowired
    protected MessageSubmitterImpl messageSubmitter;

    @Autowired
    protected MpcDao mpcDao;

    @Autowired
    protected MshRoleDao mshRoleDao;

    @Autowired
    protected PartyIdDao partyIdDao;

    @Autowired
    protected PartyRoleDao partyRoleDao;

    @Autowired
    protected ActionDao actionDao;

    @Autowired
    protected MSHDispatcher mshDispatcher;

    @Autowired
    protected ServiceDao serviceDao;

    @Autowired
    protected AgreementDao agreementDao;

    @Autowired
    protected UserMessageDao userMessageDao;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Autowired
    protected MessagePropertyDao messagePropertyDao;

    @Autowired
    protected SoapSampleUtil soapSampleUtil;

    @Autowired
    protected MSHWebservice mshWebserviceTest;

    @Autowired
    protected DomibusConfigurationService domibusConfigurationService;

    @Autowired
    protected MessageSenderListener messageSenderListener;

    @Autowired
    MultiDomainPModeProvider pModeProvider;

    @Transactional
    public String sendMessageWithStatus(MessageStatus endStatus) throws MessagingProcessingException {
        return sendMessage(endStatus).getUserMessage().getMessageId();
    }

    @Transactional
    public UserMessageLog sendMessage(MessageStatus endStatus) throws MessagingProcessingException {
        UserMessageLog userMessageLog = sendMessageWithStatus(endStatus, (String) null, null);
        userMessageLog.getUserMessage(); //eager fetch userMessage
        return userMessageLog;
    }


    @Transactional
    public UserMessageLog sendMessageWithStatus(MessageStatus endStatus, String messageId) throws MessagingProcessingException {
        return sendMessageWithStatus(endStatus, messageId, null);
    }

    @Transactional
    @MDCKey({MDC_MESSAGE_ID, MDC_MESSAGE_ROLE, MDC_MESSAGE_ENTITY_ID, MDC_FROM, MDC_TO, MDC_SERVICE, MDC_ACTION, MDC_CONVERSATION_ID})
    public UserMessageLog sendMessageWithStatus(MessageStatus endStatus, String messageId, Date date) throws MessagingProcessingException {

        Submission submission = submissionUtil.createSubmission(messageId);
        final String dbMessageId = messageSubmitter.submit(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME);

        final UserMessageLog userMessageLog = userMessageLogDao.findByMessageId(dbMessageId, MSHRole.SENDING);
        userMessageLogDao.setMessageStatus(userMessageLog, endStatus);
        UserMessageDefaultService.setMDCContext(userMessageLog.getUserMessage());
        if(date != null) {
            setUserMessageLogDates(userMessageLog, date, null);
        }
        log.info("Submitted [{}] message with date [{}]", endStatus, date);
        return userMessageLog;
    }

    @Transactional
    public UserMessageLog submitMessage(String messageId, String mpc, boolean saveRawMessage) throws MessagingProcessingException {

        Submission submission = submissionUtil.createSubmission(messageId);
        submission.setMpc(mpc);
        final String dbMessageId = messageSubmitter.submit(submission, BackendConnectorMock.BACKEND_CONNECTOR_NAME);

        UserMessageLog byMessageId = userMessageLogDao.findByMessageId(dbMessageId, MSHRole.SENDING);
        if (saveRawMessage) {
            //Some scenario get the rawEnvelope saved in an interceptor. We do it manually here.
            userMessageRawEnvelopeDao.create(getUserMessageRaw("soapEnvelope-raw.xml", byMessageId));
        }
        return byMessageId;
    }

    private UserMessageRaw getUserMessageRaw(String dataset, UserMessageLog userMessageLog) {

        String datasetPath = StringUtils.contains(dataset, "/") ? dataset : "dataset/as4/" + dataset;
        String datasetString = null;
        try {
            datasetString = IOUtils.toString(getClass().getClassLoader().getResourceAsStream(datasetPath), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        if (StringUtils.isNotBlank(datasetString)) {
            datasetString = StringUtils.replace(datasetString, "MESSAGE_ID", userMessageLog.getUserMessage().getMessageId());
        }

        UserMessageRaw entity = new UserMessageRaw();
        entity.setUserMessage(userMessageLog.getUserMessage());
        entity.setRawXML(datasetString);
        return entity;
    }

    @Transactional
    public void changeMessageStatus(Long messageEntityId, MessageStatus messageStatus) {
        final UserMessageLog userMessageLog = userMessageLogDao.findByEntityId(messageEntityId);
        userMessageLogDao.setMessageStatus(userMessageLog, messageStatus);
    }

    @Transactional
    public UserMessage getUserMessage() {
        final MessageTestUtility messageTestUtility = new MessageTestUtility();
        final UserMessage userMessage = messageTestUtility.createSampleUserMessage();
        userMessage.setMshRole(mshRoleDao.findOrCreate(MSHRole.SENDING));

        PartyId senderPartyId = messageTestUtility.createSenderPartyId();
        userMessage.getPartyInfo().getFrom().setFromPartyId(partyIdDao.findOrCreateParty(senderPartyId.getValue(), senderPartyId.getType()));

        userMessage.getPartyInfo().getFrom().setFromRole(partyRoleDao.findOrCreateRole(messageTestUtility.createSenderPartyRole().getValue()));

        final PartyId receiverPartyId = messageTestUtility.createReceiverPartyId();
        userMessage.getPartyInfo().getTo().setToPartyId(partyIdDao.findOrCreateParty(receiverPartyId.getValue(), receiverPartyId.getType()));

        userMessage.getPartyInfo().getTo().setToRole(partyRoleDao.findOrCreateRole(messageTestUtility.createReceiverPartyRole().getValue()));

        userMessage.setAction(actionDao.findOrCreateAction(messageTestUtility.createActionEntity().getValue()));

        final ServiceEntity serviceEntity = messageTestUtility.createServiceEntity();
        userMessage.setService(serviceDao.findOrCreateService(serviceEntity.getValue(), serviceEntity.getType()));

        final AgreementRefEntity agreementRefEntity = messageTestUtility.createAgreementRefEntity();
        userMessage.setAgreementRef(agreementDao.findOrCreateAgreement(agreementRefEntity.getValue(), agreementRefEntity.getType()));

        userMessage.setMpc(mpcDao.findOrCreateMpc(messageTestUtility.createMpcEntity().getValue()));

        HashSet<MessageProperty> messageProperties = new HashSet<>();
        for (MessageProperty messageProperty : userMessage.getMessageProperties()) {
            messageProperties.add(messagePropertyDao.findOrCreateProperty(messageProperty.getName(), messageProperty.getValue(), messageProperty.getType()));
        }

        userMessage.setMessageProperties(messageProperties);

        userMessageDao.create(userMessage);
        return userMessage;
    }

    @Transactional
    public SOAPMessage receiveMessage(String filename, String messageId) throws SOAPException, IOException, ParserConfigurationException, SAXException {
        return receiveMessage(filename, messageId, false);
    }

    @Transactional
    public SOAPMessage receiveMessage(String filename, String messageId, boolean compression) throws SOAPException {
        SOAPMessage soapMessage = soapSampleUtil.createSOAPMessage(filename, messageId, compression);
        soapMessageSecurityUtil.setEbms3MessagingWithSecurityProfileMetadata(soapMessage);
        mshWebserviceTest.invoke(soapMessage);
        return soapMessage;
    }

    @Transactional
    public SOAPMessage receiveMessage(String filename, String messageId, boolean compression, List<SoapAttachmentTest> attachments) throws SOAPException, IOException, ParserConfigurationException, SAXException {
        SOAPMessage soapMessage = soapSampleUtil.createSOAPMessage(filename, messageId, attachments, compression);
        soapMessageSecurityUtil.setEbms3MessagingWithSecurityProfileMetadata(soapMessage);
        return mshWebserviceTest.invoke(soapMessage);
    }

    @Transactional
    public SOAPMessage receiveMessage(String messageId) throws SOAPException, IOException, ParserConfigurationException, SAXException {
        String filename = "SOAPMessage2.xml";
        return receiveMessage(filename, messageId);
    }

    @Transactional
    public void deleteAllMessages(String... messageIds) {
        LOG.putMDC(DomibusLogger.MDC_DOMAIN, "default");
        List<UserMessageLogDto> allMessages = new ArrayList<>();
        for (String messageId : messageIds) {
            if (StringUtils.isNotBlank(messageId)) {
                UserMessageLog byMessageId = userMessageLogDao.findByMessageId(messageId);
                if (byMessageId != null) {

                    UserMessageLogDto userMessageLogDto = new UserMessageLogDto(byMessageId.getUserMessage().getEntityId(), byMessageId.getUserMessage().getMessageId(), byMessageId.getBackend());
                    userMessageLogDto.setProperties(userMessageDefaultServiceHelper.getProperties(byMessageId.getUserMessage()));
                    allMessages.add(userMessageLogDto);
                } else {
                    LOG.warn("MessageId [{}] not found", messageId);
                }
            }
        }
        if (!allMessages.isEmpty()) {
            deletionService.deleteMessages(allMessages);
        }
    }

    public Object modifyJmsManagerToSubmitUserMessage() {
        //we save the JMS manager to restore it later
        Object savedJmsManager = getOriginalJmsManager();

        ReflectionTestUtils.setField(userMessageDefaultService, JMS_MANAGER, new JMSManagerImpl() {
            @Override
            public void sendMessageToQueue(JmsMessage message, Queue destination) {
                LOG.info("Jms override [{}] [{}]", message, destination);

                sendMessage("default", message.getStringProperty(MessageConstants.MESSAGE_ENTITY_ID), message.getStringProperty(MessageConstants.MESSAGE_ID));
                LOG.putMDC(DomibusLogger.MDC_DOMAIN, "default");
            }
        });
        return savedJmsManager;
    }

    public Object getOriginalJmsManager() {
        return ReflectionTestUtils.getField(userMessageDefaultService, JMS_MANAGER);
    }

    public void resetBackJmsManager(Object jmsManager) {
        ReflectionTestUtils.setField(userMessageDefaultService, JMS_MANAGER, jmsManager);
    }

    private void sendMessage(String domain, String messageEntityId, String messageId) {
        messageSenderListener.onMessage(getActiveMQTextMessage(domain, messageEntityId, messageId));
    }

    public ActiveMQTextMessage getActiveMQTextMessage(String domain, String messageEntityId, String messageId) {
        return getActiveMQTextMessage(
                Pair.of(MessageConstants.DOMAIN, domain),
                Pair.of(MessageConstants.MESSAGE_ENTITY_ID, messageEntityId),
                Pair.of(MessageConstants.MESSAGE_ID, messageId)
        );
    }

    @SafeVarargs
    public final ActiveMQTextMessage getActiveMQTextMessage(Pair<String, String>... stringProperties) {
        return getActiveMQTextMessage(null, stringProperties);
    }

    @SafeVarargs
    public final ActiveMQTextMessage getActiveMQTextMessage(String type, Pair<String, String>... stringProperties) {
        ActiveMQTextMessage activeMQTextMessage = new ActiveMQTextMessage();

        try {
            for (Pair<String, String> stringProperty : stringProperties) {
                activeMQTextMessage.setStringProperty(stringProperty.getKey(), stringProperty.getValue());
            }
        } catch (JMSException e) {
            throw new IllegalStateException("Could not create getActiveMQTextMessage", e);
        }
        activeMQTextMessage.setType(type);
        return activeMQTextMessage;
    }

    public void setJmsManager(Object jmsManager) {

        //put the real manager back
        ReflectionTestUtils.setField(userMessageDefaultService, JMS_MANAGER, jmsManager);
    }

    public static Class<?> getCallerClass(int depth) {
        return StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE)
                .walk(frames -> frames.skip(depth).findFirst()
                        .map(StackWalker.StackFrame::getDeclaringClass)
                        .orElse(null));
    }


    public Object prepareMocksForSendingMessage(String returnedAs4MessageFile, String userMessageId, ReliabilityChecker.CheckResult returnedCheckResult) throws SOAPException, IOException, ParserConfigurationException, SAXException, EbMS3Exception {
        LOG.info("Set Jms manager from [{}] ", getCallerClass(1));
        Object savedJmsManagerField = modifyJmsManagerToSubmitUserMessage();

        final SOAPMessage soapMessage = soapSampleUtil.createSOAPMessage(returnedAs4MessageFile, userMessageId);
        Mockito.when(mshDispatcher.dispatch(ArgumentMatchers.isA(SOAPMessage.class), ArgumentMatchers.anyString(), ArgumentMatchers.isA(SecurityProfileConfiguration.class), ArgumentMatchers.isA(LegConfiguration.class), ArgumentMatchers.anyString())).thenReturn(soapMessage);

        //reliability is OK
        Mockito.when(reliabilityChecker.check(ArgumentMatchers.isA(SOAPMessage.class), ArgumentMatchers.isA(SOAPMessage.class), ArgumentMatchers.isA(ResponseResult.class), ArgumentMatchers.isA(Reliability.class))).thenReturn(returnedCheckResult);

        return savedJmsManagerField;
    }

    public Object prepareMocksForFailingSendingMessage(Exception submissionThrownException) throws EbMS3Exception {
        Object savedJmsManagerField = modifyJmsManagerToSubmitUserMessage();
        Mockito.when(mshDispatcher.dispatch(ArgumentMatchers.isA(SOAPMessage.class), ArgumentMatchers.anyString(), ArgumentMatchers.isA(SecurityProfileConfiguration.class), ArgumentMatchers.isA(LegConfiguration.class), ArgumentMatchers.anyString())).thenThrow(submissionThrownException);
        return savedJmsManagerField;
    }

    public void updatePmodeWithZeroRetries() {
        //we modify the retry policy so that the message fails immediately and not goes in WAITING_FOR_RETRY
        final CachingPModeProvider currentPModeProvider = (CachingPModeProvider) pModeProvider.getCurrentPModeProvider();
        final ReceptionAwareness receptionAwareness = currentPModeProvider.getConfiguration().getBusinessProcesses().getAs4ConfigReceptionAwareness().stream().findFirst().orElse(null);
        if (receptionAwareness != null) {
            receptionAwareness.setRetryCount(1);
            receptionAwareness.setRetryTimeout(0);
        }
    }

    public void modifyPmodeRetryParameters(int retryTimeout, int retryCount) {
        //we modify the retry policy so that the message fails immediately and not goes in WAITING_FOR_RETRY
        final CachingPModeProvider currentPModeProvider = (CachingPModeProvider) pModeProvider.getCurrentPModeProvider();
        final ReceptionAwareness receptionAwareness = currentPModeProvider.getConfiguration().getBusinessProcesses().getAs4ConfigReceptionAwareness().stream().findFirst().orElse(null);
        if (receptionAwareness != null) {
            receptionAwareness.setRetryCount(retryTimeout);
            receptionAwareness.setRetryTimeout(retryCount);
        }
    }

    public void modifyPmodeRetentionParameters(Integer retentionDownloaded, Integer retentionUnDownloaded) {
        //we modify the retry policy so that the message fails immediately and not goes in WAITING_FOR_RETRY
        final CachingPModeProvider currentPModeProvider = (CachingPModeProvider) pModeProvider.getCurrentPModeProvider();
        final Mpc mpc = currentPModeProvider.getConfiguration().getMpcs().iterator().next();
        mpc.setRetentionUndownloaded(retentionUnDownloaded);
        mpc.setRetentionDownloaded(retentionDownloaded);
    }

    /**
     * Sets the connector to null for all async notifications; this is useful in tests to force delivering the messages from Domibus to the plugins in a synchronous way
     */
    public void clearConnectorFromAsyncNotification() {
        asyncNotificationConfigurations.forEach(asyncNotificationConfiguration -> ReflectionTestUtils.setField(asyncNotificationConfiguration, "backendConnector", null));
    }

    public AuthenticationEntity createPluginUser(AuthRole authRole, String userName, String password) {
        AuthenticationEntity user = new AuthenticationEntity();
        user.setUserName(userName);
        user.setPassword(password);
        user.setAuthRoles(authRole.name());
        user.setActive(true);

        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        pluginUserService.insertNewUser(user, currentDomain);

        return user;
    }

    public void removePluginUser(AuthenticationEntity authenticationEntity) {
        pluginUserService.deleteUser(authenticationEntity);
    }

    @Transactional
    public void setUserMessageLogDates(UserMessageLog userMessageLog, Date received, Date archivedAndExported) {
        userMessageLog.setExported(archivedAndExported);
        userMessageLog.setArchived(archivedAndExported);
        userMessageLog.setReceived(received);
        switch (userMessageLog.getMessageStatus()) {
            case SEND_ENQUEUED:
                userMessageLog.setReceived(received);
                break;
            case DELETED:
                userMessageLog.setDeleted(received);
                break;
            case RECEIVED:
                userMessageLog.setReceived(received);
                break;
            case DOWNLOADED:
                userMessageLog.setDownloaded(received);
                break;
            case WAITING_FOR_RETRY:
                userMessageLog.setNextAttempt(new DateUtilImpl().fromString("2019-01-01T12:00:00Z"));
                userMessageLog.setSendAttempts(1);
                userMessageLog.setSendAttemptsMax(5);
                userMessageLog.setScheduled(false);
                break;
        }
    }

    @Transactional
    public UserMessageLog findByMessageId(String messageId, MSHRole mshRole) {
        UserMessageLog byMessageId = userMessageLogDao.findByMessageId(messageId, mshRole);
        byMessageId.getUserMessage();
        byMessageId.getMessageStatus();
        byMessageId.getMshRole().getRole();
        return byMessageId;
    }

    @Transactional
    public EArchiveBatchEntity createEarchiveBatch(EArchiveBatchEntity eArchiveBatchEntity) {
        return eArchiveBatchDao.merge(eArchiveBatchEntity);
    }
}
