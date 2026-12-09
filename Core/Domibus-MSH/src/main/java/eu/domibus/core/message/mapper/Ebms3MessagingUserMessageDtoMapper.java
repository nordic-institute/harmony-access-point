package eu.domibus.core.message.mapper;

import eu.domibus.api.ebms3.model.*;
import eu.domibus.ext.domain.*;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.Set;

@Service
public class Ebms3MessagingUserMessageDtoMapper {

    public UserMessageDTO convertFromEbms3MessagingToUserMessageDto(Ebms3Messaging ebms3Messaging) {
        if (ebms3Messaging == null || ebms3Messaging.getUserMessage() == null) {
            return null;
        }

        UserMessageDTO userMessageDTO = new UserMessageDTO();
        Ebms3UserMessage ebms3UserMessage = ebms3Messaging.getUserMessage();

        // Map MessageInfo
        if (ebms3UserMessage.getMessageInfo() != null) {
            MessageInfoDTO messageInfoDTO = new MessageInfoDTO();
            Ebms3MessageInfo ebms3MessageInfo = ebms3UserMessage.getMessageInfo();
            messageInfoDTO.setTimestamp(ebms3MessageInfo.getTimestamp());
            messageInfoDTO.setMessageId(ebms3MessageInfo.getMessageId());
            messageInfoDTO.setRefToMessageId(ebms3MessageInfo.getRefToMessageId());
            userMessageDTO.setMessageInfo(messageInfoDTO);
        }

        // Map PartyInfo
        if (ebms3UserMessage.getPartyInfo() != null) {
            PartyInfoDTO partyInfoDTO = new PartyInfoDTO();

            // Handle From party
            if (ebms3UserMessage.getPartyInfo().getFrom() != null) {
                FromDTO fromDTO = new FromDTO();
                fromDTO.setRole(ebms3UserMessage.getPartyInfo().getFrom().getRole());

                // Convert party IDs if they exist
                final Set<Ebms3PartyId> fromPartyIdSet = ebms3UserMessage.getPartyInfo().getFrom().getPartyId();
                if (CollectionUtils.isNotEmpty(fromPartyIdSet)) {
                    // Create a Set to hold PartyIdDTO objects
                    Set<PartyIdDTO> fromPartyIdDTOSet = new HashSet<>();

                    // Get the first element from the set
                    Ebms3PartyId firstPartyId = fromPartyIdSet.iterator().next();

                    PartyIdDTO fromPartyIdDTO = new PartyIdDTO();
                    fromPartyIdDTO.setValue(firstPartyId.getValue());
                    fromPartyIdDTO.setType(firstPartyId.getType());

                    // Add the PartyIdDTO to the set
                    fromPartyIdDTOSet.add(fromPartyIdDTO);

                    // Set the set of PartyIdDTO
                    fromDTO.setPartyId(fromPartyIdDTOSet);
                }
                partyInfoDTO.setFrom(fromDTO);
            }

            // Handle To party
            if (ebms3UserMessage.getPartyInfo().getTo() != null) {
                ToDTO toDTO = new ToDTO();
                toDTO.setRole(ebms3UserMessage.getPartyInfo().getTo().getRole());

                // Convert party IDs if they exist
                final Set<Ebms3PartyId> toPartyIdSet = ebms3UserMessage.getPartyInfo().getTo().getPartyId();
                if (CollectionUtils.isNotEmpty(toPartyIdSet)) {
                    // Create a Set to hold PartyIdDTO objects
                    Set<PartyIdDTO> toPartyIdDTOSet = new HashSet<>();

                    // Get the first element from the set
                    Ebms3PartyId firstPartyId = toPartyIdSet.iterator().next();

                    PartyIdDTO toPartyIdDTO = new PartyIdDTO();
                    toPartyIdDTO.setValue(firstPartyId.getValue());
                    toPartyIdDTO.setType(firstPartyId.getType());

                    // Add the PartyIdDTO to the set
                    toPartyIdDTOSet.add(toPartyIdDTO);

                    // Set the set of PartyIdDTO
                    toDTO.setPartyId(toPartyIdDTOSet);
                }
                partyInfoDTO.setTo(toDTO);
            }

            userMessageDTO.setPartyInfo(partyInfoDTO);
        }

        // Map CollaborationInfo
        if (ebms3UserMessage.getCollaborationInfo() != null) {
            CollaborationInfoDTO collaborationInfoDTO = new CollaborationInfoDTO();

            // Map Service
            if (ebms3UserMessage.getCollaborationInfo().getService() != null) {
                ServiceDTO serviceDTO = new ServiceDTO();
                serviceDTO.setValue(ebms3UserMessage.getCollaborationInfo().getService().getValue());
                serviceDTO.setType(ebms3UserMessage.getCollaborationInfo().getService().getType());
                collaborationInfoDTO.setService(serviceDTO);
            }

            // Map Action
            collaborationInfoDTO.setAction(ebms3UserMessage.getCollaborationInfo().getAction());

            // Map ConversationId
            collaborationInfoDTO.setConversationId(ebms3UserMessage.getCollaborationInfo().getConversationId());

            // Map AgreementRef
            if (ebms3UserMessage.getCollaborationInfo().getAgreementRef() != null) {
                AgreementRefDTO agreementRefDTO = new AgreementRefDTO();
                agreementRefDTO.setValue(ebms3UserMessage.getCollaborationInfo().getAgreementRef().getValue());
                agreementRefDTO.setType(ebms3UserMessage.getCollaborationInfo().getAgreementRef().getType());
                collaborationInfoDTO.setAgreementRef(agreementRefDTO);
            }

            userMessageDTO.setCollaborationInfo(collaborationInfoDTO);
        }

        // Map MessageProperties
        if (ebms3UserMessage.getMessageProperties() != null) {
            MessagePropertiesDTO messagePropertiesDTO = new MessagePropertiesDTO();

            // Convert message properties one by one
            if (CollectionUtils.isNotEmpty(ebms3UserMessage.getMessageProperties().getProperty())) {
                Set<PropertyDTO> propertyDTOSet = new HashSet<>();

                ebms3UserMessage.getMessageProperties().getProperty().forEach(property -> {
                    PropertyDTO propertyDTO = new PropertyDTO();
                    propertyDTO.setName(property.getName());
                    propertyDTO.setValue(property.getValue());
                    propertyDTO.setType(property.getType());

                    propertyDTOSet.add(propertyDTO);
                });

                messagePropertiesDTO.setProperty(propertyDTOSet);
            }

            userMessageDTO.setMessageProperties(messagePropertiesDTO);
        }

        // Map PayloadInfo
        if (ebms3UserMessage.getPayloadInfo() != null) {
            PayloadInfoDTO payloadInfoDTO = new PayloadInfoDTO();

            // Convert payloads one by one
            if (CollectionUtils.isNotEmpty(ebms3UserMessage.getPayloadInfo().getPartInfo())) {
                Set<PartInfoDTO> partInfoDTOSet = new HashSet<>();

                ebms3UserMessage.getPayloadInfo().getPartInfo().forEach(partInfo -> {
                    PartInfoDTO partInfoDTO = new PartInfoDTO();
                    partInfoDTO.setHref(partInfo.getHref());

                    // Map other properties as needed
                    // Map description if exists
                    if (partInfo.getDescription() != null) {
                        DescriptionDTO descriptionDTO = new DescriptionDTO();
                        descriptionDTO.setValue(partInfo.getDescription().getValue());
                        descriptionDTO.setLang(partInfo.getDescription().getLang());
                        partInfoDTO.setDescription(descriptionDTO);
                    }

                    // Map part properties if exist
                    final Ebms3PartProperties ebms3PartProperties = partInfo.getPartProperties();
                    if (ebms3PartProperties != null) {
                        final Set<Ebms3Property> ebms3Properties = ebms3PartProperties.getProperties();
                        if (CollectionUtils.isNotEmpty(ebms3Properties)) {
                            PartPropertiesDTO partPropertiesDTO = new PartPropertiesDTO();
                            Set<PropertyDTO> partPropertyDTOSet = new HashSet<>();

                            ebms3Properties.forEach(property -> {
                                PropertyDTO propertyDTO = new PropertyDTO();
                                propertyDTO.setName(property.getName());
                                propertyDTO.setValue(property.getValue());
                                propertyDTO.setType(property.getType());

                                partPropertyDTOSet.add(propertyDTO);
                            });

                            partPropertiesDTO.setProperty(partPropertyDTOSet);
                            partInfoDTO.setPartProperties(partPropertiesDTO);
                        }
                    }
                    partInfoDTOSet.add(partInfoDTO);
                });

                payloadInfoDTO.setPartInfo(partInfoDTOSet);
            }

            userMessageDTO.setPayloadInfo(payloadInfoDTO);
        }

        // Map MPC
        userMessageDTO.setMpc(ebms3UserMessage.getMpc());

        return userMessageDTO;
    }
}
