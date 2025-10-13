package eu.domibus.core.plugin.handler;

import eu.domibus.api.ebms3.Ebms3Constants;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.message.UserMessageSecurityService;
import eu.domibus.api.message.validation.UserMessageValidatorSpiService;
import eu.domibus.api.model.*;
import eu.domibus.api.model.splitandjoin.MessageFragmentEntity;
import eu.domibus.api.payload.PartInfoService;
import eu.domibus.api.plugin.BackendConnectorService;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Mpc;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.error.ErrorLogService;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.exception.MessagingExceptionFactory;
import eu.domibus.core.generator.id.MessageIdGenerator;
import eu.domibus.core.message.*;
import eu.domibus.core.message.compression.CompressionException;
import eu.domibus.core.message.dictionary.MpcDictionaryService;
import eu.domibus.core.message.pull.MpcService;
import eu.domibus.core.message.splitandjoin.SplitAndJoinConfigurationService;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.payload.persistence.DomibusPayloadManagerSpiProviderImpl;
import eu.domibus.core.payload.persistence.InvalidPayloadSizeException;
import eu.domibus.core.plugin.transformer.SubmissionAS4Transformer;
import eu.domibus.core.pmode.PModeDefaultService;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.pmode.provider.dynamicdiscovery.DynamicDiscoveryHelper;
import eu.domibus.core.spi.payload.DomibusPayloadManagerSpi;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.logging.MDCKey;
import eu.domibus.messaging.MessageConstants;
import eu.domibus.messaging.MessageNotFoundException;
import eu.domibus.messaging.MessagingProcessingException;
import eu.domibus.messaging.PModeMismatchException;
import eu.domibus.plugin.ProcessingType;
import eu.domibus.plugin.Submission;
import eu.domibus.plugin.handler.MessageSubmitResult;
import eu.domibus.plugin.handler.MessageSubmitter;
import eu.domibus.plugin.handler.PayloadSubmitResult;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MESSAGE_SUBMISSION_DIAGNOSTICS_ENABLED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PMODE_LEGCONFIGURATION_MPC_ENABLED;
import static eu.domibus.logging.DomibusLogger.*;
import static eu.domibus.logging.DomibusMessageCode.MANDATORY_MESSAGE_HEADER_METADATA_MISSING;
import static org.apache.commons.lang3.StringUtils.isBlank;

/**
 * Service used for submitting messages (split from DatabaseMessageHandler)
 *
 * @author Ion Perpegel
 * @since 5.0
 */
