package eu.domibus.plugin.jms;


import eu.domibus.common.DynamicDiscoveryValueSource;
import eu.domibus.ext.exceptions.PModeExtException;
import eu.domibus.ext.services.DomainContextExtService;
import eu.domibus.ext.services.DomibusPropertyExtService;
import eu.domibus.ext.services.FileUtilExtService;
import eu.domibus.ext.services.PModeExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.ProcessingType;
import eu.domibus.plugin.Submission;
import eu.domibus.plugin.transformer.MessageRetrievalTransformer;
import eu.domibus.plugin.transformer.MessageSubmissionTransformer;
import jakarta.activation.DataHandler;
import jakarta.activation.URLDataSource;
import jakarta.jms.JMSException;
import jakarta.jms.MapMessage;
import jakarta.mail.util.ByteArrayDataSource;
import jakarta.ws.rs.core.MediaType;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.text.MessageFormat;
import java.util.*;
import java.util.regex.Pattern;

import static eu.domibus.ext.services.PModeExtService.MULTIPLE_PROCESSES_WITH_DIFFERENT_PROCESSING_TYPES;
import static eu.domibus.messaging.MessageConstants.PAYLOAD_PROPERTY_FILE_NAME;
import static eu.domibus.plugin.jms.JMSMessageConstants.*;
import static java.util.stream.Collectors.toList;
import static org.apache.commons.lang3.StringUtils.*;

/**
 * This class is responsible for transformations from {@link jakarta.jms.MapMessage} to {@link eu.domibus.plugin.Submission} and vice versa
 *
 * @author Padraig McGourty, Christian Koch, Stefan Mueller
 * @author Cosmin Baciu
 */


@Service("jmsMessageTransformer")
public class JMSMessageTransformer implements MessageRetrievalTransformer<MapMessage>, MessageSubmissionTransformer<MapMessage> {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(JMSMessageTransformer.class);

    @Autowired
    protected DomibusPropertyExtService domibusPropertyExtService;

    @Autowired
    protected DomainContextExtService domainContextExtService;

    @Autowired
    protected FileUtilExtService fileUtilExtService;

    @Autowired
    PModeExtService pModeExtService;

    private final Map<String, Pattern> mpcPatternCache = new HashMap<>();

