package eu.domibus.plugin.fs;

import eu.domibus.plugin.BackendConnector;
import eu.domibus.test.AbstractIT;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Arrays;
import java.util.List;

public class AbstractFSPluginTestIT extends AbstractIT {

    @Autowired
    FSPluginImpl fsPlugin;


    @Override
    protected List<BackendConnector<?, ?>> getBackendConnectors() {
        return Arrays.asList(fsPlugin);
    }
}
