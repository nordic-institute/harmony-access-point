package eu.domibus.plugin.ws.backend.rules;

import eu.domibus.plugin.ws.backend.WSBackendMessageType;
import eu.domibus.plugin.ws.backend.reliability.strategy.WSPluginRetryStrategyType;
import org.apache.commons.lang3.StringUtils;

import java.util.List;

import static org.apache.commons.lang3.StringUtils.trim;

/**
 * @author François Gautier
 * @since 5.0
 */
public class WSPluginDispatchRuleBuilder {
    private String description;
    private String recipient;
    private String action;
    private String serviceType;
    private String serviceValue;
    private String ruleName;
    private String endpoint;
    private List<WSBackendMessageType> types;
    private String retry;
    private Integer retryTimeout;
    private Integer retryCount;
    private WSPluginRetryStrategyType retryStrategy;

    public WSPluginDispatchRule build() {
        return new WSPluginDispatchRule(
                description,
                recipient,
                action,
                serviceType,
                serviceValue,
                ruleName,
                endpoint,
                types,
                retry,
                retryTimeout,
                retryCount,
                retryStrategy);
    }

    public WSPluginDispatchRuleBuilder(String ruleName) {
        this.ruleName = ruleName;
    }

    public String getRuleName() {
        return ruleName;
    }

    public WSPluginDispatchRuleBuilder withEndpoint(String endpoint) {
        this.endpoint = trim(endpoint);
        return this;
    }

    public WSPluginDispatchRuleBuilder withDescription(String description) {
        this.description = trim(description);
        return this;
    }

    public WSPluginDispatchRuleBuilder withRecipient(String recipient) {
        this.recipient = trim(recipient);
        return this;
    }

    public WSPluginDispatchRuleBuilder withAction(String action) {
        this.action = trim(action);
        return this;
    }

    public WSPluginDispatchRuleBuilder withServiceType(String serviceType) {
        this.serviceType = trim(serviceType);
        return this;
    }

    public WSPluginDispatchRuleBuilder withServiceValue(String serviceValue) {
        this.serviceValue = trim(serviceValue);
        return this;
    }

    public WSPluginDispatchRuleBuilder withType(List<WSBackendMessageType> types) {
        this.types = types;
        return this;
    }

    public WSPluginDispatchRuleBuilder withRetry(String retry) {
        this.retry = trim(retry);
        return this;
    }

    public WSPluginDispatchRuleBuilder withRetryTimeout(int retryTimeout) {
        this.retryTimeout = retryTimeout;
        return this;
    }

    public WSPluginDispatchRuleBuilder withRetryCount(int retryCount) {
        this.retryCount = retryCount;
        return this;
    }

    public WSPluginDispatchRuleBuilder withRetryStrategy(WSPluginRetryStrategyType strategy) {
        this.retryStrategy = strategy;
        return this;
    }
}