    /**
     * Transforms {@link eu.domibus.plugin.Submission} to {@link jakarta.jms.MapMessage}
     *
     * @param submission the message to be transformed     *
     * @return result of the transformation as {@link jakarta.jms.MapMessage}
     */
    @Override
    public MapMessage transformFromSubmission(final Submission submission, final MapMessage messageOut) {
        try {
            if (submission.getMpc() != null) {
                messageOut.setStringProperty(MPC, submission.getMpc());
            }
            messageOut.setStringProperty(ACTION, submission.getAction());
            messageOut.setStringProperty(SERVICE, submission.getService());
            messageOut.setStringProperty(SERVICE_TYPE, submission.getServiceType());
            messageOut.setStringProperty(CONVERSATION_ID, submission.getConversationId());
            messageOut.setStringProperty(MESSAGE_ID, submission.getMessageId());

            for (final Submission.Party fromParty : submission.getFromParties()) {
                messageOut.setStringProperty(FROM_PARTY_ID, fromParty.getPartyId());
                messageOut.setStringProperty(FROM_PARTY_TYPE, fromParty.getPartyIdType());
            }
            messageOut.setStringProperty(FROM_ROLE, submission.getFromRole());

            for (final Submission.Party toParty : submission.getToParties()) {
                messageOut.setStringProperty(TO_PARTY_ID, toParty.getPartyId());
                messageOut.setStringProperty(TO_PARTY_TYPE, toParty.getPartyIdType());
            }
            messageOut.setStringProperty(TO_ROLE, submission.getToRole());


            for (final Submission.TypedProperty p : submission.getMessageProperties()) {
                if (p.getKey().equals(PROPERTY_ORIGINAL_SENDER)) {
                    messageOut.setStringProperty(PROPERTY_ORIGINAL_SENDER, p.getValue());
                    messageOut.setStringProperty(PROPERTY_ORIGINAL_SENDER_TYPE, p.getType());
                    continue;
                }
                if (p.getKey().equals(PROPERTY_ENDPOINT)) {
                    messageOut.setStringProperty(PROPERTY_ENDPOINT, p.getValue());
                    continue;
                }
                if (p.getKey().equals(PROPERTY_FINAL_RECIPIENT)) {
                    messageOut.setStringProperty(PROPERTY_FINAL_RECIPIENT, p.getValue());
                    messageOut.setStringProperty(PROPERTY_FINAL_RECIPIENT_TYPE, p.getType());
                    continue;
                }
                //only reached if none of the predefined properties are set
                messageOut.setStringProperty(PROPERTY_PREFIX + p.getKey(), p.getValue());
                messageOut.setStringProperty(PROPERTY_TYPE_PREFIX + p.getKey(), p.getType());
            }
            messageOut.setStringProperty(PROTOCOL, "AS4");
            if (StringUtils.isNotBlank(submission.getAgreementRef())) {
                messageOut.setStringProperty(AGREEMENT_REF, submission.getAgreementRef());
                messageOut.setStringProperty(AGREEMENT_REF_TYPE, submission.getAgreementRefType());
            }
            messageOut.setStringProperty(REF_TO_MESSAGE_ID, submission.getRefToMessageId());

            // save the first payload (payload_1) for the bodyload (if exists)
            int counter = 1;
            for (final Submission.Payload p : submission.getPayloads()) {
                if (p.isInBody()) {
                    counter++;
                    if (counter > 2) {
                        throw new DefaultJmsPluginException("Multiple bodyload's are not allowed in the message");
                    }
                }
            }


            final boolean putAttachmentsInQueue = Boolean.parseBoolean(getProperty(PUT_ATTACHMENTS_IN_QUEUE));
            for (final Submission.Payload p : submission.getPayloads()) {
                // counter is increased for payloads (not for bodyload which is always set to payload_1)
                counter = transformFromSubmissionHandlePayload(messageOut, putAttachmentsInQueue, counter, submission.getMessageEntityId(), p);
            }
            messageOut.setIntProperty(TOTAL_NUMBER_OF_PAYLOADS, submission.getPayloads().size());
        } catch (final JMSException | IOException ex) {
            LOG.error("Error while filling the MapMessage", ex);
            throw new DefaultJmsPluginException(ex);
        }

        return messageOut;
    }

    protected JMSPluginAttachmentReferenceType getAttachmentReferenceType() {
        final String referenceTypeValue = StringUtils.trim(getProperty(ATTACHMENTS_REFERENCE_TYPE));
        return JMSPluginAttachmentReferenceType.fromValue(referenceTypeValue);
    }

    protected String getProperty(String propertyName) {
        return domibusPropertyExtService.getProperty(JMS_PLUGIN_PROPERTY_PREFIX + "." + propertyName);
    }

