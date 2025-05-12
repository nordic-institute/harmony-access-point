package eu.domibus.core.message.mapper;

import eu.domibus.api.ebms3.model.*;
import eu.domibus.ext.domain.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;

import java.util.Date;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class Ebms3MessagingUserMessageDtoMapperTest {

    private Ebms3MessagingUserMessageDtoMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new Ebms3MessagingUserMessageDtoMapper();
    }

    @Test
    void testConvertFromEbms3MessagingToUserMessageDto_Full() {
        // Create test data
        Ebms3Messaging messaging = createFullEbms3Messaging();
        
        // Call method under test
        UserMessageDTO result = mapper.convertFromEbms3MessagingToUserMessageDto(messaging);
        
        // Verify results
        assertNotNull(result);
        
        // Verify MessageInfo
        assertEquals("message-id-123", result.getMessageInfo().getMessageId());
        assertEquals("ref-id-456", result.getMessageInfo().getRefToMessageId());
        assertNotNull(result.getMessageInfo().getTimestamp());
        
        // Verify PartyInfo - From
        FromDTO fromDTO = result.getPartyInfo().getFrom();
        assertEquals("from-role", fromDTO.getRole());
        assertEquals(1, fromDTO.getPartyId().size());
        PartyIdDTO fromPartyId = fromDTO.getPartyId().iterator().next();
        assertEquals("from-party-value", fromPartyId.getValue());
        assertEquals("from-party-type", fromPartyId.getType());
        
        // Verify PartyInfo - To
        ToDTO toDTO = result.getPartyInfo().getTo();
        assertEquals("to-role", toDTO.getRole());
        assertEquals(1, toDTO.getPartyId().size());
        PartyIdDTO toPartyId = toDTO.getPartyId().iterator().next();
        assertEquals("to-party-value", toPartyId.getValue());
        assertEquals("to-party-type", toPartyId.getType());
        
        // Verify CollaborationInfo
        CollaborationInfoDTO collabInfo = result.getCollaborationInfo();
        assertEquals("action-123", collabInfo.getAction());
        assertEquals("conv-id-456", collabInfo.getConversationId());
        assertEquals("service-value", collabInfo.getService().getValue());
        assertEquals("service-type", collabInfo.getService().getType());
        assertEquals("agreement-value", collabInfo.getAgreementRef().getValue());
        assertEquals("agreement-type", collabInfo.getAgreementRef().getType());
        
        // Verify MessageProperties
        MessagePropertiesDTO msgProps = result.getMessageProperties();
        assertEquals(1, msgProps.getProperty().size());
        PropertyDTO msgProperty = msgProps.getProperty().iterator().next();
        assertEquals("prop-name", msgProperty.getName());
        assertEquals("prop-value", msgProperty.getValue());
        assertEquals("prop-type", msgProperty.getType());
        
        // Verify PayloadInfo
        PayloadInfoDTO payloadInfo = result.getPayloadInfo();
        assertEquals(1, payloadInfo.getPartInfo().size());
        PartInfoDTO partInfo = payloadInfo.getPartInfo().iterator().next();
        assertEquals("href-123", partInfo.getHref());
        assertEquals("desc-value", partInfo.getDescription().getValue());
        assertEquals("en", partInfo.getDescription().getLang());
        
        PartPropertiesDTO partProps = partInfo.getPartProperties();
        assertNotNull(partProps);
        assertEquals(1, partProps.getProperty().size());
        PropertyDTO partProp = partProps.getProperty().iterator().next();
        assertEquals("part-prop-name", partProp.getName());
        assertEquals("part-prop-value", partProp.getValue());
        assertEquals("part-prop-type", partProp.getType());
        
        // Verify MPC
        assertEquals("mpc-value", result.getMpc());
    }
    
    @Test
    void testConvertFromEbms3MessagingToUserMessageDto_NullInput() {
        assertNull(mapper.convertFromEbms3MessagingToUserMessageDto(null));
        
        Ebms3Messaging messaging = new Ebms3Messaging();
        assertNull(mapper.convertFromEbms3MessagingToUserMessageDto(messaging));
    }
    
    @Test
    void testConvertFromEbms3MessagingToUserMessageDto_PartialInput() {
        // Create messaging with only message info
        Ebms3Messaging messaging = new Ebms3Messaging();
        Ebms3UserMessage userMessage = new Ebms3UserMessage();
        userMessage.setMpc(null);
        
        Ebms3MessageInfo messageInfo = new Ebms3MessageInfo();
        messageInfo.setMessageId("partial-msg-id");
        userMessage.setMessageInfo(messageInfo);
        
        messaging.setUserMessage(userMessage);
        
        UserMessageDTO result = mapper.convertFromEbms3MessagingToUserMessageDto(messaging);
        
        // Verify only message info is set, others are null
        assertNotNull(result);
        assertNotNull(result.getMessageInfo());
        assertEquals("partial-msg-id", result.getMessageInfo().getMessageId());
        
        assertNull(result.getPartyInfo());
        assertNull(result.getCollaborationInfo());
        assertNull(result.getMessageProperties());
        assertNull(result.getPayloadInfo());
        assertNull(result.getMpc());
    }
    
    private Ebms3Messaging createFullEbms3Messaging() {
        Ebms3Messaging messaging = new Ebms3Messaging();
        Ebms3UserMessage userMessage = new Ebms3UserMessage();
        
        // Message Info
        Ebms3MessageInfo messageInfo = new Ebms3MessageInfo();
        messageInfo.setMessageId("message-id-123");
        messageInfo.setRefToMessageId("ref-id-456");
        messageInfo.setTimestamp(new Date());
        userMessage.setMessageInfo(messageInfo);
        
        // Party Info
        Ebms3PartyInfo partyInfo = new Ebms3PartyInfo();
        
        // From Party
        Ebms3From from = new Ebms3From();
        from.setRole("from-role");
        Set<Ebms3PartyId> fromPartyIds = new HashSet<>();
        Ebms3PartyId fromPartyId = new Ebms3PartyId();
        fromPartyId.setValue("from-party-value");
        fromPartyId.setType("from-party-type");
        fromPartyIds.add(fromPartyId);
        from.getPartyId().addAll(fromPartyIds);
        partyInfo.setFrom(from);
        
        // To Party
        Ebms3To to = new Ebms3To();
        to.setRole("to-role");
        Set<Ebms3PartyId> toPartyIds = new HashSet<>();
        Ebms3PartyId toPartyId = new Ebms3PartyId();
        toPartyId.setValue("to-party-value");
        toPartyId.setType("to-party-type");
        toPartyIds.add(toPartyId);
        to.getPartyId().addAll(toPartyIds);
        partyInfo.setTo(to);
        
        userMessage.setPartyInfo(partyInfo);
        
        // Collaboration Info
        Ebms3CollaborationInfo collaborationInfo = new Ebms3CollaborationInfo();
        collaborationInfo.setAction("action-123");
        collaborationInfo.setConversationId("conv-id-456");
        
        Ebms3Service service = new Ebms3Service();
        service.setValue("service-value");
        service.setType("service-type");
        collaborationInfo.setService(service);
        
        Ebms3AgreementRef agreementRef = new Ebms3AgreementRef();
        agreementRef.setValue("agreement-value");
        agreementRef.setType("agreement-type");
        collaborationInfo.setAgreementRef(agreementRef);
        
        userMessage.setCollaborationInfo(collaborationInfo);
        
        // Message Properties
        Ebms3MessageProperties messageProperties = new Ebms3MessageProperties();
        Set<Ebms3Property> properties = new HashSet<>();
        Ebms3Property property = new Ebms3Property();
        property.setName("prop-name");
        property.setValue("prop-value");
        property.setType("prop-type");
        properties.add(property);
        messageProperties.getProperty().addAll(properties);
        userMessage.setMessageProperties(messageProperties);
        
        // Payload Info
        Ebms3PayloadInfo payloadInfo = new Ebms3PayloadInfo();
        Set<Ebms3PartInfo> partInfos = new HashSet<>();
        Ebms3PartInfo partInfo = new Ebms3PartInfo();
        partInfo.setHref("href-123");
        
        Ebms3Description description = new Ebms3Description();
        description.setValue("desc-value");
        description.setLang("en");
        partInfo.setDescription(description);
        
        Ebms3PartProperties partProperties = new Ebms3PartProperties();
        Set<Ebms3Property> partProps = new HashSet<>();
        Ebms3Property partProp = new Ebms3Property();
        partProp.setName("part-prop-name");
        partProp.setValue("part-prop-value");
        partProp.setType("part-prop-type");
        partProps.add(partProp);
        partProperties.getProperties().addAll(partProps);
        partInfo.setPartProperties(partProperties);
        
        partInfos.add(partInfo);
        payloadInfo.getPartInfo().addAll(partInfos);
        userMessage.setPayloadInfo(payloadInfo);
        
        // MPC
        userMessage.setMpc("mpc-value");
        
        messaging.setUserMessage(userMessage);
        return messaging;
    }
}
