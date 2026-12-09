package eu.domibus.plugin.ws.backend.rules;

import eu.domibus.common.MessageEvent;
import eu.domibus.messaging.MessageConstants;

import java.util.Objects;

import static org.apache.commons.lang3.StringUtils.isBlank;

/**
 * @author Ion Perpegel
 * @since 5.2
 */
public class WSPluginDispatchCriteria {

    private final String action;
    private final String recipient;
    private final String serviceType;
    private final String serviceValue;

    public WSPluginDispatchCriteria(String action,
                                    String recipient,
                                    String serviceType,
                                    String serviceValue) {
        this.action = action;
        this.recipient = recipient;
        this.serviceType = serviceType;
        this.serviceValue = serviceValue;
    }

    public static WSPluginDispatchCriteria from(MessageEvent messageEvent) {
        String action = messageEvent.getProps().get(MessageConstants.ACTION);
        String recipient = messageEvent.getProps().get(MessageConstants.FINAL_RECIPIENT);
        String serviceType = messageEvent.getProps().get(MessageConstants.SERVICE_TYPE);
        String serviceValue = messageEvent.getProps().get(MessageConstants.SERVICE);
        return new WSPluginDispatchCriteria(
                action,
                recipient,
                serviceType,
                serviceValue
        );
    }

    public String getAction() {
        return action;
    }

    public String getRecipient() {
        return recipient;
    }

    public String getServiceType() {
        return serviceType;
    }

    public String getServiceValue() {
        return serviceValue;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        WSPluginDispatchCriteria that = (WSPluginDispatchCriteria) o;
        return Objects.equals(action, that.action) &&
                Objects.equals(recipient, that.recipient) &&
                Objects.equals(serviceType, that.serviceType) &&
                Objects.equals(serviceValue, that.serviceValue);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(action, recipient, serviceType, serviceValue);
    }

    @Override
    public String toString() {
        return "WSPluginDispatchRule{" +
                "action='" + action + '\'' +
                ", recipient='" + recipient + '\'' +
                ", serviceType='" + serviceType + '\'' +
                ", serviceValue='" + serviceValue + '\'' +
                '}';
    }
}