    private int transformFromSubmissionHandlePayload(MapMessage messageOut, boolean putAttachmentsInQueue, int counter, Long userMessageEntityId, Submission.Payload p) throws JMSException, IOException {
        if (p.isInBody()) {
            if (p.getPayloadDatahandler() != null) {
                messageOut.setBytes(MessageFormat.format(PAYLOAD_NAME_FORMAT, 1), IOUtils.toByteArray(p.getPayloadDatahandler().getInputStream()));
                messageOut.setStringProperty(P1_IN_BODY, "true");
            }

            messageOut.setStringProperty(MessageFormat.format(PAYLOAD_MIME_TYPE_FORMAT, 1), findMime(p.getPayloadProperties()));
            messageOut.setStringProperty(MessageFormat.format(PAYLOAD_MIME_CONTENT_ID_FORMAT, 1), p.getContentId());
        } else {
            final String payContID = MessageFormat.format(PAYLOAD_MIME_CONTENT_ID_FORMAT, counter);
            final String propPayload = MessageFormat.format(PAYLOAD_NAME_FORMAT, counter);
            setPayloadDetailsInJMSMessage(messageOut, putAttachmentsInQueue, counter, userMessageEntityId, p, propPayload);
            messageOut.setStringProperty(payContID, p.getContentId());

            final String payloadNameFormat = MessageFormat.format(PAYLOAD_NAME_FORMAT, counter);
            final String payloadTypeFormat = MessageFormat.format(PAYLOAD_TYPE_FORMAT, counter);
            for (final Submission.TypedProperty property : p.getPayloadProperties()) {
                if (property.getKey().equals(MIME_TYPE)) {
                    final String payMimeTypeProp = MessageFormat.format(PAYLOAD_MIME_TYPE_FORMAT, counter);
                    messageOut.setStringProperty(payMimeTypeProp, property.getValue());
                    continue;
                }
                // this is set separately
                if (property.getKey().equals(PAYLOAD_FILENAME)) {
                    continue;
                }

                //only reached if none of the predefined properties are set
                messageOut.setStringProperty(payloadNameFormat + "_" + property.getKey(), property.getValue());
                messageOut.setStringProperty(payloadTypeFormat + "_" + property.getKey(), property.getType());
            }

            counter++;
        }
        return counter;
    }

    private void setPayloadDetailsInJMSMessage(MapMessage messageOut, boolean putAttachmentsInQueue, int counter, Long userMessageEntityId, Submission.Payload p, String propPayload) throws JMSException, IOException {
        if (p.getPayloadDatahandler() == null) {
            LOG.debug("Payload data handler is null: no payloads details set in the JMS message");
            return;
        }
        if (putAttachmentsInQueue) {
            LOG.debug("Putting the attachment in the JMS message");
            messageOut.setBytes(propPayload, IOUtils.toByteArray(p.getPayloadDatahandler().getInputStream()));
            return;
        }
        final JMSPluginAttachmentReferenceType attachmentReferenceType = getAttachmentReferenceType();
        LOG.debug("The attachment reference type is [{}]", attachmentReferenceType);

        setPayloadFileName(messageOut, counter, p);

        if (JMSPluginAttachmentReferenceType.URL == attachmentReferenceType) {
            setPayloadInJMSMessageUsingURLReference(messageOut, counter, userMessageEntityId, p);
            return;
        }
    }

    private void setPayloadInJMSMessageUsingURLReference(MapMessage messageOut, int counter, Long userMessageEntityId, Submission.Payload p) throws JMSException {
        final String payloadFileNameProp = MessageFormat.format(PAYLOAD_FILE_URL_FORMAT, counter);
        messageOut.setStringProperty(payloadFileNameProp, getPayloadURLReference(userMessageEntityId, p.getContentId()));
    }

    private String getPayloadURLReference(Long userMessageEntityId, String cid) {
        final String attachmentContext = getProperty(ATTACHMENTS_REFERENCE_CONTEXT);
        final String attachmentURL = getProperty(ATTACHMENTS_REFERENCE_URL);

        if (StringUtils.isEmpty(attachmentContext) || StringUtils.isEmpty(attachmentURL)) {
            throw new DefaultJmsPluginException("Found empty property to create the payload reference URL. Cannot create valid payload reference URL with attachment context [" + attachmentContext + "] and URL [" + attachmentURL + "].");
        }
        String payloadUrl = attachmentContext + attachmentURL;

        String urlCid = getCid(cid);

        LOG.debug("Replacing user message entity id [{}] and payload cid [{}] in payload template URL [{}]", userMessageEntityId, urlCid, payloadUrl);
        payloadUrl = StringUtils.replace(payloadUrl, ATTACHMENTS_REFERENCE_URL_MESSAGE_ENTITY_ID, String.valueOf(userMessageEntityId));
        payloadUrl = StringUtils.replace(payloadUrl, ATTACHMENTS_REFERENCE_URL_PAYLOAD_CID, urlCid);

        LOG.debug("Using payload URL [{}] for user message entity id [{}] and payload cid [{}]", payloadUrl, userMessageEntityId, urlCid);
        return payloadUrl;
    }

