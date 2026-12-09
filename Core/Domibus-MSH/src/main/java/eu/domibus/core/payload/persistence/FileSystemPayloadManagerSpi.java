package eu.domibus.core.payload.persistence;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.payload.DomibusPayloadException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.spi.payload.DomibusPayloadManagerSpi;
import eu.domibus.core.util.FileSystemFileManagerSpi;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.OutputStream;
import java.nio.file.Path;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_ATTACHMENT_STORAGE_LOCATION;


@Service
public class FileSystemPayloadManagerSpi extends FileSystemFileManagerSpi implements DomibusPayloadManagerSpi {


    public void initialize(String domain) {
        LOG.info("Initializing file system payload storage directory for domain [{}]", domain);

        getPayloadStorageDirectory(domain);
    }

    public FileSystemPayloadManagerSpi(DomibusPropertyProvider domibusPropertyProvider) {
        super(domibusPropertyProvider);
    }


    @Override
    public File getStorageDirectory(String domain) {
        return getPayloadStorageDirectory(domain);
    }


    @Override
    public boolean arePayloadsStoredInDomibusDatabase() {
        return false;
    }

    @Override
    public String getAbsoluteLocation(String currentDomain, String absoluteFolderLocation) {
        return getAbsolutePayloadLocation(currentDomain, absoluteFolderLocation);
    }

    @Override
    public String getAbsolutePayloadLocation(String domain, String relativeLocation) {
        final File payloadStorageDirectory = getPayloadStorageDirectory(domain);
        return new File(payloadStorageDirectory, relativeLocation).getAbsolutePath();
    }

    @Override
    public OutputStream getStreamForStoringPayload(String domain, String relativeFileLocation) {
        return getStreamForStoring(domain, relativeFileLocation);
    }

    protected File getPayloadStorageDirectory(String domain) {
        final Domain domainInstance = new Domain(domain, domain);
        final String location = domibusPropertyProvider.getProperty(domainInstance, DOMIBUS_ATTACHMENT_STORAGE_LOCATION);
        if (StringUtils.isBlank(location)) {
            LOG.warn("No file storage defined. The property 'domibus.attachment.storage.location' is not configured.");
            return null;
        }

        LOG.info("Initializing payload storage directory [{}]", location);
        Path path = createOrGetLocation(location);
        if (path == null) {
            throw new DomibusPayloadException("There was an error initializing the payload folder, so Domibus will be using the database");
        }

        LOG.info("Initialized payload folder on path [{}] for domain [{}]", path, domain);
        return path.normalize().toFile();
    }

}
