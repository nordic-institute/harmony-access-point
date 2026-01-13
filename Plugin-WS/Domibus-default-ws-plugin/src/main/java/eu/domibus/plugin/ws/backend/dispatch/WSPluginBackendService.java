package eu.domibus.plugin.ws.backend.dispatch;

import eu.domibus.common.MessageDeletedBatchEvent;
import eu.domibus.common.MessageDeletedEvent;
import eu.domibus.common.MessageEvent;
import eu.domibus.ext.services.UserMessageExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.MessageConstants;
import eu.domibus.plugin.ws.backend.WSBackendMessageType;
import eu.domibus.plugin.ws.backend.reliability.retry.WSPluginBackendScheduleRetryService;
import eu.domibus.plugin.ws.backend.rules.WSPluginDispatchCriteria;
import eu.domibus.plugin.ws.backend.rules.WSPluginDispatchRule;
import eu.domibus.plugin.ws.backend.rules.WSPluginDispatchRulesService;
import eu.domibus.plugin.ws.property.WSPluginPropertyManager;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static eu.domibus.plugin.ws.property.WSPluginPropertyManager.PUSH_ENABLED;
import static org.apache.commons.lang3.BooleanUtils.toBoolean;
import static org.apache.cxf.common.util.CollectionUtils.isEmpty;

/**
 * @author François Gautier
 * @since 5.0
 */
@Service
public class WSPluginBackendService {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(WSPluginBackendService.class);

    final WSPluginBackendScheduleRetryService scheduleService;
    final WSPluginDispatchRulesService wsBackendRulesService;

    final UserMessageExtService userMessageExtService;
    final WSPluginPropertyManager wsPluginPropertyManager;

    public WSPluginBackendService(WSPluginBackendScheduleRetryService scheduleService,
                                  WSPluginDispatchRulesService wsBackendRulesService,
                                  WSPluginPropertyManager wsPluginPropertyManager,
                                  UserMessageExtService userMessageExtService) {
        this.scheduleService = scheduleService;
        this.wsBackendRulesService = wsBackendRulesService;
        this.userMessageExtService = userMessageExtService;
        this.wsPluginPropertyManager = wsPluginPropertyManager;
    }

    public boolean send(MessageEvent messageEvent, WSBackendMessageType messageType) {
        String pushEnabled = wsPluginPropertyManager.getKnownPropertyValue(PUSH_ENABLED);
        LOG.debug("Push to backend is: [{}]", pushEnabled);
        if (!toBoolean(pushEnabled)) {
            return false;
        }

        String finalRecipient = messageEvent.getProps().get(MessageConstants.FINAL_RECIPIENT);
        if (StringUtils.isBlank(finalRecipient)) {
            LOG.warn("No recipient found for messageId: [{}].", messageEvent.getMessageId());
            return false;
        }

        LOG.debug("Message event=[{}]", messageEvent);
        WSPluginDispatchCriteria dispatchCriteria = WSPluginDispatchCriteria.from(messageEvent);
        List<WSPluginDispatchRule> rules = wsBackendRulesService.filterRulesByCriteria(dispatchCriteria);
        LOG.debug("Rules found for criteria=[{}]: [{}]", dispatchCriteria, rules);
        if (isEmpty(rules)) {
            LOG.warn("No rules found for properties: [{}]", dispatchCriteria);
            return false;
        }

        String messageId = messageEvent.getMessageId();
        long messageEntityId = messageEvent.getMessageEntityId();
        boolean isMatchingAnyRule = false;
        for (WSPluginDispatchRule rule : rules) {
            if (rule.getTypes().contains(messageType)) {
                LOG.info("Rule [{}] found for messageType [{}] and properties [{}]", rule.getRuleName(), messageType, dispatchCriteria);
                scheduleService.schedule(messageId, messageEntityId, messageEvent.getProps(), rule, messageType);
                isMatchingAnyRule = true;
            }
        }

        return isMatchingAnyRule;
    }

