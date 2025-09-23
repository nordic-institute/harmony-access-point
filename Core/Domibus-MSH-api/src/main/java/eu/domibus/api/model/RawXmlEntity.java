package eu.domibus.api.model;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.BooleanUtils;

import jakarta.persistence.Column;
import jakarta.persistence.Lob;
import jakarta.persistence.MappedSuperclass;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * @author Ion Perpegel
 * @since 5.0
 *
 * Base entity class that handles compressed xml content
 */
@MappedSuperclass
public class RawXmlEntity extends AbstractNoGeneratedPkEntity {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(RawXmlEntity.class);

    @Lob
    @Column(name = "RAW_XML")
    protected byte[] rawXML;

    @Column(name = "COMPRESSED")
    protected Boolean compressed;

    public byte[] getRawXML() {
        if (rawXML == null) {
            return null;
        }

        if (!this.getCompressed()) {
            return this.rawXML;
        }
        LOG.debug("Decompressing raw XML [{}]", entityId);
        try (GZIPInputStream unzipStream = new GZIPInputStream(new ByteArrayInputStream(rawXML))) {
            return IOUtils.toByteArray(unzipStream);
        } catch (IOException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_008, "Decompression failed", e);
        }
    }

    public void setRawXML(String rawXML) {
        byte[] bytes = rawXML.getBytes(StandardCharsets.UTF_8);
        this.setRawXML(bytes);
    }

    protected void setRawXML(byte[] rawXML) {
        if (rawXML == null) {
            this.rawXML = null;
            return;
        }

        boolean compressionEnabled = true; // NOTE: disable compression only for dev/debug purposes
        if (compressionEnabled) {
            ByteArrayOutputStream byteStream = new ByteArrayOutputStream(rawXML.length);
            try (GZIPOutputStream zipStream = new GZIPOutputStream(byteStream)) {
                zipStream.write(rawXML);
            } catch (IOException e) {
                throw new DomibusCoreException(DomibusCoreErrorCode.DOM_008, "Compression failed", e);
            }
            this.rawXML = byteStream.toByteArray();
            this.compressed = true;
        } else {
            this.rawXML = rawXML;
            this.compressed = false;
        }
    }

    public Boolean getCompressed() {
        return BooleanUtils.isTrue(compressed);
    }

    public void setCompressed(Boolean compressed) {
        this.compressed = compressed;
    }
}
