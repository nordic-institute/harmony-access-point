package eu.domibus.plugin.ws.webservice;


import eu.domibus.ext.services.MessageExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.MessageConstants;
import eu.domibus.plugin.ProcessingType;
import eu.domibus.plugin.Submission;
import eu.domibus.plugin.transformer.MessageRetrievalTransformer;
import eu.domibus.plugin.transformer.MessageSubmissionTransformer;
import eu.domibus.plugin.ws.exception.WSPluginException;
import eu.domibus.plugin.ws.generated.header.common.model.org.oasis_open.docs.ebxml_msg.ebms.v3_0.ns.core._200704.*;
import eu.domibus.plugin.ws.property.WSPluginPropertyManager;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import javax.xml.datatype.XMLGregorianCalendar;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;

import static eu.domibus.plugin.ws.property.WSPluginPropertyManager.SUBMISSION_PROCESSINGTYPE_DEFAULT;
import static org.apache.commons.lang3.StringUtils.trim;

/**
 * Converter class for Submission <-> UserMessage objects.
 *
 * @author Federico Martini
 */
@Component
public class StubDtoTransformer implements MessageSubmissionTransformer<Messaging>, MessageRetrievalTransformer<UserMessage> {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(StubDtoTransformer.class);

    protected final MessageExtService messageExtService;
    protected final WSPluginPropertyManager wsPluginPropertyManager;
    protected final WSPluginDateUtil wsPluginDateUtil;

    public StubDtoTransformer(MessageExtService messageExtService, WSPluginPropertyManager wsPluginPropertyManager, WSPluginDateUtil wsPluginDateUtil) {
        this.messageExtService = messageExtService;
        this.wsPluginPropertyManager = wsPluginPropertyManager;
        this.wsPluginDateUtil = wsPluginDateUtil;
    }

    @Override
    public UserMessage transformFromSubmission(final Submission submission, final UserMessage target) {
        return transformFromSubmission(submission);
    }

    /**
     * Used to convert from the Domibus DTO object to the UserMessage stub object.
     */
    public UserMessage transformFromSubmission(final Submission submission) {
        final UserMessage result = new UserMessage();
        result.setMpc(submission.getMpc());
        this.generateCollaborationInfo(submission, result);
        this.generateMessageInfo(submission, result);
        this.generatePartyInfo(submission, result);
        this.generatePayload(submission, result);
        this.generateMessageProperties(submission, result);
        return result;
    }

    private void generateMessageProperties(final Submission submission, final UserMessage result) {

        final MessageProperties messageProperties = new MessageProperties();

        for (Submission.TypedProperty propertyEntry : submission.getMessageProperties()) {
            final Property prop = new Property();
            prop.setName(propertyEntry.getKey());
            prop.setValue(propertyEntry.getValue());
            prop.setType(propertyEntry.getType());
            messageProperties.getProperty().add(prop);
        }

        result.setMessageProperties(messageProperties);
    }

    private void generateCollaborationInfo(final Submission submission, final UserMessage result) {
        final CollaborationInfo collaborationInfo = new CollaborationInfo();
        collaborationInfo.setConversationId(submission.getConversationId());
        collaborationInfo.setAction(submission.getAction());
        if (StringUtils.isNotBlank(submission.getAgreementRef())) {
            final AgreementRef agreementRef = new AgreementRef();
            agreementRef.setValue(submission.getAgreementRef());
            agreementRef.setType(submission.getAgreementRefType());
            collaborationInfo.setAgreementRef(agreementRef);
        }
        final Service service = new Service();
        service.setValue(submission.getService());
        service.setType(submission.getServiceType());
        collaborationInfo.setService(service);
        result.setCollaborationInfo(collaborationInfo);
    }

    private void generateMessageInfo(final Submission submission, final UserMessage result) {
        final MessageInfo messageInfo = new MessageInfo();
        messageInfo.setMessageId(submission.getMessageId());
        LOG.debug("MESSAGE ID " + messageInfo.getMessageId());
        Date timestamp = messageExtService.getUserMessageTimestamp(submission.getMessageEntityId());
        XMLGregorianCalendar xmlTimestamp = wsPluginDateUtil.fromDate(timestamp);
        messageInfo.setTimestamp(xmlTimestamp);
        LOG.debug("TIMESTAMP " + messageInfo.getTimestamp());
        messageInfo.setRefToMessageId(submission.getRefToMessageId());
        result.setMessageInfo(messageInfo);
    }

