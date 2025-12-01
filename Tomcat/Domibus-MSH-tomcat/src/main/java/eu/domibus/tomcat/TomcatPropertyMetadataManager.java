package eu.domibus.tomcat;

import eu.domibus.ext.domain.Module;
import org.springframework.stereotype.Service;

/**
 * @author Ion Perpegel
 * @since 4.2
 * <p>
 * Property manager for the Tomcat servers specific properties.
 */
@Service
public class TomcatPropertyMetadataManager extends TomcatCommonPropertyMetadataManager {

    public TomcatPropertyMetadataManager() {
        super(Module.TOMCAT);
    }
}
