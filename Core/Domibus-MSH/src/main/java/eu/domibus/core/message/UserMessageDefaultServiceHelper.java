package eu.domibus.core.message;

import eu.domibus.api.model.*;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.MessageConstants;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static eu.domibus.messaging.MessageConstants.*;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
@Component
public class UserMessageDefaultServiceHelper implements UserMessageServiceHelper {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessageDefaultServiceHelper.class);

    @Override
    public String getOriginalSender(UserMessage userMessage) {
        return getPropertyValue(userMessage, MessageConstants.ORIGINAL_SENDER);
    }

    @Override
    public String getFinalRecipientValue(UserMessage userMessage) {
        return getPropertyValue(userMessage, MessageConstants.FINAL_RECIPIENT);
    }

    @Override
    public String getFinalRecipientType(UserMessage userMessage) {
        return getPropertyType(userMessage, MessageConstants.FINAL_RECIPIENT);
    }

    protected To getTo(UserMessage userMessage) {
        if (userMessage == null
                || userMessage.getPartyInfo() == null) {
            return null;
        }
        return userMessage.getPartyInfo().getTo();
    }

    @Override
    public PartyId getPartyTo(UserMessage userMessage) {
        final To to = getTo(userMessage);
        if (to == null) {
            return null;
        }
        return to.getToPartyId();
    }

    @Override
    public String getPartyToValue(UserMessage userMessage) {
        final PartyId partyTo = getPartyTo(userMessage);
        if (partyTo == null) {
            return null;
        }
        return partyTo.getValue();
    }

    @Override
    public String getPartyToRole(UserMessage userMessage) {
        final To to = getTo(userMessage);
        if (to == null) {
            return null;
        }
        return to.getRoleValue();
    }

    protected From getFrom(UserMessage userMessage) {
        if (userMessage == null
                || userMessage.getPartyInfo() == null) {
            return null;
        }
        return userMessage.getPartyInfo().getFrom();
    }

    @Override
    public String getPartyFromRole(UserMessage userMessage) {
        final From from = getFrom(userMessage);
        if (from == null) {
            return null;
        }
        return from.getRoleValue();
    }

    @Override
    public PartyId getPartyFrom(UserMessage userMessage) {
        final From from = getFrom(userMessage);
        if (from == null) {
            return null;
        }
        return from.getFromPartyId();
    }

    @Override
    public String getPartyFromValue(UserMessage userMessage) {
        final PartyId partyFrom = getPartyFrom(userMessage);
        if (partyFrom == null) {
            return null;
        }
        return partyFrom.getValue();
    }


    @Override
    public String getPropertyValue(UserMessage userMessage, String propertyName) {
        final Property property = getProperty(userMessage, propertyName);
        if (property == null) {
            return null;
        }
        return property.getValue();
    }

    @Override
    public String getPropertyType(UserMessage userMessage, String propertyName) {
        final Property property = getProperty(userMessage, propertyName);
        if (property == null) {
            return null;
        }
        return property.getType();
    }

    protected Property getProperty(UserMessage userMessage, String propertyName) {
        if (userMessage == null || userMessage.getMessageProperties() == null) {
            return null;
        }

        for (Property property : userMessage.getMessageProperties()) {
            if (StringUtils.equalsIgnoreCase(property.getName(), propertyName)) {
                return property;
            }
        }
        return null;
    }

    @Override
    public String getService(UserMessage userMessage) {
        ServiceEntity service = userMessage.getService();
        if (service == null) {
            LOG.trace("Service is null");
            return null;
        }
        return service.getValue();
    }

    @Override
    public String getAction(UserMessage userMessage) {
        return userMessage.getActionValue();
    }

    @Override
    public Map<String, String> getProperties(UserMessage userMessage) {
        Map<String, String> result = new HashMap<>();
        if (userMessage == null) {
            LOG.trace("UserMessage not present");
            return result;
        }
        if (userMessage.getMessageProperties() == null) {
            LOG.debug("No properties found for UserMessage [{}]", userMessage.getEntityId());
            return result;
        }
        for (Property property : userMessage.getMessageProperties()) {
            result.put(property.getName(), property.getValue());
        }
        return result;
    }

    @Override
    public Map<String, String> getAllMessageAttributesAsMap(UserMessage userMessage) {
        Map<String, String> result = new HashMap<>();
        if (userMessage == null) {
            return result;
        }

        Map<String, String> props = getProperties(userMessage);
        result.putAll(props);

        final long messageEntityId = userMessage.getEntityId();
        if (messageEntityId > 0) {
            result.put(MESSAGE_ENTITY_ID, String.valueOf(messageEntityId));
        }
        result.put(ORIGINAL_SENDER, props.get(ORIGINAL_SENDER));
        result.put(FINAL_RECIPIENT, props.get(FINAL_RECIPIENT));
        result.put(REF_TO_MESSAGE_ID, userMessage.getRefToMessageId());
        result.put(CONVERSATION_ID, userMessage.getConversationId());

        final PartyId partyFrom = getPartyFrom(userMessage);
        if (partyFrom != null) {
            result.put(FROM_PARTY_ID, partyFrom.getValue());
            result.put(FROM_PARTY_TYPE, partyFrom.getType());
        }
        result.put(FROM_PARTY_ROLE, getPartyFromRole(userMessage));

        final PartyId partyTo = getPartyTo(userMessage);
        if (partyTo != null) {
            result.put(TO_PARTY_ID, partyTo.getValue());
            result.put(TO_PARTY_TYPE, partyTo.getType());
        }
        result.put(TO_PARTY_ROLE, getPartyToRole(userMessage));

        ServiceEntity service = userMessage.getService();
        if (service != null) {
            result.put(MessageConstants.SERVICE_TYPE, service.getType());
            result.put(MessageConstants.SERVICE, service.getValue());
        }
        String actionValue = userMessage.getActionValue();
        result.put(MessageConstants.ACTION, actionValue);

        MSHRoleEntity mshRole = userMessage.getMshRole();
        if (mshRole != null) {
            result.put(MSH_ROLE, mshRole.getRole().name());
        }

        return result;
    }

}