@Service
public class MessageSubmitterImpl implements MessageSubmitter {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessageSubmitterImpl.class);

    private static final String USER_MESSAGE_IS_NULL = "UserMessage is null";
    private static final String ERROR_SUBMITTING_THE_MESSAGE_STR = "Error submitting the message [";
    private static final String TO_STR = "] to [";

    protected AuthUtils authUtils;

    protected SplitAndJoinConfigurationService splitAndJoinConfigurationService;

    protected PModeDefaultService pModeDefaultService;

    protected SubmissionAS4Transformer transformer;

    protected MessagingService messagingService;

    protected UserMessageLogDefaultService userMessageLogService;

    protected DomibusPayloadManagerSpiProviderImpl domibusPayloadManagerSpiProvider;

    protected ErrorLogService errorLogService;

    protected PModeProvider pModeProvider;

    protected MessageIdGenerator messageIdGenerator;

    protected BackendMessageValidator backendMessageValidator;

    protected MessageExchangeService messageExchangeService;

    protected MessageFragmentDao messageFragmentDao;

    protected MpcDictionaryService mpcDictionaryService;

    protected UserMessageValidatorSpiService userMessageValidatorSpiService;

    protected UserMessageSecurityService userMessageSecurityService;

    protected PartInfoService partInfoService;

    protected MessageSubmitterHelper messageSubmitterHelper;

    protected TestMessageValidator testMessageValidator;

    protected BackendConnectorService backendConnectorService;

    protected DomibusPropertyProvider domibusPropertyProvider;

    private MpcService mpcService;

    private DynamicDiscoveryHelper dynamicDiscoveryHelper;

    public MessageSubmitterImpl() {
    }

    @Autowired
    public MessageSubmitterImpl(AuthUtils authUtils,
                                SplitAndJoinConfigurationService splitAndJoinConfigurationService,
                                PModeDefaultService pModeDefaultService,
                                SubmissionAS4Transformer transformer,
                                MessagingService messagingService,
                                UserMessageLogDefaultService userMessageLogService,
                                DomibusPayloadManagerSpiProviderImpl domibusPayloadManagerSpiProvider,
                                ErrorLogService errorLogService,
                                PModeProvider pModeProvider,
                                MessageIdGenerator messageIdGenerator,
                                BackendMessageValidator backendMessageValidator,
                                MessageExchangeService messageExchangeService,
                                MessageFragmentDao messageFragmentDao,
                                MpcDictionaryService mpcDictionaryService,
                                UserMessageValidatorSpiService userMessageValidatorSpiService,
                                UserMessageSecurityService userMessageSecurityService,
                                PartInfoService partInfoService,
                                MessageSubmitterHelper messageSubmitterHelper,
                                TestMessageValidator testMessageValidator,
                                BackendConnectorService backendConnectorService,
                                DomibusPropertyProvider domibusPropertyProvider, MpcService mpcService,
                                DynamicDiscoveryHelper dynamicDiscoveryHelper) {
        this.authUtils = authUtils;
        this.splitAndJoinConfigurationService = splitAndJoinConfigurationService;
        this.pModeDefaultService = pModeDefaultService;
        this.transformer = transformer;
        this.messagingService = messagingService;
        this.userMessageLogService = userMessageLogService;
        this.domibusPayloadManagerSpiProvider = domibusPayloadManagerSpiProvider;
        this.errorLogService = errorLogService;
        this.pModeProvider = pModeProvider;
        this.messageIdGenerator = messageIdGenerator;
        this.backendMessageValidator = backendMessageValidator;
        this.messageExchangeService = messageExchangeService;
        this.messageFragmentDao = messageFragmentDao;
        this.mpcDictionaryService = mpcDictionaryService;
        this.userMessageValidatorSpiService = userMessageValidatorSpiService;
        this.userMessageSecurityService = userMessageSecurityService;
        this.partInfoService = partInfoService;
        this.messageSubmitterHelper = messageSubmitterHelper;
        this.testMessageValidator = testMessageValidator;
        this.backendConnectorService = backendConnectorService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.mpcService = mpcService;
        this.dynamicDiscoveryHelper = dynamicDiscoveryHelper;
    }

    @Timer(clazz = MessageSubmitterImpl.class, value = "submitMessage")
    @Counter(clazz = MessageSubmitterImpl.class, value = "submitMessage")
    @MDCKey({MDC_MESSAGE_ID, MDC_MESSAGE_ROLE, MDC_MESSAGE_ENTITY_ID, MDC_FROM, MDC_TO, MDC_SERVICE, MDC_ACTION, MDC_CONVERSATION_ID})
    public MessageSubmitResult submitMessage(final Submission submission, final String backendName) throws MessagingProcessingException {
        if (!backendConnectorService.isBackendConnectorEnabled(backendName)) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, String.format("Backend connector [%s] is not enabled; Cancelling submit", backendName));
        }

        fillMDC(submission);
        LOG.debug("Preparing to submit message");

        if (!authUtils.isUnsecureLoginAllowed()) {
            authUtils.checkHasAdminRoleOrUserRoleWithOriginalUser();
        }

        String messageId = null;
        try {
            backendMessageValidator.validateSubmissionSending(submission);

            UserMessage userMessage = transformer.transformFromSubmission(submission);

            if (userMessage == null) {
                LOG.businessError(MANDATORY_MESSAGE_HEADER_METADATA_MISSING, "UserMessage");
                throw new MessageNotFoundException(USER_MESSAGE_IS_NULL);
            }

            fillDefaultMpcIfApplicable(userMessage);

            List<PartInfo> partInfos = transformer.generatePartInfoList(submission);

            userMessageValidatorSpiService.validate(userMessage, partInfos);

            populateMessageIdIfNotPresent(userMessage);
            messageId = userMessage.getMessageId();

            UserMessageDefaultService.setMDCContext(userMessage);
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ROLE, MSHRole.SENDING.name());

            userMessageSecurityService.checkMessageAuthorizationWithUnsecureLoginAllowed(userMessage, MessageConstants.ORIGINAL_SENDER);

            final eu.domibus.api.model.ProcessingType processingType;
            if (submission.getProcessingType() == null) {
                processingType = pModeProvider.findProcessingType(userMessage);
                submission.setProcessingType(ProcessingType.valueOf(processingType.name()));
            } else {
                processingType = eu.domibus.api.model.ProcessingType.valueOf(submission.getProcessingType().name());
            }

            final DynamicDiscoveryValueSource dynamicDiscoveryValueSource = getDynamicDiscoveryValueSource(submission.getDynamicDiscoveryValueSource());

            //this call has the side effect of setting the partTo field in the userMessage, when dynamic discovery is used
            final MessageExchangeConfiguration exchangeConfig =
                    pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, processingType, null, dynamicDiscoveryValueSource);

            handleComplexMpc(userMessage, processingType);