    protected String getCid(String cid) {
        if (StringUtils.startsWith(cid, "cid:")) {
            return StringUtils.substringAfter(cid, "cid:");
        }
        return cid;
    }

    private void setPayloadFileName(MapMessage messageOut, int counter, Submission.Payload p) throws JMSException {
        final String payFileNameProp = MessageFormat.format(PAYLOAD_FILE_NAME_FORMAT, counter);
        final String filename = findFilename(p.getPayloadProperties());
        if (StringUtils.isNotBlank(filename)) {
            messageOut.setStringProperty(payFileNameProp, filename);
        }
    }

    private String findElement(String element, Collection<Submission.TypedProperty> props) {
        for (Submission.TypedProperty prop : props) {
            if (element.equals(prop.getKey()) && isEmpty(trim(prop.getType()))) {
                return prop.getValue();
            }
        }
        return null;
    }

    private String findMime(Collection<Submission.TypedProperty> props) {
        return findElement(MIME_TYPE, props);
    }

    private String findFilename(Collection<Submission.TypedProperty> props) {
        return findElement(PAYLOAD_FILENAME, props);
    }

    public QueueContext getQueueContext(final String messageId, Long messageEntityId, final MapMessage messageIn) throws JMSException {
        String service = getService(messageIn);
        String action = getAction(messageIn);
        String jmsCorrelationId = messageIn.getJMSCorrelationID();
        return new QueueContext(messageId, messageEntityId, service, action, jmsCorrelationId);
    }

    protected String getService(final MapMessage messageIn) throws JMSException {
        return getPropertyWithFallback(messageIn, SERVICE);
    }

    protected String getAction(final MapMessage messageIn) throws JMSException {
        return getPropertyWithFallback(messageIn, ACTION);
    }

    /**
     * Transforms {@link jakarta.jms.MapMessage} to {@link eu.domibus.plugin.Submission}
     *
     * @param messageIn the message ({@link jakarta.jms.MapMessage}) to be tranformed
     * @return the result of the transformation as {@link eu.domibus.plugin.Submission}
     */
    @Override
    public Submission transformToSubmission(final MapMessage messageIn) {
        Submission submission = createSubmission(messageIn);
        // check processing type exist in the message map itself
        if (submission.getProcessingType() == null) {
            try {
                // firstly ask domibus to try to determine the processing type uniquely
                ProcessingType processingType = pModeExtService.findProcessingType(submission);
                submission.setProcessingType(processingType);
            } catch (Exception e) {
                // in case of more than one process selected and different processing types, try to get a default one
                if (isProcessingTypeConflictIssue(e)) {
                    ProcessingType defaultProcessingType = getDefaultProcessingType(messageIn);
                    if (defaultProcessingType == null) {
                        throw new DefaultJmsPluginException("Processing type could not be determined from PMode or default property", e);
                    }
                    submission.setProcessingType(defaultProcessingType);
                } else {
                    throw new DefaultJmsPluginException("Error while determining processing type from PMode", e);
                }
            }
        }
        return submission;
    }

    private boolean isProcessingTypeConflictIssue(Exception e) {
        return e instanceof PModeExtException
                && e.getCause().getMessage().contains(MULTIPLE_PROCESSES_WITH_DIFFERENT_PROCESSING_TYPES);
    }

    private Submission createSubmission(MapMessage messageIn) {
        final Submission target = new Submission();
        try {
            target.setMpc(messageIn.getStringProperty(MPC));
            target.setProcessingType(getProcessingTypeFromMessage(messageIn));
            target.setDynamicDiscoveryValueSource(getDynamicDiscoveryValueSource(messageIn));
            populateMessageInfo(target, messageIn);
            populatePartyInfo(target, messageIn);
            populateCollaborationInfo(target, messageIn);
            populateMessageProperties(target, messageIn);

            populatePayloadInfo(target, messageIn);
        } catch (final JMSException ex) {
            LOG.error("Error while getting properties from MapMessage", ex);
            throw new DefaultJmsPluginException(ex);
        }
        return target;
    }

