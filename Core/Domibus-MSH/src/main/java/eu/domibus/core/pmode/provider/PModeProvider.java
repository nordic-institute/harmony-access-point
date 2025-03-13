package eu.domibus.core.pmode.provider;

import eu.domibus.api.cache.CacheConstants;
import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.ebms3.Ebms3Constants;
import eu.domibus.api.ebms3.MessageExchangePattern;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.model.*;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pmode.PModeArchiveInfo;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.util.xml.UnmarshallerResult;
import eu.domibus.api.util.xml.XMLUtil;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.Process;
import eu.domibus.common.model.configuration.*;
import eu.domibus.common.model.parties.DynamicParty;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.pull.MpcService;
import eu.domibus.core.pmode.ConfigurationDAO;
import eu.domibus.core.pmode.ConfigurationRawDAO;
import eu.domibus.core.pmode.validation.PModeValidationHelper;
import eu.domibus.core.pmode.validation.PModeValidationService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.logging.MDCKey;
import eu.domibus.messaging.XmlProcessingException;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.xml.sax.SAXException;

import javax.xml.bind.JAXBContext;
import javax.xml.bind.JAXBException;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLStreamException;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.*;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.apache.commons.lang3.StringUtils.*;

/**
 * @author Christian Koch, Stefan Mueller
 */