    public void send(MessageDeletedBatchEvent batchEvent, WSBackendMessageType messageType) {
        Map<WSPluginDispatchCriteria, List<String>> messageIdsPerCriteria = sortMessageIdsPerFinalRecipients(batchEvent);

        List<RulesPerDispatchCriteria> rulesPerDispatchCriteria = getRulesForDispatchCriteria(messageIdsPerCriteria);
        for (RulesPerDispatchCriteria rulesForOneDispatchCriteria : rulesPerDispatchCriteria) {
            WSPluginDispatchCriteria dispatchCriteria = rulesForOneDispatchCriteria.getDispatchCriteria();
            List<String> messagesIdsForRecipient = messageIdsPerCriteria.get(dispatchCriteria);
            List<WSPluginDispatchRule> rulesForDispatchCriteria = rulesForOneDispatchCriteria.getRules();
            sendNotificationsForOneRecipient(dispatchCriteria.getRecipient(), messagesIdsForRecipient, rulesForDispatchCriteria, messageType);
        }
    }

    protected Map<WSPluginDispatchCriteria, List<String>> sortMessageIdsPerFinalRecipients(MessageDeletedBatchEvent batchEvent) {
        Map<WSPluginDispatchCriteria, List<String>> messageIdsPerRecipient = new HashMap<>();
        for (MessageDeletedEvent deleteEvent : batchEvent.getMessageDeletedEvents()) {
            addMessageIdToMap(deleteEvent, messageIdsPerRecipient);
        }
        return messageIdsPerRecipient;
    }

    protected List<RulesPerDispatchCriteria> getRulesForDispatchCriteria(Map<WSPluginDispatchCriteria, List<String>> messageIdsPerDispatchCriteria) {
        List<RulesPerDispatchCriteria> rulesPerDispatchCriteria = new ArrayList<>();
        for (WSPluginDispatchCriteria dispatchCriteria : messageIdsPerDispatchCriteria.keySet()) {
            List<WSPluginDispatchRule> rules = wsBackendRulesService.filterRulesByCriteria(dispatchCriteria);
            if (isEmpty(rules)) {
                LOG.warn("No rule found for recipient: [{}]", dispatchCriteria);
            }
            rulesPerDispatchCriteria.add(new RulesPerDispatchCriteria(dispatchCriteria, rules));
        }
        return rulesPerDispatchCriteria;
    }

    protected void sendNotificationsForOneRecipient(
            String finalRecipient,
            List<String> messageIds,
            List<WSPluginDispatchRule> rules,
            WSBackendMessageType messageType) {
        for (WSPluginDispatchRule wsPluginDispatchRule : rules) {
            sendNotificationsForOneRule(finalRecipient, messageIds, messageType, wsPluginDispatchRule);
        }
    }

    protected void sendNotificationsForOneRule(String finalRecipient, List<String> messageIds, WSBackendMessageType messageType, WSPluginDispatchRule wsPluginDispatchRule) {
        for (WSBackendMessageType type : wsPluginDispatchRule.getTypes()) {
            if (type == messageType) {
                scheduleService.schedule(messageIds, finalRecipient, wsPluginDispatchRule, messageType);
            }
        }
    }

    protected void addMessageIdToMap(MessageDeletedEvent deleteEvent, Map<WSPluginDispatchCriteria, List<String>> messageIdGroupedByRecipient) {
        String finalRecipient = deleteEvent.getProps().get(MessageConstants.FINAL_RECIPIENT);
        if (StringUtils.isBlank(finalRecipient)) {
            LOG.debug("No recipient found for deleteEvent: [{}]", deleteEvent);
            return;
        }

        WSPluginDispatchCriteria dispatchCriteria = WSPluginDispatchCriteria.from(deleteEvent);
        List<String> messageIdsPerFinalRecipient = messageIdGroupedByRecipient.get(dispatchCriteria);
        if (isEmpty(messageIdsPerFinalRecipient)) {
            messageIdsPerFinalRecipient = new ArrayList<>();
        }
        messageIdsPerFinalRecipient.add(deleteEvent.getMessageId());
        messageIdGroupedByRecipient.put(dispatchCriteria, messageIdsPerFinalRecipient);
    }
}
