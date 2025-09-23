package eu.domibus.core.earchive.eark;

import com.fasterxml.jackson.databind.ObjectMapper;
import eu.domibus.api.earchive.DomibusEArchiveException;
import eu.domibus.api.earchive.DomibusEArchiveExportException;
import eu.domibus.api.model.PartInfo;
import eu.domibus.api.model.PartProperty;
import eu.domibus.api.model.RawEnvelopeDto;
import eu.domibus.api.payload.PartInfoService;
import eu.domibus.api.usermessage.UserMessageService;
import eu.domibus.core.message.nonrepudiation.UserMessageRawEnvelopeDao;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.tika.mime.MimeTypes;
import org.hamcrest.MatcherAssert;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import jakarta.activation.DataHandler;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPOutputStream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author François Gautier
 * @since 5.0
 */
@SuppressWarnings({"ResultOfMethodCallIgnored", "TestMethodWithIncorrectSignature"})
public class EArchivingFileServiceTest {

    public static final String RAW_ENVELOPE_CONTENT = "rawEnvelopeDto";

    public static final String CID = "cid:";

    public static final String MESSAGE = "message";

    @Tested
    private EArchivingFileService eArchivingFileService;

    @Injectable
    private UserMessageService userMessageService;

    @Injectable
    private PartInfoService partInfoService;

    @Injectable
    private ObjectMapper objectMapper;

    @Injectable
    private UserMessageRawEnvelopeDao userMessageRawEnvelopeDao;
    private long entityId;

    @BeforeEach
    public void setUp() throws Exception {
        entityId = new Random().nextLong();
    }

    @Test
    public void getArchivingFiles_happyFlow(@Injectable RawEnvelopeDto rawEnvelopeDto,
                                            @Injectable PartInfo partInfo1,
                                            @Injectable DataHandler dataHandler,
                                            @Injectable InputStream inputStream) throws IOException {
        List<PartInfo> partInfos = Collections.singletonList(partInfo1);
        new Expectations() {{

            rawEnvelopeDto.getRawXmlMessageAsStream();
            result = new ByteArrayInputStream(RAW_ENVELOPE_CONTENT.getBytes(StandardCharsets.UTF_8));

            userMessageRawEnvelopeDao.findRawXmlByEntityId(entityId);
            result = rawEnvelopeDto;

            partInfoService.findPartInfo(entityId);
            result = partInfos;

            partInfo1.getPayloadDatahandler();
            result = dataHandler;

            dataHandler.getInputStream();
            result = inputStream;

            partInfo1.getMime();
            result = MimeTypes.XML;

            partInfo1.getHref();
            result = CID + MESSAGE;
        }};

        Map<String, ArchivingFileDTO> archivingFiles = eArchivingFileService.getArchivingFiles(entityId);

        new Verifications() {
        };

        assertThat(IOUtils.toString(archivingFiles.get(EArchivingFileService.SOAP_ENVELOPE_XML).getInputStream(), StandardCharsets.UTF_8), is(RAW_ENVELOPE_CONTENT));
        assertThat(archivingFiles.get(MESSAGE + ".attachment.xml").getInputStream(), is(inputStream));
    }

    @Test
    public void getArchivingFiles_compressedAttachment(@Injectable PartInfo partInfo1,
                                                       @Injectable DataHandler dataHandler,
                                                       @Injectable InputStream inputStream) throws IOException {
        RawEnvelopeDto rawEnvelopeDto = new RawEnvelopeDto(1L, getCompressedBytes(RAW_ENVELOPE_CONTENT), true);
        List<PartInfo> partInfos = Collections.singletonList(partInfo1);
        new Expectations() {{

            userMessageRawEnvelopeDao.findRawXmlByEntityId(entityId);
            result = rawEnvelopeDto;

            partInfoService.findPartInfo(entityId);
            result = partInfos;

            partInfo1.getPayloadDatahandler();
            result = dataHandler;

            dataHandler.getInputStream();
            result = inputStream;

            partInfo1.getMime();
            result = MimeTypes.XML;

            partInfo1.getHref();
            result = CID + MESSAGE;
        }};

        Map<String, ArchivingFileDTO> archivingFiles = eArchivingFileService.getArchivingFiles(entityId);

        new Verifications() {
        };

        assertThat(IOUtils.toString(archivingFiles.get(EArchivingFileService.SOAP_ENVELOPE_XML).getInputStream(), StandardCharsets.UTF_8), is(RAW_ENVELOPE_CONTENT));
        assertThat(archivingFiles.get(MESSAGE + ".attachment.xml").getInputStream(), is(inputStream));
    }

