package eu.domibus.core.earchive.storage;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.spi.earchive.DomibusEArchiveManagerSpi;
import eu.domibus.core.spi.util.DeleteFolderResult;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;

import java.io.OutputStream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_ACTIVE;

/**
 * @author François Gautier
 * @since 5.0
 */
public class EArchiveFileStorage {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EArchiveFileStorage.class);

    private final Object storageDirectoryLock = new Object();

    private final Domain domain;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final DomibusEArchiveManagerSpiProviderImpl domibusEArchiveManagerSpiProvider;

    private String absoluteEArchiveLocation;
    private DomibusEArchiveManagerSpi domibusEArchiveManagerSpi;

    public EArchiveFileStorage(Domain domain, DomibusPropertyProvider domibusPropertyProvider, DomibusEArchiveManagerSpiProviderImpl domibusEArchiveManagerSpiProvider) {
        this.domain = domain;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domibusEArchiveManagerSpiProvider = domibusEArchiveManagerSpiProvider;
    }

//    @PostConstruct
    public void init() {
        final String eArchiveActive = domibusPropertyProvider.getProperty(domain, DOMIBUS_EARCHIVE_ACTIVE);
        if (BooleanUtils.isNotTrue(BooleanUtils.toBooleanObject(eArchiveActive))) {
            LOG.info("eArchiving is not activated for domain [{}]", domain);
            return;
        }
        domibusEArchiveManagerSpi = domibusEArchiveManagerSpiProvider.getDomibusEArchiveManagerSpi(domain);
        absoluteEArchiveLocation = domibusEArchiveManagerSpi.getAbsoluteEArchiveLocation(domain.getCode(), "");
    }

    public String getAbsoluteEArchiveLocation() {
        if (absoluteEArchiveLocation == null) {
            synchronized (storageDirectoryLock) {
                if (absoluteEArchiveLocation == null) {
                    init();
                }
            }
        }
        return absoluteEArchiveLocation;
    }

    public OutputStream getStreamForStoringPayloadFromBase(String relativeFileLocation) {
        return domibusEArchiveManagerSpi.getStreamForStoringFromBase(getAbsoluteEArchiveLocation(), relativeFileLocation);
    }

    DeleteFolderResult deleteFolder(String absoluteFolderLocation) {
        return domibusEArchiveManagerSpi.deleteFolder(domain.getCode(), absoluteFolderLocation);
    }


}