    private void generatePartyInfo(final Submission submission, final UserMessage result) {
        final PartyInfo partyInfo = new PartyInfo();
        final From from = new From();
        from.setRole(submission.getFromRole());
        for (final Submission.Party party : submission.getFromParties()) {
            final PartyId partyId = new PartyId();
            partyId.setValue(party.getPartyId());
            partyId.setType(party.getPartyIdType());
            from.setPartyId(partyId);
        }
        partyInfo.setFrom(from);

        final To to = new To();
        to.setRole(submission.getToRole());
        for (final Submission.Party party : submission.getToParties()) {
            final PartyId partyId = new PartyId();
            partyId.setValue(party.getPartyId());
            partyId.setType(party.getPartyIdType());
            to.setPartyId(partyId);
        }
        partyInfo.setTo(to);

        result.setPartyInfo(partyInfo);
    }


    private void generatePayload(final Submission submission, final UserMessage result) {

        final PayloadInfo payloadInfo = new PayloadInfo();

        for (final Submission.Payload payload : submission.getPayloads()) {
            final ExtendedPartInfo partInfo = new ExtendedPartInfo();
            partInfo.setInBody(payload.isInBody());
            partInfo.setPayloadDatahandler(payload.getPayloadDatahandler());
            partInfo.setHref(payload.getContentId());
            final PartProperties partProperties = new PartProperties();
            for (final Submission.TypedProperty entry : payload.getPayloadProperties()) {
                final Property property = new Property();
                property.setName(entry.getKey());
                property.setValue(entry.getValue());
                property.setType(entry.getType());
                partProperties.getProperty().add(property);
            }
            partInfo.setPartProperties(partProperties);
            payloadInfo.getPartInfo().add(partInfo);
            result.setPayloadInfo(payloadInfo);
        }
    }


    @Override
    public Submission transformToSubmission(final Messaging messageData) {
        return transformFromMessaging(messageData.getUserMessage());
    }


    /**
     * Used to convert from the UserMessage stub object to the Domibus DTO object.
     *
     * @param messaging
     * @return
     */
    public Submission transformFromMessaging(final UserMessage messaging) {
        LOG.debug("Entered method: transformFromMessaging(final UserMessage messaging)");
        final Submission result = new Submission();
        result.setMpc(messaging.getMpc());
        populateMessageInfo(result, messaging);
        populatePartyInfo(result, messaging);
        populateCollaborationInfo(result, messaging);
        populateMessageProperties(result, messaging);
        populatePayloadInfo(result, messaging);
        result.setProcessingType(getProcessingType(messaging));
        result.setDynamicDiscoveryValueSource(getDynamicDiscoveryValueSource(messaging));
        return result;
    }

    private eu.domibus.plugin.ProcessingType getProcessingType(final UserMessage messaging) {
        eu.domibus.plugin.ws.generated.header.common.model.org.oasis_open.docs.ebxml_msg.ebms.v3_0.ns.core._200704.ProcessingType processingType = messaging.getProcessingType();
        if (processingType == null) {
            ProcessingType defaultProcessingType = getDefaultProcessingType();
            LOG.debug("Processing type is empty, setting processing type to default [{}]", defaultProcessingType);
            return defaultProcessingType;
        }
        try {
            return ProcessingType.valueOf(processingType.value());
        } catch (IllegalArgumentException e) {
            throw new WSPluginException("Value for processingType property:[" + processingType.value() + "] is incorrect. Should be PUSH or PULL.", e);
        }
    }


    private eu.domibus.common.DynamicDiscoveryValueSource getDynamicDiscoveryValueSource(final UserMessage messaging) {
        eu.domibus.plugin.ws.generated.header.common.model.org.oasis_open.docs.ebxml_msg.ebms.v3_0.ns.core._200704.DynamicDiscoveryValueSource dynamicDiscoveryValueSource = messaging.getDynamicDiscoveryValueSource();
        if(dynamicDiscoveryValueSource == null) {
            return null;
        }

        try {
            return eu.domibus.common.DynamicDiscoveryValueSource.valueOf(dynamicDiscoveryValueSource.value());
        } catch (IllegalArgumentException e) {
            throw new WSPluginException("Value for dynamicDiscoveryValueSource property:[" + dynamicDiscoveryValueSource.value() + "] is incorrect. Should be FINAL_RECIPIENT or PARTY_TO.", e);
        }
    }


