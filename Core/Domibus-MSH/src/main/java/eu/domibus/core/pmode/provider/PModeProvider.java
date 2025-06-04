package eu.domibus.core.pmode.provider;

import eu.domibus.api.cache.CacheConstants;
import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.ebms3.Ebms3Constants;
import eu.domibus.api.ebms3.MessageExchangePattern;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.model.*;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pmode.PModeArchiveInfo;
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
import eu.domibus.core.crypto.SecurityProfileHelper;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.UserMessageDefaultService;
import eu.domibus.core.message.pull.MpcService;
import eu.domibus.core.pmode.ConfigurationDAO;
import eu.domibus.core.pmode.ConfigurationRawDAO;
import eu.domibus.core.pmode.validation.PModeValidationHelper;
import eu.domibus.core.pmode.validation.PModeValidationService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.logging.DomibusMessageCode;
import eu.domibus.messaging.PModeMismatchException;
import eu.domibus.messaging.XmlProcessingException;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.lang.Nullable;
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

    public MessageExchangeConfiguration findUserMessageExchangeContext(final UserMessage userMessage, final MSHRole mshRole, final ProcessingType processingType) throws EbMS3Exception {
        return findUserMessageExchangeContext(userMessage, mshRole, processingType, null /* securityProfile */);
    }

    public MessageExchangeConfiguration findUserMessageExchangeContext(final UserMessage userMessage, final MSHRole mshRole, final ProcessingType processingType, final SecurityProfile securityProfile) throws EbMS3Exception {
        return findUserMessageExchangeContext(userMessage, mshRole, processingType, securityProfile, true /* beforeDynamicDiscovery */);
    }

    /**
     * When mshRole = SENDING, the security profile is null because we don't know yet the legConfiguration
     * When mshRole = RECEIVING, the security profile is provided. The security profile is determined from the WS-Security header from the incoming SoapMessage
     */
