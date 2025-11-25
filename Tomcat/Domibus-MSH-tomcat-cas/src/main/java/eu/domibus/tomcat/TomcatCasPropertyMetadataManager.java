package eu.domibus.tomcat;

import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.ext.domain.Module;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * @author Sebastian-Ion TINCU
 * @since 5.2
 * <p>
 * Property manager for the Tomcat CAS specific properties.
 */
@Service
public class TomcatCasPropertyMetadataManager extends TomcatCommonPropertyMetadataManager {
    private Map<String, DomibusPropertyMetadata> allProperties;

    private Map<String, DomibusPropertyMetadata> myProperties = Arrays.stream(new String[]{
                    DOMIBUS_SSO_CAS_URL,
                    DOMIBUS_SSO_CAS_CALLBACK_URL,
                    DOMIBUS_SSO_CAS_TOKEN_VALIDATION_URL,
                    DOMIBUS_SSO_CAS_MAPPINGS_PREFIX,
                    DOMIBUS_SSO_CAS_MAPPINGS_USER_ROLES,
                    DOMIBUS_SSO_CAS_MAPPINGS_DOMAINS,
            })
            .map(name -> DomibusPropertyMetadata.getReadOnlyGlobalProperty(name, Module.TOMCAT_ECAS))
            .collect(Collectors.toMap(x -> x.getName(), x -> x));


    public TomcatCasPropertyMetadataManager() {
        super(Module.TOMCAT_ECAS);
    }

    @Override
    public synchronized Map<String, DomibusPropertyMetadata> getKnownProperties() {
        if (allProperties == null) {
            allProperties = new HashMap<>();
            allProperties.putAll(super.getKnownProperties());
            allProperties.putAll(myProperties);
        }
        return allProperties;
    }
}
