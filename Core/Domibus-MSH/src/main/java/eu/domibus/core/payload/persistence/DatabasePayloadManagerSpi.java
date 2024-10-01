package eu.domibus.core.payload.persistence;

import eu.domibus.api.payload.DomibusPayloadException;
import eu.domibus.core.spi.payload.DomibusPayloadManagerSpi;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

@Service
public class DatabasePayloadManagerSpi implements DomibusPayloadManagerSpi {


    @Override
    public void initialize(String domain) {

    }

    @Override
    public String getIdentifier() {
        return DOMIBUS_DATABASE_SPI;
    }

    @Override
    public boolean arePayloadsStoredInDomibusDatabase() {
        return true;
    }

    @Override
    public String getAbsolutePayloadLocation(String domain, String relativeLocation) {
        throw new DomibusPayloadException("getAbsolutePayloadLocation operation is not supported");
    }

    @Override
    public void deletePayload(String domain, String absoluteFileLocation) {
        throw new DomibusPayloadException("deletePayload operation is not supported");
    }

    @Override
    public InputStream readPayload(String domain, String absoluteFileLocation) {
        throw new DomibusPayloadException("getPayload operation is not supported");
    }

    @Override
    public OutputStream getStreamForStoringPayload(String domain, String relativeFileLocation) {
        return new ByteArrayOutputStream(PayloadPersistence.DEFAULT_BUFFER_SIZE);
    }
}
