package eu.domibus.core.spring;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.configuration.api.DomibusConfigurationProvider;
import eu.domibus.configuration.api.DomibusResource;
import eu.domibus.core.property.DomibusConfigLocationProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class DomibusConfigurationProviderFileSystem implements DomibusConfigurationProvider {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusConfigurationProviderFileSystem.class);

    protected String domibusConfigLocation;
    protected PathMatchingResourcePatternResolver resolver;

    @Override
    public String getName() {
        return "FileSystem";
    }

    @Override
    public void initialize() {
        String domibusConfigLocationValue = new DomibusConfigLocationProvider().getDomibusConfigLocation();
        String normalizedDomibusConfigLocation = Paths.get(domibusConfigLocationValue).normalize().toString();
        LOG.debug("Configured property [{}] with value [{}]", DomibusPropertyMetadataManagerSPI.DOMIBUS_CONFIG_LOCATION, normalizedDomibusConfigLocation);
        domibusConfigLocation = normalizedDomibusConfigLocation;

        resolver = new PathMatchingResourcePatternResolver();
    }

    @Override
    public DomibusResource getFile(String name) {
        final String absoluteLocation = getAbsoluteLocation(name);
        LOG.info("Getting Domibus resource for [{}]", absoluteLocation);

        Resource fileResource = resolver.getResource(absoluteLocation);
        try {
            final InputStream inputStream = fileResource.getInputStream();
            return new DomibusResource(name, absoluteLocation, inputStream);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not get the contents for file [" + absoluteLocation + "]", e);
        }
    }

    protected String getAbsoluteLocation(String file) {
        return "file:///" + domibusConfigLocation + "/" + file;
    }

    @Override
    public List<String> getDomains() {
        return List.of();
    }

    @Override
    public List<DomibusResource> findConfigurationFiles(String parent, String pattern) {
        List<DomibusResource> result = new ArrayList<>();
        Resource[] domainProperties = null;
        try {
            domainProperties = resolver.getResources("file:///" + domibusConfigLocation + File.separator + parent + "/**/*" + pattern);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not find configuration files for parent [" + parent + "] and pattern [" + pattern + "]", e);
        }

        for (Resource domainProperty : domainProperties) {
            try {
                final String absolutePath = domainProperty.getFile().getAbsolutePath();
                result.add(new DomibusResource(domainProperty.getFilename(), absolutePath, domainProperty.getInputStream()));
            } catch (IOException e) {
                throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not get the configuration resource for [" + domainProperty + "]", e);
            }
        }
        return result;
    }
}
