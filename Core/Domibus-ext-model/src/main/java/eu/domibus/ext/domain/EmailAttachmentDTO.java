package eu.domibus.ext.domain;

import java.io.InputStream;

public class EmailAttachmentDTO {

    String fileName;

    InputStream inputStream;

    String contentType;

    public EmailAttachmentDTO(String fileName, InputStream inputStream, String contentType) {
        this.fileName = fileName;
        this.inputStream = inputStream;
        this.contentType = contentType;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public InputStream getInputStream() {
        return inputStream;
    }

    public void setInputStream(InputStream inputStream) {
        this.inputStream = inputStream;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }
}