//    protected MessageExchangeConfiguration findUserMessageExchangeContext_old(final UserMessage userMessage,
//                                                                          final MSHRole mshRole,
//                                                                          ProcessingType processingType,
//                                                                          SecurityProfile securityProfile,
//                                                                          boolean beforeDynamicDiscovery) throws EbMS3Exception, PModeMismatchException {
//        final String agreementName;
//        final String service;
//        final String action;
//        final String leg;
//        String mpcValue;
//        String senderParty;
//        String receiverParty;
//
//        UserMessageDefaultService.setMDCContext(userMessage);
//        final String messageId = userMessage.getMessageId();
//        LOG.debug("Finding the UserMessage exchange context for user message id [{}], mshRole [{}], processingType [{}], securityProfile [{}]", messageId, mshRole, processingType, securityProfile);
//
//        try {
//            if (processingType == null) { // TODO: this is temporary, there should not be any places left where we don't send the processingType - EDELIVERY-14841
//                processingType = findProcessingType(userMessage);
//                LOG.warn("ProcessingType not defined, we'll use [{}]", processingType, new Exception("Dummy exception to log the stack trace"));
//            }
//
//            agreementName = userMessage.getAgreementRef() == null ? null : findAgreementName(userMessage.getAgreementRef().getValue(), userMessage.getAgreementRef().getType());
//            if (isNotEmpty(agreementName)) {
//                LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_AGREEMENT_FOUND, agreementName, userMessage.getAgreementRef());
//            }
//            senderParty = findSenderParty(userMessage);
//            receiverParty = findReceiverParty(userMessage, processingType, senderParty, beforeDynamicDiscovery);
//            final Role senderRole = findSenderRole(userMessage);
//            final Role receiverRole = findReceiverRole(userMessage);
//
//            LOG.debug("Found SenderParty as [{}], senderRole as [{}] and  Receiver Party as [{}], receiverRole as [{}]", senderParty, senderRole, receiverParty, receiverRole);
//
//            service = findServiceName(userMessage.getService());
//            LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_SERVICE_FOUND, service, userMessage.getService());
//            action = findActionName(userMessage.getActionValue());
//            LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_ACTION_FOUND, action, userMessage.getActionValue());
//
//            mpcValue = userMessage.getMpcValue();
//            if (processingType == ProcessingType.PULL) { // TODO: add tests for this change - refactor EDELIVERY-14841
//                if (isNotBlank(userMessage.getMpcValue())) {
//                    Mpc mpc = findMpcWithSplit(userMessage.getMpcValue());
//                    mpcValue = mpc.getQualifiedName();
//                }
//            }
//            LOG.debug("UserMessage mpc [{}] ", mpcValue);
//
//            leg = findLegName(mshRole, agreementName, senderParty, receiverParty, service, action, senderRole, receiverRole, processingType, mpcValue, securityProfile);
//
//            LOG.businessInfo(DomibusMessageCode.BUS_LEG_NAME_FOUND, leg, agreementName, senderParty, receiverParty, service, action, mpcValue);
//
//            if ((equalsIgnoreCase(action, Ebms3Constants.TEST_ACTION) && !equalsIgnoreCase(service, Ebms3Constants.TEST_SERVICE))) {
//                throw new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0010, "ebMS3 Test Service: " + Ebms3Constants.TEST_SERVICE
//                        + " and ebMS3 Test Action: " + Ebms3Constants.TEST_ACTION + " can only be used together [CORE]");
//
////                throw EbMS3ExceptionBuilder.getInstance()
////                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
////                        .message("ebMS3 Test Service: " + Ebms3Constants.TEST_SERVICE + " and ebMS3 Test Action: " + Ebms3Constants.TEST_ACTION + " can only be used together [CORE]")
////                        .refToMessageId(messageId)
////                        .build();
//            }
//
//            MessageExchangeConfiguration exchangeConfig = new MessageExchangeConfiguration(agreementName, senderParty, receiverParty, service, action, leg, mpcValue);
//            LOG.debug("Found message exchange configuration [{}] for message [{}]", exchangeConfig, userMessage);
//            return exchangeConfig;
//        } catch (EbMS3Exception e) {
//            setAdditionalInfo(userMessage, mshRole, messageId, e);
//            throw e;
//        } catch (PModeMismatchException pmEx) {
//            setAdditionalInfo(userMessage, mshRole, messageId, pmEx);
//            throw pmEx;
//        } catch (IllegalStateException isEx) {
//            // It can happen if DB is clean and no pmodes are configured yet!
//            PModeMismatchException pmEx = new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0010, "PMode could not be found. Are PModes configured in the database?");
//            setAdditionalInfo(userMessage, mshRole, messageId, pmEx);
//            throw pmEx;
//
////            throw EbMS3ExceptionBuilder.getInstance()
////                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
////                    .message("PMode could not be found. Are PModes configured in the database?")
////                    .refToMessageId(messageId)
////                    .mshRole(mshRole)
////                    .cause(ise)
////                    .build();
//        }
//    }
    private void setAdditionalInfo(UserMessage userMessage, MSHRole mshRole, String messageId, EbMS3Exception e) {
        e.setRefToMessageId(messageId);
        e.setMshRole(mshRole);
        logDiagnosticsData(userMessage, mshRole);
    }

    private void setAdditionalInfo(UserMessage userMessage, MSHRole mshRole, String messageId, PModeMismatchException pmEx) {
        pmEx.setRefToMessageId(messageId);
        pmEx.setMshRole(mshRole.name());
        logDiagnosticsData(userMessage, mshRole);
    }

    private String findSenderParty(UserMessage userMessage) throws EbMS3Exception {
        return findParty(userMessage, true);
    }

    private String findReceiverParty(UserMessage userMessage) throws EbMS3Exception {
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

    protected Role findSenderRole(UserMessage userMessage) throws PModeMismatchException {
        String senderRole = userMessage.getPartyInfo().getFrom() == null ? null : userMessage.getPartyInfo().getFrom().getRoleValue();
        if (isBlank(senderRole)) {
            LOG.businessError(DomibusMessageCode.MANDATORY_MESSAGE_HEADER_METADATA_MISSING, "From/Role");
            throw new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0003, "Mandatory field From Role is not provided.");

//            throw EbMS3ExceptionBuilder.getInstance()
//                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
//                    .message("Mandatory field Sender Role is not provided.")
//                    .build();
        }
        return getBusinessProcessRole(senderRole);
    }

    protected String findReceiverParty(UserMessage userMessage, ProcessingType processingType, String senderParty, boolean beforeDynamicDiscovery) throws EbMS3Exception {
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
            if (processingType == ProcessingType.PULL && mpcService.forcePullOnMpc(userMessage.getMpcValue())) {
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

    protected Role findReceiverRole(UserMessage userMessage) throws PModeMismatchException {
        String receiverRole = userMessage.getPartyInfo().getTo() == null ? null : userMessage.getPartyInfo().getTo().getRoleValue();
        if (isBlank(receiverRole)) {
            LOG.businessError(DomibusMessageCode.MANDATORY_MESSAGE_HEADER_METADATA_MISSING, "To Role");
            throw new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0003, "Mandatory field To Role is not provided.");

//            throw EbMS3ExceptionBuilder.getInstance()
//                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
//                    .message("Mandatory field Receiver Role is not provided.")
//                    .build();
        }
        return getBusinessProcessRole(receiverRole);
    }

    private Role findReceiverRoleSafely(UserMessage userMessage) {
        try {
            return findReceiverRole(userMessage);
        } catch (PModeMismatchException e) {
            LOG.debug("Error finding receiver role", e);
        }
        return null;
    }

    /**
     * It will check if the messages are sent to the same Domibus instance
     *
     * @param exchangeConfig pmode key as a MessageExchangeConfiguration object
     * @return boolean true if there is the same AP
     */
    public boolean checkSelfSending(MessageExchangeConfiguration exchangeConfig) {
        if (BooleanUtils.isNotTrue(domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_RECEIVER_SELF_SENDING_VALIDATION_ACTIVE))) {
            LOG.debug("Self sending check is deactivated");
            return false;
        }

        final Party receiver = getPartyByName(exchangeConfig.getReceiverParty());
        final Party sender = getPartyByName(exchangeConfig.getSenderParty());

        //check endpoint
        return trimToEmpty(receiver.getEndpoint()).equalsIgnoreCase(trimToEmpty(sender.getEndpoint()));
    }

    public abstract List<String> getMpcURIList();

    public abstract Mpc getMpcByName(final String mpcName) throws EbMS3Exception;