//            Party to = null;
//            if (!StringUtils.equalsIgnoreCase(userMessage.getMpcValue(), exchangeConfig.getMpc())) {
//                  to = mpcService.createPartyFromMpc(userMessage.getMpcValue());
//            }

//            if (to == null) {
//                to = messageValidations(userMessage, partInfos, exchangeConfig, backendName);
//            }

            messageValidations(userMessage, partInfos, exchangeConfig, backendName);

            LegConfiguration legConfiguration = pModeProvider.getLegConfigurationByName(exchangeConfig.getLeg());
//          if (userMessage.getMpc() == null) {
//              fillMpc(userMessage, legConfiguration, to);
//          }
            fillMpcIfNull(userMessage, legConfiguration);

            backendMessageValidator.validatePayloadProfile(userMessage, partInfos, legConfiguration);
            backendMessageValidator.validatePropertyProfile(userMessage, legConfiguration);

            final boolean splitAndJoin = splitAndJoinConfigurationService.useSplitAndJoin(legConfiguration);
            if (splitAndJoin) {
                validateSplitAndJoinSubmission(userMessage, processingType);
            }
            userMessage.setSourceMessage(splitAndJoin);

            final Boolean testMessage = testMessageValidator.checkTestMessage(userMessage.getServiceValue(), userMessage.getActionValue());
            userMessage.setTestMessage(testMessage);

            final MessageStatus messageStatus = messageExchangeService.getMessageStatusForProcessingType(processingType).getMessageStatus();
            if (splitAndJoin) {
                saveSplitAndJoinMessage(backendName, messageId, userMessage, partInfos, messageStatus, processingType, legConfiguration);
            } else {
                saveMessage(backendName, messageId, userMessage, partInfos, messageStatus, processingType, legConfiguration, dynamicDiscoveryValueSource);
            }
            LOG.info("Message with id: [{}] submitted", messageId);

            return createMessageSubmitResult(messageStatus, messageId, userMessage.getEntityId(), partInfos);
        } catch (EbMS3Exception ebms3Ex) {
            LOG.error(ERROR_SUBMITTING_THE_MESSAGE_STR + messageId + TO_STR + backendName + "]", ebms3Ex);
            errorLogService.createErrorLog(ebms3Ex, MSHRole.SENDING, null);
            logDiagnosticsData(submission);
            throw MessagingExceptionFactory.transform(ebms3Ex);
        } catch (PModeException | ConfigurationException p) {
            LOG.error(ERROR_SUBMITTING_THE_MESSAGE_STR + messageId + TO_STR + backendName + "]", p);
            errorLogService.createErrorLog(messageId, ErrorCode.EBMS_0004, p.getMessage(), MSHRole.SENDING, null);
            logDiagnosticsData(submission);
            throw MessagingExceptionFactory.transform(p, ErrorCode.EBMS_0004);
        }
    }

    private void handleComplexMpc(UserMessage userMessage, eu.domibus.api.model.ProcessingType processingType) {
        if (processingType != eu.domibus.api.model.ProcessingType.PULL) {
            LOG.debug("Not a PULL message, no special handling required for MPC [{}]", userMessage.getMpcValue());
            return;
        }
        if (!mpcService.containsInitiatorParty(userMessage.getMpcValue())) {
            LOG.debug("MPC [{}] does not contain initiator party, no special handling required", userMessage.getMpcValue());
            return;
        }
        // TAXUD PULL scenario, with mpc concatenated wth partyId
        try {
            String mpcToPartyId = mpcService.extractInitiator(userMessage.getMpcValue());
            String umToPartyId = userMessage.getPartyInfo().getToParty();
            if (umToPartyId != null) {
                if (!StringUtils.equals(mpcToPartyId, umToPartyId)) {
                    LOG.warn("The To party [{}] is different than the initiator party extracted from the mpc [{}]",
                            umToPartyId, userMessage.getMpcValue());
                }
            } else {
                // To party not set, set it
                LOG.warn("The To party is not set, setting it to the initiator party extracted from the mpc [{}]",
                        userMessage.getMpcValue());
                To to = dynamicDiscoveryHelper.getDynamicPartyTo(mpcToPartyId);
                userMessage.getPartyInfo().setTo(to);
            }
        } catch (Exception e) {
            LOG.warn("Error handling complex MPC [{}]", userMessage.getMpcValue(), e);
        }
    }

    private void fillMDC(Submission submission) {
        if (StringUtils.isNotEmpty(submission.getMessageId())) {
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ID, submission.getMessageId());
            LOG.debug("Add message ID to LOG MDC [{}]", submission.getMessageId());
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ROLE, MSHRole.SENDING.name());
        }
    }

    private DynamicDiscoveryValueSource getDynamicDiscoveryValueSource(eu.domibus.common.DynamicDiscoveryValueSource dynamicDiscoveryValueSource) {
        if (dynamicDiscoveryValueSource == null || StringUtils.isBlank(dynamicDiscoveryValueSource.name())) {
            return null;
        }
        return DynamicDiscoveryValueSource.valueOf(dynamicDiscoveryValueSource.name());
    }

    private void validateSplitAndJoinSubmission(UserMessage userMessage, eu.domibus.api.model.ProcessingType processingType) throws EbMS3Exception {
        if (processingType == eu.domibus.api.model.ProcessingType.PULL) {
            // TODO: remove this validation when implementing split&join for PULL messages - EDELIVERY-4092
            LOG.error("SplitAndJoin feature does not work with PULL processing type");
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0002)
                    .message("SplitAndJoin feature supports only PUSH processing type")
                    .refToMessageId(userMessage.getMessageId())
                    .mshRole(MSHRole.SENDING)
                    .build();
        }

        final DomibusPayloadManagerSpi domibusPayloadManagerSpiForCurrentDomain = domibusPayloadManagerSpiProvider.getDomibusPayloadManagerSpiForCurrentDomain();
        if (domibusPayloadManagerSpiForCurrentDomain.arePayloadsStoredInDomibusDatabase()) {
            LOG.error("SplitAndJoin feature needs payload storage on the file system");
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0002)
                    .message("SplitAndJoin feature needs payload storage on the file system")
                    .refToMessageId(userMessage.getMessageId())
                    .mshRole(MSHRole.SENDING)
                    .build();
        }
    }

    protected MessageSubmitResult createMessageSubmitResult(MessageStatus messageStatus, String as4MessageId, Long messageEntityId, List<PartInfo> payloads) {
        MessageSubmitResult result = new MessageSubmitResult();
        result.setMessageStatus(eu.domibus.common.MessageStatus.valueOf(messageStatus.name()));
        result.setAs4MessageId(as4MessageId);
        result.setMessageEntityId(messageEntityId);
        final ArrayList<PayloadSubmitResult> payloadSubmitResults = new ArrayList<>();
        result.setPayloadSubmitResults(payloadSubmitResults);
        if (CollectionUtils.isNotEmpty(payloads)) {
            for (PartInfo payload : payloads) {
                final PayloadSubmitResult payloadSubmitResult = new PayloadSubmitResult();
                payloadSubmitResult.setPayloadEntityId(payload.getEntityId());
                payloadSubmitResult.setContentId(payload.getHref());
                payloadSubmitResults.add(payloadSubmitResult);
            }
        }
        return result;
    }

    @MDCKey(value = {DomibusLogger.MDC_MESSAGE_ID, DomibusLogger.MDC_MESSAGE_ROLE, DomibusLogger.MDC_MESSAGE_ENTITY_ID}, cleanOnStart = true)
    @Timer(clazz = MessageSubmitterImpl.class, value = "submit")
    @Counter(clazz = MessageSubmitterImpl.class, value = "submit")
    public String submit(final Submission submission, final String backendName) throws MessagingProcessingException {
        final MessageSubmitResult messageSubmitResult = submitMessage(submission, backendName);
        return messageSubmitResult.getAs4MessageId();
    }

    private void logDiagnosticsData(Submission submission) {
        if (BooleanUtils.isNotTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_MESSAGE_SUBMISSION_DIAGNOSTICS_ENABLED))) {
            return;
        }
        try {
            LOG.warn("Submission not accepted [{}]:\n", submission.format());
        } catch (Exception ex) {
            LOG.error("Error logging diagnostics data", ex);
        }
    }

    @Transactional
    @MDCKey({DomibusLogger.MDC_MESSAGE_ID, DomibusLogger.MDC_MESSAGE_ROLE, DomibusLogger.MDC_MESSAGE_ENTITY_ID})
    public String submitMessageFragment(UserMessage userMessage, MessageFragmentEntity messageFragmentEntity, PartInfo partInfo, String backendName) throws MessagingProcessingException {
        if (userMessage == null) {
            LOG.warn(USER_MESSAGE_IS_NULL);
            throw new MessageNotFoundException(USER_MESSAGE_IS_NULL);
        }

        String messageId = userMessage.getMessageId();

        if (StringUtils.isEmpty(messageId)) {
            throw new MessagingProcessingException("Message fragment id is empty");
        }

        LOG.putMDC(DomibusLogger.MDC_MESSAGE_ID, messageId);
        LOG.debug("Preparing to submit message fragment");
        LOG.putMDC(DomibusLogger.MDC_MESSAGE_ROLE, MSHRole.SENDING.name());

        try {
            // handle if the messageId is unique.
            backendMessageValidator.validateMessageIsUnique(messageId, userMessage.getMshRole().getRole());

            eu.domibus.api.model.ProcessingType processingType = eu.domibus.api.model.ProcessingType.PUSH; // FIXME: split and join with pull - EDELIVERY-4092

            MessageExchangeConfiguration exchangeConfig = pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, processingType);

            List<PartInfo> partInfos = new ArrayList<>();
            partInfos.add(partInfo);

            messageValidations(userMessage, partInfos, exchangeConfig, backendName);

//            Party to = pModeProvider.getPartyByName(exchangeConfig.getReceiverParty());
            LegConfiguration legConfiguration = pModeProvider.getLegConfigurationByName(exchangeConfig.getLeg());
//            if (userMessage.getMpc() == null) {
//                fillMpc(userMessage, legConfiguration, to);
            fillMpcIfNull(userMessage, legConfiguration);
//            }
            saveMessageFragment(userMessage, messageFragmentEntity, backendName, messageId, partInfos, legConfiguration);
            MessageStatusEntity messageStatus = messageExchangeService.getMessageStatusForProcessingType(processingType);
            final UserMessageLog userMessageLog = userMessageLogService.save(
                    legConfiguration,
                    userMessage,
                    messageStatus.getMessageStatus().toString(),
                    pModeDefaultService.getNotificationStatus(legConfiguration).toString(),
                    MSHRole.SENDING.toString(),
                    processingType,
                    messageSubmitterHelper.getMaxAttempts(legConfiguration),
                    backendName,
                    null);// DynamicDiscoveryValueSource is null for message fragments
            messageSubmitterHelper.prepareForPushOrPull(userMessage, userMessageLog, legConfiguration, messageStatus.getMessageStatus());

            LOG.info("Message fragment submitted");
            return messageId;

        } catch (EbMS3Exception ebms3Ex) {
            LOG.error(ERROR_SUBMITTING_THE_MESSAGE_STR + messageId + TO_STR + backendName + "]", ebms3Ex);
            errorLogService.createErrorLog(ebms3Ex, MSHRole.SENDING, userMessage);
            throw MessagingExceptionFactory.transform(ebms3Ex);
        } catch (PModeException p) {
            LOG.error(ERROR_SUBMITTING_THE_MESSAGE_STR + messageId + TO_STR + backendName + "]" + p.getMessage());
            errorLogService.createErrorLog(messageId, ErrorCode.EBMS_0010, p.getMessage(), MSHRole.SENDING, userMessage);
            throw new PModeMismatchException(p.getMessage(), p);
        }
    }

    private void saveMessageFragment(UserMessage userMessage, MessageFragmentEntity messageFragmentEntity, String backendName, String messageId, List<PartInfo> partInfos, LegConfiguration legConfiguration) throws EbMS3Exception {
        try {
            messagingService.storeMessagePayloads(userMessage, partInfos, MSHRole.SENDING, legConfiguration, backendName);
            messagingService.saveUserMessageAndPayloads(userMessage, partInfos);
            messageFragmentEntity.setUserMessage(userMessage);
            messageFragmentDao.create(messageFragmentEntity);
        } catch (CompressionException exc) {
            LOG.businessError(DomibusMessageCode.BUS_MESSAGE_PAYLOAD_COMPRESSION_FAILURE, messageId);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message(exc.getMessage())
                    .refToMessageId(messageId)
                    .cause(exc)
                    .mshRole(MSHRole.SENDING)
                    .build();
        }
    }

    private void saveSplitAndJoinMessage(String backendName,
                                         String messageId,
                                         UserMessage userMessage,
                                         List<PartInfo> partInfos,
                                         MessageStatus messageStatus,
                                         eu.domibus.api.model.ProcessingType processingType,
                                         LegConfiguration legConfiguration) throws EbMS3Exception {
        try {
            //we save first the UserMessage and the payloads; the payloads are saved on disk asynchronously in a different thread
            //we update the PartInfo size and encryption fields after the payloads are saved on disk
            messageSubmitterHelper.persistSentMessage(userMessage, messageStatus, partInfos, processingType, legConfiguration, backendName, null);
            messagingService.storeMessagePayloads(userMessage, partInfos, MSHRole.SENDING, legConfiguration, backendName);
        } catch (CompressionException exc) {
            LOG.businessError(DomibusMessageCode.BUS_MESSAGE_PAYLOAD_COMPRESSION_FAILURE, messageId);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0303)
                    .message(exc.getMessage())
                    .refToMessageId(messageId)
                    .cause(exc)
                    .mshRole(MSHRole.SENDING)
                    .build();
        } catch (InvalidPayloadSizeException e) {
            final DomibusPayloadManagerSpi domibusPayloadManagerSpiForCurrentDomain = domibusPayloadManagerSpiProvider.getDomibusPayloadManagerSpiForCurrentDomain();

            if (!domibusPayloadManagerSpiForCurrentDomain.arePayloadsStoredInDomibusDatabase() && !e.isPayloadSavedAsync()) {
                //in case of Split&Join async payloads saving - PartInfo.getFileName will not point
                //to internal storage folder so we will not delete them
                partInfoService.clearFileSystemPayloadsPartInfo(partInfos);
            }
            LOG.businessError(DomibusMessageCode.BUS_PAYLOAD_INVALID_SIZE, legConfiguration.getPayloadProfile().getMaxSize(), legConfiguration.getPayloadProfile().getName());
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message(e.getMessage())
                    .refToMessageId(messageId)
                    .cause(e)
                    .mshRole(MSHRole.SENDING)
                    .build();
        }
    }

    private void saveMessage(String backendName,
                             String messageId,
                             UserMessage userMessage,
                             List<PartInfo> partInfos,
                             MessageStatus messageStatus,
                             eu.domibus.api.model.ProcessingType processingType,
                             LegConfiguration legConfiguration,
                             DynamicDiscoveryValueSource dynamicDiscoveryValueSource) throws EbMS3Exception {
        try {
            //we save first the payloads so that the payload size and the encryption fields are set before saving
            messagingService.storeMessagePayloads(userMessage, partInfos, MSHRole.SENDING, legConfiguration, backendName);
            messageSubmitterHelper.persistSentMessage(userMessage, messageStatus, partInfos, processingType, legConfiguration, backendName, dynamicDiscoveryValueSource);
        } catch (CompressionException exc) {
            LOG.businessError(DomibusMessageCode.BUS_MESSAGE_PAYLOAD_COMPRESSION_FAILURE, messageId);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0303)
                    .message(exc.getMessage())
                    .refToMessageId(messageId)
                    .cause(exc)
                    .mshRole(MSHRole.SENDING)
                    .build();
        } catch (InvalidPayloadSizeException e) {
            final DomibusPayloadManagerSpi domibusPayloadManagerSpiForCurrentDomain = domibusPayloadManagerSpiProvider.getDomibusPayloadManagerSpiForCurrentDomain();

            if (!domibusPayloadManagerSpiForCurrentDomain.arePayloadsStoredInDomibusDatabase() && !e.isPayloadSavedAsync()) {
                //in case of Split&Join async payloads saving - PartInfo.getFileName will not point
                //to internal storage folder so we will not delete them
                partInfoService.clearFileSystemPayloadsPartInfo(partInfos);
            }
            LOG.businessError(DomibusMessageCode.BUS_PAYLOAD_INVALID_SIZE, legConfiguration.getPayloadProfile().getMaxSize(), legConfiguration.getPayloadProfile().getName());
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message(e.getMessage())
                    .refToMessageId(messageId)
                    .cause(e)
                    .mshRole(MSHRole.SENDING)
                    .build();
        } catch (DataIntegrityViolationException e) {
            LOG.error("Could not persist message [{}]", messageId, e);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0004)
                    .message("Could not persist message [" + messageId + "]. It could be that you are submitting a message with an id which already exists.")
                    .refToMessageId(messageId)
                    .cause(e)
                    .mshRole(MSHRole.SENDING)
                    .build();
        }
    }

    private void populateMessageIdIfNotPresent(UserMessage userMessage) {
        if (userMessage == null) {
            return;
        }
        if (isBlank(userMessage.getMessageId())) {
            userMessage.setMessageId(messageIdGenerator.generateMessageId());
            LOG.debug("Generated MessageId: [{}]", userMessage.getMessageId());
        }
    }

    protected void messageValidations(UserMessage userMessage, List<PartInfo> partInfos, MessageExchangeConfiguration exchangeConfig, String backendName) throws EbMS3Exception, MessagingProcessingException {
        try {
            // why taking them from pMode and not from userMessage?
//            Party from = pModeProvider.getPartyByName(exchangeConfig.getSenderParty());
//            Party to = pModeProvider.getPartyByName(exchangeConfig.getReceiverParty());
//            backendMessageValidator.validateParties(from, to);
//            Party gatewayParty = pModeProvider.getGatewayParty();

//            backendMessageValidator.validateSenderParty(gatewayParty, from);
//            backendMessageValidator.validateReceiverParty(gatewayParty, to);
//
//            backendMessageValidator.validatePayloads(partInfos);

            backendMessageValidator.validateMessageFromSubmission(userMessage, partInfos);
        } catch (IllegalArgumentException runTimeEx) {
            LOG.error(ERROR_SUBMITTING_THE_MESSAGE_STR + userMessage.getMessageId() + TO_STR + backendName + "]", runTimeEx);
            throw MessagingExceptionFactory.transform(runTimeEx, ErrorCode.EBMS_0003);
        }
    }

    private void fillDefaultMpcIfApplicable(UserMessage userMessage) {
        // we need to call this before calling findUserMessageExchangeContext because the mpc is used there
        boolean defaultMpcFromLegEnabled = domibusPropertyProvider.getBooleanProperty(DOMIBUS_PMODE_LEGCONFIGURATION_MPC_ENABLED);
        // when the mpc is missing, use Ebms3Constants.DEFAULT_MPC unless Domibus is configured to extract the mpc value from the matching leg configuration
        if (userMessage.getMpc() == null && !defaultMpcFromLegEnabled) {
            userMessage.setMpc(mpcDictionaryService.findOrCreateMpc(Ebms3Constants.DEFAULT_MPC));
        }
    }

    //    private void fillMpc(UserMessage userMessage, LegConfiguration legConfiguration, Party to) {
    private void fillMpcIfNull(UserMessage userMessage, LegConfiguration legConfiguration) {
        if (userMessage.getMpc() != null) {
            LOG.debug("MPC already set on UserMessage, not overwriting it");
            return;
        }

        // use mpc from leg, if possible; use default mpc in other cases
        Mpc legMpc = legConfiguration.getDefaultMpc();
        String mpc = legMpc != null ? legMpc.getQualifiedName() : Ebms3Constants.DEFAULT_MPC;
        MpcEntity mpcEntity = mpcDictionaryService.findOrCreateMpc(mpc);

//        String mpc = Ebms3Constants.DEFAULT_MPC;
//        if (legConfiguration.getDefaultMpc() != null) {
//            mpc = legConfiguration.getDefaultMpc().getQualifiedName();
//        }
        // looks like this does nothing since getPartyMpcMap is always empty
//        final Map<Party, Mpc> mpcMap = legConfiguration.getPartyMpcMap();
//        if (mpcMap != null && mpcMap.containsKey(to)) {
//            mpc = mpcMap.get(to).getQualifiedName();
//        }
//        MpcEntity mpcEntity = mpcDictionaryService.findOrCreateMpc(StringUtils.isBlank(mpc) ? Ebms3Constants.DEFAULT_MPC : mpc);

        userMessage.setMpc(mpcEntity);
    }

}
