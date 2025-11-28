package eu.domibus.plugin.ws.backend.dispatch;

import eu.domibus.plugin.ws.backend.rules.WSPluginDispatchCriteria;
import eu.domibus.plugin.ws.backend.rules.WSPluginDispatchRule;

import java.util.List;

/**
 * @author François Gautier
 * @version 5.0
 */
public class RulesPerDispatchCriteria {
    WSPluginDispatchCriteria dispatchCriteria;
    List<WSPluginDispatchRule> rules;

    public RulesPerDispatchCriteria(WSPluginDispatchCriteria dispatchCriteria, List<WSPluginDispatchRule> rules) {
        this.dispatchCriteria = dispatchCriteria;
        this.rules = rules;
    }

    public WSPluginDispatchCriteria getDispatchCriteria() {
        return dispatchCriteria;
    }

    public List<WSPluginDispatchRule> getRules() {
        return rules;
    }

}
