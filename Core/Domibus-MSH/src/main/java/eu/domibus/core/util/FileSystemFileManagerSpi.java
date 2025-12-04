package eu.domibus.core.util;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.payload.DomibusPayloadException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.payload.persistence.FileSystemPayloadManagerSpi;
import eu.domibus.core.spi.util.DeleteFolderResult;
import eu.domibus.core.spi.payload.DomibusPayloadManagerSpi;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

public abstract class FileSystemFileManagerSpi {

    protected static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(FileSystemPayloadManagerSpi.class);

    protected final DomibusPropertyProvider domibusPropertyProvider;

    public FileSystemFileManagerSpi(DomibusPropertyProvider domibusPropertyProvider) {
        this.domibusPropertyProvider = domibusPropertyProvider;
    }

    public String getIdentifier() {
        return DomibusPayloadManagerSpi.DOMIBUS_FILE_SYSTEM_SPI;
    }

    public InputStream readPayload(String domain, String absoluteFileLocation) {
        try {
            return new FileInputStream(absoluteFileLocation);
        } catch (FileNotFoundException e) {
            throw new DomibusPayloadException("Could not open stream for [" + absoluteFileLocation + "]", e);
        }
    }

    public void deletePayload(String domain, String absoluteFileLocation) {
        if (StringUtils.isBlank(absoluteFileLocation)) {
            LOG.warn("Empty filename used to delete payload on filesystem!");
            return;
        }

        try {
            Path path = Paths.get(absoluteFileLocation);
            Files.delete(path);
        } catch (IOException e) {
            LOG.debug("Problem deleting payload data files", e);
        }
    }

    public abstract File getStorageDirectory(String domain);

    public OutputStream getStreamForStoringFromBase(String baseLocation, String relativeFileLocation) {
        final File payloadStorageDirectory = new File(baseLocation);
        return getFileOutputStream(payloadStorageDirectory, relativeFileLocation);
    }

    public OutputStream getStreamForStoring(String domain, String relativeFileLocation) {
        final File storageDirectory = getStorageDirectory(domain);
        return getFileOutputStream(storageDirectory, relativeFileLocation);
    }

    private FileOutputStream getFileOutputStream(File base, String relativeFileLocation) {
        final File file = new File(base, relativeFileLocation);

        try {
            FileUtils.forceMkdirParent(file);
        } catch (IOException e) {
            throw new DomibusPayloadException("Could not create directory structure for storing file [" + file + "]", e);
        }

        try {
            return new FileOutputStream(file);
        } catch (FileNotFoundException e) {
            throw new DomibusPayloadException("Could not open file stream for storing file [" + file + "]", e);
        }
    }

    /**
     * It attempts to create the directory whenever is not present.
     * It works also when the location is a symbolic link.
     */
    protected Path createOrGetLocation(String path) {
        Path result;
        try {
            result = Paths.get(path).normalize();
            if (!result.isAbsolute()) {
                throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Relative path [" + result + "] is forbidden. Please provide absolute path for payload storage");
            }
            // Checks if the path exists, if not it creates it
            if (Files.notExists(result)) {
                Files.createDirectories(result);
                LOG.info("The payload folder [{}] has been created!", result.toAbsolutePath());
            } else {
                if (Files.isSymbolicLink(result)) {
                    result = Files.readSymbolicLink(result);
                }

                if (!Files.isWritable(result)) {
                    throw new IOException("Write permission for payload folder " + result.toAbsolutePath() + " is not granted.");
                }
            }
        } catch (DomibusCoreException | IOException ioEx) {
            LOG.error("Error creating/accessing the payload folder [{}]", path, ioEx);

            // Takes temporary folder by default if it faces any issue while creating defined path.
            result = Paths.get(System.getProperty("java.io.tmpdir")).normalize();
            LOG.warn(WarningUtil.warnOutput("The temporary payload folder " + result.toAbsolutePath() + " has been selected!"));
        }
        return result;
    }

    public abstract String getAbsoluteLocation(String currentDomain, String absoluteFolderLocation);

    public DeleteFolderResult deleteFolder(String currentDomain, String relativeFolderLocation) {
        String absolutePayloadLocation = getAbsoluteLocation(currentDomain, relativeFolderLocation);
        return getDeleteFolderResult(absolutePayloadLocation);
    }

    private DeleteFolderResult getDeleteFolderResult(String absolutePayloadLocation) {
        DeleteFolderResult deleteFolderResult = new DeleteFolderResult();
        deleteFolderResult.setTotal(1);//We delete one folder.
        LOG.info("Delete folder [{}]", absolutePayloadLocation);
        try {
            FileUtils.deleteDirectory(new File(absolutePayloadLocation));
            deleteFolderResult.setResult(DeleteFolderResult.Result.OK);
        } catch (IOException e) {
            LOG.error("Folder could not be deleted [{}]", absolutePayloadLocation, e);
            deleteFolderResult.setResult(DeleteFolderResult.Result.ERROR);
            deleteFolderResult.addFailed(List.of(String.format("Folder could not be deleted [%s] [%s]", absolutePayloadLocation, e.getMessage())));
        }
        return deleteFolderResult;
    }
}
