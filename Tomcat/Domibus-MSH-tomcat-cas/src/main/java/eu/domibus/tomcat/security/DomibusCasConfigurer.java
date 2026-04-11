package eu.domibus.tomcat.security;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.security.configuration.SecurityExternalAuthProviderCondition;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.cas.ServiceProperties;
import org.springframework.security.cas.authentication.CasAuthenticationProvider;
import org.springframework.security.cas.web.CasAuthenticationEntryPoint;
import org.springframework.security.cas.web.CasAuthenticationFilter;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * The purpose of the class is to set up Domibus to use CAS
 *
 * @author Sebastian-Ion TINCU
 * @since 5.2
 */
@Conditional(SecurityExternalAuthProviderCondition.class)
@Configuration
public class DomibusCasConfigurer {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusCasConfigurer.class);

    public static final String CAS_ENDPOINT_PATH = "/sso/login/cas";

    public static final String CAS_AUTHENTICATION_MANAGER = "authenticationManagerForCas";

    public static final String CAS_AUTHENTICATION_FILTER = "casAuthenticationFilter";

    public static final String CAS_AUTHENTICATION_ENTRY_POINT = "casAuthenticationEntryPoint";

    public static final String CAS_AUTHENTICATION_PROVIDER = "casAuthenticationProvider";

    private static final String CAS_PARAMETER_GROUPS = "groups";

    private static final String CAS_PARAMETER_USER_DETAILS = "userDetails";

    private final DomibusPropertyProvider domibusPropertyProvider;

    public DomibusCasConfigurer(DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    @Bean(name = CAS_AUTHENTICATION_MANAGER)
    public AuthenticationManager authenticationManagerBean(@Qualifier(CAS_AUTHENTICATION_PROVIDER) CasAuthenticationProvider casAuthenticationProvider) {
        return new ProviderManager(casAuthenticationProvider);
    }

    /**
     * Configure CAS ServiceProperties
     *
     * @return ServiceProperties - Bean which stores properties related to this SMP CAS service.
     */
    @Bean
    public ServiceProperties casServiceProperties() {
        String path = domibusPropertyProvider.getProperty(DOMIBUS_SSO_CAS_CALLBACK_URL);

        ServiceProperties serviceProperties = new ServiceProperties();
        serviceProperties.setArtifactParameter(ServiceProperties.DEFAULT_CAS_ARTIFACT_PARAMETER);
        serviceProperties.setService(path);
        serviceProperties.setAuthenticateAllArtifacts(true);
        LOG.info("Configured CAS ServiceProperties with callback URL: [{}]", serviceProperties.getService());
        return serviceProperties;
    }

    @Bean
    public DomibusCas20ServiceTicketValidator casServiceTicketValidator() {
        String casUrl = domibusPropertyProvider.getProperty(DOMIBUS_SSO_CAS_URL);
        String casTokenValidationSuffix = domibusPropertyProvider.getProperty(DOMIBUS_SSO_CAS_TOKEN_VALIDATION_URL);

        DomibusCas20ServiceTicketValidator validator = new DomibusCas20ServiceTicketValidator(casUrl, casTokenValidationSuffix);
        validator.setCustomParameters(getCustomParameters());
        validator.setRenew(false);
        return validator;
    }

    /**
     * Generate properties for DomibusCas20ServiceTicketValidator
     *
     * @return CAS properties
     */
    private Map<String, String> getCustomParameters() {
        Map<String, String> map = new HashMap<>();
        // always return details
        map.put(CAS_PARAMETER_USER_DETAILS, "true");
        map.putAll(domibusPropertyProvider.getSemicolonSeparatedPropertyValuesMap(DOMIBUS_SSO_CAS_TOKEN_VALIDATION_PARAMS));

        Set<String> groupList = getCasGroupMappings();
        if (!groupList.isEmpty()) {
            map.put(CAS_PARAMETER_GROUPS, String.join(",", groupList));
        }
        LOG.debug("Set ticket validation parameters: [{}]", map);
        return map;
    }

    private Set<String> getCasGroupMappings() {
        final Map<String, String> userRoleMappings = domibusPropertyProvider.getSemicolonSeparatedPropertyValuesMap(DOMIBUS_SSO_CAS_MAPPINGS_USER_ROLES);
        final Map<String, String> domainMappings = domibusPropertyProvider.getSemicolonSeparatedPropertyValuesMap(DOMIBUS_SSO_CAS_MAPPINGS_DOMAINS);
        return Stream.of(userRoleMappings.keySet(),  domainMappings.keySet())
                .flatMap(Set::stream)
                .collect(Collectors.toSet());
    }

    /**
     * The authentication provider that integrates with CAS.
     */
    @Bean(CAS_AUTHENTICATION_PROVIDER)
    public CasAuthenticationProvider casAuthenticationProvider(ServiceProperties serviceProperties,
                                                               DomibusCas20ServiceTicketValidator serviceTicketValidator,
                                                               DomibusCasUserService domibusCasUserService) {
        CasAuthenticationProvider provider = new CasAuthenticationProvider();
        provider.setServiceProperties(serviceProperties);
        provider.setTicketValidator(serviceTicketValidator);
        provider.setAuthenticationUserDetailsService(domibusCasUserService);
        provider.setKey("DOMIBUS_CAS_KEY_" + UUID.randomUUID()); // a key is required so CasAuthenticationProvider can identify tokens it previously authenticated
        return provider;
    }

    @Bean(CAS_AUTHENTICATION_ENTRY_POINT)
    public CasAuthenticationEntryPoint casAuthenticationEntryPoint(ServiceProperties serviceProperties) {
        String casUrl = domibusPropertyProvider.getProperty(DOMIBUS_SSO_CAS_URL);

        CasAuthenticationEntryPoint entryPoint = new CasAuthenticationEntryPoint();
        entryPoint.setLoginUrl(casUrl);
        entryPoint.setServiceProperties(serviceProperties);
        LOG.info("Configured CAS CasAuthenticationEntryPoint Url: [{}]", entryPoint.getLoginUrl());
        return entryPoint;
    }

    /**
     * Create CAS filter to processes a CAS service ticket
     *
     * @param authenticationManager the authentication manager to use for processing the CAS service ticket
     * @return Filter that processes CAS authentication requests
     */
    @Bean(CAS_AUTHENTICATION_FILTER)
    public CasAuthenticationFilter casAuthenticationFilter(@Qualifier(CAS_AUTHENTICATION_MANAGER) AuthenticationManager authenticationManager,
                                                           ServiceProperties serviceProperties) {
        CasAuthenticationFilter filter = new CasAuthenticationFilter();
        filter.setFilterProcessesUrl(CAS_ENDPOINT_PATH);
        filter.setServiceProperties(serviceProperties);
        filter.setAuthenticationManager(authenticationManager);
        filter.setAuthenticationFailureHandler(rethrowAuthenticationFailureHandler());
        LOG.info("Created CAS Filter: [{}] with the properties: [{}]", filter.getClass().getSimpleName(), casServiceProperties().getArtifactParameter());
        return filter;
    }

    @Bean
    public AuthenticationFailureHandler rethrowAuthenticationFailureHandler() {
        return (request, response, exception) -> {
            // Re‑throw so the exception propagates up the filter chain to the exception translation filter
            LOG.trace("Triggering CAS Authentication");
            throw exception;
        };
    }
}
