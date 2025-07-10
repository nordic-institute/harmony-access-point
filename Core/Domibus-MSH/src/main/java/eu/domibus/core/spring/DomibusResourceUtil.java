package eu.domibus.core.spring;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.configuration.spi.DomibusResource;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class DomibusResourceUtil {

    /**
     * Copies the contents of the given DomibusResource to the specified target file.
     * Will close the domibusResource.
     *
     * @param domibusResource the DomibusResource to be copied. It should have a valid input stream to read the content.
     * @param targetFile the target file where the contents of the DomibusResource will be written.
     * @throws DomibusCoreException if an error occurs while writing to the target file.
     */
    public void copyToFile(DomibusResource domibusResource,
                           File targetFile) {
        final byte[] bytes = domibusResourceToByteArray(domibusResource);

        try {
            FileUtils.writeByteArrayToFile(targetFile, bytes);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not write Domibus resource [" + domibusResource.getName() + "] to file [" + targetFile + "]", e);
        }
    }

    /**
     * Converts a DomibusResource into a Spring Resource.
     * This method reads the contents of the given DomibusResource and creates a ByteArrayResource from it.
     * Will close the domibusResource.
     *
     * @param domibusResource the DomibusResource to be converted. It should provide a valid input stream for reading the content.
     * @return a Resource instance representing the content of the given DomibusResource.
     * @throws DomibusCoreException if an error occurs while reading the input stream of the DomibusResource.
     */
    public Resource domibusResourceToResource(DomibusResource domibusResource) {
        final byte[] bytes = domibusResourceToByteArray(domibusResource);
        return new ByteArrayResource(bytes);
    }

    /**
     * Reads the content of the provided DomibusResource and splits it into a list of lines.
     * Each line in the resource content is treated as a separate entry in the returned list.
     * Will close the domibusResource.
     *
     * @param domibusResource the DomibusResource to be read. It must have accessible content as an InputStream.
     * @return a list of strings, where each string represents a line of the resource content.
     * @throws DomibusCoreException if an error occurs while reading or processing the content of the DomibusResource.
     */
    public List<String> getAsLines(DomibusResource domibusResource) {
        List<String> lines = new ArrayList<>();

        final byte[] fileContentBytes = domibusResourceToByteArray(domibusResource);
        final String fileContent = new String(fileContentBytes, StandardCharsets.UTF_8);

        try (Scanner scanner = new Scanner(fileContent)) {
            while (scanner.hasNextLine()) {
                String line = scanner.nextLine();
                lines.add(line);
            }
        }
        return lines;
    }

    /**
     * Converts the given DomibusResource into a byte array.
     * The method reads the input stream of the provided resource and returns its byte content.
     * Will close the domibusResource.
     *
     * @param domibusResource the DomibusResource to be converted to a byte array.
     *                        It is required to have a valid input stream for reading the content.
     * @return a byte array representing the content of the DomibusResource.
     * @throws DomibusCoreException if an error occurs while reading the input stream
     *                              or closing it after processing.
     */
    public byte[] domibusResourceToByteArray(DomibusResource domibusResource) {
        InputStream inputStream = domibusResource.getInputStream();
        try {
            return IOUtils.toByteArray(inputStream);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not get the contents of the Domibus resource [" + domibusResource.getName() + "]", e);
        } finally {
            try {
                inputStream.close();
            } catch (IOException e) {
                throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "Could not close input stream for Domibus resource [" + domibusResource.getName() + "]", e);
            }
        }
    }
}
