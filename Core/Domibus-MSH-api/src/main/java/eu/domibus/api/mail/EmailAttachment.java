package eu.domibus.api.mail;

import java.io.InputStream;

public class EmailAttachment {

    private String fileName;

    private InputStream inputStream;

    private String contentType;

    public EmailAttachment(String fileName, InputStream inputStream, String contentType) {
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