    private ProcessingType getDefaultProcessingType(MapMessage messageIn) {
        // get the default from properties
        try {
            String defaultProcessingType = getProperty(SUBMISSION_PROCESSING_TYPE_DEFAULT);
            if (StringUtils.isNotBlank(defaultProcessingType)) {
                return ProcessingType.valueOf(defaultProcessingType);
            }
        } catch (IllegalArgumentException e) {
            throw new DefaultJmsPluginException("Default value for processingType property is incorrect. Should be PUSH, PULL or empty.", e);
        }

        // if still not set, we'll use rules
        try {
            String processingTypeFromRules = getProcessingTypeFromRules(messageIn);
            if (StringUtils.isNotBlank(processingTypeFromRules)) {
                return ProcessingType.valueOf(processingTypeFromRules);
            }
        } catch (IllegalArgumentException e) {
            throw new DefaultJmsPluginException("Value for processingType property from rules is incorrect. Should be PUSH, PULL or empty.", e);
        } catch (JMSException e) {
            LOG.debug("Property:[{}] could not be retrieved, we'll fall back to the default processing type", PROCESSING_TYPE, e);
        }

        // if still not set, leave empty (and Domibus will try to compute it based on PMode content)
        return null;
    }

    private ProcessingType getProcessingTypeFromMessage(MapMessage messageIn) {
        try {
            String processingTypeProperty = messageIn.getStringProperty(PROCESSING_TYPE);
            if (StringUtils.isNotBlank(processingTypeProperty)) {
                return ProcessingType.valueOf(processingTypeProperty);
            }
        } catch (IllegalArgumentException e) {
            throw new DefaultJmsPluginException("Value for processingType property is incorrect. Should be PUSH, PULL or empty.", e);
        } catch (JMSException e) {
            LOG.debug("Property:[{}] could not be retrieved, we'll fall back to the default processing type", PROCESSING_TYPE, e);
        }
        return null;
    }

    private String getProcessingTypeFromRules(MapMessage messageIn) throws JMSException {
        List<String> ruleNames = getProcessingTypeRuleNames();
        if (CollectionUtils.isEmpty(ruleNames)) {
            return null;
        }

        String messageMpc = StringUtils.defaultIfEmpty(messageIn.getStringProperty(MPC), StringUtils.EMPTY);
        for (String ruleName : ruleNames) {
            String mpcPattern = getProperty(SUBMISSION_PROCESSING_TYPE_RULES + "." + ruleName + ".mpcPattern");
            if (StringUtils.isBlank(mpcPattern)) {
                continue; // invalid rule, ignore
            }
            Pattern compiledPattern = mpcPatternCache.computeIfAbsent(mpcPattern, Pattern::compile);
            if (compiledPattern.matcher(messageMpc).matches()) {
                String processingType = getProperty(SUBMISSION_PROCESSING_TYPE_RULES + "." + ruleName + ".processingType");
                LOG.debug("Processing type from rule [{}] with mpcPattern [{}] matched for message mpc [{}]: processingType is [{}]", ruleName, mpcPattern, messageMpc, processingType);
                return processingType;
            }
        }

        LOG.debug("There were [{}] rules configured: [{}] but none matched for message mpc [{}]", ruleNames.size(), String.join(", ", ruleNames), messageMpc);
        return null;
    }

    protected List<String> getProcessingTypeRuleNames() {
        // The properties are structured like this:
        // jmsplugin.submission.processingType.rules.rule1Name.mpcPattern
        // jmsplugin.submission.processingType.rules.rule1Name.processingType
        // This method returns a list of all rule names (e.g. ["rule1Name", "rule2Name", ...])

        String nestedPropertyPrefix = JMS_PLUGIN_PROPERTY_PREFIX + "." + SUBMISSION_PROCESSING_TYPE_RULES;
        List<String> nestedProperties = domibusPropertyExtService.getNestedProperties(nestedPropertyPrefix);

        return nestedProperties
                .stream()
                .map(s -> StringUtils.substringBefore(s, "."))
                .distinct()
                .sorted()
                .collect(toList());
    }

