package eu.domibus.core.property;

import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.configuration.spi.DomibusResourceType;
import eu.domibus.configuration.spi.SearchStrategy;
import eu.domibus.core.spring.DomibusResourceUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.environment.DomibusEnvironmentConstants;
import org.springframework.beans.factory.config.PropertiesFactoryBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

import static eu.domibus.api.property.DomibusPropertyProvider.DOMIBUS_PROPERTY_FILE;
import static eu.domibus.ext.services.DomibusPropertyManagerExt.*;

/**
 * Class responsible for configuring Domibus property sources in a specific order
 *
 * @author Cosmin Baciu
 * @since 4.2
 */
@Configuration("domibusPropertyConfiguration")
public class DomibusPropertyConfiguration {

    public static final String MULTITENANT_DOMIBUS_PROPERTIES_SUFFIX = "-domibus.properties";
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusPropertyConfiguration.class);

    @Bean("domibusDefaultProperties")
    public PropertiesFactoryBean domibusDefaultProperties() throws IOException {
        PropertiesFactoryBean result = new PropertiesFactoryBean();
        result.setIgnoreResourceNotFound(true);
        result.setFileEncoding(StandardCharsets.UTF_8.name());

        List<Resource> resources = new ArrayList<>();
        resources.add(new ClassPathResource("config/domibus-default.properties"));
        resources.add(new ClassPathResource("config/" + DOMIBUS_PROPERTY_FILE));

        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] pluginDefaultResourceList = resolver.getResources("classpath*:config/*-plugin-default.properties");
        LOG.debug("Adding the following plugin default properties files [{}]", pluginDefaultResourceList);
        resources.addAll(Arrays.asList(pluginDefaultResourceList));

        result.setLocations(resources.toArray(new Resource[0]));
        return result;
    }

    /**
     * Builds the merged factory bag: the WAR-internal defaults plus the external plugin and
     * extension property files, loaded in that order into one properties bean.
     *
     * @param domibusConfigurationProvider the Domibus configuration provider
     * @param isMultitenancy               the single pre-context multitenancy determination
     * @throws IOException in case of IO exception
     * @return the properties factory bean
     */
    public PropertiesFactoryBean domibusProperties(DomibusConfigurationManagerSpi domibusConfigurationProvider,
                                                   final boolean isMultitenancy) throws IOException {
        PropertiesFactoryBean result = new PropertiesFactoryBean();
        result.setIgnoreResourceNotFound(true);
        result.setFileEncoding(StandardCharsets.UTF_8.name());

        DomibusResourceUtil domibusResourceUtil = new DomibusResourceUtil();

        List<Resource> resources = new ArrayList<>();
        resources.add(new ClassPathResource("config/domibus-default.properties"));
        resources.add(new ClassPathResource("config/" + DOMIBUS_PROPERTY_FILE));

        // The on-disk domibus.properties is not a source here: the floor is the WAR-internal
        // classpath bag added above, operator intent arrives through the environment and console
        // edits live in the store.

        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] pluginDefaultResourceList = resolver.getResources("classpath*:config/*-plugin-default.properties");
        LOG.debug("Adding the following plugin default properties files {}", Arrays.toString(pluginDefaultResourceList));
        resources.addAll(Arrays.asList(pluginDefaultResourceList));

        Resource[] extensionsDefaultResourceList = resolver.getResources("classpath*:config/*-extension-default.properties");
        LOG.debug("Adding the following extension default properties files {}", Arrays.toString(extensionsDefaultResourceList));
        resources.addAll(Arrays.asList(extensionsDefaultResourceList));

        final ClassPathResource serverDefaultProperties = new ClassPathResource("config/" + DOMIBUS_PROPERTY_FILE);
        final InputStream inputStream = serverDefaultProperties.getInputStream();
        final Properties properties = new Properties();
        properties.load(inputStream);
        final String currentServer = properties.getProperty(DomibusEnvironmentConstants.DOMIBUS_ENVIRONMENT_SERVER_NAME);

        switch (currentServer) {
            case DomibusEnvironmentConstants.DOMIBUS_ENVIRONMENT_SERVER_TOMCAT:
                Resource[] pluginDefaultTomcatResourceList = resolver.getResources("classpath*:config/tomcat/*-plugin.properties");
                LOG.debug("Adding the following  plugin properties files for tomcat {}", Arrays.toString(pluginDefaultTomcatResourceList));
                resources.addAll(Arrays.asList(pluginDefaultTomcatResourceList));
                break;
            case DomibusEnvironmentConstants.DOMIBUS_ENVIRONMENT_SERVER_WILDFLY:
                Resource[] pluginDefaultWildflyResourceList = resolver.getResources("classpath*:config/wildfly/*-plugin.properties");
                LOG.debug("Adding the following plugin default properties files for wildfly {}", Arrays.toString(pluginDefaultWildflyResourceList));
                resources.addAll(Arrays.asList(pluginDefaultWildflyResourceList));
                break;
            case DomibusEnvironmentConstants.DOMIBUS_ENVIRONMENT_SERVER_WEBLOGIC:
                Resource[] pluginDefaultWeblogicResourceList = resolver.getResources("classpath*:config/weblogic/*-plugin.properties");
                LOG.debug("Adding the following plugin default properties files for weblogic {}", Arrays.toString(pluginDefaultWeblogicResourceList));
                resources.addAll(Arrays.asList(pluginDefaultWeblogicResourceList));
                break;
            default:
                LOG.warn("couldn't find valid server name for the plugin properties.");
        }


        final List<DomibusResource> pluginResourceList = domibusConfigurationProvider.findFiles(
                PLUGINS_CONFIG_HOME,
                "-plugin.properties",
                SearchStrategy.CURRENT_LOCATION_ENDING_WITH_PATTERN,
                new ArrayList<>(),
                DomibusResourceType.DOMIBUS_PLUGIN_PROPERTIES_FILE);
        LOG.debug("Adding the following plugin configuration files [{}]", pluginResourceList);

        for (DomibusResource pluginJarResource : pluginResourceList) {
            LOG.info("Adding plugin configuration file [{}]", pluginJarResource.getName());
            final Resource pluginConfiguration = domibusResourceUtil.domibusResourceToResource(pluginJarResource);
            resources.add(pluginConfiguration);
        }

        if (isMultitenancy) {
            final List<DomibusResource> domainPluginResourceList = domibusConfigurationProvider.findFiles(
                    PLUGINS_CONFIG_HOME + "/" + DOMAINS_HOME,
                    "-plugin.properties",
                    SearchStrategy.RECURSIVE_ENDING_WITH_PATTERN,
                    new ArrayList<>(),
                    DomibusResourceType.DOMIBUS_TENANT_PLUGIN_PROPERTIES_FILE);
            LOG.debug("Adding the following domain plugin configuration files [{}]", domainPluginResourceList);
            for (DomibusResource pluginJarResource : domainPluginResourceList) {
                LOG.info("Adding domain plugin configuration file [{}]", pluginJarResource.getLocation());
                final Resource pluginConfiguration = domibusResourceUtil.domibusResourceToResource(pluginJarResource);
                resources.add(pluginConfiguration);
            }
        }


        final List<DomibusResource> extensionResourceList = domibusConfigurationProvider.findFiles(
                EXTENSIONS_CONFIG_HOME,
                "-extension.properties",
                SearchStrategy.CURRENT_LOCATION_ENDING_WITH_PATTERN,
                new ArrayList<>(),
                DomibusResourceType.DOMIBUS_EXTENSION_PROPERTIES_FILE);
        LOG.debug("Adding the following extension configuration files [{}]", extensionResourceList);
        for (DomibusResource extensionJarResource : extensionResourceList) {
            LOG.info("Adding extension configuration file [{}]", extensionJarResource.getLocation());
            final Resource extensionConfiguration = domibusResourceUtil.domibusResourceToResource(extensionJarResource);
            resources.add(extensionConfiguration);
        }

        if (isMultitenancy) {
            final List<DomibusResource> domainExtensionResourceList = domibusConfigurationProvider.findFiles(
                    EXTENSIONS_CONFIG_HOME + "/" + DOMAINS_HOME,
                    "-extension.properties",
                    SearchStrategy.RECURSIVE_ENDING_WITH_PATTERN,
                    new ArrayList<>(),
                    DomibusResourceType.DOMIBUS_TENANT_EXTENSION_PROPERTIES_FILE);
            LOG.debug("Adding the following domain extension configuration files [{}]", domainExtensionResourceList);
            for (DomibusResource domainExtensionJarResource : domainExtensionResourceList) {
                LOG.info("Adding domain extension configuration file [{}]", domainExtensionJarResource.getLocation());
                final Resource domainExtensionConfiguration = domibusResourceUtil.domibusResourceToResource(domainExtensionJarResource);
                resources.add(domainExtensionConfiguration);
            }
        }

        result.setLocations(resources.toArray(new Resource[0]));
        return result;
    }

    @Bean
    public static PropertySourcesPlaceholderConfigurer propertySourcesPlaceholderConfigurer() {
        PropertySourcesPlaceholderConfigurer result = new PropertySourcesPlaceholderConfigurer();
        result.setFileEncoding(StandardCharsets.UTF_8.name());
        result.setIgnoreResourceNotFound(true);
        result.setIgnoreUnresolvablePlaceholders(true);
        return result;
    }
}
