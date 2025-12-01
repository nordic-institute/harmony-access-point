package eu.domibus.plugin.ws.backend.rules;

import eu.domibus.plugin.ws.backend.WSBackendMessageType;
import eu.domibus.plugin.ws.backend.reliability.strategy.WSPluginRetryStrategyType;

import java.util.List;

/**
 * @author François Gautier
 * @since 5.0
 */
public class WSPluginDispatchRule {

    private final String description;
    private final String recipient;
    private final String action;
    private final String serviceType;
    private final String serviceValue;
    private final String ruleName;
    private final String endpoint;
    private final List<WSBackendMessageType> types;
    private final String retry;
    private final Integer retryTimeout;
    private final Integer retryCount;
    private final WSPluginRetryStrategyType retryStrategy;

    public WSPluginDispatchRule(String description,
                                String recipient,
                                String action,
                                String serviceType,
                                String serviceValue,
                                String ruleName,
                                String endpoint,
                                List<WSBackendMessageType> types,
                                String retry,
                                Integer retryTimeout,
                                Integer retryCount,
                                WSPluginRetryStrategyType retryStrategy) {
        this.description = description;
        this.recipient = recipient;
        this.action = action;
        this.serviceType = serviceType;
        this.serviceValue = serviceValue;
        this.ruleName = ruleName;
        this.endpoint = endpoint;
        this.types = types;
        this.retry = retry;
        this.retryTimeout = retryTimeout;
        this.retryCount = retryCount;
        this.retryStrategy = retryStrategy;
    }

    public String getDescription() {
        return description;
    }

    public String getRecipient() {
        return recipient;
    }

    public String getAction() {
        return action;
    }

    public String getServiceType() {
        return serviceType;
    }

    public String getServiceValue() {
        return serviceValue;
    }

    public String getRuleName() {
        return ruleName;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public List<WSBackendMessageType> getTypes() {
        return types;
    }

    public String getRetry() {
        return retry;
    }

    public Integer getRetryTimeout() {
        return retryTimeout;
    }

    public Integer getRetryCount() {
        return retryCount;
    }

    public WSPluginRetryStrategyType getRetryStrategy() {
        return retryStrategy;
    }

    @Override
    public String toString() {
        return "WSPluginDispatchRule{" +
                "description='" + description + '\'' +
                ", recipient='" + recipient + '\'' +
                ", action='" + action + '\'' +
                ", serviceType='" + serviceType + '\'' +
                ", serviceValue='" + serviceValue + '\'' +
                ", ruleName='" + ruleName + '\'' +
                ", types=" + types +
                ", retry='" + retry + '\'' +
                ", retryTimeout=" + retryTimeout +
                ", retryCount=" + retryCount +
                ", retryStrategy=" + retryStrategy +
                '}';
    }
}
