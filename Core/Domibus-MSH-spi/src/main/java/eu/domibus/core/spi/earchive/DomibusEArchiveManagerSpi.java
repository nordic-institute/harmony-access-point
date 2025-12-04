package eu.domibus.core.spi.earchive;

import eu.domibus.core.spi.util.DeleteFolderResult;

import java.io.OutputStream;

/**
 * This interface defines the contract for managing Domibus payloads using a custom repository eg S3
 * You can provide your own implementation with a specific identifier and configure the payload provider identifier in Domibus properties
 */
public interface DomibusEArchiveManagerSpi {

    /**
     * Returns the identifier of the DomibusEArchiveManagerSpi. It must be unique amongst all the available DomibusPayloadManagerSPIs implementations.
     */
    String getIdentifier();

    /**
     * Retrieve the absolute location of a earchive folder
     * eg for a file system persistence it returns the file absolute path
     * eg for a S3 persistence it returns the file absolute path including the S3 bucket
     * @param relativeLocation The payload relative location
     * @return The absolute location of a payload
     */
    String getAbsoluteEArchiveLocation(String domain, String relativeLocation);

    /**
     * Returns a stream for storing the payload into
     * @param baseLocation base location (taking into account the domain if necessary)
     * @param relativeFileLocation The relative location of the file
     * @return a stream for storing the payload into
     */
    OutputStream getStreamForStoringFromBase(String baseLocation, String relativeFileLocation);

    /**
     * Deletes the earchive folder with the provided location. The result can be OK, ERROR or PARTIAL.
     * In case of a PARTIAL deletion, the result will provide the details of the files failing to delete.
     *
     * @param domain domain The Domibus domain eg default, domain1, etc
     * @param absoluteFolderLocation The absolute folder location
     *
     * @return Result of the deletion.
     */
    DeleteFolderResult deleteFolder(String domain, String absoluteFolderLocation);

}
