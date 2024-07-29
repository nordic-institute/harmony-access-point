package eu.domibus.core.spring;

import com.google.common.collect.Sets;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.plugin.PluginException;
import eu.domibus.configuration.api.DomibusConfigurationProvider;
import eu.domibus.configuration.api.DomibusResource;
import eu.domibus.core.logging.LogbackLoggingConfigurator;
import eu.domibus.core.metrics.DomibusAdminServlet;
import eu.domibus.core.metrics.HealthCheckServletContextListener;
import eu.domibus.core.metrics.MetricsServletContextListener;
import eu.domibus.core.plugin.classloader.PluginClassLoader;
import eu.domibus.core.property.DomibusPropertiesPropertySource;
import eu.domibus.core.property.DomibusPropertyConfiguration;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.config.PropertiesFactoryBean;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.jndi.JndiPropertySource;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import javax.servlet.ServletContext;
import javax.servlet.ServletRegistration;
import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Paths;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

import static eu.domibus.ext.services.DomibusPropertyManagerExt.DOMAINS_HOME;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
public class DomibusApplicationInitializerHelper {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusApplicationInitializerHelper.class);

    public static final String PLUGINS_LOCATION = "/plugins/lib";
    public static final String EXTENSIONS_LOCATION = "/extensions/lib";

    public AnnotationConfigWebApplicationContext onStartup() {
        DomibusConfigurationProviderManager domibusConfigurationProviderManager = new DomibusConfigurationProviderManager();
        final DomibusConfigurationProvider domibusConfigurationProvider = domibusConfigurationProviderManager.getConfigurationProvider();
        domibusConfigurationProvider.initialize();

        boolean singleTenancy;
        try {
            DomibusPropertiesPropertySource propertySource = createDomibusPropertiesPropertySource(domibusConfigurationProvider);
            BouncyCastleInitializer bouncyCastleInitializer = new BouncyCastleInitializer(propertySource);
            bouncyCastleInitializer.registerBouncyCastle();
            bouncyCastleInitializer.checkStrengthJurisdictionPolicyLevel();

            String generalSchemaValue = (String) propertySource.getProperty(DomainService.GENERAL_SCHEMA_PROPERTY);
            //if general schema has a non null value, we are in multi tenancy
            singleTenancy = StringUtils.isBlank(generalSchemaValue);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Error creating property source using DomibusConfigurationProvider " + domibusConfigurationProvider, e);
        }

        //get the Domibus temporary config directory
        final File domibusTempConfigDirectory = getCleanedDomibusTempConfigDirectory();

        //copy the logging configuration files to the local temporary directory
        copyLoggingConfigurationToLocalDirectory(domibusTempConfigDirectory, domibusConfigurationProvider, singleTenancy);

        //configure logback from the local temporary directory
        configureLogging(domibusTempConfigDirectory.getAbsolutePath(), singleTenancy);

        copyPluginsAndExtensionsToLocalDirectory(domibusTempConfigDirectory, domibusConfigurationProvider);

        PluginClassLoader pluginClassLoader = createPluginClassLoader(domibusTempConfigDirectory.getAbsolutePath());
        Thread.currentThread().setContextClassLoader(pluginClassLoader);

        AnnotationConfigWebApplicationContext rootContext = new AnnotationConfigWebApplicationContext();
        rootContext.register(DomibusRootConfiguration.class, DomibusSessionConfiguration.class);
        rootContext.setClassLoader(pluginClassLoader);

        try {
            configurePropertySources(rootContext.getEnvironment(), domibusConfigurationProvider);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Error configuring property sources", e);
        }

        return rootContext;
    }


    private File getCleanedDomibusTempConfigDirectory() {
        final String javaTempDir = System.getProperty("java.io.tmpdir");
        final File domibusTemporaryConfig = new File(javaTempDir, "domibusConfig");

        LOG.info("Deleting directory [{}]", domibusTemporaryConfig);
        FileUtils.deleteQuietly(domibusTemporaryConfig);

        try {
            LOG.info("Creating directory [{}]", domibusTemporaryConfig);
            FileUtils.forceMkdir(domibusTemporaryConfig);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not create directory [" + domibusTemporaryConfig + "]", e);
        }
        return domibusTemporaryConfig;
    }

    protected void configureMetrics(ServletContext servletContext) {
        servletContext.addListener(new MetricsServletContextListener());
        servletContext.addListener(new HealthCheckServletContextListener());

        ServletRegistration.Dynamic servlet = servletContext.addServlet("metrics", DomibusAdminServlet.class);
        servlet.addMapping("/metrics/*");
    }

    protected PluginClassLoader createPluginClassLoader(String domibusConfigLocation) {
        String normalizedDomibusConfigLocation = Paths.get(domibusConfigLocation).normalize().toString();
        String pluginsLocation = normalizedDomibusConfigLocation + PLUGINS_LOCATION;
        String extensionsLocation = normalizedDomibusConfigLocation + EXTENSIONS_LOCATION;

        LOG.info("Using plugins location [{}]", pluginsLocation);

        Set<File> pluginsDirectories = Sets.newHashSet(new File(pluginsLocation));
        if (StringUtils.isNotEmpty(extensionsLocation)) {
            LOG.info("Using extension location [{}]", extensionsLocation);
            pluginsDirectories.add(new File(extensionsLocation));
        }

        PluginClassLoader pluginClassLoader = null;
        try {
            pluginClassLoader = new PluginClassLoader(pluginsDirectories, Thread.currentThread().getContextClassLoader());
        } catch (MalformedURLException e) {
            throw new PluginException(DomibusCoreErrorCode.DOM_001, "Malformed URL Exception", e);
        }
        return pluginClassLoader;
    }

    private void copyPluginsAndExtensionsToLocalDirectory(File domibusTempConfigDirectory,
                                                          DomibusConfigurationProvider domibusConfigurationProvider) {
        String pluginsLocation = "plugins/lib";
        final File localPluginsLocationDirectory = new File(domibusTempConfigDirectory, pluginsLocation);

        String extensionsLocation = "extensions/lib";
        final File localExtensionLocationDirectory = new File(domibusTempConfigDirectory, extensionsLocation);

        DomibusResourceUtil domibusResourceUtil = new DomibusResourceUtil();

        final List<DomibusResource> pluginJars = domibusConfigurationProvider.findConfigurationFiles(pluginsLocation, ".jar");
        for (DomibusResource pluginJar : pluginJars) {
            final File localPluginJarFile = new File(localPluginsLocationDirectory, pluginJar.getName());
            LOG.info("Copying plugin jar to local file [{}]", localPluginJarFile);
            domibusResourceUtil.copyToFile(pluginJar, localPluginJarFile);
        }

        final List<DomibusResource> extensionJars = domibusConfigurationProvider.findConfigurationFiles(extensionsLocation, ".jar");
        for (DomibusResource extensionJar : extensionJars) {
            final File localExtensionJarFile = new File(localExtensionLocationDirectory, extensionJar.getName());
            LOG.info("Copying extension jar to local file [{}]", localExtensionJarFile);
            domibusResourceUtil.copyToFile(extensionJar, localExtensionJarFile);
        }
    }


    /**
     * Copies the main logback.xml file and the logback.xml for each domain on a temporary directory
     * These temporary logback configuration files are used to initialize logback
     */
    protected void copyLoggingConfigurationToLocalDirectory(File targetDomibusConfigTempDirectory,
                                                            DomibusConfigurationProvider domibusConfigurationProvider,
                                                            boolean singleTenancy) {
        LOG.info("Copy logback configuration file using the DomibusConfigurationProvider");
        final DomibusResource logbackResource = getLogbackFile(domibusConfigurationProvider);
        DomibusResourceUtil domibusResourceUtil = new DomibusResourceUtil();
        final File logbackTargetFile = new File(targetDomibusConfigTempDirectory + "/" + logbackResource.getName());
        domibusResourceUtil.copyToFile(logbackResource, logbackTargetFile);

        //if we are in multi tenancy
        if (!singleTenancy) {
            final List<String> domains = domibusConfigurationProvider.getDomains();
            for (String domain : domains) {
                final String domainLogbackFile = DOMAINS_HOME + "/" + domain + "/" + domain + "-logback.xml";
                LOG.info("Copy [{}] from the DomibusConfigurationProvider", domainLogbackFile);

                final DomibusResource domainLogbackFileResource = domibusConfigurationProvider.getFile(domainLogbackFile);
                if (domainLogbackFileResource != null) {
                    final File domainTargetFile = new File(targetDomibusConfigTempDirectory + "/" + domainLogbackFile);
                    domibusResourceUtil.copyToFile(logbackResource, domainTargetFile);
                }
            }
        }
    }

    protected DomibusResource getLogbackFile(DomibusConfigurationProvider domibusConfigurationProvider) {
        final String logbackTestFile = "logback-test.xml";
        try {
            LOG.info("Getting [{}] file", logbackTestFile);
            final DomibusResource logbackTestResource = domibusConfigurationProvider.getFile(logbackTestFile);
            return logbackTestResource;
        } catch (Exception e) {
            LOG.info("Couldn't find [{}] file. Trying to get [{}]", logbackTestFile, LogbackLoggingConfigurator.DEFAULT_LOGBACK_FILE_NAME);
            LOG.debug("Couldn't find [{}] file. Trying to get [{}]", logbackTestFile, LogbackLoggingConfigurator.DEFAULT_LOGBACK_FILE_NAME, e);
        }

        final DomibusResource logbackResource = domibusConfigurationProvider.getFile(LogbackLoggingConfigurator.DEFAULT_LOGBACK_FILE_NAME);
        return logbackResource;
    }


    protected void configureLogging(String domibusConfigLocation,
                                    boolean singleTenancy) {
        try {
            //we need to initialize the logging before Spring is being initialized
            LogbackLoggingConfigurator logbackLoggingConfigurator = new LogbackLoggingConfigurator(domibusConfigLocation, singleTenancy);
            logbackLoggingConfigurator.configureLogging();
        } catch (RuntimeException e) {
            //logging configuration problems should not prevent the application to startup
            LOG.warn("Error occurred while configuring logging", e);
        }
    }

    protected void configurePropertySources(ConfigurableEnvironment configurableEnvironment,
                                            DomibusConfigurationProvider domibusConfigurationProvider) throws IOException {
        MutablePropertySources propertySources = configurableEnvironment.getPropertySources();

        DomibusPropertiesPropertySource updatedDomibusProperties = createUpdatedDomibusPropertiesSource();
        propertySources.addFirst(updatedDomibusProperties);

//        MapPropertySource domibusConfigLocationSource = createDomibusConfigLocationSource(domibusConfigurationProvider);
//        propertySources.addAfter(updatedDomibusProperties.getName(), domibusConfigLocationSource);

        DomibusPropertiesPropertySource domibusPropertiesPropertySource = createDomibusPropertiesPropertySource(domibusConfigurationProvider);
        propertySources.addLast(domibusPropertiesPropertySource);

        Set<PropertySource> toRemove = propertySources.stream()
                .filter(ps -> ps instanceof JndiPropertySource)
                .collect(Collectors.toSet());
        toRemove.forEach(ps -> {
            LOG.debug("Removing Jndi property source: [{}]", ps.getName());
            propertySources.remove(ps.getName());
        });
    }

    public DomibusPropertiesPropertySource createDomibusPropertiesPropertySource(DomibusConfigurationProvider domibusConfigurationProvider) throws IOException {
        PropertiesFactoryBean propertiesFactoryBean = new DomibusPropertyConfiguration().domibusProperties(domibusConfigurationProvider);
        propertiesFactoryBean.setSingleton(false);
        Properties properties = propertiesFactoryBean.getObject();
        return new DomibusPropertiesPropertySource(DomibusPropertiesPropertySource.NAME, properties);
    }

   /* protected MapPropertySource createDomibusConfigLocationSource(DomibusConfigurationProvider domibusConfigurationProvider) {
        Map domibusConfigLocationMap = new HashMap();
        domibusConfigLocationMap.put(DomibusPropertyMetadataManagerSPI.DOMIBUS_CONFIG_LOCATION, domibusConfigurationProvider);
        return new MapPropertySource("domibusConfigLocationSource", domibusConfigLocationMap);
    }*/

    public DomibusPropertiesPropertySource createUpdatedDomibusPropertiesSource() {
        Properties properties = new Properties();
        return new DomibusPropertiesPropertySource(DomibusPropertiesPropertySource.UPDATED_PROPERTIES_NAME, properties);
    }

}
