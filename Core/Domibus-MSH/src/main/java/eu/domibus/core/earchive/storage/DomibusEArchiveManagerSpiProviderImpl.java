package eu.domibus.core.earchive.storage;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.payload.DomibusPayloadException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.spi.earchive.DomibusEArchiveManagerSpi;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;

import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EXTENSION_EARCHIVE_PERSISTENCE_IDENTIFIER;

/**
 * @author François Gautier
 * @since 5.2
 */
@Service
public class DomibusEArchiveManagerSpiProviderImpl {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusEArchiveManagerSpiProviderImpl.class);

    protected DomibusPropertyProvider domibusPropertyProvider;

    protected DomainContextProvider domainContextProvider;

    private List<DomibusEArchiveManagerSpi> domibusPayloadManagerSpis;

    private FileSystemEArchiveManagerSpi fileSystemEArchiveManagerSpi;

    public DomibusEArchiveManagerSpiProviderImpl(DomibusPropertyProvider domibusPropertyProvider,
                                                 DomainContextProvider domainContextProvider,
                                                 List<DomibusEArchiveManagerSpi> domibusPayloadManagerSpis,
                                                 FileSystemEArchiveManagerSpi fileSystemEArchiveManagerSpi) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domainContextProvider = domainContextProvider;
        this.domibusPayloadManagerSpis = domibusPayloadManagerSpis;
        this.fileSystemEArchiveManagerSpi = fileSystemEArchiveManagerSpi;
    }

    public DomibusEArchiveManagerSpi getDomibusEArchiveManagerSpi(String identifier) {
        final List<DomibusEArchiveManagerSpi> domibusPayloadManagerSpiList = this.domibusPayloadManagerSpis.stream()
                .filter(domibusPayloadManagerSpi -> Strings.CI.equals(identifier, domibusPayloadManagerSpi.getIdentifier()))
                .toList();

        if (domibusPayloadManagerSpiList.size() > 1) {
            throw new DomibusPayloadException(String.format("More than one earchive SPI provider for identifier:[%s]", identifier));
        }
        if (domibusPayloadManagerSpiList.isEmpty()) {
            throw new DomibusPayloadException(String.format("No earchive SPI provider found for given identifier:[%s]", identifier));
        }
        return domibusPayloadManagerSpiList.getFirst();
    }


    public DomibusEArchiveManagerSpi getDomibusEArchiveManagerSpi(Domain domain) {
        final String domainPayloadPersistenceIdentifier = domibusPropertyProvider.getProperty(domain, DOMIBUS_EXTENSION_EARCHIVE_PERSISTENCE_IDENTIFIER);

        //check if we need to use database or file system persistence
        if (StringUtils.isBlank(domainPayloadPersistenceIdentifier)) {
            LOG.debug("Property [{}] is not configured for domain [{}]. Using file system provider by default", DOMIBUS_EXTENSION_EARCHIVE_PERSISTENCE_IDENTIFIER, domain);
            return fileSystemEArchiveManagerSpi;
        }

        LOG.debug("Checking for the DomibusPayloadManagerSpi using identifier [{}] for domain [{}]", domainPayloadPersistenceIdentifier, domain);

        final DomibusEArchiveManagerSpi domibusEArchiveManagerSpi = getDomibusEArchiveManagerSpi(domainPayloadPersistenceIdentifier);
        LOG.debug("Found payload manager SPI [{}] for domain [{}]", domainPayloadPersistenceIdentifier, domain);

        return domibusEArchiveManagerSpi;
    }

    public DomibusEArchiveManagerSpi getDomibusEArchiveManagerSpiForCurrentDomain() {
        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        return getDomibusEArchiveManagerSpi(currentDomain);
    }
}
