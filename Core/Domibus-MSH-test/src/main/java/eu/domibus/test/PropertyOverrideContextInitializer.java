package eu.domibus.test;

import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.core.configuration.DomibusConfigurationProviderFileSystem;
import eu.domibus.core.logging.LogbackLoggingConfigurator;
import eu.domibus.core.property.DomibusPropertiesPropertySource;
import eu.domibus.core.property.HarmonyMultitenancyDetermination;
import eu.domibus.core.property.env.HarmonyBootstrapRead;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.spring.DomibusApplicationInitializerHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.HarmonyWitnessDatasource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.test.context.support.TestPropertySourceUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * @author Cosmin Baciu
 * @since 4.2
 */
public class PropertyOverrideContextInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PropertyOverrideContextInitializer.class);

    private static final String FIXTURE_FLOOR_SOURCE_NAME = "testFixtureFloor";
    private static final String FIXTURE_FILE_NAME = "domibus.properties";
    private static final String DOMAINS_DIRECTORY_NAME = "domains";
    private static final String DOMAIN_FIXTURE_SUFFIX = "-domibus.properties";

    @Override
    public void initialize(ConfigurableApplicationContext configurableApplicationContext) {
        ConfigurableEnvironment configurableEnvironment = configurableApplicationContext.getEnvironment();

        String domibusConfigLocation = System.getProperty("domibus.config.location");

        DomibusConfigurationProviderFileSystem domibusConfigurationProvider = new DomibusConfigurationProviderFileSystem();
        domibusConfigurationProvider.initialize();

        configureLogging(domibusConfigLocation);

        // the floor is read and its determinant published before the property sources are built,
        // because building them computes the multitenancy determination
        Properties fixtureFloor = readFixtureFloor(domibusConfigLocation);
        relocateInlinedTestProperties(configurableEnvironment, fixtureFloor);
        applyWitnessKeyLocation(fixtureFloor);
        publishTenancyDeterminant(fixtureFloor);

        // the boot snapshot over the carriers and indexes the failsafe configuration puts in the
        // process environment the way the real resolve publishes them: the pre-context reads and the
        // ladder both go through its environment tiers, as in production
        HarmonyProvenance provenance = HarmonyProvenance.fromBootIndexes();
        HarmonyMultitenancyDetermination multitenancyDetermination =
                HarmonyMultitenancyDetermination.fromBootstrap(new HarmonyBootstrapRead(provenance));

        DomibusApplicationInitializerHelper initializerHelper = new DomibusApplicationInitializerHelper();
        DomibusPropertiesPropertySource domibusPropertiesPropertySource;
        try {
            domibusPropertiesPropertySource = initializerHelper.createDomibusPropertiesPropertySource(
                    domibusConfigurationProvider, multitenancyDetermination.isMultiTenant());
        } catch (IOException fixtureFailure) {
            // a fixture without its property sources produces confusing downstream failures: refuse
            throw new UncheckedIOException("Could not build the test property sources", fixtureFailure);
        }
        // the production ladder whole. The store registers empty. A test context is not the
        // production root context, so its refresh loads nothing: a test that needs stored rows
        // loads the store itself.
        initializerHelper.configurePropertySources(configurableEnvironment, domibusPropertiesPropertySource,
                provenance);
        // the fixture floor sits directly above the shipped factory bag, so fixture values beat
        // production defaults and every source above the floor keeps its meaning.
        configurableEnvironment.getPropertySources().addBefore(DomibusPropertiesPropertySource.NAME,
                new PropertiesPropertySource(FIXTURE_FLOOR_SOURCE_NAME, fixtureFloor));

        initializerHelper.registerHarmonySingletons(configurableApplicationContext, provenance, multitenancyDetermination);
    }

    /**
     * The integration-test fixture that the build stages into every module's configuration
     * directory: {@code domibus.properties} plus one file per domain directory. Production does not
     * read those files as configuration sources, so a test context that wants them registers them
     * itself. A missing file is skipped, an unreadable one refuses, because a fixture that silently
     * loads half its values produces failures nobody can attribute.
     */
    private Properties readFixtureFloor(String domibusConfigLocation) {
        Properties fixtureFloor = new Properties();
        if (StringUtils.isBlank(domibusConfigLocation)) {
            LOG.info("No configuration directory is staged, so the test fixture floor stays empty");
            return fixtureFloor;
        }
        loadFixture(fixtureFloor, Path.of(domibusConfigLocation, FIXTURE_FILE_NAME));
        Path domainsDirectory = Path.of(domibusConfigLocation, DOMAINS_DIRECTORY_NAME);
        if (Files.isDirectory(domainsDirectory)) {
            try (Stream<Path> domains = Files.list(domainsDirectory)) {
                domains.filter(Files::isDirectory).forEach(domain ->
                        loadFixture(fixtureFloor, domain.resolve(domain.getFileName().toString() + DOMAIN_FIXTURE_SUFFIX)));
            } catch (IOException unreadableDomains) {
                throw new UncheckedIOException("Could not list the test domain fixtures at " + domainsDirectory,
                        unreadableDomains);
            }
        }
        LOG.info("Test fixture floor loaded from [{}] with [{}] entries", domibusConfigLocation, fixtureFloor.size());
        return fixtureFloor;
    }

    /**
     * The properties a test class declares inline through {@code @TestPropertySource} join the
     * fixture floor and leave the top of the environment. Spring places them first, above the
     * store, where no tier of the production ladder lets a runtime write past them: a test that
     * starts its context with one value and sets another through the property provider would
     * write a store row the ladder never serves. On the floor an inline value is a fixture value
     * like the staged files' (inline wins over a file entry), the store overrides
     * it as it overrides any fixture, and every source above the floor keeps its meaning. The
     * file-based test property sources stay where Spring places them.
     */
    private void relocateInlinedTestProperties(ConfigurableEnvironment configurableEnvironment, Properties fixtureFloor) {
        MutablePropertySources propertySources = configurableEnvironment.getPropertySources();
        PropertySource<?> inlined = propertySources.remove(TestPropertySourceUtils.INLINED_PROPERTIES_PROPERTY_SOURCE_NAME);
        if (!(inlined instanceof EnumerablePropertySource<?> entries)) {
            return;
        }
        for (String name : entries.getPropertyNames()) {
            fixtureFloor.setProperty(name, String.valueOf(entries.getProperty(name)));
        }
        LOG.info("Relocated [{}] inlined test properties onto the fixture floor", entries.getPropertyNames().length);
    }

    private void loadFixture(Properties fixtureFloor, Path fixture) {
        if (!Files.exists(fixture)) {
            LOG.debug("No test fixture at [{}]", fixture);
            return;
        }
        try (InputStream fixtureStream = Files.newInputStream(fixture)) {
            fixtureFloor.load(fixtureStream);
        } catch (IOException unreadableFixture) {
            throw new UncheckedIOException("Could not read the test fixture at " + fixture, unreadableFixture);
        }
        LOG.debug("Test fixture read from [{}]", fixture);
    }

    /**
     * In witness mode every module runs against one real configuration store, so the global
     * property-encryption key has to be one too: with a key per module the start refuses on
     * encrypted rows whose key is missing. This sets the global key location the witness names, see
     * {@link HarmonyWitnessDatasource#keyLocation}.
     *
     * <p>The witness owns the location and its lifecycle. The Access Point still creates the key
     * there, nothing is seeded, and no encrypted value is touched.
     *
     * <p>Only the global name is set, and only on the fixture floor, which already beats the
     * shipped factory bag while leaving every source above it untouched. The qualified per-domain
     * locations are deliberately left alone, and outside witness mode nothing is added at all, so
     * the ordinary embedded integration suite is unaffected.
     */
    private void applyWitnessKeyLocation(Properties fixtureFloor) {
        if (!HarmonyWitnessDatasource.isSelected()) {
            return;
        }
        String keyLocation = HarmonyWitnessDatasource.keyLocation();
        fixtureFloor.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_ENCRYPTION_KEY_LOCATION,
                keyLocation);
        LOG.info("Witness mode: the global property-encryption key directory is [{}]", keyLocation);
    }

    /**
     * The multitenancy determination is computed before the Spring context exists, over a read
     * discipline no Spring property source can feed, so the fixture's own general schema is
     * published as a system property for it. The guard leaves an existing value alone, which is how
     * the test datasource keeps publishing the timestamped schema that isolates each module.
     */
    private void publishTenancyDeterminant(Properties fixtureFloor) {
        String generalSchema = fixtureFloor.getProperty(DomainService.GENERAL_SCHEMA_PROPERTY);
        if (StringUtils.isNotBlank(generalSchema)
                && System.getProperty(DomainService.GENERAL_SCHEMA_PROPERTY) == null) {
            System.setProperty(DomainService.GENERAL_SCHEMA_PROPERTY, generalSchema);
            LOG.info("Published the fixture general schema [{}] for the pre-context determination", generalSchema);
        }
    }

    protected void configureLogging(String domibusConfigLocation) {
        try {
            //we need to initialize the logging before Spring is being initialized
            LogbackLoggingConfigurator logbackLoggingConfigurator = new LogbackLoggingConfigurator(domibusConfigLocation, false);
            logbackLoggingConfigurator.configureLogging();
        } catch (RuntimeException e) {
            //logging configuration problems should not prevent the application to startup
            LOG.warn("Error occurred while configuring logging", e);
        }
    }
}
