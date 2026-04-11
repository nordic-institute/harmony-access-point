package eu.domibus.tomcat;

import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.ext.domain.Module;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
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

    private Map<String, DomibusPropertyMetadata> myProperties = Arrays.asList(
                    DomibusPropertyMetadata.getGlobalProperty(DOMIBUS_SSO_CAS_URL, DomibusPropertyMetadata.Type.URI),
                    DomibusPropertyMetadata.getGlobalProperty(DOMIBUS_SSO_CAS_CALLBACK_URL, DomibusPropertyMetadata.Type.URI),
                    DomibusPropertyMetadata.getGlobalProperty(DOMIBUS_SSO_CAS_TOKEN_VALIDATION_URL, DomibusPropertyMetadata.Type.URI),
                    DomibusPropertyMetadata.getGlobalProperty(DOMIBUS_SSO_CAS_TOKEN_VALIDATION_PARAMS, DomibusPropertyMetadata.Type.SEMICOLON_SEPARATED_MAP),
                    DomibusPropertyMetadata.getGlobalProperty(DOMIBUS_SSO_CAS_MAPPINGS_PREFIX, DomibusPropertyMetadata.Type.STRING),
                    DomibusPropertyMetadata.getGlobalProperty(DOMIBUS_SSO_CAS_MAPPINGS_USER_ROLES, DomibusPropertyMetadata.Type.SEMICOLON_SEPARATED_MAP),
                    DomibusPropertyMetadata.getGlobalProperty(DOMIBUS_SSO_CAS_MAPPINGS_DOMAINS, DomibusPropertyMetadata.Type.SEMICOLON_SEPARATED_MAP)
            ).stream().collect(Collectors.toMap(DomibusPropertyMetadata::getName, Function.identity()));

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