    private DynamicDiscoveryValueSource getDynamicDiscoveryValueSource(MapMessage messageIn) {
        String dynamicDiscoveryValueSourceProperty;
        try {
            dynamicDiscoveryValueSourceProperty = messageIn.getStringProperty(DYNAMIC_DISCOVERY_VALUE_SOURCE);
        } catch (JMSException e) {
            LOG.debug("Property:[{}] is empty", DYNAMIC_DISCOVERY_VALUE_SOURCE, e);
            return null;
        }
        if (StringUtils.isEmpty(dynamicDiscoveryValueSourceProperty)) {
            LOG.debug("Property:[{}] is empty", DYNAMIC_DISCOVERY_VALUE_SOURCE);
            return null;
        }
        try {
            LOG.debug("DynamicDiscoveryValueSource was specified explicitly: [{}]", dynamicDiscoveryValueSourceProperty);
            return DynamicDiscoveryValueSource.valueOf(dynamicDiscoveryValueSourceProperty);
        } catch (IllegalArgumentException e) {
            throw new DefaultJmsPluginException("Value for processingType property:[" + dynamicDiscoveryValueSourceProperty + "] is incorrect. Should be FINAL_RECIPIENT or PARTY_TO.", e);
        }
    }

    private void populateMessageInfo(Submission target, MapMessage messageIn) throws JMSException {
        if (target == null || messageIn == null) {
            return;
        }
        target.setMessageId(messageIn.getStringProperty(MESSAGE_ID));
        target.setRefToMessageId(messageIn.getStringProperty(REF_TO_MESSAGE_ID));
    }

    private void populatePartyInfo(Submission target, MapMessage messageIn) throws JMSException {
        if (target == null || messageIn == null) {
            return;
        }
        setTargetFromPartyIdAndFromPartyType(messageIn, target);
        target.setFromRole(getPropertyWithFallback(messageIn, FROM_ROLE));

        setTargetToPartyIdAndToPartyType(messageIn, target);
        target.setToRole(getPropertyWithFallback(messageIn, TO_ROLE));
    }

    private void populateCollaborationInfo(Submission target, MapMessage messageIn) throws JMSException {
        if (target == null || messageIn == null) {
            return;
        }
        target.setAgreementRef(getPropertyWithFallback(messageIn, AGREEMENT_REF));
        target.setAgreementRefType(getPropertyWithFallback(messageIn, AGREEMENT_REF_TYPE));
        target.setAction(getAction(messageIn));
        target.setService(getService(messageIn));
        target.setServiceType(getPropertyWithFallback(messageIn, SERVICE_TYPE));
        target.setConversationId(messageIn.getStringProperty(CONVERSATION_ID));
    }

    private void populateMessageProperties(Submission target, MapMessage messageIn) throws JMSException {
        if (target == null || messageIn == null) {
            return;
        }
        //not part of ebMS3, eCODEX legacy property
        String strOriginalSender = messageIn.getStringProperty(PROPERTY_ORIGINAL_SENDER);
        String strOriginalSenderType = messageIn.getStringProperty(PROPERTY_ORIGINAL_SENDER_TYPE);
        if (isNotBlank(strOriginalSender)) {
            target.addMessageProperty(PROPERTY_ORIGINAL_SENDER, strOriginalSender, strOriginalSenderType);
        }
        String endpoint = messageIn.getStringProperty(PROPERTY_ENDPOINT);
        if (isNotEmpty(endpoint)) {
            target.addMessageProperty(PROPERTY_ENDPOINT, messageIn.getStringProperty(PROPERTY_ENDPOINT));
        }

        //not part of ebMS3, eCODEX legacy property
        String strFinalRecipient = messageIn.getStringProperty(PROPERTY_FINAL_RECIPIENT);
        String strFinalRecipientType = messageIn.getStringProperty(PROPERTY_FINAL_RECIPIENT_TYPE);
        LOG.debug("FinalRecipient [{}] and FinalRecipientType [{}] properties from Message", strFinalRecipient, strFinalRecipientType);
        if (isNotEmpty(strFinalRecipient)) {
            target.addMessageProperty(PROPERTY_FINAL_RECIPIENT, strFinalRecipient, strFinalRecipientType);
        }

        Enumeration<String> allProps = messageIn.getPropertyNames();
        while (allProps.hasMoreElements()) {
            String key = allProps.nextElement();
            if (key.startsWith(PROPERTY_PREFIX)) {
                target.addMessageProperty(key.substring(PROPERTY_PREFIX.length()), messageIn.getStringProperty(key), messageIn.getStringProperty(PROPERTY_TYPE_PREFIX + key.substring(PROPERTY_PREFIX.length())));
            }
        }
    }