    private ProcessingType getDefaultProcessingType() {
        final String defaultProcessingType = wsPluginPropertyManager.getKnownPropertyValue(SUBMISSION_PROCESSINGTYPE_DEFAULT);
        if (StringUtils.isBlank(defaultProcessingType)) {
            return null;
        }
        return ProcessingType.valueOf(defaultProcessingType);
    }

    private void populateMessageInfo(Submission result, UserMessage messaging) {
        final MessageInfo messageInfo = messaging.getMessageInfo();
        if (result == null || messageInfo == null) {
            return;
        }
        LOG.debug("Populating MessageInfo");
        result.setMessageId(messageInfo.getMessageId());
        result.setRefToMessageId(messageInfo.getRefToMessageId());
    }

    private void populatePartyInfo(Submission result, UserMessage messaging) {
        final PartyInfo partyInfo = messaging.getPartyInfo();
        if (result == null || partyInfo == null) {
            return;
        }
        LOG.debug("Populating PartyInfo");
        if (partyInfo.getFrom() != null) {
            PartyId partyId = partyInfo.getFrom().getPartyId();
            if (partyId != null) {
                result.addFromParty(partyId.getValue(), partyId.getType());
            }
            result.setFromRole(partyInfo.getFrom().getRole());
        }
        if (partyInfo.getTo() != null) {
            PartyId partyId = partyInfo.getTo().getPartyId();
            if (partyId != null) {
                result.addToParty(partyId.getValue(), partyId.getType());
            }
            result.setToRole(partyInfo.getTo().getRole());
        }
    }

    private void populateCollaborationInfo(Submission result, UserMessage messaging) {
        final CollaborationInfo collaborationInfo = messaging.getCollaborationInfo();
        if (result == null || collaborationInfo == null) {
            return;
        }
        LOG.debug("Populating CollaborationInfo");
        result.setAction(collaborationInfo.getAction());
        if (collaborationInfo.getService() != null) {
            result.setService(collaborationInfo.getService().getValue());
            result.setServiceType(collaborationInfo.getService().getType());
        }
        if (collaborationInfo.getAgreementRef() != null) {
            result.setAgreementRef(collaborationInfo.getAgreementRef().getValue());
            result.setAgreementRefType(collaborationInfo.getAgreementRef().getType());
        }
        result.setConversationId(collaborationInfo.getConversationId());
    }

    private void populateMessageProperties(Submission result, UserMessage messaging) {
        if (result == null || messaging.getMessageProperties() == null) {
            return;
        }
        LOG.debug("Populating MessageProperties");
        for (final Property property : messaging.getMessageProperties().getProperty()) {
            result.addMessageProperty(property.getName(), property.getValue(), property.getType());
        }
    }

    private void populatePayloadInfo(Submission result, UserMessage messaging) {
        final PayloadInfo payloadInfo = messaging.getPayloadInfo();
        if (result == null || payloadInfo == null) {
            return;
        }
        LOG.debug("Populating PayloadInfo");
        int bodyloadCount = 0;
        for (final PartInfo partInfo : payloadInfo.getPartInfo()) {
            ExtendedPartInfo extPartInfo = (ExtendedPartInfo) partInfo;
            final Collection<Submission.TypedProperty> properties = new ArrayList<>();
            if (extPartInfo.isInBody()) {
                bodyloadCount++;
                if (bodyloadCount > 1) {
                    throw new WSPluginException("Multiple bodyload's are not allowed in the message");
                }
            }
            if (extPartInfo.getPartProperties() != null) {
                for (final Property property : extPartInfo.getPartProperties().getProperty()) {
                    String propertyName = trim(property.getName());
                    String propertyValue = trim(property.getValue());
                    if (StringUtils.equals(propertyName, MessageConstants.PAYLOAD_PROPERTY_FILE_NAME)) {
                        LOG.debug("{} property found=[{}]", propertyName, propertyValue);
                        propertyValue = messageExtService.sanitizeFileName(propertyValue);
                        LOG.debug("Sanitized payload name: [{}]", propertyValue);
                    }
                    properties.add(new Submission.TypedProperty(propertyName, propertyValue, trim(property.getType())));
                }
            }
            result.addPayload(extPartInfo.getHref(), extPartInfo.getPayloadDatahandler(), properties, extPartInfo.isInBody(), null, null);
        }
    }
}
