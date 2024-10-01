package eu.domibus.core.spi.payload;

import java.io.InputStream;
import java.io.OutputStream;

public interface DomibusPayloadManagerSpi {

    String DOMIBUS_DATABASE_SPI = "DomibusDatabase";
    String DOMIBUS_FILE_SYSTEM_SPI = "DomibusFileSystem";

    /**
     * It will be called once by Domibus in order to initialize the persistence for the provided Domain     *
     */
    void initialize(String domain);

    /**
     * Returns the identifier of the Payload Manager SPI. It must be unique amongst all the available Payload Manager SPIs.     *
     */
    String getIdentifier();

    /**
     * Returns true if the payload is stored in the Domibus database
     */
    boolean arePayloadsStoredInDomibusDatabase();

    /**
     * Retrieve the absolute location of a payload
     * eg for a file system persistence it returns the file absolute path
     * eg for a S3 persistence it returns the file absolute path including the S3 bucket
     * @param relativeLocation The payload relative location
     * @return The absolute location of a payload
     */
    String getAbsolutePayloadLocation(String domain, String relativeLocation);

    InputStream readPayload(String domain, String absoluteFileLocation);

    void deletePayload(String domain, String absoluteFileLocation);

    OutputStream getStreamForStoringPayload(String domain, String relativeFileLocation);
}
