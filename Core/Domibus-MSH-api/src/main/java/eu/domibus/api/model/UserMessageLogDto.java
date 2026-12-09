package eu.domibus.api.model;

import org.apache.commons.lang3.BooleanUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * @author idragusa
 * @since 4.2
 */
public class UserMessageLogDto {

    public static final String ENTITY_ID = "m_entity_id";
    public static final String MESSAGE_ID = "m_id";
    public static final String MESSAGE_ROLE = "m_role";
    public static final String TEST_MESSAGE = "m_test_message";
    public static final String MESSAGE_BACKEND = "m_backend";
    public static final String PROP_VALUE = "p_value";
    public static final String PROP_NAME = "p_name";

    protected Long entityId;
    protected String messageId;
    protected Boolean testMessage;
    protected String backend;
    protected MSHRole mshRole;

    protected String action;

    protected String serviceType;

    protected String serviceValue;

    private Map<String, String> properties = new HashMap<>();

    public UserMessageLogDto(Long entityId, String messageId, MSHRole mshRole) {
        this.entityId = entityId;
        this.messageId = messageId;
        this.mshRole = mshRole;
    }

    public UserMessageLogDto(Long entityId, String messageId, String backend) {
        this.entityId = entityId;
        this.messageId = messageId;
        this.backend = backend;
    }

    public UserMessageLogDto(Long entityId, String messageId, String backend, String action, String serviceType, String serviceValue) {
        this(entityId, messageId, backend);
        this.action = action;
        this.serviceType = serviceType;
        this.serviceValue = serviceValue;
    }

    public UserMessageLogDto(Long entityId, String messageId, String backend, MessageProperty prop) {
        this.entityId = entityId;
        this.messageId = messageId;
        this.backend = backend;
        if (prop != null) {
            properties.put(prop.getName(), prop.getValue());
        }
    }

    public UserMessageLogDto(Long entityId, String messageId, String backend, String action, String serviceType, String serviceValue, MessageProperty prop) {
        this(entityId, messageId, backend, prop);
        this.action = action;
        this.serviceType = serviceType;
        this.serviceValue = serviceValue;
    }

    public UserMessageLogDto(Object[] tuple, Map<String, Integer> aliasToIndexMap) {
        this.entityId = (Long) getObjectNullSafe(tuple, aliasToIndexMap, ENTITY_ID);
        this.messageId = (String) getObjectNullSafe(tuple, aliasToIndexMap, MESSAGE_ID);
        this.mshRole = (MSHRole) getObjectNullSafe(tuple, aliasToIndexMap, MESSAGE_ROLE);
        Object subtype = getObjectNullSafe(tuple, aliasToIndexMap, TEST_MESSAGE);
        if (subtype != null) {
            this.testMessage = (Boolean) subtype;
        }
        this.backend = (String) getObjectNullSafe(tuple, aliasToIndexMap, MESSAGE_BACKEND);
    }

    private Object getObjectNullSafe(Object[] tuple, Map<String, Integer> aliasToIndexMap, String entityId) {
        Integer integer = aliasToIndexMap.get(entityId);
        if (integer == null) {
            return null;
        }
        return tuple[integer];
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageid(String messageId) {
        this.messageId = messageId;
    }

    public String getBackend() {
        return backend;
    }

    public void setBackend(String backend) {
        this.backend = backend;
    }

    public boolean isTestMessage() {
        return BooleanUtils.toBoolean(testMessage);
    }

    public void setProperties(Map<String, String> properties) {
        this.properties = properties;
    }

    public Map<String, String> getProperties() {
        return properties;
    }

    public Long getEntityId() {
        return entityId;
    }

    public void setEntityId(Long entityId) {
        this.entityId = entityId;
    }

    public MSHRole getMshRole() {
        return mshRole;
    }

    public void setMshRole(MSHRole mshRole) {
        this.mshRole = mshRole;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getServiceType() {
        return serviceType;
    }

    public void setServiceType(String serviceType) {
        this.serviceType = serviceType;
    }

    public String getServiceValue() {
        return serviceValue;
    }

    public void setServiceValue(String serviceValue) {
        this.serviceValue = serviceValue;
    }

    @Override
    public String toString() {
        return "UserMessageLogDto{" +
                "entityId=" + entityId +
                ", messageId='" + messageId + '\'' +
                ", testMessage=" + testMessage +
                ", backend='" + backend + '\'' +
                ", mshRole=" + mshRole +
                '}';
    }
}