//    public abstract String findLegName(MSHRole mshRole, String agreementRef, String senderParty, String receiverParty,
//                                       String service, String action, Role senderRole, Role receiverRole, ProcessingType processingType,
//                                       String mpc, SecurityProfile securityProfile) throws EbMS3Exception;

    public abstract String findActionName(String actionValue) throws PModeMismatchException;

    public abstract Mpc findMpc(final String mpcValue) throws PModeMismatchException;

    public abstract String findServiceName(String service, String serviceType) throws PModeMismatchException;

    public abstract String findPartyName(PartyId partyId) throws EbMS3Exception;

    public abstract String findPartyName(String partyId, String partyIdType) throws EbMS3Exception;

    public abstract String findAgreementName(final String agreementValue, String agreementType) throws PModeMismatchException;

    private String findServiceName(final ServiceEntity service) throws PModeMismatchException {
        if (service == null) {
            throw new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0001, "Service is not found in the message");

//            throw EbMS3ExceptionBuilder.getInstance()
//                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0001)
//                    .message("Service is not found in the message")
//                    .build();
        }
        String type = service.getType();
        String value = service.getValue();
        return findServiceName(value, type);
    }

    public String findMpcName(String mpcValue) throws PModeMismatchException {
        Mpc mpc = findMpcWithSplit(mpcValue);
        return mpc.getName();
    }

    public Mpc findMpcWithSplit(String mpcValue) throws PModeMismatchException {
        try {
            LOG.debug("Find the mpc based on the mpc value [{}] from pullRequest or submission", mpcValue);
            return findMpc(mpcValue);
        } catch (PModeMismatchException e) {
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

    public abstract Party getPartyByName(String partyName);

    public abstract LegConfiguration getLegConfigurationByName(String legName);

    public abstract Role getBusinessProcessRole(String roleValue) throws PModeMismatchException;

    public abstract List<Process> findPullProcessesByInitiator(final Party party);

    public abstract List<Process> findPullProcessByMpc(final String mpcQualifiedName);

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

    /**
     * The match means that either the party is explicitly listed as an initiator in the process
     * OR the process supports dynamic initiators.
     * <p>
     * IMPORTANT NOTE: checking that the collection of initiators is empty is not a reliable way of checking
     * that a process supports dynamic initiators (because an initiator may have been added dynamically);
     * instead, we need to check the isDynamicInitiator flag on the process, as this is initialized from the xml
     * configuration and doesn't change when initiators are added dynamically.
     *
     * @param process   the process containing the initiators
     * @param partyName the partyName
     */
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

    protected ProcessingType getProcessingType(Process process) {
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
        UserMessageDefaultService.setMDCContext(userMessage);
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

            processes.removeIf(process -> !processMatches(process, senderParty, senderRole, receiverParty, receiverRole, agreementName, null, matchingErrors));
            if (processes.isEmpty()) {
                LOG.businessError(DomibusMessageCode.BUS_LEG_NAME_NOT_FOUND, agreementName, senderParty, receiverParty, serviceName, actionName,
                        matchingErrors.getProcessMismatchErrorDetails(), matchingErrors.getLegConfigurationMismatchErrorDetails());

                String errorDetail = "None of the Processes matched with message metadata. Process mismatch details:\n" + matchingErrors.getProcessMismatchErrorDetails();
                throw EbMS3ExceptionBuilder.getInstance()
                        // change this error to EBMS_0010 in 6.0. See EDELIVERY-15109
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0001)
                        .message(errorDetail)
                        .build();
            }

            final Set<ProcessingType> processingTypes = processes.stream().map(process -> getProcessingType(process))
                    .filter(Objects::nonNull).collect(Collectors.toSet()); // matching processing types (distinct)
            if (processingTypes.size() > 1) {
                String processessNames = processes.stream().map(Process::getName).collect(Collectors.joining(", "));
                String errorDetail = "Multiple Processes with different processing types. Processes: " + processessNames;
                LOG.businessError(DomibusMessageCode.BUS_LEG_NAME_NOT_FOUND, agreementName, senderParty, receiverParty, serviceName, actionName, processessNames, null);
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0010)
                        .message(errorDetail)
                        .build();
            }

            return processingTypes.iterator().next(); // return the only processing type
        } catch (EbMS3Exception e) {
            setAdditionalInfo(userMessage, mshRole, messageId, e);
            throw e;
        } catch (PModeMismatchException pme) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .cause(pme)
                    .build();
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

    protected MessageExchangeConfiguration findUserMessageExchangeContext(final UserMessage userMessage,
                                                                          final MSHRole mshRole,
                                                                          final ProcessingType processingType,
                                                                          SecurityProfile securityProfile,
                                                                          boolean beforeDynamicDiscovery) throws EbMS3Exception, PModeMismatchException {

        UserMessageDefaultService.setMDCContext(userMessage);

        final String messageId = userMessage.getMessageId();
        LOG.debug("Finding the UserMessage exchange context for user message id [{}], mshRole [{}], processingType [{}], securityProfile [{}]", messageId, mshRole, processingType, securityProfile);

        try {
            // TODO: this is temporary, there should not be any places left where we don't send the processingType - EDELIVERY-14841
//            if (processingType == null) {
//                processingType = findProcessingType(userMessage);
//                LOG.warn("ProcessingType not defined, we'll use [{}]", processingType, new Exception("Dummy exception to log the stack trace"));
//            }

            final String senderParty = findSenderParty(userMessage);
            final Role senderRole = findSenderRole(userMessage);
            final String receiverParty = findReceiverParty(userMessage, processingType, senderParty, beforeDynamicDiscovery);
            final Role receiverRole = findReceiverRole(userMessage);
            LOG.debug("Found SenderParty as [{}], senderRole as [{}] and  Receiver Party as [{}], receiverRole as [{}]", senderParty, senderRole, receiverParty, receiverRole);

            final String agreementName = getAgreementName(userMessage);
            if (isNotEmpty(agreementName)) {
                LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_AGREEMENT_FOUND, agreementName, userMessage.getAgreementRef());
            }

            final String serviceName = findServiceName(userMessage.getService());
            LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_SERVICE_FOUND, serviceName, userMessage.getService());
            final String actionName = findActionName(userMessage.getActionValue());
            LOG.businessInfo(DomibusMessageCode.BUS_MESSAGE_ACTION_FOUND, actionName, userMessage.getActionValue());

            final String mpcName = StringUtils.isBlank(userMessage.getMpcValue()) ? null : findMpcName(userMessage.getMpcValue());
            LOG.debug("UserMessage mpc value:[{}]; PMode mpc name:[{}]", userMessage.getMpcValue(), mpcName);

            PModeMatchingErrors matchingErrors = new PModeMatchingErrors();

            final Set<Process> matchingProcesses = findMatchingProcesses(processingType, senderParty, senderRole, receiverParty, receiverRole, agreementName, serviceName, actionName, matchingErrors);

            Optional<LegConfiguration> selectedLeg = findMatchingLegs(mshRole, securityProfile, senderParty, receiverParty, agreementName, serviceName, actionName, mpcName, matchingErrors, matchingProcesses);

            final String leg = selectedLeg.map(LegConfiguration::getName).orElse(null);
            LOG.businessInfo(DomibusMessageCode.BUS_LEG_NAME_FOUND, leg, agreementName, senderParty, receiverParty, serviceName, actionName, mpcName);

            if ((equalsIgnoreCase(actionName, Ebms3Constants.TEST_ACTION) && !equalsIgnoreCase(serviceName, Ebms3Constants.TEST_SERVICE))) {
                throw new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0010, "ebMS3 Test Service: " + Ebms3Constants.TEST_SERVICE
                        + " and ebMS3 Test Action: " + Ebms3Constants.TEST_ACTION + " can only be used together [CORE]");
            }

            MessageExchangeConfiguration exchangeConfig = new MessageExchangeConfiguration(agreementName, senderParty, receiverParty, serviceName, actionName, leg, mpcName);
            LOG.debug("Found message exchange configuration [{}] for message [{}]", exchangeConfig, userMessage);
            return exchangeConfig;
        } catch (EbMS3Exception e) {
            setAdditionalInfo(userMessage, mshRole, messageId, e);
            throw e;
        } catch (PModeMismatchException pmEx) {
            setAdditionalInfo(userMessage, mshRole, messageId, pmEx);
            // re-throw here to catch it in the DymanicDiscovery pm provider
            throw pmEx;
        } catch (IllegalStateException isEx) {
            // It can happen if DB is clean and no pmodes are configured yet!
            PModeMismatchException pmEx = new PModeMismatchException(ErrorCode.EbMS3ErrorCode.EBMS_0010, "PMode could not be found. Are PModes configured in the database?");
            setAdditionalInfo(userMessage, mshRole, messageId, pmEx);
            throw pmEx;
        }
    }

    private Optional<LegConfiguration> findMatchingLegs(MSHRole mshRole, SecurityProfile securityProfile, String senderParty, String receiverParty, String agreementName, String serviceName, String actionName, String mpcName, PModeMatchingErrors matchingErrors, Set<Process> matchingProcesses) throws EbMS3Exception {
        Set<LegConfiguration> matchingLegs = new LinkedHashSet<>();
        matchingProcesses.forEach(process -> matchingLegs.addAll(process.getLegs()));
        // keep only the leg configurations that match the service and action (and mpc if provided)
        matchingLegs.removeIf(legConfiguration -> !legMatches(legConfiguration, serviceName, actionName, mpcName, matchingErrors));
        if (matchingLegs.isEmpty()) {
            LOG.businessError(DomibusMessageCode.BUS_LEG_NAME_NOT_FOUND, agreementName, senderParty, receiverParty, serviceName, actionName,
                    matchingErrors.getProcessMismatchErrorDetails(), matchingErrors.getLegConfigurationMismatchErrorDetails());

            String errorDetail = "No matching Legs found. Leg mismatch details:\n" + matchingErrors.getLegConfigurationMismatchErrorDetails();
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0001)
                    .message(errorDetail)
                    .build();
        }

        //trebuie asta asa???
        if (matchingLegs.size() > 1 && BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_PMODE_DIAGNOSTICS_ENABLED))) {
            LOG.info("Multiple matching legs found: [{}]. Matching processes: [{}]",
                    matchingLegs.stream().map(LegConfiguration::getName).collect(Collectors.joining(",")),
                    matchingProcesses.stream().filter(proc -> proc.getLegs().stream().anyMatch(matchingLegs::contains)).map(Process::getName)
                            .collect(Collectors.joining(",")));
        }

        return getMatchingLegConfiguration(mshRole, securityProfile, matchingLegs);
    }

    private Set<Process> findMatchingProcesses(ProcessingType processingType, String senderParty, Role senderRole, String receiverParty, Role receiverRole, String agreementName, String serviceName, String actionName, PModeMatchingErrors matchingErrors) throws EbMS3Exception {
        final Set<Process> matchingProcesses = new HashSet<>(findAllProcesses());
        matchingProcesses.removeIf(process -> !processMatches(process, senderParty, senderRole, receiverParty, receiverRole, agreementName, processingType, matchingErrors));
        if (matchingProcesses.isEmpty()) {
            LOG.businessError(DomibusMessageCode.BUS_LEG_NAME_NOT_FOUND, agreementName, senderParty, receiverParty, serviceName, actionName,
                    matchingErrors.getProcessMismatchErrorDetails(), matchingErrors.getLegConfigurationMismatchErrorDetails());

            String errorDetail = "None of the Processes matched with message metadata. Process mismatch details:\n" + matchingErrors.getProcessMismatchErrorDetails();
            throw EbMS3ExceptionBuilder.getInstance()
                    // change this error to EBMS_0010 in 6.0. See EDELIVERY-15109
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0001)
                    .message(errorDetail)
                    .build();
        }
        return matchingProcesses;
    }

    // TODO: either fix or remove getMpcName
    private String getMpcName(UserMessage userMessage, ProcessingType processingType) {
        String mpcName = userMessage.getMpcValue();
        if (processingType == ProcessingType.PULL) { // TODO: add tests for this change - refactor EDELIVERY-14841
            if (isNotBlank(userMessage.getMpcValue())) {
                Mpc mpc = findMpcWithSplit(userMessage.getMpcValue());
                mpcName = mpc.getQualifiedName();
            }
        }
        return mpcName;
    }

    private String getAgreementName(UserMessage userMessage) {
        return userMessage.getAgreementRef() == null ? null : findAgreementName(userMessage.getAgreementRef().getValue(), userMessage.getAgreementRef().getType());
    }

    @Autowired
    protected SecurityProfileProviderImpl securityProfileProvider;

    protected Domain domain;

    private Optional<LegConfiguration> getMatchingLegConfiguration(MSHRole mshRole, SecurityProfile securityProfile, Set<LegConfiguration> matchingLegs) throws EbMS3Exception {
        //this check is already done in the upper layers but for safety reasons(future refactoring) we do it here as well
        if (matchingLegs.isEmpty()) {
            throw new ConfigurationException("Matching leg configurations are empty");
        }

        if (areSecurityProfilesDisabled()) { //no security profiles are used
            if (matchingLegs.size() > 1) {
                throw EbMS3ExceptionBuilder.getInstance()
                        .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0001)
                        .message("Multiple leg candidates found " + getLegNamesAsString(matchingLegs))
                        .build();
            }
        }

        if (matchingLegs.size() == 1) {
            final Optional<LegConfiguration> legConfiguration = matchingLegs.stream().findFirst();

            //if the provided security profile is not null and the leg configuration has a security profile, check if they match
            final String legSecurityProfile = legConfiguration.get().getSecurity().getSecurityProfile();
            if (securityProfile != null && StringUtils.isNotBlank(legSecurityProfile)) {
                if (!StringUtils.equalsIgnoreCase(securityProfile.getCode(), legSecurityProfile)) {
                    throw new ConfigurationException("The matched legConfiguration security profile [" + legSecurityProfile + "] does not match the security profile [" + securityProfile + "]");
                }
            }

            LOG.debug("Returning the only leg found [{}] leg for role [{}]", legConfiguration.get().getName(), mshRole);
            return legConfiguration;
        }

        //the following code treats multiple legs differing only by security profile

        if (MSHRole.SENDING == mshRole) {
            LOG.debug("Multiple legs [{}] found for role [{}], selecting the one with the highest order security profile", getLegNamesAsString(matchingLegs), mshRole);
            final SecurityProfile securityProfileWithHighestPriority = securityProfileProvider.getSecurityProfileWithHighestPriority(domain);
            final LegConfiguration legConfigurationMatchingSecurityProfile = getLegConfigurationMatchingSecurityProfile(matchingLegs, securityProfileWithHighestPriority);
            if (legConfigurationMatchingSecurityProfile == null) {
                throw new ConfigurationException("No candidate legConfigurations [" + getLegNamesAsString(matchingLegs) + "] match the security profile [" + securityProfile + "]");
            }
            return Optional.of(legConfigurationMatchingSecurityProfile);
        }

        if (MSHRole.RECEIVING == mshRole) {
            //the security profile should not be null because it is determined from the incoming WS Security element from the incoming SoapEnvelope; if null throw exception
            if (securityProfile == null) {
                throw new ConfigurationException("Security profile is null for receiving role and candidate legs [" + getLegNamesAsString(matchingLegs) + "]");
            }

            LOG.debug("Multiple legs [{}] found for role [{}], selecting the one matching the profile configured on the leg", getLegNamesAsString(matchingLegs), mshRole);
            final LegConfiguration legConfigurationMatchingSecurityProfile = getLegConfigurationMatchingSecurityProfile(matchingLegs, securityProfile);
            if (legConfigurationMatchingSecurityProfile == null) {
                throw new ConfigurationException("No matching legConfiguration with Security Profile [" + securityProfile + "] and role " + mshRole + "] found");
            }
            return Optional.of(legConfigurationMatchingSecurityProfile);
        }

        throw new ConfigurationException("Could not find leg configuration for role [" + mshRole + "], security profile [" + securityProfile + "] and candidate legs [" + getLegNamesAsString(matchingLegs) + "]");
    }

    private boolean areSecurityProfilesDisabled() {
        return !domibusPropertyProvider.getBooleanProperty(DOMIBUS_SECURITY_PROFILES_ACTIVE);
    }

    private String getLegNamesAsString(Set<LegConfiguration> matchingLegs) {
        return matchingLegs.stream().map(LegConfiguration::getName).collect(Collectors.joining(","));
    }

    private LegConfiguration getLegConfigurationMatchingSecurityProfile(Set<LegConfiguration> matchingLegs, SecurityProfile securityProfile) {
        return matchingLegs.stream()
                .filter(legConf -> isSecurityProfileProfileEqualInsideTheLegConfiguration(securityProfile, legConf))
                .findFirst()
                .orElse(null);
    }

    private Boolean isSecurityProfileProfileEqualInsideTheLegConfiguration(SecurityProfile securityProfile, LegConfiguration legConfiguration) {
        final Security legSecurity = legConfiguration.getSecurity();
        if (legSecurity == null) {
            LOG.debug("No security details found in leg configuration [{}]", legConfiguration.getName());
            return false;
        }

        final String legSecurityProfile = legSecurity.getSecurityProfile();
        if (StringUtils.isEmpty(legSecurityProfile)) {
            LOG.debug("No security profile found in leg configuration [{}]", legConfiguration.getName());
            return false;
        }

        return StringUtils.equalsIgnoreCase(legSecurityProfile, securityProfile.getCode());
    }

    private boolean isEmptyAgreement(Agreement agreement) {
        return agreement == null || (isBlank(agreement.getValue()) && isBlank(agreement.getType()));
    }

    private boolean processMatches(Process process, String senderParty, Role senderRole, String receiverParty, Role receiverRole, String agreementName,
                                   @Nullable ProcessingType processingType, PModeMatchingErrors matchingErrors) {
        ProcessingType processProcessingType = getProcessingType(process);
        if (processProcessingType == null) {
            matchingErrors.addProcessMismatchError(process, "Processing type could not be determined");
            return false; // not a match - the process is neither for PUSH nor for PULL
        }
        if (processingType != null) {
            if (processProcessingType != processingType) {
                matchingErrors.addProcessMismatchError(process, "Process processing type:[" + processProcessingType + "] does not match [" + processingType + "]");
                return false; // not a match - the process's processing type does not match the one from the message
            }
        }

        String processAgreementName = process.getAgreement() == null ? null : process.getAgreement().getName();
        if ((!isEmptyAgreement(process.getAgreement()) && !equalsIgnoreCase(agreementName, processAgreementName))
                || (isEmptyAgreement(process.getAgreement()) && isNotBlank(agreementName))) {
            matchingErrors.addProcessMismatchError(process, "Process agreement:[" + processAgreementName + "] does not match [" + agreementName + "]");
            return false; // not a match - the process doesn't match the agreement from the message
        }

        // for PUSH: the sender initiates the exchange, and the receiver responds
        // for PULL: the receiver initiates the exchange, and the sender responds
        Role initiatorRole = processProcessingType == ProcessingType.PUSH ? senderRole : receiverRole;
        Role responderRole = processProcessingType == ProcessingType.PUSH ? receiverRole : senderRole;
        String initiatorParty = processProcessingType == ProcessingType.PUSH ? senderParty : receiverParty;
        String responderParty = processProcessingType == ProcessingType.PUSH ? receiverParty : senderParty;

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
}
