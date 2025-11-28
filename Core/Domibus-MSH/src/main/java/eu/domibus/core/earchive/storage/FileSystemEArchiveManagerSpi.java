package eu.domibus.core.earchive.storage;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.payload.DomibusPayloadException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.spi.earchive.DomibusEArchiveManagerSpi;
import eu.domibus.core.util.FileSystemFileManagerSpi;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Path;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_STORAGE_LOCATION;


@Service
public class FileSystemEArchiveManagerSpi extends FileSystemFileManagerSpi implements DomibusEArchiveManagerSpi {


    public void initialize(String domain) {
        LOG.info("Initializing file system earchive storage directory for domain [{}]", domain);

        getEArchiveStorageDirectory(domain);
    }

    public FileSystemEArchiveManagerSpi(DomibusPropertyProvider domibusPropertyProvider) {
        super(domibusPropertyProvider);
    }

    @Override
    public File getStorageDirectory(String domain) {
        return getEArchiveStorageDirectory(domain);
    }

    @Override
    public String getAbsoluteLocation(String currentDomain, String absoluteFolderLocation) {
        return getAbsoluteEArchiveLocation(currentDomain, absoluteFolderLocation);
    }

    @Override
    public String getAbsoluteEArchiveLocation(String domain, String relativeLocation) {
        final File payloadStorageDirectory = getEArchiveStorageDirectory(domain);
        return new File(payloadStorageDirectory, relativeLocation).getAbsolutePath();
    }

    protected File getEArchiveStorageDirectory(String domain) {
        final Domain domainInstance = new Domain(domain, domain);
        final String location = domibusPropertyProvider.getProperty(domainInstance, DOMIBUS_EARCHIVE_STORAGE_LOCATION);
        if (StringUtils.isBlank(location)) {
            LOG.warn("No file earchive storage defined. The property 'domibus.earchive.storage.location' is not configured.");
            return null;
        }

        LOG.info("Initializing earchive storage directory [{}]", location);
        Path path = createOrGetLocation(location);
        if (path == null) {
            throw new DomibusPayloadException("There was an error initializing the earchive folder, so Domibus will be using the database");
        }

        LOG.info("Initialized earchive folder on path [{}] for domain [{}]", path, domain);
        return path.normalize().toFile();
    }

}