    @Test
    public void getArchivingFiles_partInfoWithoutDataHandler(@Injectable RawEnvelopeDto rawEnvelopeDto,
                                                             @Injectable PartInfo partInfo1,
                                                             @Injectable DataHandler dataHandler,
                                                             @Injectable InputStream inputStream) {
        List<PartInfo> partInfos = Collections.singletonList(partInfo1);
        new Expectations() {{

            rawEnvelopeDto.getRawXmlMessageAsStream();
            result = new ByteArrayInputStream(RAW_ENVELOPE_CONTENT.getBytes(StandardCharsets.UTF_8));

            userMessageRawEnvelopeDao.findRawXmlByEntityId(entityId);
            result = rawEnvelopeDto;

            partInfoService.findPartInfo(entityId);
            result = partInfos;

            partInfo1.getPayloadDatahandler();
            result = null;

            partInfo1.getHref();
            result = CID + MESSAGE;

            partInfo1.getMime();
            result = MimeTypes.XML;

        }};

        try {
            eArchivingFileService.getArchivingFiles(entityId);
            Assertions.fail();
        } catch (DomibusEArchiveExportException e) {
            //ok
        }

        new Verifications() {
        };
    }

    @Test
    public void getArchivingFiles_partInfoIOException(@Injectable RawEnvelopeDto rawEnvelopeDto,
                                                      @Injectable PartInfo partInfo1,
                                                      @Injectable DataHandler dataHandler,
                                                      @Injectable InputStream inputStream) throws IOException {
        List<PartInfo> partInfos = Collections.singletonList(partInfo1);
        new Expectations() {{

            rawEnvelopeDto.getRawXmlMessageAsStream();
            result = new ByteArrayInputStream(RAW_ENVELOPE_CONTENT.getBytes(StandardCharsets.UTF_8));

            userMessageRawEnvelopeDao.findRawXmlByEntityId(entityId);
            result = rawEnvelopeDto;

            partInfoService.findPartInfo(entityId);
            result = partInfos;

            partInfo1.getPayloadDatahandler();
            result = dataHandler;

            dataHandler.getInputStream();
            result = new IOException();

            partInfo1.getMime();
            result = MimeTypes.XML;

            partInfo1.getHref();
            result = CID + MESSAGE;

            partInfo1.getUserMessage().getMessageId();
            result = "messageId";

        }};

        try {
            eArchivingFileService.getArchivingFiles(entityId);
            Assertions.fail();
        } catch (DomibusEArchiveExportException e) {
            //ok
        }

        new Verifications() {
        };
    }

    @Test
    public void getFile(
            @Injectable PartInfo partInfo,
            @Injectable PartProperty partProperty1,
            @Injectable PartProperty partProperty2

    ) throws IOException {
        Set<PartProperty> properties = new HashSet<>();
        properties.add(partProperty1);
        properties.add(partProperty2);


        byte[] compressedBytes = getCompressedBytes(RAW_ENVELOPE_CONTENT);

        new Expectations() {{

            partInfo.getPayloadDatahandler().getInputStream();
            result = new ByteArrayInputStream(compressedBytes);

        }};
        ArchivingFileDTO file = eArchivingFileService.getArchivingFileDTO(1L, partInfo);

        assertNotNull( file,"message.attachment.xml");

        new Verifications() {
        };
    }

    @Test
    public void getFile_exception(@Injectable PartInfo partInfo) throws IOException {


        new Expectations() {{

            partInfo.getPayloadDatahandler().getInputStream();
            result = new IOException("TEST");

            partInfo.getUserMessage().getMessageId();
            result = "partInfoMessageId";

            partInfo.getHref();
            result = "href";
        }};
        try {
            eArchivingFileService.getArchivingFileDTO(1L, partInfo);
            fail();
        } catch (DomibusEArchiveExportException e) {
            assertTrue(StringUtils.contains(e.getMessage(), "partInfoMessageId"));
        }

        new Verifications() {
        };
    }

    private byte[] getCompressedBytes(String rawEnvelopeContent) throws IOException {
        byte[] compressedBytes;

        // Compress it
        try (ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream()) {
            try (OutputStream gzipOutputStream = new GZIPOutputStream(byteArrayOutputStream)) {
                gzipOutputStream.write(rawEnvelopeContent.getBytes(StandardCharsets.UTF_8));
            }
            compressedBytes = byteArrayOutputStream.toByteArray();
        }
        return compressedBytes;
    }
}
