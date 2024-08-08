package eu.domibus.core.spring;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.configuration.api.DomibusConfigurationProvider;
import eu.domibus.configuration.api.DomibusResource;
import eu.domibus.core.property.DomibusConfigLocationProvider;
import eu.domibus.core.util.backup.BackupFileServiceImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class DomibusConfigurationProviderFileSystem implements DomibusConfigurationProvider {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusConfigurationProviderFileSystem.class);

    protected String domibusConfigLocation;
    protected PathMatchingResourcePatternResolver resolver;
    protected BackupFileServiceImpl backupFileService;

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
        backupFileService = new BackupFileServiceImpl();
    }

    @Override
    public DomibusResource getResource(String location, String description) {
        final String absoluteLocation = getFileLocationWithProtocol(location);
        LOG.info("Getting Domibus resource for [{}]", absoluteLocation);

        Resource fileResource = resolver.getResource(absoluteLocation);
        try {
            final InputStream inputStream = fileResource.getInputStream();
            return new DomibusResource(location, description, absoluteLocation, inputStream);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not get the contents for file [" + absoluteLocation + "]", e);
        }
    }

    @Override
    public void storeResource(DomibusResource domibusResource) {
        final String location = domibusResource.getLocation();
        final String absoluteLocation = getFileLocation(location);
        final InputStream inputStream = domibusResource.getInputStream();
        try {
            Files.write(Paths.get(absoluteLocation), IOUtils.toByteArray(inputStream));
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not file to [" + absoluteLocation + "]", e);
        }
    }

    @Override
    public void backupResource(DomibusResource domibusResource, String backupLocationValue) {
        final String originalFileLocation = getFileLocation(domibusResource.getLocation());
        File originalFile = new File(originalFileLocation);
        File parentFile = originalFile.getParentFile();
        if (parentFile == null) {
            LOG.warn("Could not get parent file of [{}]; no backing up.", originalFile);
            return;
        }
        String backupLocation = Paths.get(parentFile.getPath(), backupLocationValue).toString();
        try {
            backupFileService.backupFileInLocation(originalFile, backupLocation);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not backup file [" + originalFile + "to [" + backupLocation + "]", e);
        }
    }

    protected String getFileLocation(String file) {
        if(StringUtils.startsWith(file, File.separator)) {
            return file;
        }
        String absoluteLocation = getAbsoluteLocation(file);
        LOG.debug("Using the absolute location for [{}]:[{}]", file, absoluteLocation);
        return absoluteLocation;
    }

    protected String getFileLocationWithProtocol(String file) {
        if (StringUtils.startsWith(file, "file:")) {
            return file;
        }
        String absoluteLocation = getAbsoluteLocationWithProtocol(file);
        LOG.debug("Using the absolute location for [{}]:[{}]", file, absoluteLocation);
        return absoluteLocation;
    }

    protected String getAbsoluteLocationWithProtocol(String file) {
        return "file:///" + domibusConfigLocation + "/" + file;
    }

    protected String getAbsoluteLocation(String file) {
        return domibusConfigLocation + "/" + file;
    }

    @Override
    public List<String> getDomains() {
        //TODO
        return List.of();
    }

    @Override
    public List<DomibusResource> findFiles(String parent, String pattern, String description) {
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
                result.add(new DomibusResource(domainProperty.getFilename(), description, absolutePath, domainProperty.getInputStream()));
            } catch (IOException e) {
                throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not get the configuration resource for [" + domainProperty + "]", e);
            }
        }
        return result;
    }
}
