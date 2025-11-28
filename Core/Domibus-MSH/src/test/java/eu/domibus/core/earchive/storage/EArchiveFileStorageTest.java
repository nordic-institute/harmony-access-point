package eu.domibus.core.earchive.storage;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.spi.earchive.DomibusEArchiveManagerSpi;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import org.apache.commons.vfs2.FileSystemException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_EARCHIVE_ACTIVE;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author François Gautier
 * @since 5.0
 */
public class EArchiveFileStorageTest {

    public static final String LOCATION = "D:\\domibus_tomcat\\domibus_blue\\domibus\\payload_storage";

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    Domain domain;

    @Injectable
    DomibusEArchiveManagerSpi domibusEArchiveManagerSpi;

    @Injectable
    DomibusEArchiveManagerSpiProviderImpl domibusEArchiveManagerSpiProvider;

    @Tested
    EArchiveFileStorage eArchiveFileStorage;

    @Test
    public void init() throws FileSystemException {

        new Expectations() {{
            domibusPropertyProvider.getProperty(domain, DOMIBUS_EARCHIVE_ACTIVE);
            result = true;

            domibusEArchiveManagerSpiProvider.getDomibusEArchiveManagerSpi(domain);
            result = domibusEArchiveManagerSpi;

            domain.getCode();
            result = "code";

            domibusEArchiveManagerSpi.getAbsoluteEArchiveLocation("code", "");
            result = LOCATION;
        }};

        eArchiveFileStorage.init();

        assertEquals(LOCATION, eArchiveFileStorage.getAbsoluteEArchiveLocation());

    }

    @Test
    public void getAbsoluteEArchiveLocation() {
        Assertions.assertNull(eArchiveFileStorage.getAbsoluteEArchiveLocation());
    }

}