    private void populatePayloadInfo(Submission target, MapMessage messageIn) throws JMSException {
        if (target == null || messageIn == null) {
            return;
        }
        LOG.debug("Submission message id [{}]", target.getMessageId());
        int numPayloads = 0;
        if (messageIn.propertyExists(TOTAL_NUMBER_OF_PAYLOADS)) {
            numPayloads = messageIn.getIntProperty(TOTAL_NUMBER_OF_PAYLOADS);
        }
        String bodyloadEnabled = getPropertyWithFallback(messageIn, JMSMessageConstants.P1_IN_BODY);
        for (int i = 1; i <= numPayloads; i++) {
            transformToSubmissionHandlePayload(messageIn, target, bodyloadEnabled, i);
        }
    }

    private String getPropertyWithFallback(final MapMessage messageIn, String propName) throws JMSException {
        String propValue = trim(messageIn.getStringProperty(propName));
        if (isEmpty(propValue)) {
            propValue = getProperty(propName);
        }

        return propValue;
    }

    private void setTargetToPartyIdAndToPartyType(MapMessage messageIn, Submission target) throws JMSException {
        String toPartyID = getPropertyWithFallback(messageIn, TO_PARTY_ID);
        String toPartyType = getPropertyWithFallback(messageIn, TO_PARTY_TYPE);
        LOG.debug("To Party Id  [{}] and Type [{}]", toPartyID, toPartyType);
        if (toPartyID != null) {
            target.addToParty(toPartyID, toPartyType);
        }
    }

    private void setTargetFromPartyIdAndFromPartyType(MapMessage messageIn, Submission target) throws JMSException {
        String fromPartyID = getPropertyWithFallback(messageIn, FROM_PARTY_ID);
        String fromPartyType = getPropertyWithFallback(messageIn, FROM_PARTY_TYPE);
        LOG.debug("From Party Id  [{}] and Type [{}]", fromPartyID, fromPartyType);
        if (fromPartyID != null) {
            target.addFromParty(fromPartyID, fromPartyType);
        }
    }