public abstract class PModeProvider {
    public static final String SCHEMAS_DIR = "schemas/";
    public static final String DOMIBUS_PMODE_XSD = "domibus-pmode.xsd";
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PModeProvider.class);

    @Autowired
    protected ConfigurationDAO configurationDAO;

    @Autowired
    protected ConfigurationRawDAO configurationRawDAO;

    @Autowired
    protected SignalService signalService;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    XMLUtil xmlUtil;

    @Autowired
    PModeValidationService pModeValidationService;

    @Autowired
    @Qualifier("jaxbContextConfig")
    private JAXBContext jaxbContext;

    @Autowired
    private MpcService mpcService;

    @Autowired
    private DomibusLocalCacheService domibusLocalCacheService;

    @Autowired
    protected DomainContextProvider domainProvider;

    @Autowired
    PModeValidationHelper pModeValidationHelper;

    protected abstract void init();

    public abstract void refresh();

    public abstract boolean isConfigurationLoaded();

    public abstract boolean hasLegWithSplittingConfiguration();

    @Transactional(readOnly = true)
    public byte[] getPModeFile(long id) {
        final ConfigurationRaw rawConfiguration = getRawConfiguration(id);
        if (rawConfiguration == null) {
            throw new PModeException(DomibusCoreErrorCode.DOM_009, "PMode [" + id + "] does not exist");
        }
        return getRawConfigurationBytes(rawConfiguration);
    }

    private byte[] getRawConfigurationBytes(ConfigurationRaw rawConfiguration) {
        if (rawConfiguration != null) {
            return rawConfiguration.getXml();
        }
        return new byte[0];
    }

    @Transactional
    public ConfigurationRaw getRawConfiguration(long id) {
        return this.configurationRawDAO.getConfigurationRaw(id);
    }

    @Transactional
    public PModeArchiveInfo getCurrentPmode() {
        final ConfigurationRaw currentRawConfiguration = this.configurationRawDAO.getCurrentRawConfiguration();
        if (currentRawConfiguration != null) {
            return new PModeArchiveInfo(
                    currentRawConfiguration.getEntityId(),
                    currentRawConfiguration.getConfigurationDate(),
                    "",
                    currentRawConfiguration.getDescription());
        }
        return null;
    }

    /**
     * Read latest configuration from PMode.
     * This deserializes again the xml, instead of using the initialized (and cached) pmode,
     * so it should be used with caution.
     *
     * @return Configuration object
     */
    @Transactional
    public Configuration getCurrentConfiguration() throws PModeException {
        final PModeArchiveInfo pModeArchiveInfo = getCurrentPmode();
        if (pModeArchiveInfo == null) {
            throw new PModeException(DomibusCoreErrorCode.DOM_001, "Could not find pMode");
        }
        ConfigurationRaw rawConfiguration = getRawConfiguration(pModeArchiveInfo.getId());
        if (rawConfiguration == null) {
            throw new PModeException(DomibusCoreErrorCode.DOM_001, "Could not find the current raw configuration with id " + pModeArchiveInfo.getId());
        }
        try {
            return getPModeConfiguration(rawConfiguration.getXml());
        } catch (XmlProcessingException e) {
            throw pModeValidationHelper.getPModeValidationException(e, "Error parsing PMode due to: ");
        }
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void removePMode(long id) {
        LOG.debug("Removing PMode with id: [{}]", id);
        configurationRawDAO.deleteById(id);
    }

    @Transactional(readOnly = true)
    public List<PModeArchiveInfo> getRawConfigurationList() {
        return this.configurationRawDAO.getDetailedConfigurationRaw();
    }

    protected UnmarshallerResult parsePMode(byte[] bytes) throws XmlProcessingException {
        UnmarshallerResult result = unmarshall(bytes, true);

        if (!result.isValid()) {
            String errorMessage = "The PMode file is not XSD compliant. Please correct the issues: [" + result.getErrorMessage() + "]";
            XmlProcessingException xmlProcessingException = new XmlProcessingException(errorMessage);
            xmlProcessingException.addErrors(result.getErrors());
            throw xmlProcessingException;
        }

        return unmarshall(bytes, false);
    }

    public Configuration getPModeConfiguration(byte[] bytes) throws XmlProcessingException {
        final UnmarshallerResult unmarshallerResult = parsePMode(bytes);
        return unmarshallerResult.getResult();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_AP_ADMIN')")
    public List<ValidationIssue> updatePModes(byte[] bytes, String description) throws XmlProcessingException, PModeException {
        LOG.debug("Updating the PMode");
        description = validateDescriptionSize(description);

        final UnmarshallerResult unmarshalledConfiguration = parsePMode(bytes);

        List<ValidationIssue> issues = new ArrayList<>();

        Configuration configuration = unmarshalledConfiguration.getResult();

        issues.addAll(pModeValidationService.validate(configuration));


        // retrieve preexisting dynamic parties before update
        List<DynamicParty> dynamicParties = onBeforePModeUpdate();

        try {
            configurationDAO.updateConfiguration(configuration);
        } catch (Exception ex) {
            throw new PModeException(DomibusCoreErrorCode.DOM_001, "Could not update pMode", ex);
        }

        //save the raw configuration
        final ConfigurationRaw configurationRaw = new ConfigurationRaw();
        configurationRaw.setConfigurationDate(Calendar.getInstance().getTime());
        configurationRaw.setXml(bytes);
        configurationRaw.setDescription(description);
        configurationRawDAO.create(configurationRaw);

        // everything must be flushed before the next refresh
        configurationDAO.flush();

        LOG.info("PMode Configuration successfully updated");

        domibusLocalCacheService.clearCache(CacheConstants.DICTIONARY_QUERIES);

        this.refresh();

        // let dynamic disc provider handle parties
        onAfterPModeUpdate(dynamicParties);

        // Sends a message into the topic queue in order to refresh all the singleton instances of the PModeProvider.
        signalService.signalPModeUpdate();

        return issues;
    }

    protected void onAfterPModeUpdate(final List<DynamicParty> data) {
    }

    protected List<DynamicParty> onBeforePModeUpdate() {
        return null;
    }

    private String validateDescriptionSize(final String description) {
        if (isNotEmpty(description) && description.length() > 255) {
            return description.substring(0, 254);
        }
        return description;
    }

    protected UnmarshallerResult unmarshall(byte[] bytes, boolean ignoreWhitespaces) throws XmlProcessingException {
        Configuration configuration;
        UnmarshallerResult unmarshallerResult;

        InputStream xsdStream = getClass().getClassLoader().getResourceAsStream(SCHEMAS_DIR + DOMIBUS_PMODE_XSD);
        ByteArrayInputStream xmlStream = new ByteArrayInputStream(bytes);

        try {
            unmarshallerResult = xmlUtil.unmarshal(ignoreWhitespaces, jaxbContext, xmlStream, xsdStream);
            configuration = unmarshallerResult.getResult();
        } catch (JAXBException | SAXException | ParserConfigurationException | XMLStreamException |
                 NumberFormatException e) {
            LOG.error("Error unmarshalling the PMode", e);
            throw new XmlProcessingException("Error unmarshalling the PMode: " + e.getMessage(), e);
        }
        if (configuration == null) {
            throw new XmlProcessingException("Error unmarshalling the PMode: could not process the PMode file");
        }
        return unmarshallerResult;
    }

    public byte[] serializePModeConfiguration(Configuration configuration) throws XmlProcessingException {

        InputStream xsdStream = getClass().getClassLoader().getResourceAsStream(SCHEMAS_DIR + DOMIBUS_PMODE_XSD);

        byte[] serializedPMode;
        try {
            serializedPMode = xmlUtil.marshal(jaxbContext, configuration, xsdStream);
        } catch (JAXBException | SAXException | ParserConfigurationException | XMLStreamException e) {
            LOG.error("Error marshalling the PMode", e);
            throw new XmlProcessingException("Error marshalling the PMode: " + e.getMessage(), e);
        }
        return serializedPMode;
    }

    public abstract MessageExchangeConfiguration findUserMessageExchangeContext(final UserMessage userMessage, final MSHRole mshRole, final boolean isPull, ProcessingType processingType) throws EbMS3Exception;

    /**
     * When mshRole = SENDING, the security profile is null because we don't know yet the legConfiguration
     * When mshRole = RECEIVING, the security profile is provided. The security profile is determined from the WS-Security header from the incoming SoapMessage
     */
    @MDCKey({DomibusLogger.MDC_MESSAGE_ID, DomibusLogger.MDC_MESSAGE_ENTITY_ID, DomibusLogger.MDC_FROM, DomibusLogger.MDC_TO, DomibusLogger.MDC_SERVICE, DomibusLogger.MDC_ACTION})
    public MessageExchangeConfiguration findUserMessageExchangeContext(final UserMessage userMessage,
                                                                       SecurityProfile securityProfile,
                                                                       final MSHRole mshRole,
                                                                       final boolean isPull,
                                                                       ProcessingType processingType,
                                                                       boolean beforeDynamicDiscovery) throws EbMS3Exception {
        final String agreementName;
        final String service;
        final String action;
        final String leg;
        String mpcValue;
        String senderParty;
        String receiverParty;

        setMDCContext(userMessage);
        final String messageId = userMessage.getMessageId();
        LOG.debug("Finding the UserMessage exchange context for user message id [{}], mshRole [{}], isPull [{}], processingType [{}]", messageId, mshRole, isPull, processingType);

        try {
            agreementName = userMessage.getAgreementRef() == null ? null : findAgreementName(userMessage.getAgreementRef().getValue(), userMessage.getAgreementRef().getType());
            if (isNotEmpty(agreementName)) {
                LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_AGREEMENT_FOUND, agreementName, userMessage.getAgreementRef());
            }
            senderParty = findSenderParty(userMessage);
            receiverParty = findReceiverParty(userMessage, isPull, senderParty, beforeDynamicDiscovery);
            final Role senderRole = findSenderRole(userMessage);
            final Role receiverRole = findReceiverRole(userMessage);

            LOG.debug("Found SenderParty as [{}], senderRole as [{}] and  Receiver Party as [{}], receiverRole as [{}]", senderParty, senderRole, receiverParty, receiverRole);

            service = findServiceName(userMessage.getService());
            LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_SERVICE_FOUND, service, userMessage.getService());
            action = findActionName(userMessage.getActionValue());
            LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_ACTION_FOUND, action, userMessage.getActionValue());

            if (processingType == null) {
                processingType = isPull ? ProcessingType.PULL : ProcessingType.PUSH;
                LOG.warn("ProcessingType not defined, we'll use [{}]", processingType, new Exception("Dummy exception to log the stack trace"));
            }

            // for PUSH: the sender initiates the exchange, and the receiver responds
            // for PULL: the receiver initiates the exchange, and the sender responds
            Role initiatorRole = processingType == ProcessingType.PUSH ? senderRole : receiverRole;
            Role responderRole = processingType == ProcessingType.PUSH ? receiverRole : senderRole;
            String initiatorParty = processingType == ProcessingType.PUSH ? senderParty : receiverParty;
            String responderParty = processingType == ProcessingType.PUSH ? receiverParty : senderParty;
            LOG.info("Found roles initiatorRole=[{}], responderRole=[{}]", initiatorRole, responderRole);

            mpcValue = userMessage.getMpcValue();
            if (processingType == ProcessingType.PULL) { // TODO: add tests for this change - refactor EDELIVERY-12876
                if (isNotBlank(userMessage.getMpcValue())) {
                    Mpc mpc = findMpcWithSplit(userMessage.getMpcValue());
                    mpcValue = mpc.getQualifiedName();
                }
                LOG.debug("PULL mpc [{}] ", mpcValue);
                leg = findPullLegName(agreementName, senderParty, receiverParty, service, action, mpcValue, initiatorRole, responderRole, securityProfile);
            } else {
                LOG.debug("UserMessage mpc [{}] ", mpcValue);
                leg = findLegName(mshRole, agreementName, senderParty, receiverParty, service, action, initiatorRole, responderRole, processingType, mpcValue, securityProfile);
            }
            LOG.businessInfo(DomibusMessageCode.BUS_LEG_NAME_FOUND, leg, agreementName, senderParty, receiverParty, service, action, mpcValue);

            if ((equalsIgnoreCase(action, Ebms3Constants.TEST_ACTION) && !equalsIgnoreCase(service, Ebms3Constants.TEST_SERVICE))) {
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message("ebMS3 Test Service: " + Ebms3Constants.TEST_SERVICE + " and ebMS3 Test Action: " + Ebms3Constants.TEST_ACTION + " can only be used together [CORE]")
                        .refToMessageId(messageId)
                        .build();
            }

            MessageExchangeConfiguration messageExchangeConfiguration = new MessageExchangeConfiguration(agreementName, senderParty, receiverParty, service, action, leg, mpcValue);
            LOG.debug("Found pmodeKey [{}] for message [{}]", messageExchangeConfiguration.getPmodeKey(), userMessage);
            return messageExchangeConfiguration;
        } catch (EbMS3Exception e) {
            e.setRefToMessageId(messageId);
            e.setMshRole(mshRole);
            logDiagnosticsData(userMessage, mshRole);
            throw e;
        } catch (IllegalStateException ise) {
            // It can happen if DB is clean and no pmodes are configured yet!
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("PMode could not be found. Are PModes configured in the database?")
                    .refToMessageId(messageId)
                    .cause(ise)
                    .build();
        }
    }

    protected boolean isPullContext(final boolean isPull, ProcessingType processingType, String mpc) {
        if ((processingType == ProcessingType.PULL) ||
                isPull ||
                mpcService.forcePullOnMpc(mpc)) {
            LOG.debug("Pull context true");
            return true;
        }
        return false;
    }

    public String findSenderParty(UserMessage userMessage) throws EbMS3Exception {
        return findParty(userMessage, true);
    }

    public String findReceiverParty(UserMessage userMessage) throws EbMS3Exception {
        return findParty(userMessage, false);
    }

    private String findReceiverPartySafely(UserMessage userMessage) throws EbMS3Exception {
        try {
            if (userMessage.getPartyInfo().getTo() != null) {
                return findReceiverParty(userMessage);
            }
        } catch (EbMS3Exception e) {
            LOG.debug("Error finding receiver party", e);
        }
        return null;
    }

    protected String findParty(UserMessage userMessage, boolean isSenderParty) throws EbMS3Exception {
        String partyIdPath;
        String partyRole;
        DomibusMessageCode messageCode;
        String errorMessage;
        PartyId partyId;

        if (isSenderParty) {
            partyIdPath = "PartyInfo/From/PartyId";
            partyRole = "Sender";
            messageCode = DomibusMessageCode.BUS_SENDER_PARTY_ID_FOUND;
            errorMessage = "Mandatory field From PartyId is not provided.";
            partyId = userMessage.getPartyInfo().getFrom().getFromPartyId();
        } else {
            partyIdPath = "PartyInfo/To/PartyId";
            partyRole = "Receiver";
            messageCode = DomibusMessageCode.BUS_RECEIVER_PARTY_ID_FOUND;
            errorMessage = "Mandatory field To PartyId is not provided.";
            partyId = userMessage.getPartyInfo().getTo().getToPartyId();
        }
        if (partyId == null) {
            LOG.businessError(DomibusMessageCode.MANDATORY_MESSAGE_HEADER_METADATA_MISSING, partyIdPath);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message(errorMessage)
                    .build();
        }
        String party;
        try {
            party = findPartyName(partyId);
            LOG.businessInfo(messageCode, party, partyId);
        } catch (EbMS3Exception exc) {
            LOG.businessError(messageCode, partyId);
            exc.setErrorDetail(partyRole + " party could not be found for the value  " + partyId);
            throw exc;
        }
        return party;
    }

    protected Role findSenderRole(UserMessage userMessage) throws EbMS3Exception {
        String senderRole = userMessage.getPartyInfo().getFrom() == null ? null : userMessage.getPartyInfo().getFrom().getRoleValue();
        if (isBlank(senderRole)) {
            LOG.businessError(DomibusMessageCode.MANDATORY_MESSAGE_HEADER_METADATA_MISSING, "From/Role");
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message("Mandatory field Sender Role is not provided.")
                    .build();
        }
        return getBusinessProcessRole(senderRole);
    }

    protected String findReceiverParty(UserMessage userMessage, boolean isPull, String senderParty, boolean beforeDynamicDiscovery) throws EbMS3Exception {
        String receiverParty = StringUtils.EMPTY;
        final PartyId toPartyId = userMessage.getPartyInfo().getTo().getToPartyId();
        if (toPartyId == null) {
            if (!beforeDynamicDiscovery) {
                LOG.businessError(DomibusMessageCode.MANDATORY_MESSAGE_HEADER_METADATA_MISSING, "PartyInfo/To/PartyId");
            }
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message("Mandatory field To PartyId is not provided.")
                    .build();
        }
        try {
            receiverParty = findPartyName(toPartyId);
            LOG.businessInfo(DomibusMessageCode.BUS_RECEIVER_PARTY_ID_FOUND, receiverParty, toPartyId);
        } catch (EbMS3Exception exc) {
            if (isPull && mpcService.forcePullOnMpc(userMessage)) {
                LOG.info("Receiver party not found in pMode, extract from MPC");
                receiverParty = mpcService.extractInitiator(userMessage.getMpcValue());
                exc.setErrorDetail("Receiver Party extracted from MPC is " + receiverParty + ", and SenderParty is " + senderParty);
            } else {
                LOG.businessError(DomibusMessageCode.BUS_RECEIVER_PARTY_ID_NOT_FOUND, toPartyId);
                exc.setErrorDetail((receiverParty.isEmpty()) ? "Receiver party could not be found for the value " + toPartyId : "Receiver Party in Pmode is " + receiverParty + ", and SenderParty is " + senderParty);
                throw exc;
            }
        }
        return receiverParty;
    }

    protected Role findReceiverRole(UserMessage userMessage) throws EbMS3Exception {
        String receiverRole = userMessage.getPartyInfo().getTo() == null ? null : userMessage.getPartyInfo().getTo().getRoleValue();
        if (isBlank(receiverRole)) {
            LOG.businessError(DomibusMessageCode.MANDATORY_MESSAGE_HEADER_METADATA_MISSING, "To Role");
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message("Mandatory field Receiver Role is not provided.")
                    .build();
        }
        return getBusinessProcessRole(receiverRole);
    }

    private Role findReceiverRoleSafely(UserMessage userMessage) {
        try {
            return findReceiverRole(userMessage);
        } catch (EbMS3Exception e) {
            LOG.debug("Error finding receiver role", e);
        }
        return null;
    }

    @MDCKey({DomibusLogger.MDC_MESSAGE_ID, DomibusLogger.MDC_MESSAGE_ROLE, DomibusLogger.MDC_MESSAGE_ENTITY_ID})
    public MessageExchangeConfiguration findUserMessageExchangeContext(final UserMessage userMessage, final MSHRole mshRole) throws EbMS3Exception {
        return findUserMessageExchangeContext(userMessage, mshRole, false /* isPull */);
    }

    @MDCKey({DomibusLogger.MDC_MESSAGE_ID, DomibusLogger.MDC_MESSAGE_ROLE, DomibusLogger.MDC_MESSAGE_ENTITY_ID})
    public MessageExchangeConfiguration findUserMessageExchangeContext(final UserMessage userMessage, final SecurityProfile securityProfile, final MSHRole mshRole, boolean isPull) throws EbMS3Exception {
        return findUserMessageExchangeContext(userMessage, securityProfile, mshRole, isPull, null /* processingType */, false);
    }

    @MDCKey({DomibusLogger.MDC_MESSAGE_ID, DomibusLogger.MDC_MESSAGE_ROLE, DomibusLogger.MDC_MESSAGE_ENTITY_ID})
    public MessageExchangeConfiguration findUserMessageExchangeContext(final UserMessage userMessage, final MSHRole mshRole, boolean isPull) throws EbMS3Exception {
        return findUserMessageExchangeContext(userMessage, mshRole, isPull, null /* processingType */);
    }

    /**
     * It will check if the messages are sent to the same Domibus instance
     *
     * @param pmodeKey pmode key
     * @return boolean true if there is the same AP
     */
    public boolean checkSelfSending(String pmodeKey) {
        if (BooleanUtils.isNotTrue(domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_RECEIVER_SELF_SENDING_VALIDATION_ACTIVE))) {
            LOG.debug("Self sending check is deactivated");
            return false;
        }

        final Party receiver = getReceiverParty(pmodeKey);
        final Party sender = getSenderParty(pmodeKey);

        //check endpoint
        return trimToEmpty(receiver.getEndpoint()).equalsIgnoreCase(trimToEmpty(sender.getEndpoint()));
    }

    public abstract List<String> getMpcURIList();

    public abstract Mpc getMpcByName(final String mpcName) throws EbMS3Exception;

    public abstract String findLegName(MSHRole mshRole, String agreementRef, String senderParty, String receiverParty, String service,
                                       String action, Role initiatorRole, Role responderRole, ProcessingType processingType,
                                       String mpc, SecurityProfile securityProfile) throws EbMS3Exception;

    public abstract String findPullLegName(String agreementRef, String senderParty, String receiverParty, String service,
                                           String action, String mpc, Role initiatorRole, Role responderRole, SecurityProfile securityProfile) throws EbMS3Exception;

    public abstract String findActionName(String actionValue) throws EbMS3Exception;

    public abstract Mpc findMpc(final String mpcValue) throws EbMS3Exception;

    public abstract String findServiceName(String service, String serviceType) throws EbMS3Exception;

    public abstract String findPartyName(PartyId partyId) throws EbMS3Exception;

    public abstract String findPartyName(String partyId, String partyIdType) throws EbMS3Exception;

    public abstract String findAgreementName(final String agreementValue, String agreementType) throws EbMS3Exception;

    private String findServiceName(final ServiceEntity service) throws EbMS3Exception {
        if (service == null) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0001)
                    .message("Service is not found in the message")
                    .build();
        }
        String type = service.getType();
        String value = service.getValue();
        return findServiceName(value, type);
    }

    public String findMpcName(String mpcValue) throws EbMS3Exception {
        Mpc mpc = findMpcWithSplit(mpcValue);
        return mpc.getName();
    }

    public Mpc findMpcWithSplit(String mpcValue) throws EbMS3Exception {
        try {
            LOG.debug("Find the mpc based on the mpc value [{}] from pullRequest or submission", mpcValue);
            return findMpc(mpcValue);
        } catch (EbMS3Exception e) {
            LOG.debug("Could not find the mpc [{}], try to split mpc in base mpc and party", mpcValue);
            String separator = isBlank(mpcValue) ? null : domibusPropertyProvider.getProperty(DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR); // eg "EORI"
            if (isEmpty(separator)) {
                throw e;
            }
            // eg "urn:fdc:ec.europa.eu:2019:eu_ics2_c2t/EORI/CBPull@DE6373283"
            if (!separator.startsWith("/")) {
                separator = "/" + separator;
            }
            if (!separator.endsWith("/")) {
                separator = separator + "/";
            }
            int separatorIndex = mpcValue.indexOf(separator);
            if (separatorIndex <= 0) {
                throw e;
            }

            String mpcQualifiedName = mpcValue.substring(0, separatorIndex);
            return findMpc(mpcQualifiedName);
        }
    }

    public abstract Party getGatewayParty();

    public abstract Party getPartyByIdentifier(String partyIdentifier);

    public abstract Party getSenderParty(String pModeKey);

    public abstract Party getReceiverParty(String pModeKey);

    public abstract Party getPartyByName(String partyName);

    public abstract Service getService(String pModeKey);

    public abstract Action getAction(String pModeKey);

    public abstract Agreement getAgreement(String pModeKey);

    /**
     * Retrieves the LegConfiguration for a PModeKey. When in the PMode, multiple Legs that have the same configuration but different Security Profiles
     * are defined it will return
     * the LegConfiguration containing the Security Profile with the highest priority set by the domibus.security.profile.order property
     *
     * @param pModeKey the PModeKey used to identify the process
     * @return the determined Leg configuration
     */
    public abstract LegConfiguration getLegConfiguration(String pModeKey);

    public abstract LegConfiguration getLegConfigurationByLegName(String legName);

    public abstract boolean isMpcExistant(String mpc);

    public abstract int getRetentionDownloadedByMpcName(String mpcName);

    public abstract int getRetentionDownloadedByMpcURI(final String mpcURI);

    public abstract int getRetentionUndownloadedByMpcName(String mpcName);

    public abstract int getRetentionUndownloadedByMpcURI(final String mpcURI);

    public abstract int getRetentionSentByMpcURI(final String mpcURI);

    public abstract int getRetentionSentSuccessByMpcURI(final String mpcURI);

    public abstract int getRetentionSentFailureByMpcURI(final String mpcURI);

    public abstract boolean isDeleteMessageMetadataByMpcURI(final String mpcURI);

    public abstract int getMetadataRetentionOffsetByMpcURI(String mpc);

    public abstract int getRetentionMaxBatchByMpcURI(final String mpcURI, final int defaultValue);

    public abstract Role getBusinessProcessRole(String roleValue) throws EbMS3Exception;

    public String getSenderPartyNameFromPModeKey(final String pModeKey) {
        return pModeKey.split(PModeConstants.PMODEKEY_SEPARATOR)[0];
    }

    public String getReceiverPartyNameFromPModeKey(final String pModeKey) {
        return pModeKey.split(PModeConstants.PMODEKEY_SEPARATOR)[1];
    }

    public String getServiceNameFromPModeKey(final String pModeKey) {
        return pModeKey.split(PModeConstants.PMODEKEY_SEPARATOR)[2];
    }

    public String getActionNameFromPModeKey(final String pModeKey) {
        return pModeKey.split(PModeConstants.PMODEKEY_SEPARATOR)[3];
    }

    public String getAgreementRefNameFromPModeKey(final String pModeKey) {
        return pModeKey.split(PModeConstants.PMODEKEY_SEPARATOR)[4];
    }

    public String getLegConfigurationNameFromPModeKey(final String pModeKey) {
        return pModeKey.split(PModeConstants.PMODEKEY_SEPARATOR)[5];
    }

    public abstract boolean hasInitiatorParty(Process process, String partyName);

    public abstract List<Process> findPullProcessesByMessageContext(final MessageExchangeConfiguration messageExchangeConfiguration);

    public abstract List<Process> findPullProcessesByInitiator(final Party party);

    public abstract List<Process> findPullProcessByMpc(final String mpc);

    public abstract List<Process> findAllProcesses();

    public abstract List<Party> findAllParties();

    public abstract List<String> findPartiesByInitiatorServiceAndAction(String initiatingPartyId, final String service, final String action, final List<MessageExchangePattern> meps);

    public abstract List<String> findPartiesByResponderServiceAndAction(String responderPartyId, final String service, final String action, final List<MessageExchangePattern> meps);

    public abstract String getPartyIdType(String partyIdentifier);

    public abstract String getServiceType(String serviceValue);

    public abstract List<Process> findMatchingProcesses(String initiatorPartyId, String serviceValue);

    public abstract LegConfigurationPerMpc getAllLegConfigurations();

    public abstract int getMaxRetryTimeout();

    public abstract ErrorHandling getDefaultErrorHandling();

    private void logDiagnosticsData(UserMessage userMessage, MSHRole mshRole) {
        if (BooleanUtils.isNotTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_PMODE_DIAGNOSTICS_ENABLED))) {
            return;
        }
        try {
            LOG.warn("UserMessage not matching the PMode for MSHRole [{}]:\n[{}]", mshRole, userMessage.format());
            logCurrentPMode();
        } catch (Exception ex) {
            LOG.error("Error logging diagnostics data", ex);
        }
    }

    public abstract void logCurrentPMode();

    public void addAlreadyPersistedParty(String partyName) {
    }

    public void removePartiesAndPersist(List<String> partyNamesToDelete) {
    }

    public void removeParties(List<String> partyNamesToDelete) {
    }

    protected boolean matchInitiator(final Process process, final String partyName) {
        // if the party is already an initiator in the process, it's a match:
        for (final Party party : CollectionUtils.emptyIfNull(process.getInitiatorParties())) {
            if (equalsIgnoreCase(party.getName(), partyName)) {
                return true;
            }
        }
        // if the initiator is not explicitly present in the process, we still got a match if dynamic initiator is allowed:
        return process.isDynamicInitiator();
    }

    protected boolean matchResponder(final Process process, final String partyName) {
        // if the party is already a responder in the process, it's a match:
        for (final Party party : CollectionUtils.emptyIfNull(process.getResponderParties())) {
            if (equalsIgnoreCase(party.getName(), partyName)) {
                return true;
            }
        }
        // if the responder is not explicitly present in the process, we still got a match if dynamic responder is allowed:
        return process.isDynamicResponder();
    }

    private ProcessingType getProcessingType(Process process) {
        if (equalsIgnoreCase(process.getMepBinding().getValue(), MessageExchangePattern.ONE_WAY_PUSH.getUri())) {
            return ProcessingType.PUSH;
        }
        if (equalsIgnoreCase(process.getMepBinding().getValue(), MessageExchangePattern.ONE_WAY_PULL.getUri())) {
            return ProcessingType.PULL;
        }
        LOG.warn("Could not determine processing type for process [{}] with mep binding [{}]", process.getName(), process.getMepBinding().getValue());

        if (equalsIgnoreCase(process.getMepBinding().getValue(), MessageExchangePattern.TWO_WAY_PUSH_PUSH.getUri())) {
            return ProcessingType.PUSH;
        }
        return null;
    }

    /**
     * This method is only called for submissions
     * when the processing type is not already set in the submission.
     *
     * @param userMessage
     * @return matching processingType
     * @throws EbMS3Exception
     */
    public ProcessingType findProcessingType(UserMessage userMessage) throws EbMS3Exception {
        setMDCContext(userMessage);
        final MSHRole mshRole = userMessage.getMshRole().getRole();
        final String messageId = userMessage.getMessageId();
        LOG.debug("Finding the processing type for submission with message id [{}], mshRole [{}]", messageId, mshRole);

        try {
            // sender party must exist in the pmode
            final String senderParty = findSenderParty(userMessage);
            final Role senderRole = findSenderRole(userMessage);
            // receiver party is optional at this point (either not present in the submission, or not known to the pmode)
            final String receiverParty = findReceiverPartySafely(userMessage);
            final Role receiverRole = findReceiverRoleSafely(userMessage);
            LOG.debug("Found SenderParty as [{}], senderRole as [{}] and  Receiver Party as [{}], receiverRole as [{}]", senderParty, senderRole, receiverParty, receiverRole);

            final String agreementName = userMessage.getAgreementRef() == null ? null : findAgreementName(userMessage.getAgreementRef().getValue(), userMessage.getAgreementRef().getType());
            if (isNotEmpty(agreementName)) {
                LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_AGREEMENT_FOUND, agreementName, userMessage.getAgreementRef());
            }
            final String serviceName = findServiceName(userMessage.getService());
            LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_SERVICE_FOUND, serviceName, userMessage.getService());
            final String actionName = findActionName(userMessage.getActionValue());
            LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_ACTION_FOUND, actionName, userMessage.getActionValue());
            final String mpcName = isBlank(userMessage.getMpcValue()) ? null : findMpcName(userMessage.getMpcValue());

            final List<LegConfiguration> legConfigurations = new ArrayList<>();
            getAllLegConfigurations().values().stream().forEach(legConfigurations::addAll);

            PModeMatchingErrors matchingErrors = new PModeMatchingErrors();
            // keep only the leg configurations that match the service and action (and mpc if provided)
            legConfigurations.removeIf(legConfiguration -> !legMatches(legConfiguration, serviceName, actionName, mpcName, matchingErrors));
            if (legConfigurations.isEmpty()) {
                LOG.businessError(DomibusMessageCode.BUS_LEG_NAME_NOT_FOUND, agreementName, senderParty, receiverParty, serviceName, actionName,
                        matchingErrors.getProcessMismatchErrorDetails(), matchingErrors.getLegConfigurationMismatchErrorDetails());

                String errorDetail = "No matching Legs found. Leg mismatch details:\n" + matchingErrors.getLegConfigurationMismatchErrorDetails();
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message(errorDetail)
                        .build();
            }

            // find processes for these legs
            final Set<Process> processes = findAllProcesses().stream().filter(
                            process -> legConfigurations.stream().anyMatch(legConfiguration -> process.getLegs().contains(legConfiguration)))
                    .collect(Collectors.toSet());

            processes.removeIf(process -> !processMatches(process, senderParty, senderRole, receiverParty, receiverRole, agreementName, matchingErrors));
            if (processes.isEmpty()) {
                LOG.businessError(DomibusMessageCode.BUS_LEG_NAME_NOT_FOUND, agreementName, senderParty, receiverParty, serviceName, actionName,
                        matchingErrors.getProcessMismatchErrorDetails(), matchingErrors.getLegConfigurationMismatchErrorDetails());

                String errorDetail = "None of the Processes matched with message metadata. Process mismatch details:\n" + matchingErrors.getProcessMismatchErrorDetails();
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message(errorDetail)
                        .build();
            }

            final Set<ProcessingType> processingTypes = processes.stream().map(process -> getProcessingType(process))
                    .filter(Objects::nonNull).collect(Collectors.toSet()); // matching processing types (distinct)
            if (processingTypes.size() > 1) {
                String errorDetail = "Multiple Processes with different processing types";
                LOG.businessError(DomibusMessageCode.BUS_LEG_NAME_NOT_FOUND, agreementName, senderParty, receiverParty, serviceName, actionName, null, null);
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message(errorDetail)
                        .build();
            }

            return processingTypes.iterator().next(); // return the only processing type
        } catch (EbMS3Exception e) {
            e.setRefToMessageId(messageId);
            e.setMshRole(mshRole);
            logDiagnosticsData(userMessage, mshRole);
            throw e;
        } catch (IllegalStateException ise) {
            // It can happen if DB is clean and no pmodes are configured yet!
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                    .message("PMode could not be found. Are PModes configured in the database?")
                    .refToMessageId(messageId)
                    .mshRole(mshRole)
                    .cause(ise)
                    .build();
        }
    }

    private boolean isEmptyAgreement(Agreement agreement) {
        return agreement == null || (isBlank(agreement.getValue()) && isBlank(agreement.getType()));
    }

    private boolean processMatches(Process process, String senderParty, Role senderRole, String receiverParty, Role receiverRole, String agreementName, PModeMatchingErrors matchingErrors) {
        ProcessingType processingType = getProcessingType(process);
        if (processingType == null) {
            matchingErrors.addProcessMismatchError(process, "Processing type could not be determined");
            return false; // not a match - the process is neither for PUSH nor for PULL
        }

        String processAgreementName = process.getAgreement() == null ? null : process.getAgreement().getName();
        if ((!isEmptyAgreement(process.getAgreement()) && !equalsIgnoreCase(agreementName, processAgreementName))
                || (isEmptyAgreement(process.getAgreement()) && isNotBlank(agreementName))) {
            matchingErrors.addProcessMismatchError(process, "Process agreement:[" + processAgreementName + "] does not match [" + agreementName + "]");
            return false; // not a match - the process doesn't match the agreement from the message
        }

        // for PUSH: the sender initiates the exchange, and the receiver responds
        // for PULL: the receiver initiates the exchange, and the sender responds
        Role initiatorRole = processingType == ProcessingType.PUSH ? senderRole : receiverRole;
        Role responderRole = processingType == ProcessingType.PUSH ? receiverRole : senderRole;
        String initiatorParty = processingType == ProcessingType.PUSH ? senderParty : receiverParty;
        String responderParty = processingType == ProcessingType.PUSH ? receiverParty : senderParty;

        boolean rolesValidationEnabled = domibusPropertyProvider.getBooleanProperty(DOMIBUS_PARTYINFO_ROLES_VALIDATION_ENABLED);
        if (!rolesValidationEnabled) {
            LOG.trace("Roles validation disabled");
        } else {
            if (initiatorRole != null && !equalsIgnoreCase(initiatorRole.getName(), process.getInitiatorRole().getName())) {
                matchingErrors.addProcessMismatchError(process, "Process initiator role:[" + process.getInitiatorRole().getName() + "] does not match [" + initiatorRole.getName() + "]");
                return false; //  not a match - the process doesn't match the initiator role from the message
            }
            if (responderRole != null && !equalsIgnoreCase(responderRole.getName(), process.getResponderRole().getName())) {
                matchingErrors.addProcessMismatchError(process, "Process responder role:[" + process.getResponderRole().getName() + "] does not match [" + responderRole.getName() + "]");
                return false; // not a match - the process doesn't match the responder role from the message
            }
        }
        if (initiatorParty != null && !matchInitiator(process, initiatorParty)) {
            matchingErrors.addProcessMismatchError(process, "Process does not match initiator party [" + initiatorParty + "]");
            return false; // not a match - the process doesn't contain the initiator party from the message
        }
        if (responderParty != null && !matchResponder(process, responderParty)) {
            matchingErrors.addProcessMismatchError(process, "Process does not match responder party [" + responderParty + "]");
            return false; //  not a match - the process doesn't contain the responder party from the message
        }

        return true; // it's a match
    }

    private boolean legMatches(LegConfiguration legConfiguration, String serviceName, String actionName, String mpcName, PModeMatchingErrors matchingErrors) {
        if (!equalsIgnoreCase(legConfiguration.getService().getName(), serviceName)) {
            matchingErrors.addLegMismatchError(legConfiguration, "Leg service:[" + legConfiguration.getService() + "] does not match [" + serviceName + "]");
            return false; //not a match - the leg doesn't match the service from the message
        }
        if (!equalsIgnoreCase(legConfiguration.getAction().getName(), actionName)) {
            matchingErrors.addLegMismatchError(legConfiguration, "Leg action:[" + legConfiguration.getAction().getName() + "] does not match [" + actionName + "]");
            return false; //not a match - the leg doesn't match the action from the message
        }

        boolean mpcValidationEnabled = domibusPropertyProvider.getBooleanProperty(DOMIBUS_PMODE_LEGCONFIGURATION_MPC_VALIDATION_ENABLED);
        if (!mpcValidationEnabled) {
            LOG.trace("Mpc validation disabled");
        } else {
            if (isBlank(mpcName) && domibusPropertyProvider.getBooleanProperty(DOMIBUS_PMODE_LEGCONFIGURATION_MPC_ENABLED)) {
                LOG.debug("Empty mpc matched for Leg:[{}] due to property [{}] being set to true", legConfiguration.getName(), DOMIBUS_PMODE_LEGCONFIGURATION_MPC_ENABLED);
            } else if (!equalsIgnoreCase(legConfiguration.getDefaultMpc().getName(), mpcName)) {
                matchingErrors.addLegMismatchError(legConfiguration, "Leg mpc:[" + legConfiguration.getDefaultMpc().getName() + "] does not match [" + mpcName + "]");
                return false; //not a match - the leg doesn't match the mpc from the message
            }
        }

        return true;
    }

    private static void setMDCContext(UserMessage userMessage) {
        if (isNotBlank(userMessage.getMessageId())) {
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ID, userMessage.getMessageId());
        }
        if (userMessage.getEntityId() != 0L) {
            LOG.putMDC(DomibusLogger.MDC_MESSAGE_ENTITY_ID, String.valueOf(userMessage.getEntityId()));
        }
        LOG.putMDC(DomibusLogger.MDC_FROM, userMessage.getPartyInfo().getFrom().getFromPartyId().getValue());
        LOG.putMDC(DomibusLogger.MDC_TO, userMessage.getPartyInfo().getToParty());
        LOG.putMDC(DomibusLogger.MDC_SERVICE, userMessage.getService().getValue());
        LOG.putMDC(DomibusLogger.MDC_ACTION, userMessage.getActionValue());
    }
}
