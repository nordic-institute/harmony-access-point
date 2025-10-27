package eu.domibus.openapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import eu.domibus.api.message.validation.UserMessageValidatorServiceDelegate;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.SecurityProfileProvider;
import eu.domibus.api.pki.SecurityProfileService;
import eu.domibus.api.util.MultiPartFileUtil;
import eu.domibus.api.scheduler.DomibusScheduler;
import eu.domibus.ext.delegate.mapper.DomibusExtMapper;
import eu.domibus.ext.services.*;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.mockito.Mockito;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Properties;

/**
 * Class contains spring MVC configuration to startup MockMVC with the spring-doc. The class generates all (mocked) beans
 * needed by the domibus REST API defined in module domibus-msh-ext-services-delegate
 *
 * @author Joze Rihtarsic
 * @since 5.0
 */

@ComponentScan(basePackages = {
        "org.springdoc",
        "org.springframework.web",
        "eu.domibus.ext.rest"})
@EnableWebMvc
@Configuration
public class OpenApiConfig {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(OpenApiConfig.class);

    public static final String OPEN_API_DOCS_URL = "/v3/api-docs";
    public static final String DOMIBUS_PROPERTIES = "domibus-swagger.properties";

    /**
     * Open api document configuration. For setting up OpenAPI info modify method below,
     *
     * @return OpenApi
     */
    @Bean
    public OpenAPI customOpenAPI() {

        Server serverDemo = new Server();
        serverDemo.setUrl("/domibus");
        serverDemo.description("Domibus services");
        Properties properties = getProperties();
        return new OpenAPI()
                .info(new Info().title("Domibus API")
                        .description(properties.getProperty("name"))
                        .version(properties.getProperty("version"))
                        .license(new License().name("EUPL 1.2")
                                .url("https://www.eupl.eu/")
                        ))
                .servers(Collections.singletonList(serverDemo));
    }

    private Properties getProperties() {
        Properties properties = new Properties();
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(DOMIBUS_PROPERTIES)) {
            if (is == null) {
                LOG.warn("[{}] not found", DOMIBUS_PROPERTIES);
            }
            properties.load(is);
        } catch (IOException e) {
            throw new IllegalStateException("Could not find the properties in file " + DOMIBUS_PROPERTIES, e);
        }
        return properties;
    }

    /**
     * Object mapper needed by the springdoc to serialize the  OpenAPI document to JSON.
     *
     * @return ObjectMapper
     */
    @Bean
    public ObjectMapper beanJacksonObjectMapper() {
        ObjectMapper jacksonObjectMapper = new ObjectMapper();
        jacksonObjectMapper.enable(SerializationFeature.INDENT_OUTPUT);
        return jacksonObjectMapper;
    }

    @Bean
    public SecurityProfileProvider securityProfileProvider() {
        return Mockito.mock(SecurityProfileProvider.class);
    }
    /**
     * Mocked beans for starting up REST API services!
     */
    @Bean
    public MessageAcknowledgeExtService beanMessageAcknowledgeExtService() {
        return Mockito.mock(MessageAcknowledgeExtService.class);
    }

    @Bean
    public DomibusMonitoringExtService beanDomibusMonitoringExtService() {
        return Mockito.mock(DomibusMonitoringExtService.class);
    }

    @Bean
    public MetricsExtService beanMetricsExtService() {
        return Mockito.mock(MetricsExtService.class);
    }

    @Bean
    public PartyExtService beanPartyExtService() {
        return Mockito.mock(PartyExtService.class);
    }

    @Bean
    public CacheExtService beanCacheExtService() {
        return Mockito.mock(CacheExtService.class);
    }

    @Bean
    public PModeExtService beanPModeExtService() {
        return Mockito.mock(PModeExtService.class);
    }

    @Bean
    public UserMessageExtService beanUserMessageExtService() {
        return Mockito.mock(UserMessageExtService.class);
    }

    @Bean
    public DomibusEArchiveExtService beanDomibusEArchiveExtService() {
        return Mockito.mock(DomibusEArchiveExtService.class);
    }

    @Bean
    public MessageMonitorExtService beanMessageMonitorExtService() {
        return Mockito.mock(MessageMonitorExtService.class);
    }

    @Bean
    public PluginUserExtService beanPluginUserExtService() {
        return Mockito.mock(PluginUserExtService.class);
    }

    @Bean
    public AuthenticationExtService beanAuthenticationExtService() {
        return Mockito.mock(AuthenticationExtService.class);
    }

    @Bean
    public PayloadExtService beanPayloadExtService() {
        return Mockito.mock(PayloadExtService.class);
    }

    @Bean
    public UserMessageValidatorServiceDelegate userMessageValidatorServiceDelegate() {
        return Mockito.mock(UserMessageValidatorServiceDelegate.class);
    }

    @Bean
    public PayloadExtService payloadExtService() {
        return Mockito.mock(PayloadExtService.class);
    }

    @Bean
    public DateExtService dateExtService() {
        return Mockito.mock(DateExtService.class);
    }

    @Bean
    public DomibusExtMapper domibusExtMapper() {
        return Mockito.mock(DomibusExtMapper.class);
    }

    @Bean
    public TLSMshTrustStoreExtService tlsMshTruststoreExtService() {
        return Mockito.mock(TLSMshTrustStoreExtService.class);
    }

    @Bean
    public TrustStoreExtService truststoreExtService() {
        return Mockito.mock(TrustStoreExtService.class);
    }

    @Bean
    public DistributedCacheExtService distributedCacheExtService() {
        return Mockito.mock(DistributedCacheExtService.class);
    }

    @Bean
    public SecurityProfileService securityProfileService() {
        return Mockito.mock(SecurityProfileService.class);
    }

    @Bean
    public MultiPartFileUtil multiPartFileUtil() {
        return Mockito.mock(MultiPartFileUtil.class);
    }

    @Bean
    DomainContextExtService domainContextExtService() {
        return Mockito.mock(DomainContextExtService.class);
    }

    @Bean
    DomibusConfigurationExtService domibusConfigurationExtService() {
        return Mockito.mock(DomibusConfigurationExtService.class);
    }

    @Bean
    public TrustedListExtService beanTrustedListExtService() {
        return Mockito.mock(TrustedListExtService.class);
    }

    @Bean
    public DomainContextProvider domainContextProvider() {
        return Mockito.mock(DomainContextProvider.class);
    }

    @Bean
    public DomibusPropertyExtService domibusPropertyExtService() {
        return Mockito.mock(DomibusPropertyExtService.class);
    }

    @Bean
    public eu.domibus.api.diagnostics.DiagnosticsService diagnosticsService() {
        return Mockito.mock(eu.domibus.api.diagnostics.DiagnosticsService.class);
    }

    @Bean
    public eu.domibus.api.property.DomibusConfigurationService domibusConfigurationService() {
        return Mockito.mock(eu.domibus.api.property.DomibusConfigurationService.class);
    }

    @Bean
    public SecurityProfileExtService securityProfileExtService() {
        return Mockito.mock(SecurityProfileExtService.class);
    }

    @Bean
    public DomibusScheduler domibusScheduler() {
        return Mockito.mock(DomibusScheduler.class);
    }
}
