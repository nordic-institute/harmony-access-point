package eu.domibus.tomcat;

import eu.domibus.ext.domain.Module;
import org.springframework.stereotype.Service;

/**
 * Test class for providing property metadata.
 *
 * @since 5.2
 * @author Sebastian-Ion TINCU
 */
@Service
public class TomcatTestPropertyMetadataManager extends TomcatCommonPropertyMetadataManager {

    public TomcatTestPropertyMetadataManager() {
        super(Module.TOMCAT);
    }
}
