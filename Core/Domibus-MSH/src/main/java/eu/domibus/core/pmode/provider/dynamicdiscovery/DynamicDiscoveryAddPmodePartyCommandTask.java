package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.cluster.Command;
import eu.domibus.api.cluster.CommandProperty;
import eu.domibus.core.clustering.CommandTask;
import eu.domibus.core.pmode.multitenancy.MultiDomainPModeProvider;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * @author Ion Perpegel
 * @since 5.2
 */
@Service
public class DynamicDiscoveryAddPmodePartyCommandTask implements CommandTask {

    private static final DomibusLogger LOGGER = DomibusLoggerFactory.getLogger(DynamicDiscoveryAddPmodePartyCommandTask.class);

    @Autowired
    MultiDomainPModeProvider multiDomainPModeProvider;

    @Override
    public boolean canHandle(String command) {
        return StringUtils.equalsIgnoreCase(Command.ADD_PMODE_PARTY, command);
    }

    @Override
    public void execute(Map<String, String> properties) {
        LOGGER.debug("Add PMode party command");

        final String pmodePartyName = properties.get(CommandProperty.PMODE_PARTY_NAME);
        if (StringUtils.isEmpty(pmodePartyName)) {
            LOGGER.debug("PMode party is empty. Nothing to add");
            return;
        }
//        final String mshRole = properties.get(CommandProperty.MSH_ROLE);
//        final String serviceValue = properties.get(CommandProperty.SERVICE_VALUE);
//        final String actionValue = properties.get(CommandProperty.ACTION_VALUE);

        PModeProvider pModeProvider = multiDomainPModeProvider.getCurrentPModeProvider();
        DynamicDiscoveryPModeProvider dynamicDiscoveryPModeProvider = (DynamicDiscoveryPModeProvider) pModeProvider;

        //add to the pMode
        dynamicDiscoveryPModeProvider.addDynamicParty(pmodePartyName);
//        multiDomainPModeProvider.getCurrentPModeProvider().addDynamicParty(pmodePartyName, MSHRole.valueOf(mshRole), serviceValue, actionValue);
    }
}