    private void transformToSubmissionHandlePayload(MapMessage messageIn, Submission target, String bodyloadEnabled, int i) throws JMSException {
        final Collection<Submission.TypedProperty> partProperties = new ArrayList<>();

        final String mimeType = getMimeType(messageIn, i);
        partProperties.add(new Submission.TypedProperty(MIME_TYPE, mimeType));

        final String payFileNameProp = MessageFormat.format(PAYLOAD_FILE_NAME_FORMAT, i);
        String fileName = fileUtilExtService.sanitizeFileName(trim(messageIn.getStringProperty(payFileNameProp)));
        if (fileName != null && !fileName.trim().equals("")) {
            partProperties.add(new Submission.TypedProperty(PAYLOAD_FILENAME, fileName));
        }

        final String payloadNameProperty = MessageFormat.format(JMS_PAYLOAD_NAME_FORMAT, i);
        String payloadName = fileUtilExtService.sanitizeFileName(trim(messageIn.getStringProperty(payloadNameProperty)));
        if (StringUtils.isNotBlank(payloadName)) {
            partProperties.add(new Submission.TypedProperty(PAYLOAD_PROPERTY_FILE_NAME, payloadName));
        }

        List<String> addedProps = Arrays.asList(MessageFormat.format(PAYLOAD_MIME_TYPE_FORMAT, i), payFileNameProp, payloadNameProperty);
        final String payloadNameFormat = MessageFormat.format(PAYLOAD_NAME_FORMAT, i);
        final String payloadTypeFormat = MessageFormat.format(PAYLOAD_TYPE_FORMAT, i);
        final String payloadMimeContentIdPropName = MessageFormat.format(PAYLOAD_MIME_CONTENT_ID_FORMAT, i);

        Enumeration<String> allProps = messageIn.getPropertyNames();
        while (allProps.hasMoreElements()) {
            String key = allProps.nextElement();
            // if it's not a property of payload i, it's an invalid property or was already added then ignore it
            if ((!key.startsWith(payloadNameFormat)) || payloadNameFormat.equals(key) || addedProps.contains(key)) {
                continue;
            }
            // if it's the type for a payload property, ignore it. It will be processed together with the property value
            if (key.startsWith(payloadTypeFormat)) {
                continue;
            }
            String propName = key.substring(payloadNameFormat.length() + 1);
            if (propName.isEmpty()) {
                continue;
            }
            // ignore mimeContentId because will be sent in href
            if (key.equals(payloadMimeContentIdPropName)) {
                continue;
            }

            String propertyValue = messageIn.getStringProperty(key);
            String propertyType = messageIn.getStringProperty(payloadTypeFormat + "_" + propName);
            partProperties.add(new Submission.TypedProperty(propName, propertyValue, propertyType));
        }

        DataHandler payloadDataHandler = getPayloadDataHandler(messageIn, mimeType, payloadNameFormat);

        boolean inBody = (i == 1 && "true".equalsIgnoreCase(bodyloadEnabled));
        final String contentId = trim(messageIn.getStringProperty(payloadMimeContentIdPropName));
        target.addPayload(contentId, payloadDataHandler, partProperties, inBody, null, null);
    }

    private DataHandler getPayloadDataHandler(MapMessage messageIn, String mimeType, String propPayload) throws JMSException {
        //try to get the payload as a URL (e.g. file system)
        String payloadReference = messageIn.getStringProperty(propPayload);
        if (StringUtils.isNotBlank(payloadReference)) {
            LOG.debug("Trying to get the payload via URL [{}]", payloadReference);
            if (!isURLAccessible(payloadReference)) {
                throw new DefaultJmsPluginException("Could not get payload [" + propPayload + "] via URL reference [" + payloadReference + "], aborting transformation");
            }
            try {
                return new DataHandler(new URLDataSource(new URL(payloadReference)));
            } catch (MalformedURLException e) {
                throw new DefaultJmsPluginException("Could not get payload [" + propPayload + "] via URL reference [" + payloadReference + "], aborting transformation", e);
            }
        }

        //try to get the payload as a binary from the JMS message
        try {
            final byte[] payloadBytes = messageIn.getBytes(propPayload);
            if (payloadBytes != null) {
                LOG.debug("Getting payload binary for payload [{}]", propPayload);
                return new DataHandler(new ByteArrayDataSource(payloadBytes, mimeType));
            }
        } catch (JMSException jmsEx) {
            LOG.debug("Could not get data as byte[] for payload [" + propPayload + "]", jmsEx);
        }
        throw new DefaultJmsPluginException("Could not get the content for payload [" + propPayload + "]");
    }

    public boolean isURLAccessible(String url) {
        try {
            (new java.net.URL(url)).openStream().close();
            return true;
        } catch (Exception ex) {
            LOG.warn("URL [{}] is not accessible", url, ex);
        }
        return false;
    }

    /**
     * @return {@link MediaType#APPLICATION_OCTET_STREAM} if null or empty
     */
    protected String getMimeType(MapMessage messageIn, int index) throws JMSException {
        final String payMimeTypeProp = MessageFormat.format(JMSMessageConstants.PAYLOAD_MIME_TYPE_FORMAT, index);
        String mimeType = trim(messageIn.getStringProperty(payMimeTypeProp));
        if (StringUtils.isBlank(mimeType)) {
            LOG.debug("Use default mime type: [{}]", MediaType.APPLICATION_OCTET_STREAM);
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        return mimeType;
    }

}
